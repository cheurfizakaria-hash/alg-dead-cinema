package com.example.data

import com.example.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

enum class SearchSource {
    LOCAL_CACHE,
    SHARED_CLOUD_EXACT,
    SHARED_CLOUD_CATALOG,
    LIVE_API
}

data class SearchResponse(
    val items: List<MediaItem>,
    val source: SearchSource
)

class MediaRepository(
    private val localStore: LocalStore,
    private val localCache: LocalCacheRepository? = null,
    private val cloudCache: CloudCacheRepository? = null,
    private val currentUserIdProvider: () -> String? = { null },
    private val cacheScope: CoroutineScope? = null,
    private val onCacheHit: (() -> Unit)? = null,
    private val onSharedCacheHit: (() -> Unit)? = null,
    private val onCloudCacheUpdated: (() -> Unit)? = null,
    private val onSharedCatalogUpdated: (() -> Unit)? = null,
    private val onFallbackUsed: ((isQuotaExceeded: Boolean, fromCloud: Boolean) -> Unit)? = null,
    private val onLiveApiRecovered: (() -> Unit)? = null
) {

    // Exact API keys injected via BuildConfig from .env / .env.example
    private val tmdbApiKey: String get() = BuildConfig.TMDB_API_KEY
    private val fanartApiKey: String get() = BuildConfig.FANART_API_KEY

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val arOverviewCache = ConcurrentHashMap<String, String>().apply {
        putAll(localStore.getArabicOverviewCache())
    }
    private val fanartCache = ConcurrentHashMap<String, FanartAssets>()
    private val archivedSessionKeys = ConcurrentHashMap.newKeySet<String>()
    private val quotaHitRecently = AtomicBoolean(false)
    // Per-API-source automatic cooldown map ("tmdb", "fanart") so exhausted keys stop being hammered
    private val apiCooldownUntilMs = ConcurrentHashMap<String, Long>()

    companion object {
        // 10 years: already-fetched movies, Arabic overviews, external IDs & Fanart never burn API quota again
        const val PERMANENT_ARCHIVE_TTL_MS = 3650L * 86_400_000L
        const val SEARCH_ARCHIVE_TTL_MS = 3650L * 86_400_000L
        private const val RATE_LIMIT_COOLDOWN_MS = 5L * 60_000L // 5 min pause after HTTP 429
        private const val AUTH_QUOTA_COOLDOWN_MS = 15L * 60_000L // 15 min pause after HTTP 401/403
        private const val OUTAGE_COOLDOWN_MS = 60_000L // 1 min pause after HTTP 503 / network outage
    }

    private fun cooldownBucketFor(source: String): String =
        if (source == "fanart") "fanart" else "tmdb"

    private fun isApiInCooldown(source: String, now: Long = System.currentTimeMillis()): Boolean {
        val until = apiCooldownUntilMs[cooldownBucketFor(source)] ?: return false
        return now < until
    }

    private fun tripApiCooldown(source: String, durationMs: Long, isQuota: Boolean) {
        val bucket = cooldownBucketFor(source)
        apiCooldownUntilMs[bucket] = System.currentTimeMillis() + durationMs
        if (isQuota) quotaHitRecently.set(true)
    }

    private fun clearApiCooldown(source: String) {
        apiCooldownUntilMs.remove(cooldownBucketFor(source))
    }

    private fun encUrl(value: String): String = URLEncoder.encode(value, "UTF-8")

    private suspend fun getJson(
        url: String,
        cacheKey: String? = null,
        source: String = "tmdb",
        endpointLabel: String = "",
        ttlMs: Long = 12L * 3600_000L,
        forceRefresh: Boolean = false
    ): JSONObject? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val inCooldown = !forceRefresh && isApiInCooldown(source, now)
        val isPermanentKey = ttlMs >= SEARCH_ARCHIVE_TTL_MS

        // 1. STRICT CACHE-FIRST: serve immediately from persistent Room storage without touching API keys
        val localEntry = if (localCache != null && !cacheKey.isNullOrBlank()) {
            localCache.get(cacheKey, source)
        } else null

        if (!forceRefresh && localEntry != null && (now < localEntry.expiresAtMs || inCooldown || isPermanentKey)) {
            val cachedJson = runCatching { JSONObject(localEntry.payload) }.getOrNull()
            if (cachedJson != null) {
                onCacheHit?.invoke()
                if (inCooldown && now >= localEntry.expiresAtMs) {
                    onFallbackUsed?.invoke(quotaHitRecently.get(), false)
                }
                return@withContext cachedJson
            }
        }

        // 1B. SHARED CLOUD VAULT: check cross-user /shared_cache BEFORE calling API!
        val sharedRepo = cloudCache
        val activeUid = currentUserIdProvider()
        var staleSharedPayload: String? = null
        if (!forceRefresh && sharedRepo != null && !activeUid.isNullOrBlank() && !cacheKey.isNullOrBlank()) {
            val sharedHit = sharedRepo.getSharedCache(activeUid, cacheKey, source, incrementHit = true)
            if (sharedHit != null) {
                val parsedShared = runCatching { JSONObject(sharedHit.payload) }.getOrNull()
                if (parsedShared != null) {
                    if (now < sharedHit.expiresAtMs || inCooldown || isPermanentKey) {
                        // Backfill local Room cache for instant zero-key reuse next time
                        localCache?.put(
                            rawKey = cacheKey,
                            source = source,
                            endpoint = endpointLabel.ifBlank { cacheKey },
                            payload = sharedHit.payload,
                            ttlMs = (sharedHit.expiresAtMs - now).coerceAtLeast(3600_000L)
                        )
                        onSharedCacheHit?.invoke()
                        if (inCooldown && now >= sharedHit.expiresAtMs) {
                            onFallbackUsed?.invoke(quotaHitRecently.get(), true)
                        }
                        return@withContext parsedShared
                    } else {
                        staleSharedPayload = sharedHit.payload
                    }
                }
            }
        }

        // 1C. AUTOMATIC COOLDOWN BYPASS: if this API key is exhausted/rate-limited, never hammer it —
        // go straight to any stale Local / Cloud Vault entry!
        var isQuotaExceeded = inCooldown
        var liveBody: String? = null
        if (!inCooldown) {
            liveBody = try {
                val req = Request.Builder()
                    .url(url)
                    .header("Accept", "application/json")
                    .build()
                client.newCall(req).execute().use { res ->
                    when (res.code) {
                        429 -> {
                            isQuotaExceeded = true
                            tripApiCooldown(source, RATE_LIMIT_COOLDOWN_MS, isQuota = true)
                            null
                        }
                        401, 403 -> {
                            // Expired, invalid, or suspended API key -> auto-switch to Cloud Vault
                            isQuotaExceeded = true
                            tripApiCooldown(source, AUTH_QUOTA_COOLDOWN_MS, isQuota = true)
                            null
                        }
                        503, 502, 504 -> {
                            tripApiCooldown(source, OUTAGE_COOLDOWN_MS, isQuota = false)
                            null
                        }
                        in 200..299 -> res.body?.string()
                        else -> null
                    }
                }
            } catch (_: Exception) {
                null
            }
        }

        if (!liveBody.isNullOrBlank()) {
            val parsed = runCatching { JSONObject(liveBody) }.getOrNull()
            if (parsed != null) {
                clearApiCooldown(source)
                if (quotaHitRecently.getAndSet(false)) {
                    onLiveApiRecovered?.invoke()
                }
                // Persist locally in Room immediately so future loads are instant & zero-key
                if (localCache != null && !cacheKey.isNullOrBlank()) {
                    localCache.put(
                        rawKey = cacheKey,
                        source = source,
                        endpoint = endpointLabel.ifBlank { cacheKey },
                        payload = liveBody,
                        ttlMs = ttlMs
                    )
                }
                // Write-through to SHARED Firestore cloud vault so every other user reuses it with 0 API calls
                val repo = cloudCache
                val uid = currentUserIdProvider()
                val scope = cacheScope
                if (repo != null && !uid.isNullOrBlank() && scope != null && !cacheKey.isNullOrBlank()) {
                    scope.launch(Dispatchers.IO) {
                        val res = repo.saveSharedCache(
                            userId = uid,
                            rawKey = cacheKey,
                            source = source,
                            endpoint = endpointLabel.ifBlank { cacheKey },
                            payload = liveBody,
                            ttlMs = ttlMs
                        )
                        if (res.isSuccess) {
                            onCloudCacheUpdated?.invoke()
                        }
                    }
                }
                return@withContext parsed
            }
        }

        // 3. Automatic fallback when API key runs out / offline: use Room cache first
        if (localEntry != null) {
            val staleParsed = runCatching { JSONObject(localEntry.payload) }.getOrNull()
            if (staleParsed != null) {
                onFallbackUsed?.invoke(isQuotaExceeded, false)
                return@withContext staleParsed
            }
        }

        // 4. Secondary automatic fallback: Shared Cloud Vault (covers forceRefresh failures & expired keys)
        if (staleSharedPayload != null) {
            val parsed = runCatching { JSONObject(staleSharedPayload) }.getOrNull()
            if (parsed != null) {
                localCache?.put(
                    rawKey = cacheKey!!,
                    source = source,
                    endpoint = endpointLabel.ifBlank { cacheKey },
                    payload = staleSharedPayload,
                    ttlMs = 3600_000L
                )
                onFallbackUsed?.invoke(isQuotaExceeded, true)
                return@withContext parsed
            }
        }
        if (forceRefresh && sharedRepo != null && !activeUid.isNullOrBlank() && !cacheKey.isNullOrBlank()) {
            val cloudFallback = sharedRepo.getSharedCache(activeUid, cacheKey, source, incrementHit = true)
            if (cloudFallback != null) {
                val parsed = runCatching { JSONObject(cloudFallback.payload) }.getOrNull()
                if (parsed != null) {
                    localCache?.put(
                        rawKey = cacheKey,
                        source = source,
                        endpoint = endpointLabel.ifBlank { cacheKey },
                        payload = cloudFallback.payload,
                        ttlMs = 3600_000L
                    )
                    onFallbackUsed?.invoke(isQuotaExceeded, true)
                    return@withContext parsed
                }
            }
        }

        // 5. Legacy per-user cloud fallback (for entries saved before shared vault)
        if (sharedRepo != null && !activeUid.isNullOrBlank() && !cacheKey.isNullOrBlank()) {
            val cached = sharedRepo.getApiCache(activeUid, cacheKey, source)
            if (!cached.isNullOrBlank()) {
                val parsed = runCatching { JSONObject(cached) }.getOrNull()
                if (parsed != null) {
                    localCache?.put(
                        rawKey = cacheKey,
                        source = source,
                        endpoint = endpointLabel.ifBlank { cacheKey },
                        payload = cached,
                        ttlMs = ttlMs
                    )
                    onFallbackUsed?.invoke(isQuotaExceeded, true)
                    return@withContext parsed
                }
            }
        }
        null
    }

    private fun resolveTmdbTtl(path: String, params: String, lang: String): Long = when {
        lang == "ar" -> PERMANENT_ARCHIVE_TTL_MS // Arabic overviews archived permanently
        path.endsWith("/external_ids") -> PERMANENT_ARCHIVE_TTL_MS // TVDB/IMDB IDs are immutable
        path.startsWith("/movie/") && path.drop(7).all(Char::isDigit) -> PERMANENT_ARCHIVE_TTL_MS // Movie details archived permanently
        path.startsWith("/tv/") && path.drop(4).all(Char::isDigit) -> PERMANENT_ARCHIVE_TTL_MS // TV details archived permanently
        path.startsWith("/search/") -> SEARCH_ARCHIVE_TTL_MS // Search snapshots archived for 1 year
        path.startsWith("/watch/providers") -> 14L * 86_400_000L // Streaming providers list
        path == "/movie/top_rated" || path == "/tv/top_rated" -> 30L * 86_400_000L
        path == "/discover/movie" && params.contains("revenue.desc") -> 30L * 86_400_000L
        path == "/discover/tv" && params.contains("vote_average.desc") -> 30L * 86_400_000L
        else -> 6L * 3600_000L // Dynamic lists (trending, now_playing, upcoming, popular)
    }

    // Exact TMDB fetcher matching original JS function tmdb(path, params, lang)
    suspend fun tmdb(
        path: String,
        params: String = "",
        lang: String = "en-US",
        cacheKeyOverride: String? = null,
        forceRefresh: Boolean = false
    ): JSONObject? {
        val url = "${ApiEndpoints.TMDB_BASE}$path?api_key=${encUrl(tmdbApiKey)}&language=${encUrl(lang)}$params"
        val cacheKey = cacheKeyOverride ?: "tmdb|${lang}|$path|$params"
        val endpointLabel = "$path?language=$lang$params"
        val source = when {
            path.startsWith("/search/") -> "search"
            path.startsWith("/watch/providers") -> "providers"
            path.startsWith("/trending") || path == "/movie/popular" || path == "/movie/now_playing" ||
                path == "/movie/top_rated" || path == "/movie/upcoming" || path == "/tv/popular" ||
                path == "/tv/top_rated" -> "home"
            else -> "tmdb"
        }
        val ttlMs = resolveTmdbTtl(path, params, lang)
        return getJson(
            url = url,
            cacheKey = cacheKey,
            source = source,
            endpointLabel = endpointLabel,
            ttlMs = ttlMs,
            forceRefresh = forceRefresh
        )
    }

    suspend fun safeTmdbResults(
        path: String,
        params: String = "",
        forcedMediaType: String? = null,
        cacheKeyOverride: String? = null,
        forceRefresh: Boolean = false
    ): List<MediaItem> {
        val json = tmdb(path, params, "en-US", cacheKeyOverride, forceRefresh) ?: return emptyList()
        val arr = json.optJSONArray("results") ?: return emptyList()
        return parseMediaList(arr, forcedMediaType)
    }

    private fun parseMediaList(arr: JSONArray, forcedMediaType: String? = null): List<MediaItem> {
        val out = mutableListOf<MediaItem>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val rawType = obj.optString("media_type").takeIf { it.isNotBlank() }
            val mt = forcedMediaType ?: when (rawType) {
                "tv" -> "tv"
                "movie" -> "movie"
                else -> if (obj.has("first_air_date") && !obj.has("release_date")) "tv" else "movie"
            }
            if (forcedMediaType == null && rawType != null && rawType != "movie" && rawType != "tv") continue
            val id = obj.optInt("id", 0)
            if (id <= 0) continue
            val title = (obj.optString("title").ifBlank { obj.optString("name") }).take(200)
            val original = (obj.optString("original_title").ifBlank { obj.optString("original_name") }).take(200)
            val date = obj.optString("release_date").ifBlank { obj.optString("first_air_date") }
            out.add(
                MediaItem(
                    id = id,
                    mediaType = mt,
                    title = title.ifBlank { "Untitled" },
                    originalTitle = original,
                    posterPath = safeImgPath(obj.optString("poster_path").takeIf { it != "null" }),
                    backdropPath = safeImgPath(obj.optString("backdrop_path").takeIf { it != "null" }),
                    voteAverage = obj.optDouble("vote_average", 0.0).takeIf { !it.isNaN() } ?: 0.0,
                    voteCount = obj.optInt("vote_count", 0),
                    releaseDate = date,
                    overview = obj.optString("overview"),
                    originalLanguage = obj.optString("original_language"),
                    popularity = obj.optDouble("popularity", 0.0).takeIf { !it.isNaN() } ?: 0.0
                )
            )
        }
        return out
    }

    // Exact fetchArabicOverview preserved + writes Arabic overview into shared catalog
    suspend fun fetchArabicOverview(mediaType: String, id: Int, fallback: String = ""): String {
        val mt = if (mediaType == "tv") "tv" else "movie"
        val key = "${mt}_$id"
        arOverviewCache[key]?.let { if (it.isNotBlank()) return it }
        val json = tmdb("/$mt/$id", "", "ar")
        val ar = json?.optString("overview")?.trim().orEmpty()
        if (ar.isNotBlank()) {
            arOverviewCache[key] = ar
            localStore.saveArabicOverviewCache(arOverviewCache)
            return ar
        }
        return fallback
    }

    // Exact Fanart.tv logo/backdrop/clearart fetcher preserved
    suspend fun fetchFanart(
        mediaType: String,
        tmdbId: Int,
        imdbId: String? = null,
        tvdbId: Int? = null,
        origLang: String = ""
    ): FanartAssets? {
        val mt = if (mediaType == "tv") "tv" else "movie"
        val langKey = origLang.lowercase(Locale.ROOT)
        val cacheKey = "${mt}_${tmdbId}_$langKey"
        fanartCache[cacheKey]?.let { return it }

        val endpoint = if (mt == "movie") {
            val id = if (tmdbId > 0) tmdbId.toString() else imdbId ?: return null
            "${ApiEndpoints.FANART_BASE}/movies/${encUrl(id)}?api_key=${encUrl(fanartApiKey)}"
        } else {
            val tvId = tvdbId?.takeIf { it > 0 } ?: return null
            "${ApiEndpoints.FANART_BASE}/tv/$tvId?api_key=${encUrl(fanartApiKey)}"
        }

        val fanartEndpointLabel = if (mt == "movie") {
            "/movies/${if (tmdbId > 0) tmdbId else imdbId}"
        } else {
            "/tv/$tvdbId"
        }
        val data = getJson(
            url = endpoint,
            cacheKey = "fanart|$mt|$tmdbId|${imdbId.orEmpty()}|${tvdbId ?: 0}",
            source = "fanart",
            endpointLabel = fanartEndpointLabel,
            ttlMs = PERMANENT_ARCHIVE_TTL_MS
        ) ?: return null
        val bgList = if (mt == "movie") data.optJSONArray("moviebackground") else data.optJSONArray("showbackground")
        val posterList = if (mt == "movie") data.optJSONArray("movieposter") else data.optJSONArray("tvposter")
        val logoList = if (mt == "movie") {
            data.optJSONArray("hdmovielogo") ?: data.optJSONArray("movielogo")
        } else {
            data.optJSONArray("hdtvlogo") ?: data.optJSONArray("clearlogo")
        }
        val clearartList = if (mt == "movie") {
            data.optJSONArray("hdmovieclearart") ?: data.optJSONArray("movieart")
        } else {
            data.optJSONArray("hdclearart") ?: data.optJSONArray("clearart")
        }

        val backs = pickFanartAll(bgList, origLang).take(8)
        val posters = pickFanartAll(posterList, origLang).take(6)
        val result = FanartAssets(
            backdrop = backs.firstOrNull(),
            backdrops = backs,
            poster = posters.firstOrNull(),
            posters = posters,
            logo = pickFanartAll(logoList, origLang).firstOrNull(),
            clearart = pickFanartAll(clearartList, origLang).firstOrNull()
        )
        fanartCache[cacheKey] = result
        return result
    }

    suspend fun fetchTvdbId(tvId: Int): Int? {
        val ext = tmdb("/tv/$tvId/external_ids") ?: return null
        val id = ext.optInt("tvdb_id", 0)
        return id.takeIf { it > 0 }
    }

    private fun pickFanartAll(arr: JSONArray?, origLang: String): List<String> {
        if (arr == null || arr.length() == 0) return emptyList()
        data class Candidate(val url: String, val langScore: Int, val likes: Int)
        val targetOrig = origLang.lowercase(Locale.ROOT)
        val valid = mutableListOf<Candidate>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val safe = safeFanartUrl(obj.optString("url")) ?: continue
            val l = obj.optString("lang").lowercase(Locale.ROOT)
            val lScore = when {
                l == "en" -> 5
                targetOrig.isNotBlank() && l == targetOrig -> 4
                l == "00" || l.isEmpty() -> 3
                l == "ar" -> 0
                else -> 1
            }
            valid.add(Candidate(safe, lScore, obj.optInt("likes", 0)))
        }
        return valid
            .sortedWith(compareByDescending<Candidate> { it.langScore }.thenByDescending { it.likes })
            .map { it.url }
            .distinct()
    }

    // Exact fetchAllData() preserving all 11 parallel TMDB endpoints with Cache-First & incremental delta modes
    suspend fun fetchAllHomeData(
        regionCode: String,
        deltaOnly: Boolean = false,
        forceRefresh: Boolean = false
    ): HomeData = coroutineScope {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val today = sdf.format(Date())
        val future = sdf.format(Date(System.currentTimeMillis() + 120L * 86_400_000L))
        val region = encUrl(regionCode)

        // In deltaOnly mode, only refresh dynamic endpoints when the TMDB API key is healthy;
        // if in quota cooldown, automatically stay on Local/Cloud Vault!
        val tmdbCooling = isApiInCooldown("tmdb")
        val refreshDynamic = (forceRefresh || deltaOnly) && !tmdbCooling
        val refreshStatic = forceRefresh && !tmdbCooling

        val trendDef = async { safeTmdbResults("/trending/all/day", forceRefresh = refreshDynamic) }
        val popDef = async { safeTmdbResults("/movie/popular", forcedMediaType = "movie", forceRefresh = refreshStatic) }
        val npDef = async { safeTmdbResults("/movie/now_playing", forcedMediaType = "movie", forceRefresh = refreshDynamic) }
        val trDef = async { safeTmdbResults("/movie/top_rated", forcedMediaType = "movie", forceRefresh = refreshStatic) }
        val ptvDef = async { safeTmdbResults("/tv/popular", forcedMediaType = "tv", forceRefresh = refreshStatic) }
        val aniDef = async { safeTmdbResults("/discover/tv", "&with_genres=16&sort_by=popularity.desc", forcedMediaType = "tv", forceRefresh = refreshStatic) }
        val topTvDef = async { safeTmdbResults("/tv/top_rated", forcedMediaType = "tv", forceRefresh = refreshStatic) }
        val topAnimeDef = async {
            safeTmdbResults(
                "/discover/tv",
                "&with_genres=16&with_origin_country=JP&sort_by=vote_average.desc&vote_count.gte=200",
                forcedMediaType = "tv",
                forceRefresh = refreshStatic
            )
        }
        val up1Def = async { safeTmdbResults("/movie/upcoming", "&region=$region&page=1", forcedMediaType = "movie", forceRefresh = refreshDynamic) }
        val up2Def = async {
            safeTmdbResults(
                "/discover/movie",
                "&primary_release_date.gte=$today&primary_release_date.lte=$future&sort_by=popularity.desc&with_release_type=2%7C3&vote_count.gte=3&page=1",
                forcedMediaType = "movie",
                cacheKeyOverride = "tmdb|en-US|/discover/movie|upcoming_window",
                forceRefresh = refreshDynamic
            )
        }
        val boxDef = async {
            safeTmdbResults(
                "/discover/movie",
                "&sort_by=revenue.desc&vote_count.gte=500&page=1",
                forcedMediaType = "movie",
                forceRefresh = refreshStatic
            )
        }

        val combinedUpcoming = up1Def.await() + up2Def.await()
        val upMap = linkedMapOf<Int, MediaItem>()
        combinedUpcoming.forEach { it ->
            if (it.releaseDate.isNotBlank() && it.releaseDate >= today && !upMap.containsKey(it.id)) {
                upMap[it.id] = it.copy(isUpcoming = true)
            }
        }
        // Fallback when serving older cached upcoming movies so hero stays populated
        if (upMap.isEmpty()) {
            combinedUpcoming.forEach { it ->
                if (!upMap.containsKey(it.id)) upMap[it.id] = it.copy(isUpcoming = true)
            }
        }
        val upcoming = upMap.values.sortedByDescending { it.popularity }.take(14)

        HomeData(
            trending = trendDef.await().filter { it.mediaType == "movie" || it.mediaType == "tv" }.take(14),
            top10 = popDef.await().take(10),
            nowPlaying = npDef.await().take(14),
            topRated = trDef.await().take(14),
            topBoxOffice = boxDef.await().take(14),
            popularTv = ptvDef.await().take(14),
            anime = aniDef.await().take(14),
            topTv = topTvDef.await().take(14),
            topAnime = topAnimeDef.await().take(14),
            upcoming = upcoming
        )
    }

    // Exact loadProviders() merging movie & tv provider IDs with canonical matching
    suspend fun loadProviders(regionCode: String): List<PlatformProvider> = coroutineScope {
        val region = encUrl(regionCode)
        val mDef = async { tmdb("/watch/providers/movie", "&watch_region=$region", "en-US") }
        val tDef = async { tmdb("/watch/providers/tv", "&watch_region=$region", "en-US") }

        data class ProviderEntry(val id: Int, val prio: Int, val score: Int, val logo: String?)
        data class Merged(var movie: ProviderEntry? = null, var tv: ProviderEntry? = null)

        val merged = linkedMapOf<String, Merged>()

        fun collect(arr: JSONArray?, isMovie: Boolean) {
            if (arr == null) return
            for (i in 0 until arr.length()) {
                val p = arr.optJSONObject(i) ?: continue
                val pid = p.optInt("provider_id", 0)
                if (pid <= 0) continue
                val match = matchPlatformName(p.optString("provider_name")) ?: continue
                val prio = p.optInt("display_priority", 100)
                val logo = safeImgPath(p.optString("logo_path").takeIf { it != "null" })
                val entry = merged.getOrPut(match.canon) { Merged() }
                val cur = if (isMovie) entry.movie else entry.tv
                if (cur == null || match.score > cur.score || (match.score == cur.score && prio < cur.prio)) {
                    val next = ProviderEntry(pid, prio, match.score, logo ?: cur?.logo)
                    if (isMovie) entry.movie = next else entry.tv = next
                }
            }
        }

        collect(mDef.await()?.optJSONArray("results"), true)
        collect(tDef.await()?.optJSONArray("results"), false)

        merged.mapNotNull { (canon, entry) ->
            val mId = entry.movie?.id
            val tId = entry.tv?.id
            if (mId == null && tId == null) return@mapNotNull null
            val primaryLogo = entry.movie?.logo ?: entry.tv?.logo
            PlatformProvider(
                providerName = canon,
                movieId = mId,
                tvId = tId,
                logoPath = primaryLogo,
                displayPriority = minOf(entry.movie?.prio ?: 999, entry.tv?.prio ?: 999)
            )
        }.sortedBy { p ->
            val idx = PLATFORM_DISPLAY_ORDER.indexOf(p.providerName)
            if (idx >= 0) idx else 999 + p.displayPriority
        }
    }

    // Exact loadPlatformContent() using separate movieId / tvId & flatrate only
    suspend fun loadPlatformContent(
        provider: PlatformProvider,
        regionCode: String,
        mode: PlatformMode,
        page: Int
    ): Pair<List<MediaItem>, Boolean> = coroutineScope {
        val safePage = page.coerceIn(1, 50)
        val region = encUrl(regionCode)
        val sortBy = if (mode == PlatformMode.TOP) "vote_average.desc" else "popularity.desc"
        val voteParam = if (mode == PlatformMode.TOP) "&vote_count.gte=200" else ""
        val baseCommon = "&watch_region=$region&with_watch_monetization_types=flatrate&include_adult=false"
        val badge = PlatformBadge(provider.providerName, providerLogoUrl(provider.logoPath))

        val rawResults = when (mode) {
            PlatformMode.TV -> {
                val tvId = provider.tvId ?: return@coroutineScope emptyList<MediaItem>() to false
                safeTmdbResults("/discover/tv", "&with_watch_providers=$tvId$baseCommon&sort_by=$sortBy$voteParam&page=$safePage", "tv")
            }
            PlatformMode.MOVIES, PlatformMode.TOP -> {
                val mId = provider.movieId ?: return@coroutineScope emptyList<MediaItem>() to false
                safeTmdbResults("/discover/movie", "&with_watch_providers=$mId$baseCommon&sort_by=$sortBy$voteParam&page=$safePage", "movie")
            }
            PlatformMode.ALL -> {
                val mDef = async {
                    provider.movieId?.let {
                        safeTmdbResults("/discover/movie", "&with_watch_providers=$it$baseCommon&sort_by=popularity.desc&page=$safePage", "movie")
                    } ?: emptyList()
                }
                val tDef = async {
                    provider.tvId?.let {
                        safeTmdbResults("/discover/tv", "&with_watch_providers=$it$baseCommon&sort_by=popularity.desc&page=$safePage", "tv")
                    } ?: emptyList()
                }
                (mDef.await() + tDef.await()).sortedByDescending { it.popularity }
            }
        }

        val filtered = rawResults
            .filter { it.posterPath != null || it.backdropPath != null }
            .map { it.copy(platformBadge = badge) }
        val hasMore = rawResults.size >= 20 && safePage < 50
        filtered to hasMore
    }

    // Smart 3-tier multi-search: Local Room -> Shared Cloud Exact -> Shared Cloud Catalog -> Local Catalog -> Live TMDB API (only when allowLiveApi == true)
    suspend fun searchMultiSmart(
        query: String,
        forceLiveApi: Boolean = false,
        allowLiveApi: Boolean = true
    ): SearchResponse = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext SearchResponse(emptyList(), SearchSource.LOCAL_CACHE)
        val normalized = CloudCacheRepository.normalizeSearchText(trimmed).ifBlank { trimmed.lowercase(Locale.ROOT) }
        val normalizedKey = "search|multi|$normalized"
        val now = System.currentTimeMillis()
        val repo = cloudCache
        val uid = currentUserIdProvider()

        if (!forceLiveApi) {
            // Tier 1: Local Room cache (normalized key so Spider-Man == spider man — ZERO API calls!)
            val localEntry = localCache?.get(normalizedKey, "search")
            if (localEntry != null) {
                val json = runCatching { JSONObject(localEntry.payload) }.getOrNull()
                val arr = json?.optJSONArray("results")
                if (arr != null) {
                    val items = parseMediaList(arr).filter { it.mediaType == "movie" || it.mediaType == "tv" }
                    if (items.isNotEmpty()) {
                        onCacheHit?.invoke()
                        return@withContext SearchResponse(items, SearchSource.LOCAL_CACHE)
                    }
                }
            }

            // Tier 2: Shared Cloud Cache exact normalized query hit (0 API calls across ALL users!)
            if (repo != null && !uid.isNullOrBlank()) {
                val sharedExact = repo.getSharedCache(uid, normalizedKey, "search", incrementHit = true)
                if (sharedExact != null) {
                    val json = runCatching { JSONObject(sharedExact.payload) }.getOrNull()
                    val arr = json?.optJSONArray("results")
                    if (arr != null) {
                        val items = parseMediaList(arr).filter { it.mediaType == "movie" || it.mediaType == "tv" }
                        if (items.isNotEmpty()) {
                            localCache?.put(
                                rawKey = normalizedKey,
                                source = "search",
                                endpoint = "/search/multi?q=$normalized",
                                payload = sharedExact.payload,
                                ttlMs = (sharedExact.expiresAtMs - now).coerceAtLeast(SEARCH_ARCHIVE_TTL_MS)
                            )
                            onSharedCacheHit?.invoke()
                            return@withContext SearchResponse(items, SearchSource.SHARED_CLOUD_EXACT)
                        }
                    }
                }

                // Tier 3: Shared Cloud Catalog token search (matches movies indexed from other users' searches!)
                val catalogHits = repo.searchSharedCatalog(uid, trimmed, limit = 20L)
                if (catalogHits.isNotEmpty()) {
                    cacheScope?.launch(Dispatchers.IO) {
                        localCache?.upsertCatalogItems(catalogHits, extraQuery = trimmed)
                    }
                    onSharedCacheHit?.invoke()
                    return@withContext SearchResponse(catalogHits, SearchSource.SHARED_CLOUD_CATALOG)
                }
            }

            // Tier 3B: Local permanent Room catalog search (instant offline search across all previously seen movies!)
            val localCatalogHits = localCache?.searchCatalog(trimmed, limit = 20).orEmpty()
            if (localCatalogHits.isNotEmpty()) {
                onCacheHit?.invoke()
                return@withContext SearchResponse(localCatalogHits, SearchSource.LOCAL_CACHE)
            }
        }

        // For live autocomplete typing, NEVER burn API quota — return empty when absent from vault
        if (!allowLiveApi && !forceLiveApi) {
            return@withContext SearchResponse(emptyList(), SearchSource.LOCAL_CACHE)
        }

        // Tier 4: Live TMDB API call (ONLY when movie is missing from both Local & Cloud Vault, or user taps Live Refresh)
        val liveJson = tmdb(
            path = "/search/multi",
            params = "&query=${encUrl(trimmed)}&page=1&include_adult=false",
            lang = "en-US",
            cacheKeyOverride = normalizedKey,
            forceRefresh = forceLiveApi
        )
        val items = liveJson?.optJSONArray("results")
            ?.let { parseMediaList(it) }
            ?.filter { it.mediaType == "movie" || it.mediaType == "tv" }
            .orEmpty()

        // Permanently index returned movies/TV items into BOTH local archive and shared cloud catalog!
        if (items.isNotEmpty()) {
            archiveItemsPermanently(items = items, extraQuery = trimmed, maxCloudItems = 12)
        }

        // If API failed / exhausted quota and returned nothing, automatically fall back to catalog matches
        if (items.isEmpty()) {
            if (repo != null && !uid.isNullOrBlank()) {
                val cloudFallback = repo.searchSharedCatalog(uid, trimmed, limit = 20L)
                if (cloudFallback.isNotEmpty()) {
                    onFallbackUsed?.invoke(isApiInCooldown("tmdb"), true)
                    return@withContext SearchResponse(cloudFallback, SearchSource.SHARED_CLOUD_CATALOG)
                }
            }
            val localFallback = localCache?.searchCatalog(trimmed, limit = 20).orEmpty()
            if (localFallback.isNotEmpty()) {
                onFallbackUsed?.invoke(isApiInCooldown("tmdb"), false)
                return@withContext SearchResponse(localFallback, SearchSource.LOCAL_CACHE)
            }
        }

        SearchResponse(items, SearchSource.LIVE_API)
    }

    suspend fun searchMulti(query: String): List<MediaItem> =
        searchMultiSmart(query, forceLiveApi = false).items

    fun archiveItemsPermanently(
        items: List<MediaItem>,
        extraQuery: String = "",
        maxCloudItems: Int = 20
    ) {
        val unique = items.filter { it.id > 0 }.distinctBy { it.key }
        if (unique.isEmpty()) return
        val scope = cacheScope ?: return
        scope.launch(Dispatchers.IO) {
            localCache?.upsertCatalogItems(unique, extraQuery = extraQuery)
            val repo = cloudCache ?: return@launch
            val uid = currentUserIdProvider() ?: return@launch
            val freshForCloud = unique
                .filter { extraQuery.isNotBlank() || archivedSessionKeys.add(it.key) }
                .take(maxCloudItems)
            if (freshForCloud.isNotEmpty()) {
                repo.upsertSharedCatalogBatch(userId = uid, items = freshForCloud, extraQuery = extraQuery)
                onSharedCatalogUpdated?.invoke()
            }
        }
    }

    fun indexMediaItemToSharedCatalog(item: MediaItem, arabicOverview: String? = null) {
        val scope = cacheScope ?: return
        scope.launch(Dispatchers.IO) {
            localCache?.upsertCatalogItems(listOf(item), arabicOverviewOverride = arabicOverview)
            val repo = cloudCache ?: return@launch
            val uid = currentUserIdProvider() ?: return@launch
            val res = repo.upsertSharedCatalogItem(
                userId = uid,
                item = item,
                arabicOverview = arabicOverview
            )
            if (res.isSuccess) {
                archivedSessionKeys.add(item.key)
                onSharedCatalogUpdated?.invoke()
            }
        }
    }

    suspend fun loadSection(config: SectionConfig): List<MediaItem> =
        safeTmdbResults(config.path, config.params, config.forcedMediaType)

    // Exact smart recommendation algorithm (rotating every 30 min based on watchlist + genres + seed)
    suspend fun buildSmartRecommendations(
        bucket: Long,
        profileId: String,
        watchlist: List<WatchlistEntry>,
        extraSeed: Int = 0
    ): List<MediaItem> = coroutineScope {
        val seed = (bucket.toInt() + profileId.length * 17 + extraSeed).let { if (it < 0) -it else it }
        val genresPool = listOf(
            "movie" to 28, "movie" to 878, "movie" to 53,
            "movie" to 35, "tv" to 18, "tv" to 9648,
            "tv" to 10765, "movie" to 12, "movie" to 27
        )
        val picks = mutableListOf<MediaItem>()
        val seen = mutableSetOf<String>()

        fun addItems(items: List<MediaItem>) {
            items.forEach { it ->
                if (it.posterPath == null && it.backdropPath == null) return@forEach
                if (seen.add(it.key)) picks.add(it.copy(isSmart = true))
            }
        }

        if (watchlist.isNotEmpty()) {
            val chosen = watchlist.takeLast(3).reversed().take(2)
            chosen.forEach { w ->
                val d = tmdb("/${w.mediaType}/${w.id}", "&append_to_response=recommendations", "en-US")
                val recArr = d?.optJSONObject("recommendations")?.optJSONArray("results")
                if (recArr != null) {
                    addItems(parseMediaList(recArr, w.mediaType).take(5))
                }
            }
        }

        val g1 = genresPool[seed % genresPool.size]
        val g2 = genresPool[(seed + 3) % genresPool.size]
        val page = (seed % 4) + 1
        val sortOptions = listOf("vote_average.desc", "popularity.desc", "vote_count.desc")
        val sortBy = sortOptions[seed % sortOptions.size]
        val voteParam = if (sortBy == "vote_average.desc") "&vote_count.gte=250" else "&vote_count.gte=80"

        val r1 = async { safeTmdbResults("/discover/${g1.first}", "&with_genres=${g1.second}&sort_by=$sortBy$voteParam&page=$page", g1.first) }
        val r2 = async { safeTmdbResults("/discover/${g2.first}", "&with_genres=${g2.second}&sort_by=$sortBy$voteParam&page=$page", g2.first) }
        val rAnime = async { safeTmdbResults("/discover/tv", "&with_genres=16&with_origin_country=JP&sort_by=$sortBy$voteParam&page=$page", "tv") }
        val rTv = async { safeTmdbResults("/tv/top_rated", "&page=$page", "tv") }
        val rMovie = async { safeTmdbResults("/movie/top_rated", "&page=$page", "movie") }

        addItems(r1.await()); addItems(r2.await()); addItems(rAnime.await())
        addItems(rTv.await()); addItems(rMovie.await())

        if (picks.size < 10) {
            val tr = async { safeTmdbResults("/trending/all/day") }
            val pop = async { safeTmdbResults("/movie/popular", forcedMediaType = "movie") }
            addItems(tr.await())
            addItems(pop.await())
        }

        picks.sortedBy { ((it.id.toLong() * 31L + seed) % 997L) }.take(14)
    }

    // Exact detail fetcher with append_to_response + automatic catalog fallback when API keys are exhausted
    suspend fun fetchDetails(id: Int, mediaType: String): MediaDetail? {
        val mt = if (mediaType == "tv") "tv" else "movie"
        val append = "&append_to_response=credits,videos,recommendations,similar,images,external_ids,watch/providers"
        val d = tmdb("/$mt/$id", append, "en-US")
        if (d == null) {
            // Automatic fallback: build a working detail page from Local Room or Shared Cloud Catalog
            val mediaKey = "${mt}_$id"
            val uid = currentUserIdProvider()
            val fallbackItem = localCache?.getCatalogItemByKey(mediaKey)
                ?: if (cloudCache != null && !uid.isNullOrBlank()) {
                    cloudCache.getSharedCatalogItemByKey(uid, mediaKey).also { fromCloud ->
                        if (fromCloud != null) {
                            onSharedCacheHit?.invoke()
                            onFallbackUsed?.invoke(isApiInCooldown("tmdb"), true)
                        }
                    }
                } else null
            if (fallbackItem != null) {
                if (fallbackItem.overview.isNotBlank()) {
                    onFallbackUsed?.invoke(isApiInCooldown("tmdb"), false)
                }
                return MediaDetail(
                    id = fallbackItem.id,
                    mediaType = fallbackItem.mediaType,
                    title = fallbackItem.title,
                    originalTitle = fallbackItem.originalTitle,
                    posterPath = fallbackItem.posterPath,
                    backdropPath = fallbackItem.backdropPath,
                    voteAverage = fallbackItem.voteAverage,
                    voteCount = fallbackItem.voteCount,
                    releaseDate = fallbackItem.releaseDate,
                    overview = fallbackItem.overview,
                    originalLanguage = fallbackItem.originalLanguage,
                    popularity = fallbackItem.popularity,
                    backdrops = listOfNotNull(detailBackdropUrl(fallbackItem.backdropPath ?: fallbackItem.posterPath))
                )
            }
            return null
        }

        val title = (d.optString("title").ifBlank { d.optString("name") }).take(200).ifBlank { "Untitled" }
        val originalTitle = (d.optString("original_title").ifBlank { d.optString("original_name") }).take(200)
        val posterPath = safeImgPath(d.optString("poster_path").takeIf { it != "null" })
        val backdropPath = safeImgPath(d.optString("backdrop_path").takeIf { it != "null" })

        val epRuntimeArr = d.optJSONArray("episode_run_time")
        val epRuntime = if (epRuntimeArr != null && epRuntimeArr.length() > 0) epRuntimeArr.optInt(0).takeIf { it > 0 } else null

        val genres = mutableListOf<String>()
        d.optJSONArray("genres")?.let { arr ->
            for (i in 0 until arr.length().coerceAtMost(8)) {
                arr.optJSONObject(i)?.optString("name")?.takeIf(String::isNotBlank)?.let { genres.add(it) }
            }
        }

        val cast = mutableListOf<CastMember>()
        d.optJSONObject("credits")?.optJSONArray("cast")?.let { arr ->
            for (i in 0 until arr.length().coerceAtMost(14)) {
                val c = arr.optJSONObject(i) ?: continue
                cast.add(
                    CastMember(
                        id = c.optInt("id", i),
                        name = c.optString("name"),
                        character = c.optString("character").take(40),
                        profilePath = safeImgPath(c.optString("profile_path").takeIf { it != "null" })
                    )
                )
            }
        }

        val seasons = mutableListOf<SeasonInfo>()
        if (mt == "tv") {
            d.optJSONArray("seasons")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val s = arr.optJSONObject(i) ?: continue
                    val num = s.optInt("season_number", 0)
                    if (num <= 0) continue
                    seasons.add(
                        SeasonInfo(
                            id = s.optInt("id", num),
                            seasonNumber = num,
                            name = s.optString("name").ifBlank { "Season $num" },
                            episodeCount = s.optInt("episode_count", 0),
                            airDate = s.optString("air_date"),
                            posterPath = safeImgPath(s.optString("poster_path").takeIf { it != "null" }) ?: posterPath
                        )
                    )
                    if (seasons.size >= 20) break
                }
            }
        }

        val trailers = mutableListOf<TrailerVideo>()
        d.optJSONObject("videos")?.optJSONArray("results")?.let { arr ->
            for (i in 0 until arr.length()) {
                val v = arr.optJSONObject(i) ?: continue
                val site = v.optString("site")
                val key = v.optString("key")
                val type = v.optString("type")
                if (site == "YouTube" && key.isNotBlank() && (type == "Trailer" || type == "Teaser" || type == "Clip")) {
                    trailers.add(TrailerVideo(key, v.optString("name").ifBlank { "Official Trailer" }.take(80), type))
                    if (trailers.size >= 6) break
                }
            }
        }

        val imagesObj = d.optJSONObject("images")
        val backsArr = imagesObj?.optJSONArray("backdrops")
        val postsArr = imagesObj?.optJSONArray("posters")

        val gallery = mutableListOf<GalleryImage>()
        val scoredBacks = mutableListOf<Pair<Double, String>>()
        if (backsArr != null) {
            for (i in 0 until backsArr.length()) {
                val x = backsArr.optJSONObject(i) ?: continue
                val p = safeImgPath(x.optString("file_path").takeIf { it != "null" }) ?: continue
                if (gallery.size < 8) gallery.add(GalleryImage("${ApiEndpoints.IMG_BIG}$p", false))
                val score = x.optDouble("width", 0.0) * x.optDouble("vote_average", 0.0)
                scoredBacks.add(score to "${ApiEndpoints.IMG_ORIG}$p")
            }
        }
        if (postsArr != null) {
            for (i in 0 until postsArr.length()) {
                if (gallery.size >= 12) break
                val x = postsArr.optJSONObject(i) ?: continue
                val p = safeImgPath(x.optString("file_path").takeIf { it != "null" }) ?: continue
                gallery.add(GalleryImage("${ApiEndpoints.IMG}$p", true))
            }
        }

        val backdrops = scoredBacks
            .sortedByDescending { it.first }
            .map { it.second }
            .distinct()
            .take(10)
            .toMutableList()
        if (backdrops.isEmpty()) {
            detailBackdropUrl(backdropPath ?: posterPath)?.let { backdrops.add(it) }
        }

        val recs = d.optJSONObject("recommendations")?.optJSONArray("results")?.let { parseMediaList(it, mt) } ?: emptyList()
        val sims = d.optJSONObject("similar")?.optJSONArray("results")?.let { parseMediaList(it, mt) } ?: emptyList()
        val mergedRecs = (recs + sims)
            .filter { it.posterPath != null || it.backdropPath != null }
            .distinctBy { it.id }
            .take(12)

        val watchMap = mutableMapOf<String, RegionWatchData>()
        d.optJSONObject("watch/providers")?.optJSONObject("results")?.let { wpObj ->
            val keys = wpObj.keys()
            while (keys.hasNext()) {
                val reg = keys.next()
                val rObj = wpObj.optJSONObject(reg) ?: continue
                fun parseGroup(field: String): List<WatchProviderInfo> {
                    val arr = rObj.optJSONArray(field) ?: return emptyList()
                    val seenIds = mutableSetOf<Int>()
                    val list = mutableListOf<WatchProviderInfo>()
                    for (j in 0 until arr.length()) {
                        val p = arr.optJSONObject(j) ?: continue
                        val pid = p.optInt("provider_id", 0)
                        if (pid <= 0 || !seenIds.add(pid)) continue
                        list.add(
                            WatchProviderInfo(
                                pid,
                                p.optString("provider_name"),
                                safeImgPath(p.optString("logo_path").takeIf { it != "null" })
                            )
                        )
                    }
                    return list
                }
                watchMap[reg] = RegionWatchData(
                    flatrate = parseGroup("flatrate"),
                    free = parseGroup("free"),
                    ads = parseGroup("ads"),
                    rent = parseGroup("rent"),
                    buy = parseGroup("buy")
                )
            }
        }

        val prodComp = d.optJSONArray("production_companies")?.optJSONObject(0)?.optString("name").orEmpty()
        val tvdbId = d.optJSONObject("external_ids")?.optInt("tvdb_id", 0)?.takeIf { it > 0 }
        val imdbId = d.optString("imdb_id").takeIf { it.isNotBlank() && it != "null" }
            ?: d.optJSONObject("external_ids")?.optString("imdb_id")?.takeIf { it.isNotBlank() && it != "null" }

        return MediaDetail(
            id = id,
            mediaType = mt,
            title = title,
            originalTitle = originalTitle,
            posterPath = posterPath,
            backdropPath = backdropPath,
            voteAverage = d.optDouble("vote_average", 0.0).takeIf { !it.isNaN() } ?: 0.0,
            voteCount = d.optInt("vote_count", 0),
            releaseDate = d.optString("release_date").ifBlank { d.optString("first_air_date") },
            overview = d.optString("overview"),
            originalLanguage = d.optString("original_language"),
            popularity = d.optDouble("popularity", 0.0).takeIf { !it.isNaN() } ?: 0.0,
            runtime = d.optInt("runtime", 0).takeIf { it > 0 },
            episodeRunTime = epRuntime,
            numberOfSeasons = d.optInt("number_of_seasons", 0).takeIf { it > 0 },
            numberOfEpisodes = d.optInt("number_of_episodes", 0).takeIf { it > 0 },
            status = d.optString("status"),
            budget = d.optLong("budget", 0L),
            revenue = d.optLong("revenue", 0L),
            productionCompany = prodComp,
            imdbId = imdbId,
            tvdbId = tvdbId,
            genres = genres,
            cast = cast,
            seasons = seasons,
            trailers = trailers,
            galleryImages = gallery,
            backdrops = backdrops,
            recommendations = mergedRecs,
            watchProvidersByRegion = watchMap
        )
    }

    // Exact Pollinations AI endpoint and system prompt preserved from original HTML
    suspend fun askMovieAssistant(
        history: List<ChatMessage>,
        watchlist: List<WatchlistEntry>
    ): String = withContext(Dispatchers.IO) {
        val wlText = if (watchlist.isEmpty()) "(empty)" else {
            watchlist.take(20).joinToString("\n") { w ->
                "- ${w.title}${if (w.year.isNotBlank()) " (${w.year})" else ""}"
            }
        }
        val sysPrompt = """
            You are a smart movie/TV recommendation assistant for "ALG DEAD" app.
            Reply in Arabic (keep English titles in English, keep original titles if different).
            For each suggestion use this exact format:

            1. **English Title** (Original Title) — Year
               - Plot: short Arabic summary
               - Why: brief reason to watch

            Rules:
            - Give real, existing movies/series only.
            - If user asks "movies like X", give 5 similar suggestions.
            - Keep answers concise.
            - Use the user's watchlist as a hint for taste.

            User's watchlist:
            $wlText
        """.trimIndent()

        val msgs = JSONArray().apply {
            put(JSONObject().put("role", "system").put("content", sysPrompt))
            history.takeLast(6).forEach { msg ->
                put(
                    JSONObject()
                        .put("role", if (msg.isUser) "user" else "assistant")
                        .put("content", msg.text)
                )
            }
        }

        val payload = JSONObject()
            .put("model", "openai")
            .put("messages", msgs)
            .put("temperature", 0.7)
            .put("max_tokens", 800)

        try {
            val req = Request.Builder()
                .url(ApiEndpoints.POLLINATIONS_AI_URL)
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .header("Content-Type", "application/json")
                .build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) {
                    return@withContext "⚠️ تعذر الاتصال بالمساعد الذكي (HTTP ${res.code}). حاول مرة أخرى بعد قليل."
                }
                val body = res.body?.string() ?: return@withContext "لم أتمكن من الإجابة حالياً."
                val data = JSONObject(body)
                val reply = data.optJSONArray("choices")
                    ?.optJSONObject(0)
                    ?.optJSONObject("message")
                    ?.optString("content")
                    ?.trim()
                if (reply.isNullOrBlank()) "لم أتمكن من الإجابة حالياً." else reply
            }
        } catch (_: Exception) {
            "⚠️ تعذر الاتصال بالمساعد الذكي. تأكد من اتصالك بالإنترنت وحاول مرة أخرى."
        }
    }
}
