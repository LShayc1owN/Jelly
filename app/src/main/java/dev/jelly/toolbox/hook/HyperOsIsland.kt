package dev.jelly.toolbox.hook

import android.graphics.Rect
import android.os.Bundle
import android.view.View
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.util.WeakHashMap

internal class HyperOsIsland(private val log: HookLog) {
    private class NativeState(
        handler: Any,
        private val showing: Field,
        private val layoutRect: Field,
    ) {
        private val handler = WeakReference(handler)

        fun isConfirmedInactive(): Boolean {
            val handler = checkNotNull(handler.get())
            val showingIsland = showing.getBoolean(handler)
            val rect = layoutRect.get(handler) as Rect?
            // The layout rectangle is evidence of activity, not a touchable region.
            return !showingIsland && (rect == null || rect.isEmpty)
        }

        companion object {
            fun from(fragment: Any): NativeState {
                val controller = XposedHelpers.getObjectField(fragment, "islandController")
                val handler = XposedHelpers.getObjectField(controller, "islandStateHandler")
                val showing = XposedHelpers.findField(handler.javaClass, "islandShowing")
                val rect = XposedHelpers.findField(handler.javaClass, "islandRect")
                check(showing.type == Boolean::class.javaPrimitiveType && rect.type == Rect::class.java)
                return NativeState(handler, showing, rect)
            }
        }
    }

    // Both fragment lifecycle and status bar dispatch run on SystemUI's main thread.
    private val states = WeakHashMap<View, NativeState>()

    fun observe(loader: ClassLoader) {
        val methods = listOf(
            "com.android.systemui.statusbar.phone.MiuiCollapsedStatusBarFragment",
            "com.android.systemui.statusbar.phone.fragment.CollapsedStatusBarFragment",
        ).mapNotNull { name ->
            runCatching {
                loader.loadClass(name)
                    .getDeclaredMethod("onViewCreated", View::class.java, Bundle::class.java)
            }.getOrNull()
        }

        if (methods.isEmpty()) {
            log.once("ISLAND_FRAGMENT_ENTRY_NOT_FOUND")
            return
        }

        val callback = object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                if (param.hasThrowable()) return
                val view = param.args[0] as? View ?: return
                runCatching { NativeState.from(param.thisObject) }
                    .onSuccess {
                        states[view] = it
                        log.once("ISLAND_STATE_BOUND", param.thisObject.javaClass.name)
                    }
                    .onFailure { log.once("ISLAND_STATE_UNAVAILABLE", it.javaClass.simpleName) }
            }
        }
        for (method in methods) {
            XposedBridge.hookMethod(method, callback)
        }
    }

    fun canUseStatusBar(bar: View): Boolean {
        val state = states[bar] ?: states.entries.singleOrNull { (view, _) ->
            view.isAttachedToWindow && view.rootView === bar.rootView
        }?.value

        if (state == null) {
            log.once("ISLAND_STATE_NOT_BOUND")
            return false
        }
        return runCatching { state.isConfirmedInactive() }
            .onFailure { log.once("ISLAND_BOUNDARY_READ_FAILED", it.javaClass.simpleName) }
            .getOrNull()
            .let { inactive ->
                if (inactive == false) log.once("ISLAND_ACTIVE_REGION_UNVERIFIED")
                inactive == true
            }
    }
}
