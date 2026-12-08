package dev.jelly.toolbox.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleResolverTest {
    private val page = RulePage(
        identity = PageIdentity("example.app", "example.app.MainActivity", 42L),
        views = listOf(
            view(
                className = "example.app.Feed",
                resourceId = "feed",
                ancestor = "androidx.viewpager.widget.ViewPager",
            ),
            view(
                className = "example.app.SideList",
                resourceId = "side",
                ancestor = "android.widget.FrameLayout",
            ),
        ),
    )

    @Test
    fun classResourceAndAncestorConditionsMatchOneView() {
        val rule = rule(
            id = "feed",
            selector = TargetSelectorSpec(
                classNames = listOf("example.app.Feed"),
                resourceIds = listOf("feed"),
                ancestorClasses = listOf("androidx.viewpager.widget.ViewPager"),
            ),
        )

        val selection = TargetSelector.select(page, rule.targetSelector)

        assertEquals(TargetResult.UNIQUE, selection.result)
        assertEquals(0, selection.targetIndex)
    }

    @Test
    fun selectorReportsZeroAndMultipleCandidates() {
        val none = TargetSelector.select(page, TargetSelectorSpec(resourceIds = listOf("missing")))
        val ambiguous = TargetSelector.select(page, TargetSelectorSpec())

        assertEquals(TargetResult.NONE, none.result)
        assertEquals(TargetResult.AMBIGUOUS, ambiguous.result)
        assertEquals(2, ambiguous.candidateCount)
    }

    @Test
    fun userRuleRunsBeforeGithubBuiltinAndKotlinRules() {
        val kotlin = rule(id = "kotlin", sourcePackage = "example.app")
        val ruleSet = LayeredRuleSet(
            layers = listOf(
                RuleLayer(RuleSource.BUILTIN, rules = listOf(rule("builtin"))),
                RuleLayer(RuleSource.GITHUB, rules = listOf(rule("github"))),
                RuleLayer(RuleSource.USER, rules = listOf(rule("user"))),
            ),
        )

        val resolution = RuleResolver.resolve(page, ruleSet, listOf(kotlin), genericEnabled = false)
            as RuleResolution.Candidates

        assertEquals(listOf("user", "github", "builtin", "kotlin"), resolution.rules.map { it.rule.id })
    }

    @Test
    fun failedUserRuleFallsBackToKotlinRule() {
        val ruleSet = LayeredRuleSet(
            layers = listOf(
                RuleLayer(
                    RuleSource.USER,
                    rules = listOf(
                        rule(
                            id = "user",
                            selector = TargetSelectorSpec(resourceIds = listOf("missing")),
                        ),
                    ),
                ),
            ),
        )
        val kotlin = rule("kotlin")

        val outcome = RuleExecutor.execute(
            page,
            RuleResolver.resolve(page, ruleSet, listOf(kotlin), genericEnabled = false),
            request(),
        )

        assertEquals("kotlin", outcome.plan?.ruleId)
        assertTrue(outcome.events.any { it.code == DiagnosticCode.USER_RULE_FAILED })
        assertTrue(outcome.events.any { it.code == DiagnosticCode.FALLBACK_TO_BUILTIN })
    }

    @Test
    fun explicitDisableStopsBuiltinAndKotlinFallback() {
        val ruleSet = LayeredRuleSet(
            disabledRuleIds = setOf("builtin"),
            layers = listOf(
                RuleLayer(RuleSource.BUILTIN, rules = listOf(rule("builtin"))),
            ),
        )

        val outcome = RuleExecutor.execute(
            page,
            RuleResolver.resolve(page, ruleSet, listOf(rule("kotlin")), genericEnabled = true),
            request(),
        )

        assertNull(outcome.plan)
        assertEquals(DiagnosticCode.SCROLL_SKIPPED, outcome.events.single().code)
    }

    @Test
    fun disabledUserRuleStopsBuiltinAndKotlinFallback() {
        val ruleSet = LayeredRuleSet(
            layers = listOf(
                RuleLayer(
                    RuleSource.USER,
                    rules = listOf(rule("user").copy(enabled = false)),
                ),
                RuleLayer(RuleSource.BUILTIN, rules = listOf(rule("builtin"))),
            ),
        )

        val outcome = RuleExecutor.execute(
            page,
            RuleResolver.resolve(page, ruleSet, listOf(rule("kotlin")), genericEnabled = true),
            request(),
        )

        assertNull(outcome.plan)
        assertEquals("user", outcome.events.single().ruleId)
        assertEquals("rule_disabled", outcome.events.single().detail)
    }

    @Test
    fun disabledNonUserRuleStillFallsBack() {
        val ruleSet = LayeredRuleSet(
            layers = listOf(
                RuleLayer(
                    RuleSource.BUILTIN,
                    rules = listOf(rule("builtin").copy(enabled = false)),
                ),
            ),
        )

        val outcome = RuleExecutor.execute(
            page,
            RuleResolver.resolve(page, ruleSet, listOf(rule("kotlin")), genericEnabled = false),
            request(),
        )

        assertEquals("kotlin", outcome.plan?.ruleId)
    }

    @Test
    fun genericFallbackNeedsAJsonRuleAndNoKotlinAdapter() {
        val uncovered = page.copy(
            views = page.views.map {
                it.copy(resourceIdName = "main", ancestorClassNames = emptyList())
            },
        )
        val emptyRules = RuleResolver.resolve(uncovered, LayeredRuleSet(), emptyList(), true)
            as RuleResolution.Candidates
        val userRuleSet = LayeredRuleSet(
            layers = listOf(
                RuleLayer(
                    RuleSource.USER,
                    rules = listOf(
                        rule(
                            id = "user",
                            selector = TargetSelectorSpec(resourceIds = listOf("missing")),
                        ),
                    ),
                ),
            ),
        )
        val userRules = RuleResolver.resolve(uncovered, userRuleSet, emptyList(), true)
            as RuleResolution.Candidates
        val knownRules = RuleResolver.resolve(
            uncovered,
            userRuleSet,
            listOf(rule("kotlin")),
            true,
        ) as RuleResolution.Candidates

        assertTrue(emptyRules.rules.isEmpty())
        assertEquals(listOf("user", "generic.example.app"), userRules.rules.map { it.rule.id })
        assertEquals(listOf("user", "kotlin"), knownRules.rules.map { it.rule.id })
    }

    @Test
    fun forcedTopKeepsAnimationOnlyWhenFinalAlignmentIsSupported() {
        val singleTarget = page.copy(views = listOf(page.views.first()))
        val candidate = RuleCandidate(rule("generic"), RuleSource.GENERIC)

        val listPlan = (ScrollPlanner.plan(
            singleTarget,
            candidate,
            request(force = true),
            capabilities = TargetCapabilities(
                forceAnimation = true,
                finalAlign = true,
                safeDirect = true,
            ),
        ) as PlanResult.Ready).plan
        val nestedPlan = (ScrollPlanner.plan(
            singleTarget,
            candidate,
            request(force = true),
            capabilities = TargetCapabilities.GENERIC,
        ) as PlanResult.Ready).plan

        assertTrue(listPlan.animate)
        assertTrue(listPlan.finalAlign)
        assertFalse(nestedPlan.animate)
        assertTrue(nestedPlan.direct)
        assertFalse(nestedPlan.finalAlign)
    }

    @Test
    fun refreshAvoidanceUsesDirectScrollAndReportsUncertainRules() {
        val candidate = RuleCandidate(rule("generic"), RuleSource.GENERIC)

        val uncertain = (ScrollPlanner.plan(
            page.copy(views = listOf(page.views.first())),
            candidate,
            request(avoidRefresh = true),
        ) as PlanResult.Ready).plan
        val safeRule = rule("safe").copy(refreshAvoidance = RefreshAvoidance.SAFE_DIRECT)
        val safe = (ScrollPlanner.plan(
            page.copy(views = listOf(page.views.first())),
            RuleCandidate(safeRule, RuleSource.USER),
            request(avoidRefresh = true),
            capabilities = TargetCapabilities(
                forceAnimation = false,
                finalAlign = false,
                safeDirect = true,
            ),
        ) as PlanResult.Ready).plan

        assertFalse(uncertain.animate)
        assertTrue(uncertain.direct)
        assertFalse(uncertain.refreshAvoidanceGuaranteed)
        assertTrue(safe.refreshAvoidanceGuaranteed)
    }

    @Test
    fun unknownActionIsRejectedWithoutExecuting() {
        val invalid = rule("invalid").copy(
            scrollAction = ScrollActionSpec(actionId = "arbitrary.method"),
        )

        val result = ScrollPlanner.plan(
            page.copy(views = listOf(page.views.first())),
            RuleCandidate(invalid, RuleSource.USER),
            request(),
        )

        assertTrue(result is PlanResult.Failed)
        assertEquals(
            DiagnosticCode.ACTION_UNSUPPORTED,
            (result as PlanResult.Failed).event.code,
        )
    }

    private fun request(
        force: Boolean = false,
        avoidRefresh: Boolean = false,
    ) = ScrollRequest(
        forceTop = force,
        avoidRefresh = avoidRefresh,
        animationsEnabled = true,
    )

    private fun rule(
        id: String,
        sourcePackage: String = "example.app",
        selector: TargetSelectorSpec = TargetSelectorSpec(
            resourceIds = listOf("feed"),
        ),
    ) = JellyRule(
        id = id,
        packageNames = listOf(sourcePackage),
        targetSelector = selector,
    )

    private fun view(
        className: String,
        resourceId: String,
        ancestor: String,
    ) = ViewDescriptor(
        className = className,
        classNames = listOf(className, ContainerKinds.RECYCLER_VIEW),
        resourceIdName = resourceId,
        ancestorClassNames = listOf(ancestor),
        visible = true,
        containerKind = ContainerKind.RECYCLER_VIEW,
        verticallyScrollable = true,
        canScrollUp = true,
        visibleWidthFraction = 1f,
        visibleHeightFraction = 1f,
    )
}
