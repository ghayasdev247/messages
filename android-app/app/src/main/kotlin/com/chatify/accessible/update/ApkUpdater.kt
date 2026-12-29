package com.chatify.accessible.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

class ApkUpdater(private val context: Context) {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .build()

    private fun resolveUpdatesDir(): File {
        val primary = File(context.filesDir, "updates")
        if (primary.exists() || primary.mkdirs()) return primary
        val fallback = File(context.cacheDir, "updates")
        if (fallback.exists() || fallback.mkdirs()) return fallback
        return context.filesDir
    }

    /**
     * Downloads the APK from [url] into files/updates/ (with cache/updates/ fallback)
     * with automatic retry and ZIP/APK magic-byte validation. Reports progress 0..100.
     */
    suspend fun downloadApk(
        url: String,
        onProgress: (percent: Int) -> Unit
    ): File = withContext(Dispatchers.IO) {
        // Remove stale temp APKs from both filesDir and cacheDir
        listOf(File(context.filesDir, "updates"), File(context.cacheDir, "updates")).forEach { dir ->
            dir.listFiles()?.forEach { old ->
                if (old.name.endsWith(".apk")) runCatching { old.delete() }
            }
        }

        var lastError: Exception? = null
        for (attempt in 1..3) {
            val dir = resolveUpdatesDir()
            val targetFile = File(dir, "am_update_${System.currentTimeMillis()}.apk")
            try {
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "AccessibleMessenger-Android")
                    .header("Accept", "application/octet-stream")
                    .get()
                    .build()

                var downloaded = 0L
                var totalBytes = -1L

                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IllegalStateException("Download failed (HTTP ${response.code})")
                    }
                    val body = response.body ?: throw IllegalStateException("Empty response body")
                    totalBytes = body.contentLength()

                    targetFile.parentFile?.let { parent ->
                        if (!parent.exists()) parent.mkdirs()
                    }
                    body.byteStream().use { input ->
                        FileOutputStream(targetFile).use { output ->
                            val buffer = ByteArray(32 * 1024)
                            var bytesRead: Int
                            var lastPercent = -1

                            while (input.read(buffer).also { bytesRead = it } != -1) {
                                currentCoroutineContext().ensureActive()
                                output.write(buffer, 0, bytesRead)
                                downloaded += bytesRead
                                if (totalBytes > 0) {
                                    val percent = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                    if (percent != lastPercent) {
                                        lastPercent = percent
                                        onProgress(percent)
                                    }
                                }
                            }
                            output.flush()
                            output.fd.sync()
                        }
                    }
                }

                if (!targetFile.exists() || targetFile.length() < 1024L) {
                    throw IllegalStateException("Downloaded APK file is empty (${targetFile.length()} bytes)")
                }
                if (totalBytes > 0 && downloaded < totalBytes) {
                    throw IllegalStateException("Incomplete download ($downloaded / $totalBytes bytes)")
                }
                if (!hasValidZipHeader(targetFile)) {
                    throw IllegalStateException("Downloaded file is not a valid APK")
                }

                onProgress(100)
                return@withContext targetFile
            } catch (e: kotlinx.coroutines.CancellationException) {
                runCatching { targetFile.delete() }
                throw e
            } catch (e: Exception) {
                runCatching { targetFile.delete() }
                lastError = e
                if (attempt < 3) {
                    onProgress(0)
                    delay(1500L)
                }
            }
        }
        throw lastError ?: IllegalStateException("Failed to download APK after 3 attempts")
    }

    private fun hasValidZipHeader(file: File): Boolean {
        return runCatching {
            file.inputStream().use { ins ->
                val header = ByteArray(4)
                val read = ins.read(header)
                read == 4 &&
                    header[0] == 'P'.code.toByte() &&
                    header[1] == 'K'.code.toByte() &&
                    header[2] == 0x03.toByte() &&
                    header[3] == 0x04.toByte()
            }
        }.getOrDefault(false)
    }

    fun canRequestPackageInstalls(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun openInstallUnknownAppsSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }

    fun launchInstaller(apkFile: File): Boolean {
        return runCatching {
            val apkUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
