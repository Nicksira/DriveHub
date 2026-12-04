package com.navutil.drivehub

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

data class BookmarkItem(val name: String, val url: String)
data class PinnedApp(val label: String, val packageName: String)

class DrivePrefs(context: Context) {

    private val sp = context.getSharedPreferences("drivehub_macos_prefs", Context.MODE_PRIVATE)

    var themeMode: String
        get() = sp.getString("theme_mode", "auto") ?: "auto"
        set(v) = sp.edit().putString("theme_mode", v).apply()

    fun isCurrentlyDark(): Boolean = when (themeMode) {
        "dark" -> true
        "light" -> false
        else -> {
            val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            h >= 18 || h < 6
        }
    }

    var dockSizeDp: Int
        get() = sp.getInt("dock_size", 46)
        set(v) = sp.edit().putInt("dock_size", v).apply()

    var wallpaperMode: String
        get() = sp.getString("wallpaper_mode", "silver") ?: "silver"
        set(v) = sp.edit().putString("wallpaper_mode", v).apply()

    var wpFitCenter: Boolean
        get() = sp.getBoolean("wp_fit_center", false)
        set(v) = sp.edit().putBoolean("wp_fit_center", v).apply()

    val hasSavedLocation: Boolean
        get() = sp.getBoolean("has_saved_loc", false)

    val lastLat: Double?
        get() = if (hasSavedLocation) Double.fromBits(sp.getLong("last_lat_bits", 0L)) else null

    val lastLng: Double?
        get() = if (hasSavedLocation) Double.fromBits(sp.getLong("last_lng_bits", 0L)) else null

    val lastAccuracy: Float
        get() = sp.getFloat("last_loc_acc", 15f)

    val lastHeading: Float
        get() = sp.getFloat("last_loc_heading", 0f)

    fun saveLastLocation(lat: Double, lng: Double, accuracy: Float = 15f, heading: Float = 0f) {
        sp.edit()
            .putBoolean("has_saved_loc", true)
            .putLong("last_lat_bits", lat.toRawBits())
            .putLong("last_lng_bits", lng.toRawBits())
            .putFloat("last_loc_acc", accuracy)
            .putFloat("last_loc_heading", heading)
            .apply()
    }

    var hasCustomWinBounds: Boolean
        get() = sp.getBoolean("has_custom_win", false)
        set(v) = sp.edit().putBoolean("has_custom_win", v).apply()

    val winLeft: Int get() = sp.getInt("win_left", 16)
    val winTop: Int get() = sp.getInt("win_top", 42)
    val winWidth: Int get() = sp.getInt("win_w", 900)
    val winHeight: Int get() = sp.getInt("win_h", 560)

    fun saveWindowBounds(left: Int, top: Int, width: Int, height: Int) {
        sp.edit()
            .putBoolean("has_custom_win", true)
            .putInt("win_left", left)
            .putInt("win_top", top)
            .putInt("win_w", width)
            .putInt("win_h", height)
            .apply()
    }

    fun clearWindowBounds() {
        sp.edit().putBoolean("has_custom_win", false).apply()
    }

    var isSplitMode: Boolean
        get() = sp.getBoolean("split_mode", false)
        set(v) = sp.edit().putBoolean("split_mode", v).apply()

    var splitWeightLeft: Float
        get() = sp.getFloat("split_weight_left", 0.5f)
        set(v) = sp.edit().putFloat("split_weight_left", v.coerceIn(0.20f, 0.80f)).apply()

    var lastAppId: String
        get() = sp.getString("last_app_id", "tv") ?: "tv"
        set(v) = sp.edit().putString("last_app_id", v).apply()

    var lastUrl1: String
        get() = sp.getString("last_url_1", "") ?: ""
        set(v) = sp.edit().putString("last_url_1", v).apply()

    var lastUrl2: String
        get() = sp.getString("last_url_2", "") ?: ""
        set(v) = sp.edit().putString("last_url_2", v).apply()

    val overlayX: Int get() = sp.getInt("ov_x", -1)
    val overlayY: Int get() = sp.getInt("ov_y", -1)
    val overlayW: Int get() = sp.getInt("ov_w", -1)
    val overlayH: Int get() = sp.getInt("ov_h", -1)

    fun saveOverlayBounds(x: Int, y: Int, w: Int, h: Int) {
        sp.edit()
            .putInt("ov_x", x)
            .putInt("ov_y", y)
            .putInt("ov_w", w)
            .putInt("ov_h", h)
            .apply()
    }

    var overlaySplitMode: Boolean
        get() = sp.getBoolean("ov_split_mode", false)
        set(v) = sp.edit().putBoolean("ov_split_mode", v).apply()

    var overlaySplitRatio: Float
        get() = sp.getFloat("ov_split_ratio", 0.5f)
        set(v) = sp.edit().putFloat("ov_split_ratio", v.coerceIn(0.20f, 0.80f)).apply()

    fun getBookmarks(): List<BookmarkItem> {
        val raw = sp.getString("custom_bookmarks", "[]") ?: "[]"
        val list = mutableListOf<BookmarkItem>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(BookmarkItem(obj.optString("name"), obj.optString("url")))
            }
        } catch (_: Exception) { }
        return list
    }

    fun addBookmark(name: String, url: String) {
        val cleanUrl = if (url.startsWith("http://") || url.startsWith("https://")) url else "https://$url"
        val list = getBookmarks().toMutableList()
        list.add(BookmarkItem(name.trim(), cleanUrl.trim()))
        saveBookmarks(list)
    }

    fun removeBookmark(index: Int) {
        val list = getBookmarks().toMutableList()
        if (index in list.indices) {
            list.removeAt(index)
            saveBookmarks(list)
        }
    }

    private fun saveBookmarks(list: List<BookmarkItem>) {
        val arr = JSONArray()
        list.forEach { item ->
            arr.put(JSONObject().put("name", item.name).put("url", item.url))
        }
        sp.edit().putString("custom_bookmarks", arr.toString()).apply()
    }

    fun getPinnedApps(): List<PinnedApp> {
        val raw = sp.getString("pinned_apps", "[]") ?: "[]"
        val list = mutableListOf<PinnedApp>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(PinnedApp(obj.optString("label"), obj.optString("pkg")))
            }
        } catch (_: Exception) { }
        return list
    }

    fun isAppPinned(packageName: String): Boolean =
        getPinnedApps().any { it.packageName == packageName }

    fun togglePinnedApp(label: String, packageName: String): Boolean {
        val list = getPinnedApps().toMutableList()
        val existingIdx = list.indexOfFirst { it.packageName == packageName }
        val nowPinned = if (existingIdx >= 0) {
            list.removeAt(existingIdx)
            false
        } else {
            if (list.size >= 5) list.removeAt(0)
            list.add(PinnedApp(label, packageName))
            true
        }
        val arr = JSONArray()
        list.forEach { item ->
            arr.put(JSONObject().put("label", item.label).put("pkg", item.packageName))
        }
        sp.edit().putString("pinned_apps", arr.toString()).apply()
        return nowPinned
    }
}
