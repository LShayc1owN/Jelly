package dev.jelly.toolbox.rules

internal enum class DiagnosticCode {
    RULE_LOADED,
    RULE_REJECTED,
    USER_RULE_FAILED,
    FALLBACK_TO_BUILTIN,
    TARGET_NONE,
    TARGET_AMBIGUOUS,
    ACTION_UNSUPPORTED,
    REFRESH_AVOIDANCE_UNCERTAIN,
    SCROLL_STARTED,
    SCROLL_FINISHED,
    SCROLL_SKIPPED,
}

internal data class DiagnosticEvent(
    val code: DiagnosticCode,
    val packageName: String,
    val activityName: String,
    val ruleId: String? = null,
    val source: RuleSource? = null,
    val targetType: String? = null,
    val detail: String? = null,
    val candidateCount: Int? = null,
) {
    fun format(): String = buildList {
        add(code.name)
        add("package=$packageName")
        add("activity=$activityName")
        ruleId?.let { add("rule=$it") }
        source?.let { add("source=${it.name.lowercase()}") }
        targetType?.let { add("target=$it") }
        candidateCount?.let { add("candidates=$it") }
        detail?.let { add("detail=$it") }
    }.joinToString(" ")
}

internal data class ScrollRequest(
    val forceTop: Boolean,
    val avoidRefresh: Boolean,
    val animationsEnabled: Boolean,
    val topMode: TopMode = TopMode.PAGE_LOGICAL_TOP,
)

internal enum class TargetResult {
    NONE,
    AMBIGUOUS,
    UNIQUE,
}

internal data class TargetSelection(
    val result: TargetResult,
    val targetIndex: Int? = null,
    val candidateCount: Int = 0,
)

internal class TargetBindingFailure(
    val code: DiagnosticCode,
    val detail: String,
    val candidateCount: Int? = null,
) : IllegalStateException(detail)

internal object TargetSelector {
    fun select(page: RulePage, selector: TargetSelectorSpec): TargetSelection {
        val candidates = page.views.mapIndexedNotNull { index, view ->
            index.takeIf { selector.matches(view) }
        }
        return when (candidates.size) {
            0 -> TargetSelection(TargetResult.NONE)
            1 -> TargetSelection(TargetResult.UNIQUE, candidates.single(), 1)
            else -> TargetSelection(TargetResult.AMBIGUOUS, candidateCount = candidates.size)
        }
    }
}

internal enum class PlannedAction {
    STANDARD,
    WECHAT_SMOOTH_TO_TOP,
    WECHAT_DIRECT_TO_TOP,
}

internal data class ScrollPlan(
    val ruleId: String,
    val source: RuleSource,
    val targetIndex: Int,
    val targetType: String,
    val action: PlannedAction,
    val topMode: TopMode,
    val position: Int,
    val offset: Int,
    val durationMs: Int,
    val animate: Boolean,
    val direct: Boolean,
    val forceTop: Boolean,
    val finalAlign: Boolean,
    val stopFling: Boolean,
    val stopNestedNonTouch: Boolean,
    val avoidRefresh: Boolean,
    val refreshAvoidanceGuaranteed: Boolean,
)

internal data class TargetCapabilities(
    val forceAnimation: Boolean,
    val finalAlign: Boolean,
    val safeDirect: Boolean,
) {
    companion object {
        val GENERIC = TargetCapabilities(
            forceAnimation = false,
            finalAlign = false,
            safeDirect = false,
        )
    }
}

internal sealed interface PlanResult {
    data class Ready(val plan: ScrollPlan) : PlanResult
    data class Failed(val event: DiagnosticEvent) : PlanResult
}

