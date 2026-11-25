package com.example.data

import android.content.Context
import com.example.model.BookmarkItem
import com.example.model.HistoryEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class HistoryBookmarksRepository(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    private val _history = MutableStateFlow(loadHistory())
    val history: StateFlow<List<HistoryEntry>> = _history.asStateFlow()

    private val _bookmarks = MutableStateFlow(loadBookmarks())
    val bookmarks: StateFlow<List<BookmarkItem>> = _bookmarks.asStateFlow()

    fun recordVisit(title: String?, url: String?) {
        val cleanUrl = url?.trim().orEmpty()
        if (!isTrackableWebUrl(cleanUrl)) return
        synchronized(lock) {
            val updated = addHistoryEntry(
                existing = _history.value,
                title = title,
                url = cleanUrl,
            )
            _history.value = updated
            persistHistory(updated)
        }
    }

    fun deleteHistoryEntry(id: String) {
        synchronized(lock) {
            val updated = _history.value.filterNot { it.id == id }
            _history.value = updated
            persistHistory(updated)
        }
    }

    fun clearHistory() {
        synchronized(lock) {
            _history.value = emptyList()
            prefs.edit().remove(KEY_HISTORY_JSON).apply()
        }
    }

    fun isBookmarked(url: String?): Boolean {
        val normalized = normalizeUrl(url) ?: return false
        return _bookmarks.value.any { normalizeUrl(it.url) == normalized }
    }

    /**
     * Toggles bookmark state for [url].
     * @return true if the bookmark was added, false if removed or invalid URL.
     */
    fun toggleBookmark(title: String?, url: String?): Boolean? {
        val cleanUrl = url?.trim().orEmpty()
        if (!isTrackableWebUrl(cleanUrl)) return null
        synchronized(lock) {
            val (updated, added) = toggleBookmarkInList(
                existing = _bookmarks.value,
                title = title,
                url = cleanUrl,
            )
            _bookmarks.value = updated
            persistBookmarks(updated)
            return added
        }
    }

    fun removeBookmark(id: String) {
        synchronized(lock) {
            val updated = _bookmarks.value.filterNot { it.id == id }
            _bookmarks.value = updated
            persistBookmarks(updated)
        }
    }

    private fun loadHistory(): List<HistoryEntry> {
        return runCatching {
            val raw = prefs.getString(KEY_HISTORY_JSON, null) ?: return emptyList()
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val url = obj.optString("url")
                    if (url.isBlank()) continue
                    add(
                        HistoryEntry(
                            id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                            title = obj.optString("title").ifBlank { url },
                            url = url,
                            visitedAtMs = obj.optLong("visitedAtMs", System.currentTimeMillis()),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun persistHistory(items: List<HistoryEntry>) {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("title", item.title)
                    put("url", item.url)
                    put("visitedAtMs", item.visitedAtMs)
                },
            )
        }
        prefs.edit().putString(KEY_HISTORY_JSON, arr.toString()).apply()
    }

    private fun loadBookmarks(): List<BookmarkItem> {
        return runCatching {
            val raw = prefs.getString(KEY_BOOKMARKS_JSON, null) ?: return emptyList()
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val url = obj.optString("url")
                    if (url.isBlank()) continue
                    add(
                        BookmarkItem(
                            id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                            title = obj.optString("title").ifBlank { url },
                            url = url,
                            createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis()),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun persistBookmarks(items: List<BookmarkItem>) {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("title", item.title)
                    put("url", item.url)
                    put("createdAtMs", item.createdAtMs)
                },
            )
        }
        prefs.edit().putString(KEY_BOOKMARKS_JSON, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "super_browser_library_prefs"
        private const val KEY_HISTORY_JSON = "browsing_history_json"
        private const val KEY_BOOKMARKS_JSON = "bookmarks_json"
        const val MAX_HISTORY_ENTRIES = 200

        fun isTrackableWebUrl(url: String?): Boolean {
            val clean = url?.trim().orEmpty()
            return clean.startsWith("http://", ignoreCase = true) ||
                clean.startsWith("https://", ignoreCase = true)
        }

        fun normalizeUrl(url: String?): String? {
            val clean = url?.trim()?.takeIf { isTrackableWebUrl(it) } ?: return null
            return clean.trimEnd('/')
        }

        fun addHistoryEntry(
            existing: List<HistoryEntry>,
            title: String?,
            url: String,
            timestampMs: Long = System.currentTimeMillis(),
        ): List<HistoryEntry> {
            val resolvedTitle = title?.trim()?.takeIf { it.isNotBlank() } ?: url
            val entry = HistoryEntry(
                title = resolvedTitle,
                url = url,
                visitedAtMs = timestampMs,
            )
            // Collapse immediate duplicate at top (e.g. redirect or title update on same URL)
            val filtered = if (existing.firstOrNull()?.url == url) {
                existing.drop(1)
            } else {
                existing
            }
            return (listOf(entry) + filtered).take(MAX_HISTORY_ENTRIES)
        }

        fun toggleBookmarkInList(
            existing: List<BookmarkItem>,
            title: String?,
            url: String,
            timestampMs: Long = System.currentTimeMillis(),
        ): Pair<List<BookmarkItem>, Boolean> {
            val normalizedTarget = normalizeUrl(url) ?: url
            val alreadyExists = existing.any { (normalizeUrl(it.url) ?: it.url) == normalizedTarget }
            return if (alreadyExists) {
                val filtered = existing.filterNot { (normalizeUrl(it.url) ?: it.url) == normalizedTarget }
                filtered to false
            } else {
                val resolvedTitle = title?.trim()?.takeIf { it.isNotBlank() } ?: url
                val created = BookmarkItem(
                    title = resolvedTitle,
                    url = url,
                    createdAtMs = timestampMs,
                )
                (listOf(created) + existing) to true
            }
        }
    }
}
