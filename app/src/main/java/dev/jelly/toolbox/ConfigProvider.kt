package dev.jelly.toolbox

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Process
import dev.jelly.toolbox.rules.DiagnosticLog

class ConfigProvider : ContentProvider() {
    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val context = requireNotNull(context)
        return when (method) {
            JellyConfig.READ_RUNTIME_STATE -> {
                require(resolveSystemUiCaller(context)) {
                    "Only SystemUI may read the complete Jelly runtime state"
                }
                require(arg == null && extras == null)
                JellyConfig.runtimeState(context)
            }
            JellyConfig.READ_HOST_RUNTIME_STATE -> {
                resolveHostCaller(context)
                require(arg == null && extras == null)
                JellyConfig.hostRuntimeState(context)
            }
            JellyConfig.WRITE_DIAGNOSTICS -> {
                val packageName = resolveDiagnosticCaller(context)
                require(arg == JellyConfig.diagnosticToken(context)) { "Invalid diagnostic token" }
                val lines = extras
                    ?.getStringArrayList(JellyConfig.KEY_DIAGNOSTIC_EVENTS)
                    .orEmpty()
                DiagnosticLog.append(context, packageName, lines)
                Bundle()
            }
            else -> throw IllegalArgumentException("Unknown method $method")
        }
    }

    private fun resolveSystemUiCaller(context: android.content.Context): Boolean {
        val uid = Binder.getCallingUid()
        if (uid == Process.myUid()) return false
        val packages = context.packageManager.getPackagesForUid(uid).orEmpty()
        // HyperOS keeps SystemUI under a shared system UID. Its UID can therefore
        // resolve to more than one package, while the package name remains a
        // reliable allow-list check for this trusted caller.
        return JellyConfig.SYSTEM_UI_PACKAGE in packages
    }

    private fun resolveDiagnosticCaller(context: android.content.Context): String {
        val uid = Binder.getCallingUid()
        if (uid == Process.myUid()) return context.packageName
        val packages = context.packageManager.getPackagesForUid(uid).orEmpty()
        if (packages.isEmpty()) throw SecurityException("Unknown Jelly diagnostic caller")
        return packages.singleOrNull()
            ?: throw SecurityException("Shared UID callers are not accepted")
    }

    private fun resolveHostCaller(context: android.content.Context): String {
        val uid = Binder.getCallingUid()
        if (uid == Process.myUid()) return context.packageName
        val packages = context.packageManager.getPackagesForUid(uid).orEmpty()
        if (packages.isEmpty()) throw SecurityException("Unknown Jelly host caller")
        return packages.singleOrNull()
            ?: throw SecurityException("Shared UID callers are not accepted")
    }

    override fun getType(uri: Uri): String? = null

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = throw UnsupportedOperationException()

    override fun insert(uri: Uri, values: ContentValues?): Uri? =
        throw UnsupportedOperationException()

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = throw UnsupportedOperationException()

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()
}
