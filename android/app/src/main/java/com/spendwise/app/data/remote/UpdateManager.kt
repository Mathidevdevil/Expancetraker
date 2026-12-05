package com.spendwise.app.data.remote

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import com.spendwise.app.BuildConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.query.Order
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class AppUpdateInfo(
    @SerialName("version_code") val versionCode: Int,
    @SerialName("version_name") val versionName: String,
    @SerialName("apk_url") val apkUrl: String,
    val changelog: String? = null,
    @SerialName("is_mandatory") val isMandatory: Boolean = false,
    val sha256: String? = null
)

sealed class UpdateDownloadState {
    object Idle : UpdateDownloadState()
    data class Downloading(val progress: Float) : UpdateDownloadState()
    object ReadyToInstall : UpdateDownloadState()
    data class Error(val message: String) : UpdateDownloadState()
}

@Singleton
class UpdateManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val supabaseProvider: SupabaseClientProvider
) {
    private val _downloadState = MutableStateFlow<UpdateDownloadState>(UpdateDownloadState.Idle)
    val downloadState = _downloadState.asStateFlow()

    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Checks if a newer version of Spendwise is available.
     * Prioritizes Supabase app_updates table, with automatic GitHub Releases fallback.
     */
    suspend fun checkForUpdate(): AppUpdateInfo? = withContext(Dispatchers.IO) {
        // 1. Try Supabase app_updates table
        if (supabaseProvider.isConfigured) {
            try {
                val client = supabaseProvider.getClient()
                val updates = client.from("app_updates").select {
                    order("version_code", Order.DESCENDING)
                    limit(1)
                }.decodeList<AppUpdateInfo>()

                val latest = updates.firstOrNull()
                if (latest != null && latest.versionCode > BuildConfig.VERSION_CODE) {
                    Log.i("UpdateManager", "Found update in Supabase: v${latest.versionName} (${latest.versionCode})")
                    return@withContext latest
                }
            } catch (e: Exception) {
                Log.w("UpdateManager", "Supabase update check skipped: ${e.message}")
            }
        }

        // 2. Direct GitHub version.json fallback (High reliability, zero database setup needed)
        try {
            val rawUrl = URL("https://raw.githubusercontent.com/Mathidevdevil/Expancetraker/main/version.json")
            val conn = (rawUrl.openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("User-Agent", "Spendwise-Android")
            }
            if (conn.responseCode == 200) {
                val jsonText = conn.inputStream.bufferedReader().use { it.readText() }
                val update = json.decodeFromString<AppUpdateInfo>(jsonText)
                if (update.versionCode > BuildConfig.VERSION_CODE) {
                    Log.i("UpdateManager", "Found update in version.json: v${update.versionName} (${update.versionCode})")
                    return@withContext update
                }
            }
        } catch (e: Exception) {
            Log.w("UpdateManager", "GitHub version.json check skipped: ${e.message}")
        }

        // 3. Fallback to GitHub Releases API
        try {
            val url = URL("https://api.github.com/repos/Mathidevdevil/Expancetraker/releases/latest")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("Accept", "application/vnd.github.v3+json")
                setRequestProperty("User-Agent", "Spendwise-Android")
            }
            if (conn.responseCode == 200) {
                val responseText = conn.inputStream.bufferedReader().use { it.readText() }
                val root = json.parseToJsonElement(responseText).jsonObject
                val tagName = root["tag_name"]?.jsonPrimitive?.content ?: ""
                val body = root["body"]?.jsonPrimitive?.content ?: "Performance enhancements & bug fixes."
                
                // Parse version from tag like "v1.0.1" or "1.0.1"
                val cleanTag = tagName.removePrefix("v").trim()
                val parts = cleanTag.split(".").mapNotNull { it.toIntOrNull() }
                val remoteCode = if (parts.size >= 2) parts[0] * 100 + parts[1] * 10 + (parts.getOrNull(2) ?: 0) else 0

                val assets = root["assets"]?.toString() ?: ""
                val apkAssetUrl = if (assets.contains("browser_download_url")) {
                    val regex = """"browser_download_url":\s*"([^"]+\.apk)"""".toRegex()
                    regex.find(responseText)?.groupValues?.get(1)
                } else null

                if (apkAssetUrl != null && remoteCode > BuildConfig.VERSION_CODE) {
                    Log.i("UpdateManager", "Found update on GitHub Releases: $cleanTag ($remoteCode)")
                    return@withContext AppUpdateInfo(
                        versionCode = remoteCode,
                        versionName = cleanTag,
                        apkUrl = apkAssetUrl,
                        changelog = body,
                        isMandatory = false
                    )
                }
            }
        } catch (e: Exception) {
            Log.w("UpdateManager", "GitHub Releases update check skipped: ${e.message}")
        }

        return@withContext null
    }

    companion object {
        private val allowedInitialOtaHosts = setOf(
            "raw.githubusercontent.com",
            "github.com"
        )

        private val allowedRedirectOtaHosts = setOf(
            "raw.githubusercontent.com",
            "github.com",
            "objects.githubusercontent.com",
            "release-assets.githubusercontent.com"
        )

        internal fun isTrustedOtaUrl(rawUrl: String?, allowCdnRedirectHost: Boolean = false): Boolean {
            if (rawUrl.isNullOrBlank()) return false
            val parsed = runCatching { URL(rawUrl) }.getOrNull() ?: return false
            if (!parsed.protocol.equals("https", ignoreCase = true)) return false
            val host = parsed.host.lowercase()
            val allowedHosts = if (allowCdnRedirectHost) allowedRedirectOtaHosts else allowedInitialOtaHosts
            if (allowedHosts.none { host == it || host.endsWith(".$it") }) return false

            // Scope GitHub URLs strictly to the official Spendwise repository
            if (host == "raw.githubusercontent.com" || host == "github.com") {
                val path = parsed.path ?: ""
                return path.startsWith("/Mathidevdevil/Expancetraker/", ignoreCase = true)
            }
            return true
        }
    }

    internal fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(8192)
            var read: Int
            while (input.read(buf).also { read = it } != -1) {
                digest.update(buf, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    @Suppress("DEPRECATION")
    private fun extractPackageSigningCertDigests(packageInfo: android.content.pm.PackageInfo?): Set<String> {
        if (packageInfo == null) return emptySet()
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            packageInfo.signingInfo?.let { info ->
                if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory
            }
        } else {
            packageInfo.signatures
        } ?: return emptySet()

        return signatures.map { sig ->
            val d = MessageDigest.getInstance("SHA-256").digest(sig.toByteArray())
            d.joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    private fun verifyDownloadedApk(apkFile: File, expectedSha256: String?): String? {
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            return "Downloaded update file is empty."
        }
        val cleanHash = expectedSha256?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        if (cleanHash != null) {
            if (!cleanHash.matches(Regex("^[0-9a-f]{64}$"))) {
                return "Invalid update checksum format."
            }
            val actualHash = sha256Hex(apkFile)
            if (actualHash != cleanHash) {
                return "Update checksum verification failed."
            }
        }

        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }
        val archiveInfo = pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
            ?: return "Downloaded APK archive could not be parsed."
        if (archiveInfo.packageName != context.packageName) {
            return "Downloaded APK package name mismatch."
        }
        val installedInfo = runCatching { pm.getPackageInfo(context.packageName, flags) }.getOrNull()
        val installedCerts = extractPackageSigningCertDigests(installedInfo)
        val archiveCerts = extractPackageSigningCertDigests(archiveInfo)
        if (installedCerts.isNotEmpty() && archiveCerts.isNotEmpty() && archiveCerts.none { it in installedCerts }) {
            return "Update signing certificate does not match installed app."
        }
        return null
    }

    /**
     * Downloads the APK file over HTTPS from the official release repo,
     * verifies SHA-256 & signing certificate, and triggers the installer.
     */
    suspend fun downloadAndInstallApk(apkUrl: String, expectedSha256: String? = null) = withContext(Dispatchers.IO) {
        _downloadState.value = UpdateDownloadState.Downloading(0f)
        var connection: HttpURLConnection? = null
        try {
            if (!isTrustedOtaUrl(apkUrl, allowCdnRedirectHost = false)) {
                _downloadState.value = UpdateDownloadState.Error("Untrusted or non-HTTPS update URL.")
                return@withContext
            }
            var activeConn = (URL(apkUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 30000
                instanceFollowRedirects = false
            }
            connection = activeConn

            // Handle redirect safely, verifying HTTPS and trusted hosts on every hop
            var code = activeConn.responseCode
            var hops = 0
            while ((code == HttpURLConnection.HTTP_MOVED_TEMP || code == HttpURLConnection.HTTP_MOVED_PERM || code == 307 || code == 308) && hops < 4) {
                val newUrl = activeConn.getHeaderField("Location")
                activeConn.disconnect()
                if (!isTrustedOtaUrl(newUrl, allowCdnRedirectHost = true)) {
                    _downloadState.value = UpdateDownloadState.Error("Blocked untrusted redirect URL.")
                    return@withContext
                }
                activeConn = (URL(newUrl).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15000
                    readTimeout = 30000
                    instanceFollowRedirects = false
                }
                connection = activeConn
                code = activeConn.responseCode
                hops++
            }

            if (code != HttpURLConnection.HTTP_OK) {
                _downloadState.value = UpdateDownloadState.Error("Update download failed (HTTP $code).")
                return@withContext
            }

            val maxApkBytes = 100L * 1024L * 1024L
            val fileLength = activeConn.contentLength
            if (fileLength > maxApkBytes) {
                _downloadState.value = UpdateDownloadState.Error("Update file exceeds safe size limit.")
                return@withContext
            }
            val destinationFile = File(context.cacheDir, "spendwise_update.apk")
            if (destinationFile.exists()) destinationFile.delete()

            activeConn.inputStream.use { input ->
                FileOutputStream(destinationFile).use { output ->
                    val data = ByteArray(8192)
                    var total: Long = 0
                    var count: Int
                    while (input.read(data).also { count = it } != -1) {
                        total += count
                        if (total > maxApkBytes) {
                            throw IllegalStateException("Update file exceeded size limit.")
                        }
                        output.write(data, 0, count)
                        if (fileLength > 0) {
                            val progress = total.toFloat() / fileLength.toFloat()
                            _downloadState.value = UpdateDownloadState.Downloading(progress)
                        }
                    }
                }
            }

            val verificationError = verifyDownloadedApk(destinationFile, expectedSha256)
            if (verificationError != null) {
                destinationFile.delete()
                _downloadState.value = UpdateDownloadState.Error(verificationError)
                return@withContext
            }

            _downloadState.value = UpdateDownloadState.ReadyToInstall
            withContext(Dispatchers.Main) {
                launchInstaller(destinationFile)
            }
        } catch (e: Exception) {
            Log.e("UpdateManager", "Failed to download APK: ${e.message}", e)
            _downloadState.value = UpdateDownloadState.Error(e.message ?: "Download failed")
        } finally {
            connection?.disconnect()
        }
    }

    fun launchInstaller(apkFile: File) {
        try {
            // Check Android 8+ unknown app sources permission
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (!context.packageManager.canRequestPackageInstalls()) {
                    val settingsIntent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                        data = Uri.parse("package:${context.packageName}")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(settingsIntent)
                    return
                }
            }

            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )

            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)
        } catch (e: Exception) {
            Log.e("UpdateManager", "Error launching APK installer: ${e.message}", e)
            _downloadState.value = UpdateDownloadState.Error("Could not launch installer: ${e.message}")
        }
    }

    fun resetState() {
        _downloadState.value = UpdateDownloadState.Idle
    }
}
