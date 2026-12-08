package dev.jelly.toolbox.hook

import android.graphics.Rect
import android.os.Build
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import dev.jelly.toolbox.JellyConfig
import java.lang.ref.WeakReference
import java.util.concurrent.Executors

internal object StatusBarHook {
    private const val STATUS_BAR_WINDOW =
        "com.android.systemui.statusbar.window.StatusBarWindowView"
    private const val MIUI_PHONE_BAR =
        "com.android.systemui.statusbar.phone.MiuiPhoneStatusBarView"
    private const val PHONE_BAR =
        "com.android.systemui.statusbar.phone.PhoneStatusBarView"

    fun install(loader: ClassLoader, log: HookLog) {
        val barTypes = listOf(MIUI_PHONE_BAR, PHONE_BAR).mapNotNull { name ->
            runCatching { loader.loadClass(name).asSubclass(View::class.java) }.getOrNull()
        }
        val dispatch = (listOf(STATUS_BAR_WINDOW) + barTypes.map { it.name })
            .firstNotNullOfOrNull { name ->
                runCatching {
                    loader.loadClass(name)
                        .getDeclaredMethod("dispatchTouchEvent", MotionEvent::class.java)
                }.getOrNull()
            }
        if (dispatch == null || barTypes.isEmpty()) {
            log.once("STATUS_BAR_ENTRY_NOT_FOUND")
            return
        }

        val allowsIslandRouting: (View) -> Boolean
        if (Build.DEVICE == "dada" &&
            Build.VERSION.INCREMENTAL == "OS3.0.7.0.WOCCNXM" &&
            dispatch.declaringClass.name == STATUS_BAR_WINDOW
        ) {
            // DynamicIslandWindow has its own input region above StatusBar on this build.
            // InputDispatcher already routes hits on that region to the island window.
            allowsIslandRouting = { true }
            log.once("ISLAND_USES_SEPARATE_INPUT_WINDOW")
        } else {
            val island = HyperOsIsland(log)
            runCatching { island.observe(loader) }
                .onFailure { log.once("ISLAND_HOOK_INSTALL_FAILED", it.javaClass.simpleName) }
            allowsIslandRouting = island::canUseStatusBar
        }

        val observer = TouchObserver(barTypes, allowsIslandRouting, log)
        XposedBridge.hookMethod(dispatch, object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                if (param.hasThrowable()) return
                val window = param.thisObject as? View ?: return
                val event = param.args[0] as? MotionEvent ?: return
                runCatching { observer.onTouch(window, event) }
                    .onFailure {
                        observer.cancel()
                        log.once("STATUS_BAR_TOUCH_FAILED", it.javaClass.simpleName)
                    }
            }
        })
        log.once("STATUS_BAR_HOOK_READY", dispatch.declaringClass.name)
    }

    private class TouchObserver(
        private val barTypes: List<Class<out View>>,
        private val allowsIslandRouting: (View) -> Boolean,
        private val log: HookLog,
    ) {
        private val tap = TapDetector()
        private val broadcastWorker = Executors.newSingleThreadExecutor()
        private var trackedBar: WeakReference<View>? = null

        fun onTouch(window: View, event: MotionEvent) {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                cancel()
                if (!event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN) ||
                    event.getToolType(0) != MotionEvent.TOOL_TYPE_FINGER
                ) return

                val bar = window.visibleTree().firstOrNull { view ->
                    barTypes.any { it.isInstance(view) }
                }
                if (bar == null) {
                    log.once("STATUS_BAR_VIEW_NOT_FOUND")
                    return
                }
                log.once("STATUS_BAR_TOUCH_OBSERVED", bar.javaClass.name)
                tap.start(
                    event.getPointerId(0),
                    event.eventTime,
                    event.rawX,
                    event.rawY,
                    ViewConfiguration.get(bar.context).scaledTouchSlop.toFloat(),
                    ViewConfiguration.getLongPressTimeout().toLong(),
                ) { x, y -> allowsTapAt(bar, x, y) }
                if (tap.tracking) trackedBar = WeakReference(bar)
                return
            }

            val bar = trackedBar?.get() ?: return
            if (event.pointerCount != 1 || !bar.isAttachedToWindow ||
                bar.rootView !== window.rootView
            ) {
                cancel()
                return
            }

            val pointerId = event.getPointerId(0)
            when (event.actionMasked) {
                MotionEvent.ACTION_MOVE -> {
                    sampleHistory(event, pointerId)
                    tap.move(pointerId, event.rawX, event.rawY)
                    if (!tap.tracking) cancel()
                }
                MotionEvent.ACTION_UP -> {
                    sampleHistory(event, pointerId)
                    val accepted = tap.finish(
                        pointerId, event.eventTime, event.rawX, event.rawY,
                    ) { x, y -> allowsTapAt(bar, x, y) }
                    cancel()
                    val displayId = bar.display?.displayId ?: return
                    if (accepted) {
                        val context = bar.context.applicationContext ?: bar.context
                        val eventTime = event.eventTime
                        broadcastWorker.execute {
                            runCatching { JellyConfig.dispatchTap(context, displayId, eventTime) }
                                .onFailure { log.once("STATUS_BAR_DISPATCH_FAILED", it.javaClass.simpleName) }
                        }
                        log.once("STATUS_BAR_TAP_DETECTED")
                    }
                }
                else -> cancel()
            }
        }

        private fun sampleHistory(event: MotionEvent, pointerId: Int) {
            val offsetX = event.rawX - event.x
            val offsetY = event.rawY - event.y
            for (index in 0 until event.historySize) {
                tap.move(
                    pointerId,
                    event.getHistoricalX(index) + offsetX,
                    event.getHistoricalY(index) + offsetY,
                )
            }
        }

        private fun allowsTapAt(bar: View, x: Float, y: Float): Boolean {
            val bounds = Rect()
            if (!bar.isAttachedToWindow || !bar.getGlobalVisibleRect(bounds)) return false

            val windowOrigin = IntArray(2)
            bar.rootView.getLocationOnScreen(windowOrigin)
            bounds.offset(windowOrigin[0], windowOrigin[1])
            if (!bounds.containsPoint(x, y)) return false

            val insets = bar.rootWindowInsets ?: return false
            val cutoutHit = insets.displayCutout?.boundingRects?.any { cutout ->
                cutout.containsPoint(x - windowOrigin[0], y - windowOrigin[1])
            } == true
            return !cutoutHit && allowsIslandRouting(bar)
        }

        private fun Rect.containsPoint(x: Float, y: Float): Boolean =
            x >= left && x < right && y >= top && y < bottom

        fun cancel() {
            trackedBar = null
            tap.cancel()
        }
    }
}
