package dev.jelly.toolbox.rules

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class RuleRepositoryTest {
    private lateinit var directory: File

    @Before
    fun setUp() {
        directory = Files.createTempDirectory("jelly-rules").toFile()
    }

    @After
    fun tearDown() {
        directory.deleteRecursively()
    }

    @Test
    fun importValidatesAndBacksUpThePreviousUserRules() {
        val repository = repository()
        assertTrue(repository.importRules(document("user-1", "first")).isSuccess)
        assertTrue(repository.importRules(document("user-2", "second")).isSuccess)

        val loaded = repository.load().ruleSet
        val userLayer = loaded.layers.single { it.source == RuleSource.USER }

        assertEquals("user-2", userLayer.revision)
        assertEquals(listOf("second"), userLayer.rules.map { it.id })
        assertTrue(repository.hasUserBackup())
        assertTrue(repository.rollbackUser().isSuccess)
        assertEquals(
            listOf("first"),
            repository.load().ruleSet.layers.single { it.source == RuleSource.USER }
                .rules.map { it.id },
        )
    }

    @Test
    fun invalidImportDoesNotReplaceCurrentRules() {
        val repository = repository()
        assertTrue(repository.importRules(document("user-1", "first")).isSuccess)

        val result = repository.importRules(
            """
            {
              "schemaVersion": 1,
              "rules": [{
                "id": "unsafe",
                "packageNames": ["example.app"],
                "scrollAction": {"actionId": "java.lang.Runtime.exec"}
              }]
            }
            """.trimIndent(),
        )

        assertTrue(result.isFailure)
        assertEquals(
            listOf("first"),
            repository.load().ruleSet.layers.single { it.source == RuleSource.USER }
                .rules.map { it.id },
        )
    }

    @Test
    fun remoteUpdateKeepsPendingRulesUntilConfirmed() {
        val repository = repository()

        val update = repository.savePendingRemote(document("remote-2", "feed")).getOrThrow()
        assertTrue(update.changed)
        assertTrue(repository.hasPendingRemote())
        assertEquals(update, repository().pendingUpdate())
        assertEquals(null, repository.remoteRevision())

        assertTrue(repository.applyPendingRemote().isSuccess)
        assertEquals(null, repository.pendingUpdate())
        assertFalse(repository.hasPendingRemote())
        assertEquals("remote-2", repository.remoteRevision())
        assertFalse(repository.hasRemoteBackup())

        repository.savePendingRemote(document("remote-3", "next")).getOrThrow()
        assertTrue(repository.applyPendingRemote().isSuccess)
        assertTrue(repository.hasRemoteBackup())
    }

    @Test
    fun remoteRollbackRestoresThePreviousVersion() {
        val repository = repository()
        repository.savePendingRemote(document("remote-1", "first")).getOrThrow()
        repository.applyPendingRemote().getOrThrow()
        repository.savePendingRemote(document("remote-2", "second")).getOrThrow()
        repository.applyPendingRemote().getOrThrow()

        assertTrue(repository.rollbackRemote().isSuccess)

        val remote = repository.load().ruleSet.layers.single { it.source == RuleSource.GITHUB }
        assertEquals("remote-1", remote.revision)
        assertEquals(listOf("first"), remote.rules.map { it.id })
    }

    @Test
    fun unchangedRemoteUpdateClearsAnOlderPendingVersion() {
        val repository = repository()
        repository.savePendingRemote(document("remote-1", "first")).getOrThrow()
        repository.applyPendingRemote().getOrThrow()
        repository.savePendingRemote(document("remote-2", "second")).getOrThrow()

        val update = repository.savePendingRemote(document("remote-1", "first")).getOrThrow()

        assertFalse(update.changed)
        assertFalse(repository.hasPendingRemote())
        assertEquals("remote-1", repository.remoteRevision())
    }

    @Test
    fun invalidRemoteUpdateDoesNotCreatePendingRules() {
        val repository = repository()

        val result = repository.savePendingRemote(
            """
            {
              "schemaVersion": 1,
              "rules": [{
                "id": "unsafe",
                "packageNames": ["example.app"],
                "adapterId": "arbitrary.hook"
              }]
            }
            """.trimIndent(),
        )

        assertTrue(result.isFailure)
        assertFalse(repository.hasPendingRemote())
    }

    @Test
    fun damagedLayerIsRejectedWithoutDroppingOtherLayers() {
        val repository = repository()
        repository.importRules(document("user-1", "first")).getOrThrow()
        File(directory, "github.json").writeText("{")

        val result = repository.load()

        assertEquals(
            listOf("first"),
            result.ruleSet.layers.single { it.source == RuleSource.USER }.rules.map { it.id },
        )
        assertTrue(result.diagnostics.any {
            it.code == DiagnosticCode.RULE_REJECTED && it.source == RuleSource.GITHUB
        })
    }

    @Test
    fun exportPreservesEveryRuleSource() {
        val repository = repository(builtin = document("builtin-1", "builtin"))
        repository.importRules(document("user-1", "user")).getOrThrow()
        repository.savePendingRemote(document("remote-1", "github")).getOrThrow()
        repository.applyPendingRemote().getOrThrow()

        val exported = LayeredRuleSet.parse(repository.export())

        assertEquals(
            listOf(RuleSource.USER, RuleSource.GITHUB, RuleSource.BUILTIN),
            exported.layers.map { it.source },
        )
    }

    @Test
    fun importingFullSnapshotRestoresUserAndGithubLayers() {
        val source = repository(builtin = document("builtin-1", "builtin"))
        source.importRules(document("user-1", "user")).getOrThrow()
        source.savePendingRemote(document("remote-1", "github")).getOrThrow()
        source.applyPendingRemote().getOrThrow()
        val snapshot = source.export()
        val restoredDirectory = Files.createTempDirectory("jelly-restored").toFile()
        val restored = RuleRepository(
            directory = restoredDirectory,
            builtinJson = { document("builtin-1", "builtin") },
            ownerPackage = "dev.jelly.toolbox",
        )

        val result = restored.importRules(snapshot).getOrThrow()
        val layers = restored.load().ruleSet.layers

        assertTrue(result.restoredSnapshot)
        assertEquals(1, result.userRuleCount)
        assertEquals(1, result.githubRuleCount)
        assertEquals(listOf("user"), layers.single { it.source == RuleSource.USER }.rules.map { it.id })
        assertEquals(
            listOf("github"),
            layers.single { it.source == RuleSource.GITHUB }.rules.map { it.id },
        )
        restoredDirectory.deleteRecursively()
    }

    @Test
    fun importingUserOnlyFileKeepsTheExistingGithubLayer() {
        val repository = repository()
        repository.savePendingRemote(document("remote-1", "github")).getOrThrow()
        repository.applyPendingRemote().getOrThrow()

        val result = repository.importRules(document("user-1", "user")).getOrThrow()

        assertFalse(result.restoredSnapshot)
        assertEquals(
            listOf("github"),
            repository.load().ruleSet.layers.single { it.source == RuleSource.GITHUB }
                .rules.map { it.id },
        )
    }

    private fun repository(builtin: String? = null) = RuleRepository(
        directory = directory,
        builtinJson = { builtin },
        ownerPackage = "dev.jelly.toolbox",
    )

    private fun document(revision: String, ruleId: String): String =
        RuleDocument(
            schemaVersion = RULE_SCHEMA_VERSION,
            revision = revision,
            rules = listOf(
                JellyRule(
                    id = ruleId,
                    packageNames = listOf("example.app"),
                    targetSelector = TargetSelectorSpec(resourceIds = listOf("feed")),
                ),
            ),
        ).toJson()
}
