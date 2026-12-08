package dev.jelly.toolbox.hook

import android.app.Activity
import dev.jelly.toolbox.rules.DiagnosticEvent
import dev.jelly.toolbox.rules.RuleExecutor
import dev.jelly.toolbox.rules.RuleResolver
import dev.jelly.toolbox.rules.ScrollRequest
import dev.jelly.toolbox.rules.TargetBinder
import dev.jelly.toolbox.rules.TopMode

internal object RuleScroll {
    val registry = AdapterRegistry(
        listOf(
            SettingsAdapter(),
            XiaohongshuAdapter(),
            BilibiliAdapter(),
            WeChatAdapter(),
        ),
    )

    fun probe(activity: Activity, ruleSet: dev.jelly.toolbox.rules.LayeredRuleSet, log: HookLog) {
        val context = PageContext.capture(activity) ?: return
        val request = ScrollRequest(false, false, animationsEnabled())
        val outcome = resolve(context, ruleSet, request, log)
        outcome.events.forEach { log.diagnostic(it) }
        log.event(
            if (outcome.plan == null) "TARGET_NONE" else "TARGET_FOUND",
            outcome.plan?.targetType ?: "no_candidate",
        )
    }

    fun toTop(
        activity: Activity,
        ruleSet: dev.jelly.toolbox.rules.LayeredRuleSet,
        genericEnabled: Boolean,
        force: Boolean,
        avoidRefresh: Boolean,
        topMode: TopMode,
        log: HookLog,
    ) {
        val context = PageContext.capture(activity) ?: run {
            log.event("TARGET_NONE", "page_context_unavailable")
            return
        }
        val request = ScrollRequest(force, avoidRefresh, animationsEnabled(), topMode)
        val outcome = resolve(context, ruleSet, request, log, genericEnabled)
        outcome.events.forEach { log.diagnostic(it) }
        val plan = outcome.plan ?: return
        val target = outcome.binding?.payload as? ScrollTarget ?: run {
            log.event("ACTION_UNSUPPORTED", "target_payload_missing")
            return
        }
        ScrollEngine.toTop(activity, target, plan, log)
    }

    private fun resolve(
        context: PageContext,
        ruleSet: dev.jelly.toolbox.rules.LayeredRuleSet,
        request: ScrollRequest,
        log: HookLog,
        genericEnabled: Boolean = false,
    ) = RuleExecutor.execute(
        context.page,
        RuleResolver.resolve(context.page, ruleSet, registry.rules, genericEnabled),
        request,
        TargetBinder { page, candidate ->
            RuleTargetBinder(context, registry).bind(page, candidate)
        },
    )
}

private fun HookLog.diagnostic(event: DiagnosticEvent) {
    event(
        event.code.name,
        buildList {
            event.ruleId?.let { add("rule=$it") }
            event.source?.let { add("source=${it.name.lowercase()}") }
            event.targetType?.let { add("target=$it") }
            event.candidateCount?.let { add("candidates=$it") }
            event.detail?.let { add("detail=$it") }
        }.joinToString(" "),
    )
}
