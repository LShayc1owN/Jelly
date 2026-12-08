package dev.jelly.toolbox

import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.EditText
import android.widget.RadioGroup
import android.widget.Switch
import android.widget.TextView
import dev.jelly.toolbox.rules.DiagnosticLog
import dev.jelly.toolbox.rules.LayeredRuleSet
import dev.jelly.toolbox.rules.RuleSource
import dev.jelly.toolbox.rules.RuleStore
import dev.jelly.toolbox.rules.TopMode
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val worker by lazy { Executors.newSingleThreadExecutor() }
    private lateinit var preferences: SharedPreferences
    private lateinit var status: TextView
    private lateinit var operationStatus: TextView
    private lateinit var ruleSource: EditText
    private lateinit var applyUpdate: Button
    private lateinit var rollbackRemote: Button
    private lateinit var rollbackUser: Button
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        findViewById<View>(R.id.page).setOnApplyWindowInsetsListener { view, insets ->
            val edges = insets.getInsets(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
            )
            view.setPadding(edges.left, edges.top, edges.right, edges.bottom)
            insets
        }

        preferences = JellyConfig.preferences(this)
        status = findViewById(R.id.rule_status)
        operationStatus = findViewById(R.id.operation_status)
        ruleSource = findViewById(R.id.rule_source)
        applyUpdate = findViewById(R.id.apply_update)
        rollbackRemote = findViewById(R.id.rollback_remote)
        rollbackUser = findViewById(R.id.rollback_user)

        bindSwitch(R.id.scroll_to_top_switch, JellyConfig.KEY_SCROLL_TO_TOP)
        bindSwitch(R.id.force_top_switch, JellyConfig.KEY_FORCE_TOP)
        bindSwitch(R.id.avoid_refresh_switch, JellyConfig.KEY_AVOID_REFRESH)
        bindSwitch(R.id.generic_apps_switch, JellyConfig.KEY_GENERIC_APPS)
        bindTopMode()

        ruleSource.setText(preferences.getString(JellyConfig.KEY_RULE_SOURCE, "").orEmpty())
        ruleSource.setOnFocusChangeListener { _, focused ->
            if (!focused) saveRuleSource()
        }
        findViewById<Button>(R.id.check_update).setOnClickListener { checkUpdate() }
        applyUpdate.setOnClickListener { applyUpdate() }
        rollbackRemote.setOnClickListener { rollbackRemote() }
        rollbackUser.setOnClickListener { rollbackUser() }
        findViewById<Button>(R.id.import_rules).setOnClickListener {
            startActivityForResult(
                Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "application/json"
                    putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/json", "text/plain"))
                },
                REQUEST_IMPORT,
            )
        }
        findViewById<Button>(R.id.export_rules).setOnClickListener { exportRules() }
        findViewById<Button>(R.id.export_diagnostics).setOnClickListener { exportDiagnostics() }
        findViewById<Button>(R.id.clear_diagnostics).setOnClickListener {
            DiagnosticLog.clear(this)
            showOperation(getString(R.string.operation_success))
        }
        refreshRuleState()
    }

    override fun onDestroy() {
        saveRuleSource()
        worker.shutdownNow()
        super.onDestroy()
    }

    @Deprecated("Deprecated in Android")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        when (requestCode) {
            REQUEST_IMPORT -> runOperation {
                val json = contentResolver.openInputStream(uri)?.use(::readBounded)
                    ?: error("无法读取文件")
                RuleStore.importRules(this, json).getOrThrow()
                getString(R.string.import_success)
            }
            REQUEST_EXPORT -> runOperation {
                val content = when (pendingExportKind) {
                    EXPORT_RULES -> RuleStore.export(this)
                    EXPORT_DIAGNOSTICS -> DiagnosticLog.read(this)
                    else -> error("未知导出类型")
                }
                contentResolver.openOutputStream(uri, "wt")?.use { stream ->
                    stream.write(content.toByteArray(Charsets.UTF_8))
                } ?: error("无法写入文件")
                getString(R.string.export_success)
            }
        }
    }

    private fun bindSwitch(viewId: Int, key: String) {
        findViewById<Switch>(viewId).apply {
            isChecked = preferences.getBoolean(key, false)
            setOnCheckedChangeListener { _, checked ->
                preferences.edit().putBoolean(key, checked).apply()
            }
        }
    }

    private fun bindTopMode() {
        val group = findViewById<RadioGroup>(R.id.top_mode_group)
        val selected = preferences.getString(
            JellyConfig.KEY_TOP_MODE,
            TopMode.PAGE_LOGICAL_TOP.name,
        )
        group.check(
            if (selected == TopMode.CONTAINER_TOP.name) {
                R.id.top_mode_container
            } else {
                R.id.top_mode_page
            },
        )
        group.setOnCheckedChangeListener { _, checkedId ->
            val mode = if (checkedId == R.id.top_mode_container) {
                TopMode.CONTAINER_TOP
            } else {
                TopMode.PAGE_LOGICAL_TOP
            }
            preferences.edit().putString(JellyConfig.KEY_TOP_MODE, mode.name).apply()
        }
    }

    private fun saveRuleSource() {
        val value = ruleSource.text?.toString()?.trim().orEmpty()
        if (preferences.getString(JellyConfig.KEY_RULE_SOURCE, "") != value) {
            preferences.edit().putString(JellyConfig.KEY_RULE_SOURCE, value).apply()
        }
    }

    private fun checkUpdate() {
        saveRuleSource()
        val source = ruleSource.text?.toString()?.trim().orEmpty()
        if (source.isEmpty()) {
            showOperation(getString(R.string.operation_failed, getString(R.string.rule_source_hint)))
            return
        }
        runOperation {
            val json = RuleStore.fetch(source).getOrThrow()
            val update = RuleStore.savePendingRemote(this, json).getOrThrow()
            if (!update.changed) {
                getString(R.string.update_unchanged)
            } else {
                getString(
                    R.string.pending_update_format,
                    update.revision,
                    update.ruleCount,
                    update.summary.joinToString(separator = "\n"),
                )
            }
        }
    }

    private fun applyUpdate() {
        if (!RuleStore.hasPendingRemote(this)) {
            showOperation(getString(R.string.no_pending_update))
            return
        }
        runOperation {
            RuleStore.applyPendingRemote(this).getOrThrow()
            getString(R.string.operation_success)
        }
    }

    private fun rollbackRemote() {
        if (!RuleStore.hasRemoteBackup(this)) {
            showOperation(getString(R.string.no_remote_backup))
            return
        }
        runOperation {
            RuleStore.rollbackRemote(this).getOrThrow()
            getString(R.string.operation_success)
        }
    }

    private fun rollbackUser() {
        if (!RuleStore.hasUserBackup(this)) {
            showOperation(getString(R.string.no_user_backup))
            return
        }
        runOperation {
            RuleStore.rollbackUser(this).getOrThrow()
            getString(R.string.operation_success)
        }
    }

    private fun exportRules() {
        requestExport(EXPORT_RULES, "jelly-rules.json", "application/json")
    }

    private fun exportDiagnostics() {
        val content = DiagnosticLog.read(this)
        if (content.isBlank()) {
            showOperation(getString(R.string.diagnostics_empty))
            return
        }
        requestExport(EXPORT_DIAGNOSTICS, "jelly-diagnostics.log", "text/plain")
    }

    private fun requestExport(kind: String, name: String, mimeType: String) {
        pendingExportKind = kind
        startActivityForResult(
            Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = mimeType
                putExtra(Intent.EXTRA_TITLE, name)
            },
            REQUEST_EXPORT,
        )
    }

    private fun readBounded(stream: java.io.InputStream): String {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val read = stream.read(buffer)
            if (read < 0) break
            require(output.size() + read <= MAX_IMPORT_BYTES) { "规则文件超过 1 MB" }
            output.write(buffer, 0, read)
        }
        return output.toString(Charsets.UTF_8.name())
    }

    private fun runOperation(operation: () -> String) {
        if (busy) return
        busy = true
        setActionsEnabled(false)
        showOperation(getString(R.string.operation_running))
        worker.execute {
            val result = runCatching(operation)
            runOnUiThread {
                busy = false
                setActionsEnabled(true)
                result.fold(
                    onSuccess = { message ->
                        showOperation(message)
                        refreshRuleState()
                    },
                    onFailure = { error ->
                        showOperation(
                            getString(
                                R.string.operation_failed,
                                error.message ?: error.javaClass.simpleName,
                            ),
                        )
                    },
                )
            }
        }
    }

    private fun refreshRuleState() {
        val loaded = runCatching { RuleStore.load(this) }.getOrNull()
        if (loaded == null) {
            status.setText(R.string.rule_status_empty)
        } else {
            val rules = loaded.ruleSet
            status.text = getString(
                R.string.rule_status_format,
                rules.count(RuleSource.USER),
                rules.count(RuleSource.GITHUB),
                rules.count(RuleSource.BUILTIN),
                rules.revisionLabel(),
            )
        }
        applyUpdate.isEnabled = RuleStore.hasPendingRemote(this)
        rollbackRemote.isEnabled = RuleStore.hasRemoteBackup(this)
        rollbackUser.isEnabled = RuleStore.hasUserBackup(this)
    }

    private fun LayeredRuleSet.count(source: RuleSource): Int =
        layers.firstOrNull { it.source == source }?.rules?.size ?: 0

    private fun LayeredRuleSet.revisionLabel(): String =
        layers.joinToString(separator = " / ") { "${it.source.name.lowercase()} ${it.revision}" }
            .ifBlank { "-" }

    private fun setActionsEnabled(enabled: Boolean) {
        for (id in ACTION_IDS) findViewById<Button>(id).isEnabled = enabled
        if (enabled) {
            applyUpdate.isEnabled = RuleStore.hasPendingRemote(this)
            rollbackRemote.isEnabled = RuleStore.hasRemoteBackup(this)
            rollbackUser.isEnabled = RuleStore.hasUserBackup(this)
        }
    }

    private fun showOperation(message: String) {
        operationStatus.text = message
    }

    private var pendingExportKind: String? = null

    private companion object {
        const val REQUEST_IMPORT = 1001
        const val REQUEST_EXPORT = 1002
        const val EXPORT_RULES = "rules"
        const val EXPORT_DIAGNOSTICS = "diagnostics"
        const val MAX_IMPORT_BYTES = 1_000_000
        val ACTION_IDS = listOf(
            R.id.check_update,
            R.id.apply_update,
            R.id.rollback_remote,
            R.id.import_rules,
            R.id.export_rules,
            R.id.rollback_user,
            R.id.export_diagnostics,
            R.id.clear_diagnostics,
        )
    }
}
