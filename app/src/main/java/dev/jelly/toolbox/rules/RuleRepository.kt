package dev.jelly.toolbox.rules

import java.io.File

internal data class RuleLoadResult(
    val ruleSet: LayeredRuleSet,
    val diagnostics: List<DiagnosticEvent>,
)

internal data class RemoteUpdate(
    val revision: String,
    val ruleCount: Int,
    val changed: Boolean,
    val summary: List<String>,
)

internal data class ImportResult(
    val userRuleCount: Int,
    val githubRuleCount: Int,
    val restoredSnapshot: Boolean,
)

internal class RuleRepository(
    private val directory: File,
    private val builtinJson: () -> String?,
    private val ownerPackage: String,
) {
    fun load(): RuleLoadResult {
        val diagnostics = mutableListOf<DiagnosticEvent>()
        val layers = mutableListOf<RuleLayer>()
        val disabled = linkedSetOf<String>()

        readDocument(USER_FILE, RuleSource.USER, diagnostics)?.let { document ->
            disabled += document.disabledRuleIds
            layers += RuleLayer(RuleSource.USER, document.revision, document.rules)
        }
        readDocument(REMOTE_FILE, RuleSource.GITHUB, diagnostics)?.let { document ->
            layers += RuleLayer(RuleSource.GITHUB, document.revision, document.rules)
        }
        readBuiltin(diagnostics)?.let { document ->
            layers += RuleLayer(RuleSource.BUILTIN, document.revision, document.rules)
        }
        val ruleSet = LayeredRuleSet(disabledRuleIds = disabled, layers = layers)
        diagnostics += DiagnosticEvent(
            code = DiagnosticCode.RULE_LOADED,
            packageName = ownerPackage,
            activityName = "RuleStore",
            detail = ruleSet.layers.joinToString { "${it.source.name.lowercase()}:${it.rules.size}" },
            candidateCount = ruleSet.layers.sumOf { it.rules.size },
        )
        return RuleLoadResult(ruleSet, diagnostics)
    }

    fun targetPackages(): List<String> = buildSet {
        addAll(FALLBACK_PACKAGES)
        val loaded = load().ruleSet
        loaded.layers
            .flatMap { it.rules }
            .filter { it.enabled && it.id !in loaded.disabledRuleIds }
            .flatMapTo(this) { it.packageNames }
    }.toList()

    fun importRules(json: String): Result<ImportResult> = runCatching {
        requireTextSize(json)
        val root = Json.parseObject(json)
        if (!root.has("layers")) {
            val document = parseRuleDocument(json)
            replaceWithBackup(USER_FILE, USER_BACKUP_FILE, document.toJson())
            return@runCatching ImportResult(document.rules.size, 0, false)
        }

        val imported = LayeredRuleSet.parse(json)
        require(imported.layers.all { it.source in IMPORTABLE_SOURCES }) {
            "规则文件包含不可导入的来源"
        }
        val userLayer = imported.layers.firstOrNull { it.source == RuleSource.USER }
        val githubLayer = imported.layers.firstOrNull { it.source == RuleSource.GITHUB }
        val userDocument = RuleDocument(
            schemaVersion = imported.schemaVersion,
            revision = userLayer?.revision ?: "0",
            rules = userLayer?.rules.orEmpty(),
            disabledRuleIds = imported.disabledRuleIds,
        )
        validateRules(userDocument)
        val githubDocument = githubLayer?.let { layer ->
            RuleDocument(
                schemaVersion = imported.schemaVersion,
                revision = layer.revision,
                rules = layer.rules,
            ).also(::validateRules)
        }
        restoreSnapshot(userDocument, githubDocument)
        ImportResult(
            userRuleCount = userDocument.rules.size,
            githubRuleCount = githubDocument?.rules?.size ?: 0,
            restoredSnapshot = true,
        )
    }

    fun export(): String {
        val active = load().ruleSet
        val value = jsonObject {
            active.toValue().entries.forEach { (key, entry) -> put(key, entry) }
            put("exportedAt", JsonValue.Str(java.time.Instant.now().toString()))
        }
        return Json.write(value, pretty = true)
    }

    fun savePendingRemote(json: String): Result<RemoteUpdate> = runCatching {
        requireTextSize(json)
        val document = parseRuleDocument(json)
        val current = readDocument(REMOTE_FILE, RuleSource.GITHUB, mutableListOf())
        val changed = current == null ||
            current.revision != document.revision ||
            current.rules != document.rules
        val pending = file(PENDING_FILE)
        if (changed) {
            atomicWrite(pending, document.toJson())
        } else {
            // An unchanged source invalidates any older unconfirmed download.
            pending.delete()
        }
        describeUpdate(current, document, changed)
    }

    fun pendingUpdate(): RemoteUpdate? {
        val pending = file(PENDING_FILE)
        if (!pending.exists()) return null
        val current = readDocument(REMOTE_FILE, RuleSource.GITHUB, mutableListOf())
        return describeUpdate(current, parseRuleDocument(pending.readText()), true)
    }

    private fun describeUpdate(current: RuleDocument?, document: RuleDocument, changed: Boolean) =
        RemoteUpdate(
            revision = document.revision,
            ruleCount = document.rules.size,
            changed = changed,
            summary = changeSummary(current?.rules.orEmpty(), document.rules),
        )

    fun applyPendingRemote(): Result<Unit> = runCatching {
        val pending = file(PENDING_FILE)
        require(pending.exists()) { "没有待应用的规则" }
        val content = pending.readText()
        parseRuleDocument(content)
        replaceWithBackup(REMOTE_FILE, REMOTE_BACKUP_FILE, content)
        check(pending.delete()) { "无法清理待应用规则" }
    }

    fun rollbackRemote(): Result<Unit> = runCatching {
        restoreBackup(REMOTE_FILE, REMOTE_BACKUP_FILE)
    }

    fun rollbackUser(): Result<Unit> = runCatching {
        restoreBackup(USER_FILE, USER_BACKUP_FILE)
    }

    fun hasPendingRemote(): Boolean = file(PENDING_FILE).exists()

    fun hasRemoteBackup(): Boolean = file(REMOTE_BACKUP_FILE).exists()

    fun hasUserBackup(): Boolean = file(USER_BACKUP_FILE).exists()

    fun remoteRevision(): String? =
        readDocument(REMOTE_FILE, RuleSource.GITHUB, mutableListOf())?.revision

    private fun changeSummary(
        previous: List<JellyRule>,
        updated: List<JellyRule>,
    ): List<String> {
        val oldIds = previous.map { it.id }.toSet()
        val newIds = updated.map { it.id }.toSet()
        return buildList {
            updated.filter { it.id !in oldIds }.forEach { add("新增 ${it.id}") }
            previous.filter { it.id !in newIds }.forEach { add("移除 ${it.id}") }
            updated.filter { it.id in oldIds && it != previous.first { old -> old.id == it.id } }
                .forEach { add("修改 ${it.id}") }
        }.ifEmpty { listOf("规则内容没有变化") }
    }

    private fun readBuiltin(diagnostics: MutableList<DiagnosticEvent>): RuleDocument? =
        runCatching { builtinJson()?.let(::parseRuleDocument) }
            .onFailure { diagnostics += rejected(RuleSource.BUILTIN, it) }
            .getOrNull()

    private fun readDocument(
        name: String,
        source: RuleSource,
        diagnostics: MutableList<DiagnosticEvent>,
    ): RuleDocument? {
        val sourceFile = file(name)
        if (!sourceFile.exists()) return null
        return runCatching { parseRuleDocument(sourceFile.readText()) }
            .onFailure { diagnostics += rejected(source, it) }
            .getOrNull()
    }

    private fun rejected(source: RuleSource, error: Throwable) = DiagnosticEvent(
        code = DiagnosticCode.RULE_REJECTED,
        packageName = ownerPackage,
        activityName = "RuleStore",
        source = source,
        detail = error.javaClass.simpleName,
    )

    private fun file(name: String): File = File(directory, name)

    private fun restoreSnapshot(
        userDocument: RuleDocument,
        githubDocument: RuleDocument?,
    ) {
        val previousUser = file(USER_FILE).takeIf { it.exists() }?.readText()
        val previousGithub = file(REMOTE_FILE).takeIf { it.exists() }?.readText()
        backup(USER_FILE, USER_BACKUP_FILE)
        backup(REMOTE_FILE, REMOTE_BACKUP_FILE)
        try {
            atomicWrite(file(USER_FILE), userDocument.toJson())
            if (githubDocument == null) {
                file(REMOTE_FILE).delete()
            } else {
                atomicWrite(file(REMOTE_FILE), githubDocument.toJson())
            }
            file(PENDING_FILE).delete()
        } catch (error: Throwable) {
            restore(USER_FILE, previousUser)
            restore(REMOTE_FILE, previousGithub)
            throw error
        }
    }

    private fun backup(name: String, backupName: String) {
        val current = file(name)
        if (current.exists()) current.copyTo(file(backupName), overwrite = true)
    }

    private fun restore(name: String, content: String?) {
        if (content == null) file(name).delete() else atomicWrite(file(name), content)
    }

    private fun replaceWithBackup(name: String, backupName: String, content: String) {
        val current = file(name)
        if (current.exists()) current.copyTo(file(backupName), overwrite = true)
        atomicWrite(current, content)
    }

    private fun restoreBackup(name: String, backupName: String) {
        val backup = file(backupName)
        require(backup.exists()) { "没有可恢复的备份" }
        val content = backup.readText()
        parseRuleDocument(content)
        atomicWrite(file(name), content)
    }

    private fun atomicWrite(file: File, content: String) {
        file.parentFile?.mkdirs()
        val temporary = File(file.parentFile, "${file.name}.tmp")
        temporary.writeText(content)
        if (!temporary.renameTo(file)) {
            temporary.delete()
            error("无法替换规则文件")
        }
    }

    private companion object {
        const val MAX_RULE_BYTES = 1_000_000
        const val USER_FILE = "user.json"
        const val REMOTE_FILE = "github.json"
        const val PENDING_FILE = "github.pending.json"
        const val USER_BACKUP_FILE = "user.backup.json"
        const val REMOTE_BACKUP_FILE = "github.backup.json"
        val IMPORTABLE_SOURCES = setOf(
            RuleSource.USER,
            RuleSource.GITHUB,
            RuleSource.BUILTIN,
        )
        val FALLBACK_PACKAGES = listOf(
            "com.android.settings",
            "com.xingin.xhs",
            "tv.danmaku.bili",
            "com.tencent.mm",
        )
    }

    private fun requireTextSize(json: String) {
        require(json.toByteArray(Charsets.UTF_8).size <= MAX_RULE_BYTES) {
            "规则文件超过 1 MB"
        }
    }
}

private fun JsonValue.Obj.has(name: String): Boolean = entries.containsKey(name)
