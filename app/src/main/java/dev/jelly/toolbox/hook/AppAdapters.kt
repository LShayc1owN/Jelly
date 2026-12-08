package dev.jelly.toolbox.hook

import android.app.Activity
import android.graphics.Rect
import android.view.View
import dev.jelly.toolbox.JellyConfig
import dev.jelly.toolbox.rules.FallbackPolicy
import dev.jelly.toolbox.rules.JellyRule
import dev.jelly.toolbox.rules.RefreshAvoidance
import dev.jelly.toolbox.rules.RuleActionIds
import dev.jelly.toolbox.rules.RuleAdapterIds
import dev.jelly.toolbox.rules.RuleCandidate
import dev.jelly.toolbox.rules.RulePage
import dev.jelly.toolbox.rules.ScrollActionSpec
import dev.jelly.toolbox.rules.ScrollPlan
import dev.jelly.toolbox.rules.TargetSelectorSpec
import dev.jelly.toolbox.rules.TargetCapabilities

internal class SettingsAdapter : ScrollAdapter {
    override val id = RuleAdapterIds.SETTINGS
    override val rules = listOf(
        JellyRule(
            id = "kotlin.settings.home",
            packageNames = listOf(JellyConfig.SETTINGS_PACKAGE),
            adapterId = id,
            fallbackPolicy = FallbackPolicy.SKIP,
        ),
    )

    override fun bind(context: PageContext, candidate: RuleCandidate): Result<BoundTarget> =
        runCatching {
            val activity = context.activity
            val root = context.root
            val targetView = settingsTarget(activity, root)
                ?: throw NoSuchElementException("settings_target_not_found")
            val index = context.indexOf(targetView)
            val standard = RuleTargetBinder(context, AdapterRegistry(emptyList()))
                .standardTarget(context.page, index)
            BoundTarget(index, HeaderAwareTarget(standard.target, HeaderResetHolder(activity, targetView)))
        }

    private fun settingsTarget(activity: Activity, root: View): View? {
        val headers = root.findViewById<View>(activity.resolveId("scroll_headers"))
        if (headers != null && headers.isShown && headers.hasSuperclass(RECYCLER_VIEW)) {
            return headers
        }
        for (name in SETTINGS_CONTAINERS) {
            val view = root.findViewById<View>(activity.resolveId(name)) ?: continue
            uniqueScrollable(view)?.let { return it }
        }
        return uniqueScrollable(root)
    }

    private fun uniqueScrollable(root: View): View? {
        val candidates = root.visibleTree()
            .filter { it.canScrollVertically(-1) || it.canScrollVertically(1) }
            .filter { StandardScrollTarget.from(it, containerKind(it)) != null }
            .take(2)
            .toList()
        return candidates.firstOrNull()?.takeIf { it === root } ?: candidates.singleOrNull()
    }

    private companion object {
        const val RECYCLER_VIEW = "androidx.recyclerview.widget.RecyclerView"
        val SETTINGS_CONTAINERS = listOf(
            "main_content_scrollable_container",
            "settings_homepage_container",
            "main_content",
        )
    }
}

internal class XiaohongshuAdapter : ScrollAdapter {
    override val id = RuleAdapterIds.XIAOHONGSHU
    override val rules = listOf(
        JellyRule(
            id = "kotlin.xiaohongshu.discover",
            packageNames = listOf(JellyConfig.XIAOHONGSHU_PACKAGE),
            adapterId = id,
            targetSelector = TargetSelectorSpec(
                classNames = listOf(XIAOHONGSHU_DISCOVER_LIST),
                ancestorClasses = listOf(PAGER),
                minVisibleWidthFraction = 0.75f,
                minVisibleHeightFraction = 1f / 3f,
            ),
            fallbackPolicy = FallbackPolicy.SKIP,
        ),
    )

    override fun bind(context: PageContext, candidate: RuleCandidate): Result<BoundTarget> =
        feedTarget(context, candidate) { view ->
            view.hasSuperclass(RECYCLER_VIEW) && view.ancestors().any { it.hasSuperclass(PAGER) }
        }

    private companion object {
        const val RECYCLER_VIEW = "androidx.recyclerview.widget.RecyclerView"
        const val PAGER = "androidx.viewpager.widget.ViewPager"
        const val XIAOHONGSHU_DISCOVER_LIST =
            "com.xingin.xhs.homepage.explorefeed.mainfeed.view.FeedRecyclerView"
    }
}

internal class BilibiliAdapter : ScrollAdapter {
    override val id = RuleAdapterIds.BILIBILI
    override val rules = listOf(
        JellyRule(
            id = "kotlin.bilibili.recommend",
            packageNames = listOf(JellyConfig.BILIBILI_PACKAGE),
            adapterId = id,
            fallbackPolicy = FallbackPolicy.SKIP,
        ),
    )

    override fun bind(context: PageContext, candidate: RuleCandidate): Result<BoundTarget> =
        runCatching {
            val activity = context.activity
            val feedId = activity.resolveId("recycler_view")
            val pager = context.root.findViewById<View>(activity.resolveId("pager"))
                ?: throw NoSuchElementException("bilibili_pager_not_found")
            val bound = feedTarget(context, candidate) { it.id == feedId }.getOrThrow()
            BoundTarget(
                bound.index,
                HeaderAwareTarget(bound.target, HeaderResetHolder(activity, bound.target.view)),
            )
        }
}

