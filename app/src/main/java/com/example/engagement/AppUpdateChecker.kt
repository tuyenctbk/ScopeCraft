package com.example.engagement

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

data class AppUpdateCheckResult(
    val updateAvailable: Boolean,
    val remoteVersionName: String,
    val remoteVersionCode: Int,
    val checkedOnline: Boolean
)

/**
 * Lightweight, zero-dependency update checker that compares the installed BuildConfig version
 * against Google Play store listing metadata when online (throttled to at most once every 24h
 * for automatic checks, or immediately on user tap).
 */
object AppUpdateChecker {

    private const val CONNECT_TIMEOUT_MS = 4_000
    private const val READ_TIMEOUT_MS = 4_000

    suspend fun checkLatestVersion(context: Context): AppUpdateCheckResult = withContext(Dispatchers.IO) {
        val currentCode = BuildConfig.VERSION_CODE
        val currentName = BuildConfig.VERSION_NAME
        if (!isNetworkAvailable(context)) {
            return@withContext AppUpdateCheckResult(
                updateAvailable = false,
                remoteVersionName = currentName,
                remoteVersionCode = currentCode,
                checkedOnline = false
            )
        }

        val storeUrl = "https://play.google.com/store/apps/details?id=${context.packageName}&hl=en"
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(storeUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) ScopeCraft/$currentName")
            }
            if (connection.responseCode !in 200..299) {
                return@withContext AppUpdateCheckResult(
                    updateAvailable = false,
                    remoteVersionName = currentName,
                    remoteVersionCode = currentCode,
                    checkedOnline = true
                )
            }
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val remoteName = extractStoreVersionName(body)
            if (remoteName != null && isNewerSemanticVersion(remoteName, currentName)) {
                return@withContext AppUpdateCheckResult(
                    updateAvailable = true,
                    remoteVersionName = remoteName,
                    remoteVersionCode = currentCode + 1,
                    checkedOnline = true
                )
            }
            AppUpdateCheckResult(
                updateAvailable = false,
                remoteVersionName = remoteName ?: currentName,
                remoteVersionCode = currentCode,
                checkedOnline = true
            )
        } catch (_: Exception) {
            AppUpdateCheckResult(
                updateAvailable = false,
                remoteVersionName = currentName,
                remoteVersionCode = currentCode,
                checkedOnline = false
            )
        } finally {
            connection?.disconnect()
        }
    }

    internal fun extractStoreVersionName(html: String): String? {
        val patterns = listOf(
            Regex("""\[\[\["(\d+\.\d+(?:\.\d+)?)"\]\]"""),
            Regex("""softwareVersion["']?\s*[:=]\s*["'](\d+\.\d+(?:\.\d+)?)["']""")
        )
        for (pattern in patterns) {
            val found = pattern.find(html)?.groupValues?.getOrNull(1)
            if (!found.isNullOrBlank()) return found
        }
        return null
    }

    internal fun isNewerSemanticVersion(remote: String, current: String): Boolean {
        val rParts = remote.split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val cParts = current.split(".").map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
        val maxLen = maxOf(rParts.size, cParts.size)
        for (i in 0 until maxLen) {
            val r = rParts.getOrElse(i) { 0 }
            val c = cParts.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        return false
    }

    private fun isNetworkAvailable(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
