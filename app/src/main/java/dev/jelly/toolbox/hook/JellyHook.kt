package dev.jelly.toolbox.hook

import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.callbacks.XC_LoadPackage
import dev.jelly.toolbox.JellyConfig
import java.util.Collections

class JellyHook : IXposedHookLoadPackage {
    override fun handleLoadPackage(param: XC_LoadPackage.LoadPackageParam) {
        if (param.processName != param.packageName || !param.isFirstApplication) return
        if (param.packageName == JellyConfig.SYSTEM_UI_PACKAGE) {
            val log = HookLog(param.packageName)
            log.once("INJECTED")
            runCatching { StatusBarHook.install(param.classLoader, log) }
                .onFailure { log.once("HOOK_INSTALL_FAILED", it.javaClass.simpleName) }
            return
        }
        if (param.packageName == JellyConfig.JELLY_PACKAGE) return

        val log = HookLog(param.packageName)
        log.once("INJECTED")
        runCatching { ScrollReceiverHook.install(param.packageName, log) }
            .onFailure { log.once("HOOK_INSTALL_FAILED", it.javaClass.simpleName) }
    }
}

internal class HookLog(private val process: String) {
    private val seen = Collections.synchronizedSet(mutableSetOf<String>())
    private val eventLimit = 400
    private val events = Collections.synchronizedList(mutableListOf<String>())
    private var flushed = 0

    fun once(code: String, detail: String? = null) {
        if (seen.add(code)) {
            val suffix = detail?.let { " ($it)" }.orEmpty()
            XposedBridge.log("[Jelly] $process $code$suffix")
        }
    }

    fun event(code: String, detail: String? = null) {
        val suffix = detail?.let { " ($it)" }.orEmpty()
        val line = "[Jelly] $process $code$suffix"
        synchronized(events) {
            if (events.size == eventLimit) events.removeAt(0)
            events += line
        }
        XposedBridge.log(line)
    }

    fun events(): List<String> = synchronized(events) { events.toList() }

    fun eventsSinceLastFlush(): List<String> = synchronized(events) {
        val pending = events.drop(flushed.coerceAtMost(events.size))
        flushed = events.size
        pending
    }
}
