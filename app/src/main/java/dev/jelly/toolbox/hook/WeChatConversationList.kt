package dev.jelly.toolbox.hook

import android.app.Activity
import android.content.pm.PackageManager
import android.view.View
import android.widget.ListView
import java.lang.reflect.Field
import java.lang.reflect.Method

internal class WeChatConversationList private constructor(
    val view: ListView,
    private val bindings: Bindings,
) {
    fun canReturn(): Boolean {
        val position = bindings.firstHeader.invoke(view) as Int
        if (position !in 0 until view.count || view.childCount == 0) return false
        val index = position - view.firstVisiblePosition
        if (index < 0) return true
        val row = view.getChildAt(index) ?: return false
        val top = view.listPaddingTop + bindings.scrollOffset.getInt(view)
        return row.top < top
    }

    fun scrollToTop(animate: Boolean, duration: Int) {
        view.smoothScrollBy(0, 0)
        if (animate) {
            // Use WeChat's logical origin and header inset. Its public smooth-scroll
            // override can jump past the current rows before starting the animation.
            bindings.smoothToTop.invoke(view, 0, 0, duration)
        } else {
            // WeChat maps selection zero to that same logical origin.
            view.setSelection(0)
        }
    }

    private class Bindings(
        val currentTab: Method,
        val isChatOpen: Method,
        val listClass: Class<*>,
        val firstHeader: Method,
        val scrollOffset: Field,
        val smoothToTop: Method,
    )

    companion object {
        const val LAUNCHER = "com.tencent.mm.ui.LauncherUI"
        private const val CONVERSATION_LIST = "com.tencent.mm.ui.conversation.ConversationListView"
        const val SUPPORTED_VERSION_CODE = 3085L // 8.0.72
        private const val CONVERSATIONS_TAB = 0

        private var initialized = false
        private var bindings: Bindings? = null

        fun find(activity: Activity, root: View): WeChatConversationList? {
            if (activity.javaClass.name != LAUNCHER) return null
            if (!initialized) {
                bindings = resolveBindings(activity)
                initialized = true
            }
            val host = bindings ?: return null
            if (host.currentTab.invoke(null) != CONVERSATIONS_TAB ||
                host.isChatOpen.invoke(activity) != false
            ) return null

            val list = root.visibleTree().filterIsInstance<ListView>()
                .filter { host.listClass.isInstance(it) }
                .take(2).toList().singleOrNull() ?: return null
            return WeChatConversationList(list, host)
        }

        private fun resolveBindings(activity: Activity): Bindings? {
            val version = activity.packageManager.getPackageInfo(
                activity.packageName, PackageManager.PackageInfoFlags.of(0),
            ).longVersionCode
            if (version != SUPPORTED_VERSION_CODE) {
                return null
            }

            return try {
                val launcher = activity.javaClass
                val list = Class.forName(CONVERSATION_LIST, false, activity.classLoader)
                // O7 reports an open chat. On this build p applies the same header
                // and offset as setSelection(0), and s holds the current offset.
                Bindings(
                    currentTab = launcher.getMethod("getCurrentTabIndex"),
                    isChatOpen = launcher.getMethod("O7"),
                    listClass = list,
                    firstHeader = list.getMethod("getFirstHeaderVisible"),
                    scrollOffset = list.getDeclaredField("s").apply { isAccessible = true },
                    smoothToTop = list.getMethod("p", Integer.TYPE, Integer.TYPE, Integer.TYPE),
                )
            } catch (error: ReflectiveOperationException) {
                null
            }
        }
    }
}
