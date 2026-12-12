package dev.jelly.toolbox

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.jelly.toolbox.rules.DiagnosticCode
import dev.jelly.toolbox.rules.DiagnosticLog
import dev.jelly.toolbox.rules.LayeredRuleSet
import dev.jelly.toolbox.rules.RemoteUpdate
import dev.jelly.toolbox.rules.RuleSource
import dev.jelly.toolbox.rules.RuleStore
import dev.jelly.toolbox.rules.TopMode
import java.net.URI
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal enum class Appearance(val label: Int) {
    SYSTEM(R.string.theme_system), LIGHT(R.string.theme_light), DARK(R.string.theme_dark)
}

internal data class RulesState(
    val rules: LayeredRuleSet = LayeredRuleSet(),
    val rejected: Set<RuleSource> = emptySet(),
    val pending: RemoteUpdate? = null,
    val remoteBackup: Boolean = false,
    val userBackup: Boolean = false,
)

internal class JellyViewModel(private val app: Application) : AndroidViewModel(app) {
    private val prefs = JellyConfig.preferences(app)
    private val events = Channel<String>(Channel.BUFFERED)
    private val operations = Mutex()
    val messages = events.receiveAsFlow()

    var appearance by mutableStateOf(
        Appearance.entries.firstOrNull { it.name == prefs.getString(THEME, null) } ?: Appearance.SYSTEM,
    )
        private set
    var topMode by mutableStateOf(
        TopMode.entries.firstOrNull { it.name == prefs.getString(JellyConfig.KEY_TOP_MODE, null) }
            ?: TopMode.PAGE_LOGICAL_TOP,
    )
        private set
    var switches by mutableStateOf(
        listOf(
            JellyConfig.KEY_SCROLL_TO_TOP, JellyConfig.KEY_FORCE_TOP,
            JellyConfig.KEY_AVOID_REFRESH, JellyConfig.KEY_GENERIC_APPS,
        ).associateWith { prefs.getBoolean(it, false) },
    )
        private set
    var url by mutableStateOf(prefs.getString(JellyConfig.KEY_RULE_SOURCE, "").orEmpty())
        private set
    var invalidUrl by mutableStateOf(false)
        private set
    var rules by mutableStateOf(RulesState())
        private set
    var logs by mutableStateOf<List<String>?>(null)
        private set
    var busy by mutableStateOf(false)
        private set

    init {
        runTask { readRules() }
    }

    fun setSwitch(key: String, value: Boolean) {
        switches = switches + (key to value)
        prefs.edit { putBoolean(key, value) }
    }

    fun changeMode(value: TopMode) {
        topMode = value
        prefs.edit { putString(JellyConfig.KEY_TOP_MODE, value.name) }
    }

    fun changeAppearance(value: Appearance) {
        appearance = value
        prefs.edit { putString(THEME, value.name) }
    }

    fun editUrl(value: String) {
        url = value
        invalidUrl = false
        prefs.edit { putString(JellyConfig.KEY_RULE_SOURCE, value.trim()) }
    }

    fun checkUpdate() {
        val source = url.trim()
        val uri = runCatching { URI(source) }.getOrNull()
        invalidUrl = uri?.scheme != "https" || uri.host.isNullOrBlank()
        if (invalidUrl) return
        updateRules {
            val update = RuleStore.savePendingRemote(app, RuleStore.fetch(source).getOrThrow()).getOrThrow()
            app.getString(if (update.changed) R.string.update_ready else R.string.update_unchanged)
        }
    }

    fun applyUpdate() = updateRules {
        RuleStore.applyPendingRemote(app).getOrThrow()
        app.getString(R.string.update_applied)
    }

    fun restoreUser() = updateRules {
        RuleStore.rollbackUser(app).getOrThrow()
        app.getString(R.string.user_restored)
    }

    fun restoreRemote() = updateRules {
        RuleStore.rollbackRemote(app).getOrThrow()
        app.getString(R.string.remote_restored)
    }

    fun importRules(uri: Uri) = updateRules {
        val bytes = app.contentResolver.openInputStream(uri)?.use { it.readNBytes(MAX_BYTES + 1) }
            ?: error(app.getString(R.string.read_failed))
        require(bytes.size <= MAX_BYTES) { app.getString(R.string.too_large) }
        val result = RuleStore.importRules(app, bytes.toString(Charsets.UTF_8)).getOrThrow()
        app.getString(if (result.restoredSnapshot) R.string.snapshot_restored else R.string.import_success)
    }

    fun export(uri: Uri, diagnostics: Boolean) = runTask {
        withContext(Dispatchers.IO) {
            val text = if (diagnostics) DiagnosticLog.read(app) else RuleStore.export(app)
            app.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) }
                ?: error(app.getString(R.string.write_failed))
        }
        events.send(app.getString(R.string.export_success))
    }

    fun refreshLogs() = runTask {
        logs = withContext(Dispatchers.IO) {
            DiagnosticLog.read(app).lineSequence().filter { it.isNotBlank() }.toList().asReversed()
        }
    }

    fun clearLogs() = runTask {
        withContext(Dispatchers.IO) { DiagnosticLog.clear(app) }
        logs = emptyList()
        events.send(app.getString(R.string.logs_cleared))
    }

    private fun updateRules(action: () -> String) = runTask {
        val message = withContext(Dispatchers.IO) { action() }
        readRules()
        events.send(message)
    }

    private suspend fun readRules() {
        rules = withContext(Dispatchers.IO) {
            val loaded = RuleStore.load(app)
            val pending = runCatching { RuleStore.pendingUpdate(app) }
            if (pending.isFailure) events.send(app.getString(R.string.pending_damaged))
            RulesState(
                rules = loaded.ruleSet,
                rejected = loaded.diagnostics.filter { it.code == DiagnosticCode.RULE_REJECTED }
                    .mapNotNull { it.source }.toSet(),
                pending = pending.getOrNull(),
                remoteBackup = RuleStore.hasRemoteBackup(app),
                userBackup = RuleStore.hasUserBackup(app),
            )
        }
    }

    private fun runTask(task: suspend () -> Unit) {
        // A document picker result may arrive while a recreated activity is loading rules.
        viewModelScope.launch {
            operations.withLock {
                busy = true
                try {
                    task()
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    events.send(app.getString(R.string.operation_failed, error.message ?: error.javaClass.simpleName))
                } finally {
                    busy = false
                }
            }
        }
    }

    private companion object {
        const val THEME = "appearance"
        const val MAX_BYTES = 1_000_000
    }
}
