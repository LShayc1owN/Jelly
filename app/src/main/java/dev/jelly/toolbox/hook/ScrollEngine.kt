package dev.jelly.toolbox.hook

import android.animation.ValueAnimator
import android.app.Activity
import android.os.SystemClock
import android.view.View
import android.widget.AbsListView
import android.widget.ScrollView
import dev.jelly.toolbox.rules.ContainerKind
import dev.jelly.toolbox.rules.PlannedAction
import dev.jelly.toolbox.rules.ScrollPlan
import dev.jelly.toolbox.rules.TargetCapabilities
import java.util.WeakHashMap

internal interface ScrollTarget {
    val view: View
    val capabilities: TargetCapabilities
    fun canReturn(plan: ScrollPlan): Boolean

    fun stop(plan: ScrollPlan)
    fun scroll(plan: ScrollPlan)
    fun scrollState(): Int
    fun align(plan: ScrollPlan)

    fun finish(plan: ScrollPlan, canContinue: () -> Boolean) = Unit
}

internal object ScrollEngine {
    private const val REPEAT_WINDOW_MS = 300L
    private const val MAX_SMOOTH_WAIT_MS = 2_500L
    const val IDLE_STATE = 0
    private val lastRequests = WeakHashMap<View, Long>()

    fun toTop(
        activity: Activity,
        target: ScrollTarget,
        plan: ScrollPlan,
        log: HookLog,
    ) {
        val view = target.view
        if (!target.canReturn(plan)) {
            log.event("SCROLL_SKIPPED", "already_at_top")
            return
        }
        val now = SystemClock.uptimeMillis()
        val last = lastRequests[view]
        if (last != null && now - last < REPEAT_WINDOW_MS) {
            log.event("SCROLL_SKIPPED", "repeated_request")
            return
        }
        lastRequests[view] = now

        val isCurrent = {
            lastRequests[view] == now && view.isAttachedToWindow && view.isShown &&
                activity.hasWindowFocus() && !activity.isFinishing && !activity.isDestroyed
        }
        runCatching {
            target.stop(plan)
            target.scroll(plan)
            log.event(
                "SCROLL_STARTED",
                "rule=${plan.ruleId} animate=${plan.animate} direct=${plan.direct} " +
                    "finalAlign=${plan.finalAlign}",
            )
            if (plan.animate && plan.finalAlign) {
                finishSmoothScroll(view, target, plan, isCurrent, log)
            } else if (plan.animate) {
                // Smooth scrolling without a final alignment is owned by the host.
                // Do not report completion before the host has had time to move.
                target.finish(plan, isCurrent)
                view.postDelayed(
                    {
                        if (isCurrent()) log.event("SCROLL_FINISHED", "rule=${plan.ruleId}")
                    },
                    plan.durationMs.toLong().coerceIn(0L, MAX_SMOOTH_WAIT_MS),
                )
            } else {
                target.finish(plan, isCurrent)
                log.event("SCROLL_FINISHED", "rule=${plan.ruleId}")
            }
        }.onFailure {
            log.event("SCROLL_SKIPPED", it.javaClass.simpleName)
            return
        }
    }

    private fun finishSmoothScroll(
        view: View,
        target: ScrollTarget,
        plan: ScrollPlan,
        canContinue: () -> Boolean,
        log: HookLog,
    ) {
        val started = SystemClock.uptimeMillis()
        val check = object : Runnable {
            override fun run() {
                runCatching {
                    if (!canContinue()) return
                    val elapsed = SystemClock.uptimeMillis() - started
                    val idle = target.scrollState() == IDLE_STATE
                    val finishedScrolling = idle &&
                        (elapsed >= 100 || !view.canScrollVertically(-1))
                    if (finishedScrolling || elapsed >= MAX_SMOOTH_WAIT_MS) {
                        target.align(plan)
                        target.finish(plan, canContinue)
                        log.event("SCROLL_FINISHED", "rule=${plan.ruleId}")
                    } else {
                        view.postOnAnimation(this)
                    }
                }.onFailure { log.event("SCROLL_SKIPPED", it.javaClass.simpleName) }
            }
        }
        view.postOnAnimation(check)
    }
}