internal object ScrollPlanner {
    fun plan(
        page: RulePage,
        rule: RuleCandidate,
        request: ScrollRequest,
        targetIndex: Int? = null,
        capabilities: TargetCapabilities = TargetCapabilities.GENERIC,
    ): PlanResult {
        val selection = targetIndex?.let {
            TargetSelection(TargetResult.UNIQUE, it, 1)
        } ?: TargetSelector.select(page, rule.rule.targetSelector)
        if (selection.result == TargetResult.NONE) {
            return PlanResult.Failed(
                diagnostic(
                    DiagnosticCode.TARGET_NONE,
                    page,
                    rule,
                    targetCount = selection.candidateCount,
                ),
            )
        }
        if (selection.result == TargetResult.AMBIGUOUS) {
            return PlanResult.Failed(
                diagnostic(
                    DiagnosticCode.TARGET_AMBIGUOUS,
                    page,
                    rule,
                    targetCount = selection.candidateCount,
                ),
            )
        }

        val index = checkNotNull(selection.targetIndex)
        if (index !in page.views.indices) {
            return PlanResult.Failed(
                diagnostic(
                    DiagnosticCode.TARGET_NONE,
                    page,
                    rule,
                    detail = "stale_target",
                ),
            )
        }
        val view = page.views[index]
        val action = plannedAction(rule.rule.scrollAction.actionId, view)
            ?: return PlanResult.Failed(
                diagnostic(
                    DiagnosticCode.ACTION_UNSUPPORTED,
                    page,
                    rule,
                    targetType = view.className,
                    detail = rule.rule.scrollAction.actionId,
                ),
            )

        val actionWantsAnimation = rule.rule.scrollAction.actionId != RuleActionIds.DIRECT &&
            rule.rule.scrollAction.actionId != RuleActionIds.WECHAT_DIRECT_TO_TOP
        val animate = request.animationsEnabled &&
            rule.rule.animationEnabled &&
            !request.avoidRefresh &&
            actionWantsAnimation &&
            (!request.forceTop || capabilities.forceAnimation)
        val direct = request.avoidRefresh || !animate
        val refreshGuaranteed = !request.avoidRefresh ||
            (capabilities.safeDirect &&
                rule.rule.refreshAvoidance == RefreshAvoidance.SAFE_DIRECT)
        val plan = ScrollPlan(
            ruleId = rule.rule.id,
            source = rule.source,
            targetIndex = index,
            targetType = view.className,
            action = action,
            topMode = rule.rule.topMode ?: request.topMode,
            position = rule.rule.scrollAction.position,
            offset = rule.rule.scrollAction.offset,
            durationMs = rule.rule.scrollAction.durationMs,
            animate = animate,
            direct = direct,
            forceTop = request.forceTop,
            finalAlign = request.forceTop && rule.rule.scrollAction.finalAlign &&
                capabilities.finalAlign,
            stopFling = rule.rule.scrollAction.stopFling,
            stopNestedNonTouch = request.avoidRefresh &&
                rule.rule.scrollAction.stopNestedNonTouch,
            avoidRefresh = request.avoidRefresh,
            refreshAvoidanceGuaranteed = refreshGuaranteed,
        )
        return PlanResult.Ready(plan)
    }

    private fun plannedAction(actionId: String, view: ViewDescriptor): PlannedAction? =
        when (actionId) {
            RuleActionIds.AUTO,
            RuleActionIds.SMOOTH,
            RuleActionIds.DIRECT,
            -> PlannedAction.STANDARD
            RuleActionIds.WECHAT_SMOOTH_TO_TOP ->
                PlannedAction.WECHAT_SMOOTH_TO_TOP.takeIf {
                    RuleActionRegistry.actions[actionId]?.ownerClassName in view.classNames
                }
            RuleActionIds.WECHAT_DIRECT_TO_TOP ->
                PlannedAction.WECHAT_DIRECT_TO_TOP.takeIf {
                    RuleActionRegistry.actions[actionId]?.ownerClassName in view.classNames
                }
            else -> null
        }

    private fun diagnostic(
        code: DiagnosticCode,
        page: RulePage,
        rule: RuleCandidate,
        targetType: String? = null,
        detail: String? = null,
        targetCount: Int? = null,
    ) = DiagnosticEvent(
        code = code,
        packageName = page.identity.packageName,
        activityName = page.identity.activityName,
        ruleId = rule.rule.id,
        source = rule.source,
        targetType = targetType,
        detail = detail,
        candidateCount = targetCount,
    )
}

internal data class RuleCandidate(
    val rule: JellyRule,
    val source: RuleSource,
)

internal sealed interface RuleResolution {
    data class Candidates(val rules: List<RuleCandidate>) : RuleResolution
    data class Disabled(val ruleId: String) : RuleResolution
}

internal object RuleResolver {
    fun resolve(
        page: RulePage,
        ruleSet: LayeredRuleSet,
        kotlinRules: List<JellyRule>,
        genericEnabled: Boolean,
    ): RuleResolution {
        val layers = ruleSet.layers.sortedBy { it.source.priority }
        val allRules = layers.flatMap { layer ->
            layer.rules.map { RuleCandidate(it, layer.source) }
        } + kotlinRules.map { RuleCandidate(it, RuleSource.KOTLIN) }

        // A user rule that is switched off is an explicit decision for the page it
        // matches, so lower layers must not take over. The same applies to ids the
        // user disabled from any layer.
        allRules.firstOrNull { candidate ->
            candidate.rule.matches(page) &&
                (candidate.rule.id in ruleSet.disabledRuleIds ||
                    (candidate.source == RuleSource.USER && !candidate.rule.enabled))
        }?.let { return RuleResolution.Disabled(it.rule.id) }

        val candidates = allRules
            .filter { it.rule.enabled && it.rule.id !in ruleSet.disabledRuleIds }
            .filter { it.rule.matches(page) }
            .sortedBy { it.source.priority }

        // A generic scan is a last-resort fallback for a page that a JSON rule already
        // matched in an app without a Kotlin adapter. It must not turn every unknown
        // Activity, or a page with no declared rule, into a scroll candidate.
        val hasKotlinAdapter = kotlinRules.any { page.identity.packageName in it.packageNames }
        if (!genericEnabled || hasKotlinAdapter || candidates.isEmpty()) {
            return RuleResolution.Candidates(candidates)
        }

        return RuleResolution.Candidates(
            candidates + RuleCandidate(genericRule(page.identity.packageName), RuleSource.GENERIC),
        )
    }

