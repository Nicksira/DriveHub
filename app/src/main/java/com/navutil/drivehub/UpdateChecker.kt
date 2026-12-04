package com.navutil.drivehub

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class ReleaseInfo(
    val tagName: String,
    val title: String,
    val notes: String,
    val downloadUrl: String,
    val remoteVersion: String,
    val hasUpdate: Boolean
)

object UpdateChecker {

    private const val API_URL = "https://api.github.com/repos/Nicksira/DriveHub/releases/latest"
    private const val FALLBACK_APK =
        "https://github.com/Nicksira/DriveHub/releases/latest/download/DriveHub-Sealion7.apk"

    fun checkLatestRelease(currentVersion: String, callback: (Result<ReleaseInfo>) -> Unit) {
        val mainHandler = Handler(Looper.getMainLooper())
        Thread {
            try {
                val conn = (URL(API_URL).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "DriveHub-Android")
                }
                val code = conn.responseCode
                if (code !in 200..299) {
                    throw RuntimeException("HTTP $code")
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(body)
                val tag = json.optString("tag_name", "latest")
                val name = json.optString("name", tag)
                val notes = json.optString("body", "")
                var apkUrl = FALLBACK_APK

                val assets = json.optJSONArray("assets")
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.getJSONObject(i)
                        val dl = asset.optString("browser_download_url", "")
                        if (dl.endsWith(".apk", ignoreCase = true)) {
                            apkUrl = dl
                            break
                        }
                    }
                }

                val remoteVer = extractVersion("$name $tag")
                val localVer = extractVersion(currentVersion)
                val hasNew = compareVersions(remoteVer, localVer) > 0

                val info = ReleaseInfo(
                    tagName = tag,
                    title = name,
                    notes = notes,
                    downloadUrl = apkUrl,
                    remoteVersion = if (remoteVer.isNotEmpty()) remoteVer else tag,
                    hasUpdate = hasNew
                )
                mainHandler.post { callback(Result.success(info)) }
            } catch (e: Exception) {
                mainHandler.post { callback(Result.failure(e)) }
            }
        }.start()
    }

    fun startApkDownload(context: Context, url: String) {
        try {
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val req = DownloadManager.Request(Uri.parse(url)).apply {
                setTitle("DriveHub-Sealion7.apk")
                setDescription("กำลังดาวน์โหลดอัปเดต DriveHub เวอร์ชันล่าสุด")
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "DriveHub-Sealion7.apk")
            }
            dm.enqueue(req)
            Toast.makeText(context, "เริ่มดาวน์โหลด .apk ลงโฟลเดอร์ Downloads แล้ว", Toast.LENGTH_LONG).show()
        } catch (_: Exception) {
            try {
                val i = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(i)
            } catch (e: Exception) {
                Toast.makeText(context, "ไม่สามารถเริ่มดาวน์โหลดได้: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun extractVersion(text: String): String {
        val m = Regex("(\\d+\\.\\d+(?:\\.\\d+)?)").find(text)
        return m?.groupValues?.get(1) ?: ""
    }

    private fun compareVersions(remote: String, local: String): Int {
        if (remote.isEmpty() || local.isEmpty()) return 0
        val rParts = remote.split(".").map { it.toIntOrNull() ?: 0 }
        val lParts = local.split(".").map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(rParts.size, lParts.size)
        for (i in 0 until maxLen) {
            val r = rParts.getOrElse(i) { 0 }
            val l = lParts.getOrElse(i) { 0 }
            if (r != l) return r.compareTo(l)
        }
        return 0
    }
}
