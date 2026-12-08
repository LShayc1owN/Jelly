package dev.jelly.toolbox.hook

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.app.Activity
import android.view.View
import android.view.animation.DecelerateInterpolator

internal typealias HeaderReset = (animate: Boolean, canContinue: () -> Boolean) -> Unit

internal object MiuiSettingsHeader {
    private const val ACTION_BAR_CLASS = "miuix.appcompat.internal.app.widget.ActionBarView"
    private const val ACTION_BAR_EXPANDED = 1
    private const val HEADER_CLASS = "miuix.nestedheader.widget.NestedHeaderLayout"

    fun expansion(activity: Activity, list: View): HeaderReset? {
        val headerId = activity.resolveId("nestedheaderlayout")
        val listId = activity.resolveId("scroll_headers")
        if (headerId == 0 || listId == 0 || list.id != listId) return null

        val header = list.ancestors().firstOrNull {
            it.id == headerId && it.hasSuperclass(HEADER_CLASS)
        } ?: return null
        val inner = nestedExpansion(header)
        val title = actionBarExpansion(activity, list)
        if (inner == null && title == null) return null

        return { animate, canContinue ->
            if (canContinue()) {
                inner?.invoke(animate, canContinue)
                title?.invoke(animate, canContinue)
            }
        }
    }

    private fun nestedExpansion(header: View): HeaderReset? {
        val host = header.javaClass
        if (host.getMethod("getHeaderViewVisible").invoke(header) != true) return null

        val headerClass = generateSequence<Class<*>>(host) { it.superclass }
            .first { it.name == HEADER_CLASS }
        val expandedPosition = headerClass.getDeclaredMethod("getHeaderProgressTo")
            .apply { isAccessible = true }
        val progress = host.getMethod("getScrollingProgress")
        val minimum = host.getMethod("getScrollingFrom")
        val maximum = host.getMethod("getScrollingTo")
        val applyProgress = host.getMethod("updateScrollingProgressImmediately", Integer.TYPE)
        val hasTrigger = runCatching {
            headerClass.getDeclaredField("mTriggerView").apply { isAccessible = true }
                .get(header) != null
        }.getOrDefault(true)

        fun endPosition(): Int {
            val min = minimum.invoke(header) as Int
            val max = maximum.invoke(header) as Int
            val headerThreshold = expandedPosition.invoke(header) as Int
            // A trigger can reserve part of the range for overscroll. Without one,
            // zero is the normal expanded layout used by the Settings homepage.
            val end = if (hasTrigger) headerThreshold else maxOf(headerThreshold, minOf(0, max))
            return end.coerceIn(min, max)
        }

        if (progress.invoke(header) as Int == endPosition()) return null

        return reset@{ animate, canContinue ->
            val start = progress.invoke(header) as Int
            val end = endPosition()
            if (!canContinue() || start == end) return@reset

            if (!animate) {
                applyProgress.invoke(header, end)
            } else {
                animateProgress(start, end, canContinue) { applyProgress.invoke(header, it) }
            }
        }
    }

    private fun actionBarExpansion(activity: Activity, list: View): HeaderReset? {
        val id = activity.resolveId("action_bar")
        if (id == 0) return null
        val bar = activity.window.decorView.visibleTree().firstOrNull {
            it.id == id && it.hasSuperclass(ACTION_BAR_CLASS)
        } ?: return null

        val host = bar.javaClass
        val state = host.publicMethod("getExpandState") ?: return null
        val resizable = host.publicMethod("isResizable") ?: return null
        val expand = host.publicMethod(
            "setExpandState", Integer.TYPE, java.lang.Boolean.TYPE, java.lang.Boolean.TYPE,
        ) ?: return null
        val movable = bar.findViewById<View>(activity.resolveId("action_bar_movable_container"))
        if (state.invoke(bar) == ACTION_BAR_EXPANDED && movable?.isShown == true) return null

        // This is the title view's own resize callback, outside the list's nested scroll chain.
        val resize = host.publicMethod(
            "onNestedScroll", View::class.java, Integer.TYPE, Integer.TYPE, Integer.TYPE,
            Integer.TYPE, Integer.TYPE, IntArray::class.java, IntArray::class.java,
        )
        return reset@{ animate, canContinue ->
            if (!canContinue()) return@reset
            val align = {
                expand.invoke(bar, ACTION_BAR_EXPANDED, false, true)
                bar.requestLayout()
            }
            val distance = movable?.measuredHeight ?: 0
            if (!animate || distance <= 0 || resize == null || resizable.invoke(bar) != true) {
                align()
            } else {
                var applied = 0
                val consumed = IntArray(2)
                val offsets = IntArray(2)
                animateProgress(0, distance, canContinue, align) { progress ->
                    val delta = progress - applied
                    if (delta > 0) {
                        consumed.fill(0)
                        offsets.fill(0)
                        resize.invoke(bar, list, 0, 0, 0, -delta, 1, consumed, offsets)
                        applied = progress
                    }
                }
            }
        }
    }

    private fun animateProgress(
        start: Int,
        end: Int,
        canContinue: () -> Boolean,
        finished: () -> Unit = {},
        update: (Int) -> Unit,
    ) {
        ValueAnimator.ofInt(start, end).apply {
            duration = 180L
            interpolator = DecelerateInterpolator()
            addUpdateListener { animator ->
                val updated = runCatching {
                    if (!canContinue()) false
                    else {
                        update(animator.animatedValue as Int)
                        true
                    }
                }.getOrDefault(false)
                if (!updated) animator.cancel()
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    runCatching { if (canContinue()) finished() }
                }
            })
            start()
        }
    }
}
