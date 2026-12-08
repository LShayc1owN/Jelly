package dev.jelly.toolbox.hook

import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import dev.jelly.toolbox.rules.ContainerKind
import dev.jelly.toolbox.rules.ContainerKinds
import dev.jelly.toolbox.rules.PageIdentity
import dev.jelly.toolbox.rules.RulePage
import dev.jelly.toolbox.rules.ViewDescriptor

internal class PageContext private constructor(
    val activity: Activity,
    val root: View,
    val page: RulePage,
    private val views: List<View>,
) {
    fun target(index: Int): View = views[index]

    fun indexOf(view: View): Int {
        val index = views.indexOfFirst { it === view }
        require(index >= 0) { "target_not_in_page" }
        return index
    }

    companion object {
        fun capture(activity: Activity): PageContext? {
            val root = activity.findViewById<View>(android.R.id.content) ?: return null
            val rootBounds = Rect()
            if (!root.getGlobalVisibleRect(rootBounds)) return null
            val visible = Rect()
            val views = root.visibleTree().toList()
            val descriptors = views.map { view ->
                val classNames = generateSequence<Class<*>>(view.javaClass) { it.superclass }
                    .map { it.name }
                    .toList()
                val hasBounds = view.getGlobalVisibleRect(visible)
                val widthFraction = if (hasBounds && rootBounds.width() > 0) {
                    visible.width().toFloat() / rootBounds.width()
                } else {
                    0f
                }
                val heightFraction = if (hasBounds && rootBounds.height() > 0) {
                    visible.height().toFloat() / rootBounds.height()
                } else {
                    0f
                }
                ViewDescriptor(
                    className = view.javaClass.name,
                    classNames = classNames,
                    resourceIdName = resourceName(activity, view),
                    ancestorClassNames = view.ancestors()
                        .flatMap { ancestor ->
                            generateSequence<Class<*>>(ancestor.javaClass) { it.superclass }
                                .map { it.name }
                        }
                        .distinct()
                        .toList(),
                    visible = hasBounds && view.isShown,
                    containerKind = ContainerKinds.fromClassNames(classNames),
                    verticallyScrollable = view.canScrollVertically(-1) ||
                        view.canScrollVertically(1),
                    canScrollUp = view.canScrollVertically(-1),
                    visibleWidthFraction = widthFraction.coerceIn(0f, 1f),
                    visibleHeightFraction = heightFraction.coerceIn(0f, 1f),
                )
            }
            val version = runCatching {
                activity.packageManager.getPackageInfo(
                    activity.packageName,
                    PackageManager.PackageInfoFlags.of(0),
                ).longVersionCode
            }.getOrDefault(0L)
            return PageContext(
                activity,
                root,
                RulePage(
                    PageIdentity(activity.packageName, activity.javaClass.name, version),
                    descriptors,
                ),
                views,
            )
        }

        private fun resourceName(activity: Activity, view: View): String? {
            if (view.id == View.NO_ID) return null
            return runCatching { activity.resources.getResourceEntryName(view.id) }.getOrNull()
        }
    }
}

internal fun View.descendantsAndSelf(): Sequence<View> = sequence {
    yield(this@descendantsAndSelf)
    if (this@descendantsAndSelf is ViewGroup) {
        for (index in 0 until childCount) {
            yieldAll(getChildAt(index).descendantsAndSelf())
        }
    }
}
