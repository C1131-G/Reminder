package com.c1131g.reminder

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** A published Crem build on GitHub Releases. */
data class AppRelease(val version: String, val apkUrl: String, val notes: String)

/**
 * Checks the public GitHub repository for a newer signed APK, downloads it to the cache, and hands it
 * to Android's installer. Updates only install over a build signed with the same key.
 */
object AppUpdater {
    private const val LATEST = "https://api.github.com/repos/C1131-G/Reminder/releases/latest"

    suspend fun latest(): AppRelease? = withContext(Dispatchers.IO) {
        val connection = open(LATEST)
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return@withContext null
            parseRelease(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }

    /** Downloads the APK, reporting progress from 0 to 1 when the size is known. */
    suspend fun download(context: Context, release: AppRelease, onProgress: (Float) -> Unit): File =
        withContext(Dispatchers.IO) {
            val folder = File(context.cacheDir, "updates").apply { mkdirs() }
            folder.listFiles()?.forEach { it.delete() }
            val target = File(folder, "crem-${release.version}.apk")
            val connection = open(release.apkUrl)
            try {
                check(connection.responseCode == HttpURLConnection.HTTP_OK) { "Download failed (${connection.responseCode})" }
                val total = connection.contentLengthLong
                connection.inputStream.use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var copied = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            copied += read
                            if (total > 0) onProgress(copied.toFloat() / total)
                        }
                    }
                }
            } finally {
                connection.disconnect()
            }
            target
        }

    /** True when Android will let Crem open the installer; otherwise send the person to allow it. */
    fun canInstall(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

    fun openInstallPermission(context: Context) {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    fun install(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    private fun open(url: String): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 15_000
        readTimeout = 30_000
        instanceFollowRedirects = true
        setRequestProperty("User-Agent", "Crem-Android")
    }
}

private val json = Json { ignoreUnknownKeys = true }

/** Reads GitHub's release JSON; null when it has no APK attached. */
fun parseRelease(body: String): AppRelease? {
    val root = json.parseToJsonElement(body).jsonObject
    val tag = root["tag_name"]?.jsonPrimitive?.content ?: return null
    val apk = root["assets"]?.jsonArray?.map { it.jsonObject }
        ?.firstOrNull { it.text("name")?.endsWith(".apk") == true }
        ?.text("browser_download_url") ?: return null
    return AppRelease(tag.removePrefix("v"), apk, root.text("body").orEmpty().trim())
}

private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content

/** Compares dotted versions number by number, so 1.10 is newer than 1.9. */
fun isNewerVersion(remote: String, current: String): Boolean {
    fun parts(version: String) = version.removePrefix("v").split('.', '-').map { part -> part.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
    val a = parts(remote)
    val b = parts(current)
    for (i in 0 until maxOf(a.size, b.size)) {
        val x = a.getOrElse(i) { 0 }
        val y = b.getOrElse(i) { 0 }
        if (x != y) return x > y
    }
    return false
}