internal class StandardScrollTarget private constructor(
    override val view: View,
    private val kind: ContainerKind,
    override val capabilities: TargetCapabilities,
    private val smooth: java.lang.reflect.Method?,
    private val direct: java.lang.reflect.Method?,
    private val withOffset: java.lang.reflect.Method?,
    private val layoutDirect: java.lang.reflect.Method?,
    private val stopRecycler: java.lang.reflect.Method?,
    private val stopNested: java.lang.reflect.Method?,
    private val recyclerState: java.lang.reflect.Method?,
) : ScrollTarget {
    override fun canReturn(plan: ScrollPlan): Boolean = view.canScrollVertically(-1)

    override fun stop(plan: ScrollPlan) {
        if (plan.stopFling) {
            if (view is AbsListView) view.smoothScrollBy(0, 0)
            else stopRecycler?.invoke(view)
        }
        if (plan.stopNestedNonTouch) {
            runCatching { stopNested?.invoke(view, NESTED_SCROLL_NON_TOUCH) }
        }
    }

    override fun scroll(plan: ScrollPlan) {
        when {
            view is AbsListView -> {
                if (plan.animate) {
                    view.smoothScrollToPositionFromTop(
                        plan.position,
                        plan.offset,
                        plan.durationMs,
                    )
                } else {
                    view.setSelectionFromTop(plan.position, plan.offset)
                }
            }
            view is ScrollView -> {
                if (plan.animate) view.smoothScrollTo(view.scrollX, plan.offset)
                else view.scrollTo(view.scrollX, plan.offset)
            }
            kind == ContainerKind.NESTED_SCROLL_VIEW ||
                kind == ContainerKind.MIUI_NESTED_SCROLL_VIEW -> {
                if (plan.animate && smooth != null) {
                    smooth.invoke(view, view.scrollX, plan.offset)
                } else {
                    view.scrollTo(view.scrollX, plan.offset)
                }
            }
            plan.animate && smooth != null -> smooth.invoke(view, plan.position)
            plan.stopNestedNonTouch && withOffset != null ->
                withOffset.invoke(layoutManager(), plan.position, plan.offset)
            plan.stopNestedNonTouch && layoutDirect != null ->
                layoutDirect.invoke(layoutManager(), plan.position)
            else -> {
                direct?.invoke(view, plan.position)
                if (plan.finalAlign) withOffset?.invoke(layoutManager(), plan.position, plan.offset)
            }
        }
    }

    override fun scrollState(): Int = runCatching {
        recyclerState?.invoke(view) as? Int
    }.getOrNull() ?: ScrollEngine.IDLE_STATE

    override fun align(plan: ScrollPlan) {
        when {
            view is AbsListView -> view.setSelectionFromTop(plan.position, plan.offset)
            withOffset != null -> withOffset.invoke(layoutManager(), plan.position, plan.offset)
            else -> view.scrollTo(view.scrollX, plan.offset)
        }
    }

    private fun layoutManager(): Any? =
        view.javaClass.getMethod("getLayoutManager").invoke(view)

    companion object {
        private const val NESTED_SCROLL_NON_TOUCH = 1

        fun from(view: View, kind: ContainerKind): StandardScrollTarget? {
            val host = view.javaClass
            if (view is AbsListView) {
                return StandardScrollTarget(
                    view,
                    kind,
                    TargetCapabilities(
                        // ListView has no reliable idle callback for a final alignment.
                        forceAnimation = false,
                        finalAlign = true,
                        safeDirect = true,
                    ),
                    smooth = null,
                    direct = null,
                    withOffset = null,
                    layoutDirect = null,
                    stopRecycler = null,
                    stopNested = host.publicMethod("stopNestedScroll", Integer.TYPE),
                    recyclerState = null,
                )
            }
            if (view is ScrollView) {
                return StandardScrollTarget(
                    view,
                    kind,
                    TargetCapabilities.GENERIC,
                    smooth = null,
                    direct = null,
                    withOffset = null,
                    layoutDirect = null,
                    stopRecycler = null,
                    stopNested = null,
                    recyclerState = null,
                )
            }

            if (kind == ContainerKind.NESTED_SCROLL_VIEW ||
                kind == ContainerKind.MIUI_NESTED_SCROLL_VIEW
            ) {
                return StandardScrollTarget(
                    view,
                    kind,
                    TargetCapabilities.GENERIC,
                    host.publicMethod("smoothScrollTo", Integer.TYPE, Integer.TYPE),
                    direct = null,
                    withOffset = null,
                    layoutDirect = null,
                    stopRecycler = null,
                    stopNested = null,
                    recyclerState = null,
                )
            }
            if (kind != ContainerKind.RECYCLER_VIEW) return null

            val manager = runCatching {
                host.getMethod("getLayoutManager").invoke(view)
            }.getOrNull() ?: return null
            val managerClass = manager.javaClass
            if (managerClass.publicMethod("getReverseLayout")?.invoke(manager) == true ||
                managerClass.publicMethod("getStackFromEnd")?.invoke(manager) == true
            ) return null
            val smooth = host.publicMethod("smoothScrollToPosition", Integer.TYPE)
            val withOffset = managerClass.publicMethod(
                "scrollToPositionWithOffset", Integer.TYPE, Integer.TYPE,
            )
            val scrollState = host.publicMethod("getScrollState")
            val exact = smooth != null && withOffset != null && scrollState != null
            return StandardScrollTarget(
                view,
                kind,
                TargetCapabilities(
                    forceAnimation = exact,
                    finalAlign = withOffset != null,
                    safeDirect = withOffset != null || managerClass.publicMethod(
                        "scrollToPosition", Integer.TYPE,
                    ) != null,
                ),
                smooth,
                host.publicMethod("scrollToPosition", Integer.TYPE),
                withOffset,
                managerClass.publicMethod("scrollToPosition", Integer.TYPE),
                host.publicMethod("stopScroll"),
                host.publicMethod("stopNestedScroll", Integer.TYPE),
                scrollState,
            )
        }
    }
}

internal fun animationsEnabled(): Boolean = ValueAnimator.areAnimatorsEnabled()
