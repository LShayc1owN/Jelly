package dev.jelly.toolbox.rules

import android.content.Context
import java.io.File
import java.time.Instant

internal object DiagnosticLog {
    private const val FILE_NAME = "diagnostics.log"
    private const val MAX_LINES = 2_000
    private const val MAX_LINE_LENGTH = 800

    @Synchronized
    fun append(context: Context, packageName: String, lines: List<String>) {
        if (lines.isEmpty()) return
        val file = File(context.filesDir, FILE_NAME)
        val current = if (file.exists()) file.readLines() else emptyList()
        val updated = (current + lines.map { line ->
            "${Instant.now()} $packageName ${line.take(MAX_LINE_LENGTH)}"
        }).takeLast(MAX_LINES)
        val temporary = File(context.filesDir, "$FILE_NAME.tmp")
        temporary.writeText(updated.joinToString(separator = "\n", postfix = "\n"))
        check(temporary.renameTo(file)) { "无法保存诊断日志" }
    }

    @Synchronized
    fun read(context: Context): String {
        val file = File(context.filesDir, FILE_NAME)
        return if (file.exists()) file.readText() else ""
    }

    @Synchronized
    fun clear(context: Context) {
        val file = File(context.filesDir, FILE_NAME)
        check(!file.exists() || file.delete()) { "无法清空诊断日志" }
    }
}
