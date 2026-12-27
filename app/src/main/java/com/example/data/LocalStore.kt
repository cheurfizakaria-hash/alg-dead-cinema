package com.example.data

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

class LocalStore(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("algdead_store_v1", Context.MODE_PRIVATE)

    companion object {
        private const val KEY_DARK_MODE = "algdead_theme_v1"
        private const val KEY_REGION = "algdead_region_v1"
        private const val KEY_PROFILES = "algdead_profiles_v6"
        private const val KEY_CURRENT_PROFILE = "algdead_current_profile_v6"
        private const val KEY_PROFILE_PREFIX = "algdead_p_"
        private const val KEY_SNAPSHOT = "algdead_snapshot_v5"
        private const val KEY_AR_OVERVIEWS = "algdead_ar_overview_v5"
        private const val KEY_FANART_CACHE = "algdead_fanart_cache_v5"
        private const val KEY_SMART_CACHE = "algdead_smart_30m_v7"
        private const val KEY_RECENT_SEARCHES = "algdead_recent_searches_v1"

        val PROFILE_COLORS = listOf(
            0xFFE50914L,
            0xFFF5C518L,
            0xFF38BDF8L,
            0xFF22C55EL,
            0xFFA78BFAL,
            0xFFFB923CL
        )
    }

    // Default to cinematic dark mode for luxury theater aesthetic
    fun isDarkMode(): Boolean = prefs.getBoolean(KEY_DARK_MODE, true)
    fun setDarkMode(dark: Boolean) {
        prefs.edit().putBoolean(KEY_DARK_MODE, dark).apply()
    }

    fun getRegion(): String = prefs.getString(KEY_REGION, "US") ?: "US"
    fun setRegion(code: String) {
        prefs.edit().putString(KEY_REGION, code).apply()
    }

    fun getProfiles(): List<UserProfile> {
        val raw = prefs.getString(KEY_PROFILES, null) ?: return listOf(UserProfile("default", "Guest", 0xFFE50914L)).also {
            saveProfiles(it)
        }
        return try {
            val arr = JSONArray(raw)
            val out = mutableListOf<UserProfile>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id")
                val name = obj.optString("name")
                val color = obj.optLong("color", PROFILE_COLORS[i % PROFILE_COLORS.size])
                if (id.isNotBlank() && name.isNotBlank()) {
                    out.add(UserProfile(id, name, color))
                }
            }
            if (out.isEmpty()) listOf(UserProfile("default", "Guest", 0xFFE50914L)) else out
        } catch (_: Exception) {
            listOf(UserProfile("default", "Guest", 0xFFE50914L))
        }
    }

    fun saveProfiles(profiles: List<UserProfile>) {
        val arr = JSONArray()
        profiles.forEach { p ->
            arr.put(JSONObject().put("id", p.id).put("name", p.name).put("color", p.colorHex))
        }
        prefs.edit().putString(KEY_PROFILES, arr.toString()).apply()
    }

    fun getCurrentProfileId(): String =
        prefs.getString(KEY_CURRENT_PROFILE, "default") ?: "default"

    fun setCurrentProfileId(id: String) {
        prefs.edit().putString(KEY_CURRENT_PROFILE, id).apply()
    }

    private fun wlKey(profileId: String) = "${KEY_PROFILE_PREFIX}${profileId}_watchlist_v6"
    private fun ratingKey(profileId: String) = "${KEY_PROFILE_PREFIX}${profileId}_ratings_v6"

    fun getWatchlist(profileId: String): Map<String, WatchlistEntry> {
        val raw = prefs.getString(wlKey(profileId), null) ?: return emptyMap()
        return try {
            val obj = JSONObject(raw)
            val map = linkedMapOf<String, WatchlistEntry>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val e = obj.optJSONObject(k) ?: continue
                val id = e.optInt("id", 0)
                if (id <= 0) continue
                val entry = WatchlistEntry(
                    id = id,
                    mediaType = if (e.optString("media_type") == "tv") "tv" else "movie",
                    title = e.optString("title"),
                    originalTitle = e.optString("original_title"),
                    posterPath = e.optString("poster_path").takeIf { it.isNotBlank() && it != "null" },
                    year = e.optString("year")
                )
                map[k] = entry
            }
            map
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun saveWatchlist(profileId: String, items: Map<String, WatchlistEntry>) {
        val root = JSONObject()
        items.forEach { (k, e) ->
            root.put(
                k, JSONObject()
                    .put("id", e.id)
                    .put("media_type", e.mediaType)
                    .put("title", e.title)
                    .put("original_title", e.originalTitle)
                    .put("poster_path", e.posterPath ?: "")
                    .put("year", e.year)
            )
        }
        prefs.edit().putString(wlKey(profileId), root.toString()).apply()
    }

    fun getRatings(profileId: String): Map<String, Int> {
        val raw = prefs.getString(ratingKey(profileId), null) ?: return emptyMap()
        return try {
            val obj = JSONObject(raw)
            val map = linkedMapOf<String, Int>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = obj.optInt(k, 0)
                if (v in 1..10) map[k] = v
            }
            map
        } catch (_: Exception) {
            emptyMap()
        }
    }

    fun saveRatings(profileId: String, ratings: Map<String, Int>) {
        val root = JSONObject()
        ratings.forEach { (k, v) -> root.put(k, v) }
        prefs.edit().putString(ratingKey(profileId), root.toString()).apply()
    }

    fun deleteProfileData(profileId: String) {
        prefs.edit()
            .remove(wlKey(profileId))
            .remove(ratingKey(profileId))
            .apply()
    }

    fun getSnapshot(): HomeSnapshot? {
        val raw = prefs.getString(KEY_SNAPSHOT, null) ?: return null
        return try {
            val obj = JSONObject(raw)
            val ts = obj.optLong("ts", 0L)
            val region = obj.optString("region", "US")
            val known = mutableSetOf<String>()
            obj.optJSONArray("known")?.let { arr ->
                for (i in 0 until arr.length()) known.add(arr.optString(i))
            }
            val top10 = mutableListOf<String>()
            obj.optJSONArray("top10")?.let { arr ->
                for (i in 0 until arr.length()) top10.add(arr.optString(i))
            }
            HomeSnapshot(ts, known, top10, region)
        } catch (_: Exception) {
            null
        }
    }

    fun saveSnapshot(snapshot: HomeSnapshot) {
        val knownArr = JSONArray()
        snapshot.knownKeys.toList().takeLast(2000).forEach { knownArr.put(it) }
        val topArr = JSONArray()
        snapshot.top10Keys.forEach { topArr.put(it) }
        val obj = JSONObject()
            .put("ts", snapshot.ts)
            .put("region", snapshot.region)
            .put("known", knownArr)
            .put("top10", topArr)
        prefs.edit().putString(KEY_SNAPSHOT, obj.toString()).apply()
    }

    fun getArabicOverviewCache(): MutableMap<String, String> {
        val raw = prefs.getString(KEY_AR_OVERVIEWS, null) ?: return mutableMapOf()
        return try {
            val obj = JSONObject(raw)
            val map = mutableMapOf<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                map[k] = obj.optString(k)
            }
            map
        } catch (_: Exception) {
            mutableMapOf()
        }
    }

    fun saveArabicOverviewCache(cache: Map<String, String>) {
        val obj = JSONObject()
        cache.entries.toList().takeLast(400).forEach { (k, v) -> obj.put(k, v) }
        prefs.edit().putString(KEY_AR_OVERVIEWS, obj.toString()).apply()
    }

    fun getRecentSearches(): List<String> {
        val raw = prefs.getString(KEY_RECENT_SEARCHES, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveRecentSearches(items: List<String>) {
        val arr = JSONArray()
        items.distinct().take(8).forEach { arr.put(it) }
        prefs.edit().putString(KEY_RECENT_SEARCHES, arr.toString()).apply()
    }

    fun getSmartCache(): SmartCacheEntry? {
        val raw = prefs.getString(KEY_SMART_CACHE, null) ?: return null
        return try {
            val obj = JSONObject(raw)
            val bucket = obj.optLong("bucket", -1L)
            val profileId = obj.optString("profileId", "")
            val arr = obj.optJSONArray("items") ?: return null
            val list = mutableListOf<MediaItem>()
            for (i in 0 until arr.length()) {
                val it = arr.optJSONObject(i) ?: continue
                list.add(
                    MediaItem(
                        id = it.optInt("id"),
                        mediaType = if (it.optString("media_type") == "tv") "tv" else "movie",
                        title = it.optString("title"),
                        originalTitle = it.optString("original_title"),
                        posterPath = it.optString("poster_path").takeIf { s -> s.isNotBlank() && s != "null" },
                        backdropPath = it.optString("backdrop_path").takeIf { s -> s.isNotBlank() && s != "null" },
                        voteAverage = it.optDouble("vote_average", 0.0),
                        releaseDate = it.optString("release_date"),
                        isSmart = true
                    )
                )
            }
            if (bucket < 0 || list.isEmpty()) null else SmartCacheEntry(bucket, profileId, list)
        } catch (_: Exception) {
            null
        }
    }

    fun saveSmartCache(entry: SmartCacheEntry) {
        val arr = JSONArray()
        entry.items.forEach { it ->
            arr.put(
                JSONObject()
                    .put("id", it.id)
                    .put("media_type", it.mediaType)
                    .put("title", it.title)
                    .put("original_title", it.originalTitle)
                    .put("poster_path", it.posterPath ?: "")
                    .put("backdrop_path", it.backdropPath ?: "")
                    .put("vote_average", it.voteAverage)
                    .put("release_date", it.releaseDate)
            )
        }
        val obj = JSONObject()
            .put("bucket", entry.bucket)
            .put("profileId", entry.profileId)
            .put("ts", System.currentTimeMillis())
            .put("items", arr)
        prefs.edit().putString(KEY_SMART_CACHE, obj.toString()).apply()
    }
}
