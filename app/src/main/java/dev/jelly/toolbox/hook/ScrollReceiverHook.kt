package dev.jelly.toolbox.hook

import android.app.Activity
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.ViewTreeObserver
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers
import dev.jelly.toolbox.JellyConfig
import dev.jelly.toolbox.rules.LayeredRuleSet
import java.util.concurrent.Executors

internal object ScrollReceiverHook {
    fun install(packageName: String, log: HookLog) {
        XposedHelpers.findAndHookMethod(
            Application::class.java,
            "attach",
            Context::class.java,
            object : XC_MethodHook() {
                private var installed = false

                override fun afterHookedMethod(param: MethodHookParam) {
                    if (installed || param.hasThrowable()) return
                    val app = param.thisObject as? Application ?: return
                    if (app.packageName != packageName) return

                    runCatching { attach(app, log) }
                        .onSuccess { installed = true }
                        .onFailure { log.once("ATTACH_FAILED", it.javaClass.simpleName) }
                }
            },
        )
        log.once("HOOK_READY")
    }

    private fun attach(application: Application, log: HookLog) {
        application.registerActivityLifecycleCallbacks(PageLifecycle(application, log))
        log.once("LIFECYCLE_READY")
    }

    private class PageLifecycle(
        private val application: Application,
        private val log: HookLog,
    ) : Application.ActivityLifecycleCallbacks {
        private data class Foreground(val activity: Activity, val resumedAt: Long)

        private val main = Handler(Looper.getMainLooper())
        private val diagnosticWorker by lazy { Executors.newSingleThreadExecutor() }
        private val ruleWorker by lazy { Executors.newSingleThreadExecutor() }
        private var foreground: Foreground? = null
        private var ruleSet: LayeredRuleSet? = null
        private var loadingRules = false

        private val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val active = foreground ?: return
                if (intent.action != JellyConfig.ACTION_STATUS_BAR_TAP) return
                val displayId = intent.getIntExtra(JellyConfig.EXTRA_DISPLAY_ID, -1)
                val tapTime = intent.getLongExtra(JellyConfig.EXTRA_TAP_UPTIME, -1)
                if (!acceptsTap(active, displayId, tapTime)) return
                log.once("TAP_RECEIVED")
                requestScroll(active, displayId, tapTime, intent.extras ?: Bundle.EMPTY)
            }
        }

        private fun acceptsTap(active: Foreground, displayId: Int, tapTime: Long): Boolean =
            active === foreground &&
                tapTime >= active.resumedAt &&
                SystemClock.uptimeMillis() - tapTime in 0L..JellyConfig.TAP_VALID_MS &&
                displayId >= 0 &&
                active.activity.display?.displayId == displayId &&
                active.activity.hasWindowFocus() &&
                isSupportedPage(active.activity)

        private fun requestScroll(
            active: Foreground,
            displayId: Int,
            tapTime: Long,
            options: Bundle,
        ) {
            if (loadingRules) return
            loadingRules = true
            ruleWorker.execute {
                val state = runCatching { JellyConfig.readHostRuntimeState(application) }
                    .onFailure { log.once("RULE_READ_FAILED", it.javaClass.simpleName) }
                    .getOrNull()
                val loaded = state?.let { runCatching { JellyConfig.ruleSet(it) }.getOrNull() }
                main.post {
                    loadingRules = false
                    if (loaded == null || !acceptsTap(active, displayId, tapTime)) return@post
                    ruleSet = loaded
                    scroll(active.activity, options, loaded)
                }
            }
        }

        private fun scroll(activity: Activity, options: Bundle, rules: LayeredRuleSet) {
            runCatching {
                RuleScroll.toTop(
                    activity,
                    rules,
                    options.getBoolean(JellyConfig.KEY_GENERIC_APPS),
                    options.getBoolean(JellyConfig.KEY_FORCE_TOP),
                    options.getBoolean(JellyConfig.KEY_AVOID_REFRESH),
                    JellyConfig.topMode(options),
                    log,
                )
            }.onFailure { log.event("SCROLL_SKIPPED", it.javaClass.simpleName) }
            flushDiagnostics(options)
        }

        private fun flushDiagnostics(options: Bundle) {
            val token = options.getString(JellyConfig.KEY_DIAGNOSTIC_TOKEN) ?: return
            val lines = log.eventsSinceLastFlush()
            if (lines.isEmpty()) return
            diagnosticWorker.execute {
                runCatching { JellyConfig.reportDiagnostics(application, token, lines) }
                    .onFailure { log.once("DIAGNOSTIC_WRITE_FAILED", it.javaClass.simpleName) }
            }
        }

        override fun onActivityResumed(activity: Activity) {
            if (foreground?.activity === activity) return
            stopListening()
            runCatching {
                application.registerReceiver(
                    receiver,
                    IntentFilter(JellyConfig.ACTION_STATUS_BAR_TAP),
                    JellyConfig.STATUS_BAR_SERVICE_PERMISSION,
                    main,
                    Context.RECEIVER_EXPORTED,
                )
            }.onSuccess {
                foreground = Foreground(activity, SystemClock.uptimeMillis())
                log.once("PAGE_LISTENING")
                probeAfterLayout(activity)
            }.onFailure { log.once("RECEIVER_FAILED", it.javaClass.simpleName) }
        }

        private fun probeAfterLayout(activity: Activity) {
            val decor = activity.window.decorView
            val observer = object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    decor.viewTreeObserver.removeOnPreDrawListener(this)
                    if (foreground?.activity !== activity) return true
                    val cached = ruleSet
                    if (cached != null) {
                        probe(activity, cached)
                    } else if (!loadingRules) {
                        loadingRules = true
                        ruleWorker.execute {
                            val state = runCatching {
                                JellyConfig.readHostRuntimeState(application)
                            }.getOrNull()
                            val loaded = state?.let {
                                runCatching { JellyConfig.ruleSet(it) }.getOrNull()
                            }
                            main.post {
                                loadingRules = false
                                if (loaded == null || foreground?.activity !== activity) {
                                    return@post
                                }
                                ruleSet = loaded
                                probe(activity, loaded)
                            }
                        }
                    }
                    return true
                }
            }
            decor.viewTreeObserver.addOnPreDrawListener(observer)
        }

        private fun probe(activity: Activity, rules: LayeredRuleSet) {
            runCatching { RuleScroll.probe(activity, rules, log) }
                .onFailure { log.event("TARGET_NONE", it.javaClass.simpleName) }
        }

        override fun onActivityPaused(activity: Activity) {
            if (foreground?.activity === activity) stopListening()
        }

        override fun onActivityDestroyed(activity: Activity) {
            if (foreground?.activity === activity) stopListening()
        }

        private fun stopListening() {
            if (foreground == null) return
            foreground = null
            runCatching { application.unregisterReceiver(receiver) }
                .onFailure { log.once("UNREGISTER_FAILED", it.javaClass.simpleName) }
        }

        private fun isSupportedPage(activity: Activity): Boolean {
            if (activity.packageName != JellyConfig.SETTINGS_PACKAGE) return true
            val launch = activity.intent ?: return false
            return (launch.action == Settings.ACTION_SETTINGS || launch.action == Intent.ACTION_MAIN) &&
                launch.data == null && !launch.hasExtra(":settings:show_fragment")
        }

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityStopped(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    }
}