internal class WeChatAdapter : ScrollAdapter {
    override val id = RuleAdapterIds.WECHAT
    override val rules = listOf(
        JellyRule(
            id = "kotlin.wechat.conversations",
            packageNames = listOf(JellyConfig.WECHAT_PACKAGE),
            minVersionCode = WeChatConversationList.SUPPORTED_VERSION_CODE,
            maxVersionCode = WeChatConversationList.SUPPORTED_VERSION_CODE,
            activityNames = listOf(WeChatConversationList.LAUNCHER),
            adapterId = id,
            scrollAction = ScrollActionSpec(actionId = RuleActionIds.WECHAT_SMOOTH_TO_TOP),
            refreshAvoidance = RefreshAvoidance.SAFE_DIRECT,
            fallbackPolicy = FallbackPolicy.SKIP,
        ),
    )

    override fun bind(context: PageContext, candidate: RuleCandidate): Result<BoundTarget> =
        runCatching {
            val list = WeChatConversationList.find(context.activity, context.root)
                ?: throw NoSuchElementException("wechat_conversation_list_not_found")
            BoundTarget(context.indexOf(list.view), WeChatTarget(list))
        }
}

private class HeaderAwareTarget(
    private val delegate: ScrollTarget,
    private val header: HeaderResetHolder,
) : ScrollTarget {
    override val view: View get() = delegate.view
    override val capabilities: TargetCapabilities get() = delegate.capabilities

    override fun canReturn(plan: ScrollPlan): Boolean =
        delegate.canReturn(plan) ||
            (plan.forceTop &&
                plan.topMode == dev.jelly.toolbox.rules.TopMode.PAGE_LOGICAL_TOP &&
                header.reset != null)

    override fun stop(plan: ScrollPlan) = delegate.stop(plan)
    override fun scroll(plan: ScrollPlan) {
        if (delegate.canReturn(plan)) delegate.scroll(plan)
    }
    override fun scrollState(): Int = delegate.scrollState()
    override fun align(plan: ScrollPlan) = delegate.align(plan)

    override fun finish(plan: ScrollPlan, canContinue: () -> Boolean) {
        if (!plan.forceTop ||
            plan.topMode != dev.jelly.toolbox.rules.TopMode.PAGE_LOGICAL_TOP
        ) return
        val reset = header.reset ?: return
        runCatching { reset(plan.animate, canContinue) }
    }

}

private class HeaderResetHolder(activity: Activity, target: View) {
    val reset: HeaderReset? = if (activity.packageName == JellyConfig.SETTINGS_PACKAGE) {
        runCatching { MiuiSettingsHeader.expansion(activity, target) }.getOrNull()
    } else {
        bilibiliExpansion(activity, target)
    }

    private fun bilibiliExpansion(activity: Activity, target: View): HeaderReset? {
        val containerId = activity.resolveId("coordinatorLayout")
        val container = target.ancestors().firstOrNull { it.id == containerId } ?: return null
        if (container is android.widget.ScrollView ||
            container.hasSuperclass("androidx.core.widget.NestedScrollView") ||
            container.hasSuperclass("miuix.core.widget.NestedScrollView")
        ) {
            return if (container.canScrollVertically(-1)) {
                { _, _ -> container.scrollTo(container.scrollX, 0) }
            } else {
                null
            }
        }
        val appBar = container.visibleTree().filter {
            it.parent === container &&
                it.hasSuperclass("com.google.android.material.appbar.AppBarLayout")
        }.singleOrNull() ?: return null
        if (appBar.top >= 0) return null
        val expand = appBar.javaClass.publicMethod(
            "setExpanded", java.lang.Boolean.TYPE, java.lang.Boolean.TYPE,
        ) ?: return null
        return { _, _ -> expand.invoke(appBar, true, false) }
    }
}

private class WeChatTarget(private val list: WeChatConversationList) : ScrollTarget {
    override val view: View get() = list.view
    override val capabilities = TargetCapabilities(
        forceAnimation = true,
        finalAlign = false,
        safeDirect = true,
    )

    override fun canReturn(plan: ScrollPlan): Boolean = list.canReturn()
    override fun stop(plan: ScrollPlan) = Unit
    override fun scroll(plan: ScrollPlan) = list.scrollToTop(plan.animate, plan.durationMs)
    override fun scrollState(): Int = ScrollEngine.IDLE_STATE
    override fun align(plan: ScrollPlan) = Unit
}

private fun feedTarget(
    context: PageContext,
    candidate: RuleCandidate,
    isFeed: (View) -> Boolean,
): Result<BoundTarget> = runCatching {
    val root = context.root
    val bounds = Rect()
    require(root.getGlobalVisibleRect(bounds)) { "feed_root_not_visible" }
    val visible = Rect()
    val candidates = context.page.views.mapIndexedNotNull { index, descriptor ->
        val view = context.target(index)
        val matches = isFeed(view) && descriptor.visible &&
            view.getGlobalVisibleRect(visible) &&
            visible.intersect(bounds) &&
            visible.width() >= bounds.width() * 3 / 4 &&
            visible.height() >= bounds.height() / 3 &&
            (view.canScrollVertically(-1) || view.canScrollVertically(1))
        index.takeIf { matches }
    }.take(2).toList()
    require(candidates.size == 1) { "feed_target_not_unique:${candidates.size}" }
    val index = candidates.single()
    RuleTargetBinder(context, AdapterRegistry(emptyList()))
        .standardTarget(context.page, index)
}

private fun containerKind(view: View) = dev.jelly.toolbox.rules.ContainerKinds.fromClassNames(
    generateSequence<Class<*>>(view.javaClass) { it.superclass }.map { it.name }.toList(),
)

