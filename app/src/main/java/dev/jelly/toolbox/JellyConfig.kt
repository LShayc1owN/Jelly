package dev.jelly.toolbox

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import dev.jelly.toolbox.rules.LayeredRuleSet
import dev.jelly.toolbox.rules.RuleStore
import dev.jelly.toolbox.rules.TopMode
import java.security.SecureRandom

internal object JellyConfig {
    const val JELLY_PACKAGE = "dev.jelly.toolbox"
    const val SETTINGS_PACKAGE = "com.android.settings"
    const val XIAOHONGSHU_PACKAGE = "com.xingin.xhs"
    const val BILIBILI_PACKAGE = "tv.danmaku.bili"
    const val WECHAT_PACKAGE = "com.tencent.mm"
    const val SYSTEM_UI_PACKAGE = "com.android.systemui"
    const val STATUS_BAR_SERVICE_PERMISSION = "android.permission.STATUS_BAR_SERVICE"
    const val ACTION_STATUS_BAR_TAP = "dev.jelly.toolbox.action.STATUS_BAR_TAP"
    const val EXTRA_DISPLAY_ID = "display_id"
    const val EXTRA_TAP_UPTIME = "tap_uptime"

    const val READ_RUNTIME_STATE = "read_runtime_state"
    const val READ_HOST_RUNTIME_STATE = "read_host_runtime_state"
    const val WRITE_DIAGNOSTICS = "write_diagnostics"
    const val KEY_SCROLL_TO_TOP = "scroll_to_top"
    const val KEY_FORCE_TOP = "force_top"
    const val KEY_AVOID_REFRESH = "avoid_refresh"
    const val KEY_GENERIC_APPS = "generic_apps"
    const val KEY_TOP_MODE = "top_mode"
    const val KEY_TARGET_PACKAGES = "target_packages"
    const val KEY_RULE_SET = "rule_set"
    const val KEY_RULE_REVISION = "rule_revision"
    const val KEY_DIAGNOSTIC_TOKEN = "diagnostic_token"
    const val KEY_DIAGNOSTIC_EVENTS = "diagnostic_events"
    const val KEY_RULE_SOURCE = "rule_source"
    const val TAP_VALID_MS = 1_000L
    val uri: Uri by lazy { Uri.parse("content://dev.jelly.toolbox.config") }

    fun preferences(context: Context) =
        context.getSharedPreferences("jelly", Context.MODE_PRIVATE)

    fun dispatchTap(context: Context, displayId: Int, eventTime: Long) {
        val state = readRuntimeState(context) ?: return
        if (!state.getBoolean(KEY_SCROLL_TO_TOP) ||
            SystemClock.uptimeMillis() - eventTime !in 0L..TAP_VALID_MS
        ) return
        check(context.checkSelfPermission(STATUS_BAR_SERVICE_PERMISSION) ==
            PackageManager.PERMISSION_GRANTED)

        val options = Bundle(state).apply {
            remove(KEY_TARGET_PACKAGES)
            remove(KEY_RULE_SET)
            remove(KEY_RULE_REVISION)
        }
        for (target in state.getStringArrayList(KEY_TARGET_PACKAGES).orEmpty()) {
            context.sendBroadcast(
                Intent(ACTION_STATUS_BAR_TAP)
                    .setPackage(target)
                    .addFlags(Intent.FLAG_RECEIVER_REGISTERED_ONLY)
                    .putExtra(EXTRA_DISPLAY_ID, displayId)
                    .putExtra(EXTRA_TAP_UPTIME, eventTime)
                    .putExtras(options),
            )
        }
        if (state.getBoolean(KEY_GENERIC_APPS)) {
            // Only processes selected in LSPosed register this receiver.
            val genericOptions = Bundle(options).apply {
                remove(KEY_DIAGNOSTIC_TOKEN)
            }
            context.sendBroadcast(
                Intent(ACTION_STATUS_BAR_TAP)
                    .addFlags(Intent.FLAG_RECEIVER_REGISTERED_ONLY)
                    .putExtra(EXTRA_DISPLAY_ID, displayId)
                    .putExtra(EXTRA_TAP_UPTIME, eventTime)
                    .putExtras(genericOptions),
            )
        }
    }

    fun readRuntimeState(context: Context): Bundle? =
        context.contentResolver.call(uri, READ_RUNTIME_STATE, null, null)

    fun readHostRuntimeState(context: Context): Bundle? =
        context.contentResolver.call(uri, READ_HOST_RUNTIME_STATE, null, null)

    fun options(context: Context): Bundle {
        val prefs = preferences(context)
        return Bundle().apply {
            putBoolean(KEY_SCROLL_TO_TOP, prefs.getBoolean(KEY_SCROLL_TO_TOP, false))
            putBoolean(KEY_FORCE_TOP, prefs.getBoolean(KEY_FORCE_TOP, false))
            putBoolean(KEY_AVOID_REFRESH, prefs.getBoolean(KEY_AVOID_REFRESH, false))
            putBoolean(KEY_GENERIC_APPS, prefs.getBoolean(KEY_GENERIC_APPS, false))
            putString(
                KEY_TOP_MODE,
                prefs.getString(KEY_TOP_MODE, TopMode.PAGE_LOGICAL_TOP.name),
            )
        }
    }

    fun runtimeState(context: Context): Bundle = options(context).apply {
        val targets = RuleStore.targetPackages(context)
        if (JELLY_PACKAGE !in targets) targets.add(JELLY_PACKAGE)
        putStringArrayList(KEY_TARGET_PACKAGES, targets)
        putString(KEY_DIAGNOSTIC_TOKEN, diagnosticToken(context))
    }

    fun hostRuntimeState(context: Context): Bundle = options(context).apply {
        val loaded = RuleStore.load(context)
        putString(KEY_RULE_SET, loaded.ruleSet.toJson())
        putString(
            KEY_RULE_REVISION,
            loaded.ruleSet.layers.joinToString { "${it.source.name}:${it.revision}" },
        )
    }

    fun diagnosticToken(context: Context): String {
        val preferences = preferences(context)
        preferences.getString(KEY_DIAGNOSTIC_TOKEN, null)?.let { return it }
        val token = ByteArray(32).also(SecureRandom()::nextBytes)
            .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
        preferences.edit().putString(KEY_DIAGNOSTIC_TOKEN, token).apply()
        return token
    }

    fun reportDiagnostics(context: Context, token: String, lines: List<String>) {
        if (lines.isEmpty()) return
        val extras = Bundle().apply {
            putStringArrayList(
                KEY_DIAGNOSTIC_EVENTS,
                ArrayList(lines.take(100)),
            )
        }
        context.contentResolver.call(uri, WRITE_DIAGNOSTICS, token, extras)
    }

    fun ruleSet(options: Bundle): LayeredRuleSet = runCatching {
        LayeredRuleSet.parse(options.getString(KEY_RULE_SET).orEmpty())
    }.getOrDefault(LayeredRuleSet())

    fun topMode(options: Bundle): TopMode = runCatching {
        TopMode.valueOf(options.getString(KEY_TOP_MODE).orEmpty())
    }.getOrDefault(TopMode.PAGE_LOGICAL_TOP)
}
