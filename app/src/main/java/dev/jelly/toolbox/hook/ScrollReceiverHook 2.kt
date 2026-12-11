package dev.jelly.toolbox.hook

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.ViewTreeObserver
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers
import dev.jelly.toolbox.JellyConfig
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

    @SuppressLint("QueryPermissionsNeeded") // In each host process this queries its own package.
    private fun attach(application: Application, log: HookLog) {
        val packageName = application.packageName
        val packageManager = application.packageManager
        val intents = buildList {
            add(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER))
            if (packageName == JellyConfig.SETTINGS_PACKAGE) add(Intent(Settings.ACTION_SETTINGS))
        }
        val homepages = intents.flatMap { intent ->
            // Launcher intents can resolve a separate homepage and need no CATEGORY_DEFAULT.
            val flags = if (intent.action == Settings.ACTION_SETTINGS) {
                PackageManager.MATCH_DEFAULT_ONLY.toLong()
            } else {
                0L
            }
            val info = packageManager.queryIntentActivities(
                intent.setPackage(packageName),
                PackageManager.ResolveInfoFlags.of(flags),
            )
            info.map { it.activityInfo }
                .filter { it.packageName == packageName }
                .flatMap { listOfNotNull(it.name, it.targetActivity) }
                .map { if (it.startsWith('.')) packageName + it else it }
        }.toSet()

        if (homepages.isEmpty()) {
            log.once("HOME_ENTRY_NOT_FOUND")
            return
        }

        application.registerActivityLifecycleCallbacks(HomeLifecycle(application, homepages, log))
        log.once("HOME_RESOLVED", homepages.joinToString())
    }

    private class HomeLifecycle(
        private val application: Application,
        private val homepages: Set<String>,
        private val log: HookLog,
    ) : Application.ActivityLifecycleCallbacks {
        private data class Foreground(val activity: Activity, val resumedAt: Long)

        private val main = Handler(Looper.getMainLooper())
        private val settingsWorker by lazy { Executors.newSingleThreadExecutor() }
        private var foreground: Foreground? = null
        private var readingSettings = false

        private val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val active = foreground ?: return
                if (intent.action != JellyConfig.ACTION_STATUS_BAR_TAP) return
                val displayId = intent.getIntExtra(JellyConfig.EXTRA_DISPLAY_ID, -1)
                val tapTime = intent.getLongExtra(JellyConfig.EXTRA_TAP_UPTIME, -1)
                if (!acceptsTap(active, displayId, tapTime)) return
                log.once("TAP_RECEIVED")

                if (application.packageName == JellyConfig.SETTINGS_PACKAGE) {
                    requestSettingsScroll(active, displayId, tapTime)
                } else {
                    scroll(active.activity, intent.extras ?: Bundle.EMPTY)
                }
            }
        }

        private fun acceptsTap(active: Foreground, displayId: Int, tapTime: Long): Boolean =
            active === foreground &&
                tapTime >= active.resumedAt &&
                SystemClock.uptimeMillis() - tapTime in 0L..JellyConfig.TAP_VALID_MS &&
                displayId >= 0 &&
                active.activity.display?.displayId == displayId &&
                active.activity.hasWindowFocus() &&
                isHomepage(active.activity)

        private fun requestSettingsScroll(active: Foreground, displayId: Int, tapTime: Long) {
            if (readingSettings) return
            readingSettings = true
            settingsWorker.execute {
                val options = runCatching { JellyConfig.readOptions(application) }
                    .onFailure { log.once("CONFIG_READ_FAILED", it.javaClass.simpleName) }
                    .getOrNull()
                main.post {
                    readingSettings = false
                    if (options == null || !options.getBoolean(JellyConfig.KEY_SCROLL_TO_TOP)) {
                        return@post
                    }
                    if (acceptsTap(active, displayId, tapTime)) scroll(active.activity, options)
                }
            }
        }

        private fun scroll(activity: Activity, options: Bundle) {
            val force = options.getBoolean(JellyConfig.KEY_FORCE_TOP)
            val avoidRefresh = options.getBoolean(JellyConfig.KEY_AVOID_REFRESH)
            runCatching { PageScroll.toTop(activity, force, avoidRefresh, log) }
                .onFailure { log.once("SCROLL_FAILED", it.javaClass.simpleName) }
        }

        override fun onActivityResumed(activity: Activity) {
            if (!isHomepage(activity) || foreground?.activity === activity) return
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
                log.once("HOME_LISTENING")
                probeAfterLayout(activity)
            }.onFailure { log.once("RECEIVER_FAILED", it.javaClass.simpleName) }
        }

        private fun probeAfterLayout(activity: Activity) {
            val decor = activity.window.decorView
            val observer = object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    decor.viewTreeObserver.removeOnPreDrawListener(this)
                    if (foreground?.activity === activity) {
                        runCatching { PageScroll.probe(activity, log) }
                            .onFailure { log.once("LIST_PROBE_FAILED", it.javaClass.simpleName) }
                    }
                    return true
                }
            }
            decor.viewTreeObserver.addOnPreDrawListener(observer)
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

        private fun isHomepage(activity: Activity): Boolean {
            if (activity.javaClass.name !in homepages) return false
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
