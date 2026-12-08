package dev.jelly.toolbox.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleModelsTest {
    @Test
    fun documentRoundTripPreservesRulesAndRevision() {
        val document = RuleDocument(
            schemaVersion = RULE_SCHEMA_VERSION,
            revision = "2026-12-07.1",
            rules = listOf(
                JellyRule(
                    id = "example.feed",
                    packageNames = listOf("example.app"),
                    activityNames = listOf("example.app.MainActivity"),
                    targetSelector = TargetSelectorSpec(
                        classNames = listOf("example.app.Feed"),
                        minVisibleHeightFraction = 0.5f,
                    ),
                    scrollAction = ScrollActionSpec(
                        actionId = RuleActionIds.SMOOTH,
                        durationMs = 420,
                    ),
                    topMode = TopMode.CONTAINER_TOP,
                ),
            ),
            disabledRuleIds = setOf("example.disabled"),
        )

        val parsed = parseRuleDocument(document.toJson())

        assertEquals(document, parsed)
    }

    @Test
    fun layeredExportKeepsUserAndGithubSources() {
        val ruleSet = LayeredRuleSet(
            layers = listOf(
                RuleLayer(RuleSource.USER, "user-1", listOf(rule("user"))),
                RuleLayer(RuleSource.GITHUB, "remote-2", listOf(rule("github"))),
            ),
        )

        val parsed = LayeredRuleSet.parse(ruleSet.toJson())

        assertEquals(ruleSet, parsed)
    }

    @Test
    fun schemaRejectsArbitraryMethodsAndUnknownAdapters() {
        val arbitraryMethod = document(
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
        val unknownAdapter = document(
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

        assertRejected(arbitraryMethod)
        assertRejected(unknownAdapter)
    }

    @Test
    fun unsupportedSchemaIsRejected() {
        assertRejected(
            """
            {
              "schemaVersion": 2,
              "rules": []
            }
            """.trimIndent(),
        )
    }

    @Test
    fun missingSchemaIsRejected() {
        assertRejected(
            """
            {
              "rules": []
            }
            """.trimIndent(),
        )
    }

    @Test
    fun unknownEnumValuesAreRejected() {
        listOf(
            """"topMode": "somewhere_else"""",
            """"refreshAvoidance": "magic"""",
            """"fallbackPolicy": "ignore"""",
        ).forEach { field ->
            assertRejected(
                """
                {
                  "schemaVersion": 1,
                  "rules": [{
                    "id": "invalid-enum",
                    "packageNames": ["example.app"],
                    $field
                  }]
                }
                """.trimIndent(),
            )
        }
    }

    @Test
    fun wrongFieldTypesAreRejected() {
        listOf(
            """"packageNames": "example.app"""",
            """"enabled": "yes"""",
            """"targetSelector": "feed"""",
        ).forEach { field ->
            assertRejected(
                """
                {
                  "schemaVersion": 1,
                  "rules": [{
                    "id": "invalid-type",
                    $field
                  }]
                }
                """.trimIndent(),
            )
        }
    }

    @Test
    fun registeredWechatActionDoesNotExposeAnOwnerInJson() {
        val document = RuleDocument(
            RULE_SCHEMA_VERSION,
            rules = listOf(
                rule("wechat").copy(
                    scrollAction = ScrollActionSpec(
                        actionId = RuleActionIds.WECHAT_SMOOTH_TO_TOP,
                    ),
                ),
            ),
        )

        val json = document.toJson()

        assertTrue(RuleActionRegistry.isKnown(RuleActionIds.WECHAT_SMOOTH_TO_TOP))
        assertTrue("\"methodName\"" !in json)
        assertTrue("\"ownerClassName\"" !in json)
    }

    private fun assertRejected(json: String) {
        val result = runCatching { parseRuleDocument(json) }
        assertTrue(result.isFailure)
    }

    private fun document(json: String) = json

    private fun rule(id: String) = JellyRule(
        id = id,
        packageNames = listOf("example.app"),
        targetSelector = TargetSelectorSpec(resourceIds = listOf("feed")),
    )
}
