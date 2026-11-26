package com.example.data

import android.content.Context
import org.json.JSONObject

class PlaybackPositionRepository(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun getSavedPositionMs(videoUrl: String): Long {
        val key = normalizeKey(videoUrl)
        if (key.isEmpty()) return 0L
        val raw = prefs.getString(key, null) ?: return 0L
        return runCatching {
            val obj = JSONObject(raw)
            val posMs = obj.optLong("posMs", 0L)
            val durationMs = obj.optLong("durationMs", 0L)
            if (shouldOfferResume(posMs, durationMs)) posMs else 0L
        }.getOrDefault(0L)
    }

    @Synchronized
    fun savePosition(videoUrl: String, positionMs: Long, durationMs: Long) {
        val key = normalizeKey(videoUrl)
        if (key.isEmpty()) return
        if (!shouldOfferResume(positionMs, durationMs)) {
            if (durationMs > 0L && positionMs >= durationMs - END_MARGIN_MS) {
                prefs.edit().remove(key).apply()
            }
            return
        }
        val payload = JSONObject().apply {
            put("posMs", positionMs)
            put("durationMs", durationMs)
            put("updatedAtMs", System.currentTimeMillis())
        }
        val allEntries = prefs.all
        val editor = prefs.edit().putString(key, payload.toString())
        if (allEntries.size >= MAX_STORED_VIDEOS && !allEntries.containsKey(key)) {
            // Trim oldest entry cleanly
            var oldestKey: String? = null
            var oldestTime = Long.MAX_VALUE
            allEntries.forEach { (k, v) ->
                val ts = runCatching { JSONObject(v as? String ?: "").optLong("updatedAtMs", 0L) }.getOrDefault(0L)
                if (ts < oldestTime) {
                    oldestTime = ts
                    oldestKey = k
                }
            }
            oldestKey?.let { editor.remove(it) }
        }
        editor.apply()
    }

    @Synchronized
    fun clearPosition(videoUrl: String) {
        val key = normalizeKey(videoUrl)
        if (key.isNotEmpty()) {
            prefs.edit().remove(key).apply()
        }
    }

    companion object {
        private const val PREFS_NAME = "super_browser_player_positions"
        private const val MIN_RESUME_MS = 5_000L
        private const val END_MARGIN_MS = 5_000L
        private const val MAX_STORED_VIDEOS = 100

        fun normalizeKey(videoUrl: String?): String {
            return videoUrl?.trim().orEmpty()
        }

        fun shouldOfferResume(positionMs: Long, durationMs: Long): Boolean {
            if (positionMs < MIN_RESUME_MS) return false
            if (durationMs > 0L && positionMs >= durationMs - END_MARGIN_MS) return false
            return true
        }
    }
}