    private fun genericRule(packageName: String) = JellyRule(
        id = "generic.$packageName",
        packageNames = listOf(packageName),
        targetSelector = TargetSelectorSpec(),
        scrollAction = ScrollActionSpec(actionId = RuleActionIds.AUTO),
        refreshAvoidance = RefreshAvoidance.BEST_EFFORT,
        fallbackPolicy = FallbackPolicy.SKIP,
    )
}

internal data class ResolutionOutcome(
    val plan: ScrollPlan?,
    val events: List<DiagnosticEvent>,
    val binding: TargetBinding? = null,
)

internal interface TargetBinding {
    val targetIndex: Int
    val capabilities: TargetCapabilities
    val payload: Any? get() = null
}

internal fun interface TargetBinder {
    fun bind(page: RulePage, candidate: RuleCandidate): Result<TargetBinding>
}

internal object RuleExecutor {
    private val selectorBinder = TargetBinder { page, candidate ->
        val selection = TargetSelector.select(page, candidate.rule.targetSelector)
        when (selection.result) {
            TargetResult.UNIQUE -> Result.success(
                object : TargetBinding {
                    override val targetIndex = checkNotNull(selection.targetIndex)
                    override val capabilities = TargetCapabilities.GENERIC
                },
            )
            TargetResult.NONE -> Result.failure(
                TargetBindingFailure(DiagnosticCode.TARGET_NONE, "target_not_found"),
            )
            TargetResult.AMBIGUOUS -> Result.failure(
                TargetBindingFailure(
                    DiagnosticCode.TARGET_AMBIGUOUS,
                    "target_not_unique",
                    selection.candidateCount,
                ),
            )
        }
    }

    fun execute(
        page: RulePage,
        resolution: RuleResolution,
        request: ScrollRequest,
        binder: TargetBinder = selectorBinder,
    ): ResolutionOutcome {
        if (resolution is RuleResolution.Disabled) {
            return ResolutionOutcome(
                null,
                listOf(
                    DiagnosticEvent(
                        code = DiagnosticCode.SCROLL_SKIPPED,
                        packageName = page.identity.packageName,
                        activityName = page.identity.activityName,
                        ruleId = resolution.ruleId,
                        detail = "rule_disabled",
                    ),
                ),
            )
        }

        val candidates = (resolution as RuleResolution.Candidates).rules
        val events = mutableListOf<DiagnosticEvent>()
        candidates.forEachIndexed { index, candidate ->
            val binding = binder.bind(page, candidate).getOrElse { error ->
                val failure = error as? TargetBindingFailure
                val event = DiagnosticEvent(
                    code = failure?.code ?: DiagnosticCode.TARGET_NONE,
                    packageName = page.identity.packageName,
                    activityName = page.identity.activityName,
                    ruleId = candidate.rule.id,
                    source = candidate.source,
                    detail = failure?.detail ?: error.javaClass.simpleName,
                    candidateCount = failure?.candidateCount,
                )
                events += event
                if (candidate.source == RuleSource.USER) {
                    events += event.copy(code = DiagnosticCode.USER_RULE_FAILED)
                }
                if (candidate.rule.fallbackPolicy == FallbackPolicy.SKIP) {
                    return ResolutionOutcome(null, events)
                }
                return@forEachIndexed
            }
            val result = ScrollPlanner.plan(
                page,
                candidate,
                request,
                targetIndex = binding.targetIndex,
                capabilities = binding.capabilities,
            )
            when (result) {
                is PlanResult.Ready -> {
                    if (index > 0) {
                        events += DiagnosticEvent(
                            code = DiagnosticCode.FALLBACK_TO_BUILTIN,
                            packageName = page.identity.packageName,
                            activityName = page.identity.activityName,
                            ruleId = candidate.rule.id,
                            source = candidate.source,
                            detail = "selected_after_failures",
                        )
                    }
                    if (!result.plan.refreshAvoidanceGuaranteed) {
                        events += DiagnosticEvent(
                            code = DiagnosticCode.REFRESH_AVOIDANCE_UNCERTAIN,
                            packageName = page.identity.packageName,
                            activityName = page.identity.activityName,
                            ruleId = candidate.rule.id,
                            source = candidate.source,
                            targetType = result.plan.targetType,
                        )
                    }
                    return ResolutionOutcome(result.plan, events, binding)
                }
                is PlanResult.Failed -> {
                    if (candidate.source == RuleSource.USER) {
                        events += result.event.copy(code = DiagnosticCode.USER_RULE_FAILED)
                    }
                    events += result.event
                    if (candidate.rule.fallbackPolicy == FallbackPolicy.SKIP) {
                        return ResolutionOutcome(null, events)
                    }
                }
            }
        }
        events += DiagnosticEvent(
            code = DiagnosticCode.SCROLL_SKIPPED,
            packageName = page.identity.packageName,
            activityName = page.identity.activityName,
            detail = if (candidates.isEmpty()) "no_matching_rule" else "all_rules_failed",
            candidateCount = candidates.size,
        )
        return ResolutionOutcome(null, events)
    }
}
