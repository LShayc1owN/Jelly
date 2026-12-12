package dev.jelly.toolbox.rules

import android.content.Context
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI

internal object RuleStore {
    private const val RULE_DIR = "rules"
    private const val MAX_DOWNLOAD_BYTES = 1_000_000
    private const val MAX_REDIRECTS = 4

    private fun repository(context: Context) = RuleRepository(
        directory = File(context.filesDir, RULE_DIR),
        builtinJson = {
            runCatching {
                context.assets.open("rules/builtin.json").bufferedReader().use { it.readText() }
            }.getOrNull()
        },
        ownerPackage = context.packageName,
    )

    fun load(context: Context): RuleLoadResult = repository(context).load()

    fun targetPackages(context: Context): ArrayList<String> =
        ArrayList(repository(context).targetPackages())

    fun importRules(context: Context, json: String): Result<ImportResult> =
        repository(context).importRules(json)

    fun export(context: Context): String = repository(context).export()

    fun savePendingRemote(context: Context, json: String): Result<RemoteUpdate> =
        repository(context).savePendingRemote(json)

    fun applyPendingRemote(context: Context): Result<Unit> =
        repository(context).applyPendingRemote()

    fun rollbackRemote(context: Context): Result<Unit> =
        repository(context).rollbackRemote()

    fun rollbackUser(context: Context): Result<Unit> =
        repository(context).rollbackUser()

    fun hasPendingRemote(context: Context): Boolean =
        repository(context).hasPendingRemote()

    fun pendingUpdate(context: Context): RemoteUpdate? = repository(context).pendingUpdate()

    fun hasRemoteBackup(context: Context): Boolean =
        repository(context).hasRemoteBackup()

    fun hasUserBackup(context: Context): Boolean =
        repository(context).hasUserBackup()

    fun remoteRevision(context: Context): String? =
        repository(context).remoteRevision()

    fun fetch(url: String): Result<String> = runCatching {
        download(url)
    }

    private fun download(url: String): String {
        var current = URI(url)
        var redirects = 0
        while (true) {
            require(current.scheme == "https") { "规则源必须使用 HTTPS" }
            val connection = current.toURL().openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 8_000
            connection.readTimeout = 12_000
            connection.requestMethod = "GET"
            connection.setRequestProperty("Accept", "application/json")
            try {
                val status = connection.responseCode
                if (status in 300..399) {
                    val location = connection.getHeaderField("Location")
                        ?: error("规则源重定向缺少地址")
                    current = current.resolve(location)
                    redirects++
                    require(redirects <= MAX_REDIRECTS) { "规则源重定向次数过多" }
                    continue
                }
                require(status in 200..299) { "规则源返回 HTTP $status" }
                return connection.inputStream.use(::readBounded)
            } finally {
                connection.disconnect()
            }
        }
    }

    private fun readBounded(stream: InputStream): String {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val read = stream.read(buffer)
            if (read < 0) break
            require(output.size() + read <= MAX_DOWNLOAD_BYTES) { "规则文件超过 1 MB" }
            output.write(buffer, 0, read)
        }
        return output.toString(Charsets.UTF_8.name())
    }
}
