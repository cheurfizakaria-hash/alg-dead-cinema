package com.example.data

import android.content.Context
import androidx.annotation.Keep
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

@Keep
@IgnoreExtraProperties
data class CloudProfileDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val colorHex: Long = 0xFFE50914L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudWatchlistDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val profileId: String = "default",
    val mediaId: Long = 0L,
    val mediaType: String = "movie",
    val title: String = "",
    val originalTitle: String = "",
    val posterPath: String? = null,
    val year: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudRatingDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val profileId: String = "default",
    val mediaKey: String = "",
    val score: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudApiCacheDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val cacheKey: String = "",
    val source: String = "tmdb",
    val endpoint: String = "",
    val payload: String = "",
    val payloadSize: Long = 0L,
    val expiresAtMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SharedCacheDoc(
    @DocumentId val id: String = "",
    val cacheKey: String = "",
    val source: String = "tmdb",
    val endpoint: String = "",
    val payload: String = "",
    val payloadSize: Long = 0L,
    val expiresAtMs: Long = 0L,
    val contributedBy: String = "",
    val hitCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SharedCatalogDoc(
    @DocumentId val id: String = "",
    val mediaKey: String = "",
    val mediaId: Long = 0L,
    val mediaType: String = "movie",
    val visibility: String = "shared_public",
    val title: String = "",
    val originalTitle: String = "",
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val overview: String = "",
    val arabicOverview: String? = null,
    val voteAverage: Double = 0.0,
    val voteCount: Long = 0L,
    val releaseDate: String = "",
    val originalLanguage: String = "",
    val popularity: Double = 0.0,
    val searchTokens: List<String> = emptyList(),
    val contributedBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

data class SharedCacheResult(
    val payload: String,
    val expiresAtMs: Long,
    val hitCount: Long
)

class CloudCacheRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    companion object {
        const val MAX_CACHE_PAYLOAD_CHARS = 350_000
        private val VALID_SOURCES = setOf("tmdb", "fanart", "home", "providers", "smart")
        private val VALID_SHARED_SOURCES = setOf("tmdb", "fanart", "home", "providers", "smart", "search")
        private val ID_REGEX = Regex("^[a-zA-Z0-9_\\-]+$")
        private val HARAKAT_REGEX = Regex("[\\u064B-\\u065F\\u0670]")
        private val PUNCT_REGEX = Regex("[^\\p{L}\\p{N}\\s]+")
        private val SPACE_REGEX = Regex("\\s+")

        fun sanitizeCacheKey(raw: String, prefix: String = "c"): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(raw.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
            val safePrefix = prefix.replace(Regex("[^a-zA-Z0-9_]"), "").take(16).ifBlank { "c" }
            return "${safePrefix}_${digest.take(40)}"
        }

        fun sanitizeEndpoint(raw: String): String {
            val withoutKey = raw.replace(Regex("api_key=[^&]*"), "api_key=REDACTED")
            return withoutKey.ifBlank { "/unknown" }.take(300)
        }

        fun normalizeSearchText(raw: String): String {
            if (raw.isBlank()) return ""
            return raw
                .lowercase(Locale.ROOT)
                .replace(HARAKAT_REGEX, "")
                .replace('أ', 'ا')
                .replace('إ', 'ا')
                .replace('آ', 'ا')
                .replace('ة', 'ه')
                .replace('ى', 'ي')
                .replace(PUNCT_REGEX, " ")
                .replace(SPACE_REGEX, " ")
                .trim()
        }

        fun buildSearchTokens(
            title: String,
            originalTitle: String,
            extraQuery: String = ""
        ): List<String> {
            val out = linkedSetOf<String>()
            fun addPhrase(phrase: String) {
                val norm = normalizeSearchText(phrase)
                if (norm.isBlank()) return
                val parts = norm.split(' ').filter { it.length >= 2 }
                parts.forEach { out.add(it.take(32)) }
                if (parts.size in 2..3) {
                    val joined = parts.joinToString("").take(32)
                    if (joined.length >= 4) out.add(joined)
                }
            }
            addPhrase(title)
            addPhrase(originalTitle)
            addPhrase(extraQuery)
            if (out.isEmpty()) out.add("movie")
            return out.toList().take(25)
        }
    }

    private val knownCacheKeys = ConcurrentHashMap.newKeySet<String>()
    private val knownSharedKeys = ConcurrentHashMap.newKeySet<String>()
    private val knownCatalogKeys = ConcurrentHashMap.newKeySet<String>()

    private fun requireUid(expectedUserId: String): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        check(uid == expectedUserId) { "Signed-in user changed; refusing cross-user Firestore operation." }
        require(uid.matches(ID_REGEX) && uid.length <= 128) { "Invalid user ID format" }
        return uid
    }

    private fun sanitizeId(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(128).ifBlank { "default" }

    // --- User Account Metadata ---

    suspend fun ensureUserAccount(
        userId: String,
        displayName: String?,
        regionCode: String,
        darkMode: Boolean
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUid(userId)
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()
            val safeRegion = regionCode.trim().take(5).ifBlank { "US" }
            val safeName = displayName?.trim()?.take(80)?.takeIf { it.isNotBlank() }

            if (!snap.exists()) {
                val payload = buildMap<String, Any> {
                    put("userId", uid)
                    if (safeName != null) put("displayName", safeName)
                    put("regionCode", safeRegion)
                    put("darkMode", darkMode)
                    put("cacheCount", 0L)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.set(payload).await()
            } else {
                val update = buildMap<String, Any> {
                    if (safeName != null) put("displayName", safeName)
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.update(update).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updatePreferences(
        userId: String,
        regionCode: String,
        darkMode: Boolean,
        cacheCount: Int? = null
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUid(userId)
            val docRef = db.collection("users").document(uid)
            val update = buildMap<String, Any> {
                put("regionCode", regionCode.trim().take(5).ifBlank { "US" })
                put("darkMode", darkMode)
                if (cacheCount != null) put("cacheCount", cacheCount.coerceIn(0, 100_000).toLong())
                put("updatedAt", FieldValue.serverTimestamp())
            }
            docRef.update(update).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // --- Shared Cross-User Cloud API Cache (/shared_cache/{cacheKey}) ---

    suspend fun getSharedCache(
        userId: String,
        rawKey: String,
        source: String,
        incrementHit: Boolean = true
    ): SharedCacheResult? {
        val safeSource = if (source in VALID_SHARED_SOURCES) source else "tmdb"
        val cacheKey = sanitizeCacheKey(rawKey, safeSource)
        val path = "shared_cache/$cacheKey"
        return try {
            requireUid(userId)
            val docRef = db.collection("shared_cache").document(cacheKey)
            val snap = docRef.get().await()
            if (!snap.exists()) return null
            knownSharedKeys.add(cacheKey)
            val doc = snap.toObject(SharedCacheDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: return null
            if (doc.payload.isBlank()) return null
            if (incrementHit && doc.hitCount < 10_000_000L) {
                runCatching {
                    docRef.update(
                        mapOf(
                            "hitCount" to FieldValue.increment(1L),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            }
            SharedCacheResult(
                payload = doc.payload,
                expiresAtMs = doc.expiresAtMs,
                hitCount = doc.hitCount
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            null
        }
    }

    suspend fun saveSharedCache(
        userId: String,
        rawKey: String,
        source: String,
        endpoint: String,
        payload: String,
        ttlMs: Long = 30L * 86_400_000L
    ): Result<Unit> {
        if (payload.length < 2 || payload.length > MAX_CACHE_PAYLOAD_CHARS) {
            return Result.success(Unit)
        }
        val safeSource = if (source in VALID_SHARED_SOURCES) source else "tmdb"
        val cacheKey = sanitizeCacheKey(rawKey, safeSource)
        val path = "shared_cache/$cacheKey"
        return try {
            val uid = requireUid(userId)
            val safeEndpoint = sanitizeEndpoint(endpoint)
            val docRef = db.collection("shared_cache").document(cacheKey)
            val snap = docRef.get().await()
            val now = System.currentTimeMillis()
            val expiresAtMs = (now + ttlMs).coerceAtLeast(0L)

            if (!snap.exists()) {
                docRef.set(
                    mapOf(
                        "cacheKey" to cacheKey,
                        "source" to safeSource,
                        "endpoint" to safeEndpoint,
                        "payload" to payload,
                        "payloadSize" to payload.length.toLong(),
                        "expiresAtMs" to expiresAtMs,
                        "contributedBy" to uid,
                        "hitCount" to 0L,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
                knownSharedKeys.add(cacheKey)
            } else {
                val existingExpires = snap.getLong("expiresAtMs") ?: 0L
                if (existingExpires <= now) {
                    docRef.update(
                        mapOf(
                            "source" to safeSource,
                            "endpoint" to safeEndpoint,
                            "payload" to payload,
                            "payloadSize" to payload.length.toLong(),
                            "expiresAtMs" to expiresAtMs,
                            "contributedBy" to uid,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
                knownSharedKeys.add(cacheKey)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // --- Shared Searchable Movie/TV Catalog (/shared_catalog/{mediaKey}) ---

    suspend fun upsertSharedCatalogItem(
        userId: String,
        item: MediaItem,
        arabicOverview: String? = null,
        extraQuery: String = ""
    ): Result<Unit> {
        if (item.id <= 0) return Result.success(Unit)
        val mt = if (item.mediaType == "tv") "tv" else "movie"
        val mediaKey = sanitizeId("${mt}_${item.id}")
        val path = "shared_catalog/$mediaKey"
        return try {
            val uid = requireUid(userId)
            val docRef = db.collection("shared_catalog").document(mediaKey)
            val safeTitle = item.title.trim().take(200).ifBlank { "Untitled" }
            val safeOrig = item.originalTitle.trim().take(200)
            val safePoster = item.posterPath?.trim()?.take(200)?.takeIf { it.isNotBlank() }
            val safeBackdrop = item.backdropPath?.trim()?.take(200)?.takeIf { it.isNotBlank() }
            val safeOverview = item.overview.trim().take(2000)
            val safeAr = arabicOverview?.trim()?.take(2000)?.takeIf { it.isNotBlank() }
            val safeDate = item.releaseDate.trim().take(20)
            val safeLang = item.originalLanguage.trim().take(12)
            val safeVote = item.voteAverage.coerceIn(0.0, 10.0)
            val safePop = item.popularity.coerceAtLeast(0.0)
            val newTokens = buildSearchTokens(safeTitle, safeOrig, extraQuery)

            val snap = docRef.get().await()
            if (!snap.exists()) {
                val createMap = buildMap<String, Any> {
                    put("mediaKey", mediaKey)
                    put("mediaId", item.id.toLong())
                    put("mediaType", mt)
                    put("visibility", "shared_public")
                    put("title", safeTitle)
                    put("originalTitle", safeOrig)
                    if (safePoster != null) put("posterPath", safePoster)
                    if (safeBackdrop != null) put("backdropPath", safeBackdrop)
                    put("overview", safeOverview)
                    if (safeAr != null) put("arabicOverview", safeAr)
                    put("voteAverage", safeVote)
                    put("voteCount", item.voteCount.coerceAtLeast(0).toLong())
                    put("releaseDate", safeDate)
                    put("originalLanguage", safeLang)
                    put("popularity", safePop)
                    put("searchTokens", newTokens)
                    put("contributedBy", uid)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.set(createMap).await()
                knownCatalogKeys.add(mediaKey)
            } else {
                val existingDoc = snap.toObject(SharedCatalogDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                val existingTokens = existingDoc?.searchTokens.orEmpty()
                val mergedTokens = (existingTokens + newTokens).distinct().take(25)
                val needsTokenUpdate = mergedTokens != existingTokens
                val needsArUpdate = safeAr != null && existingDoc?.arabicOverview.isNullOrBlank()
                if (needsTokenUpdate || needsArUpdate || existingDoc?.overview.isNullOrBlank() && safeOverview.isNotBlank()) {
                    val updateMap = buildMap<String, Any> {
                        if (safeAr != null) put("arabicOverview", safeAr)
                        if (safeOverview.isNotBlank()) put("overview", safeOverview)
                        if (safePoster != null) put("posterPath", safePoster)
                        if (safeBackdrop != null) put("backdropPath", safeBackdrop)
                        put("searchTokens", mergedTokens)
                        put("voteAverage", safeVote)
                        put("voteCount", item.voteCount.coerceAtLeast(0).toLong())
                        put("popularity", safePop)
                        put("updatedAt", FieldValue.serverTimestamp())
                    }
                    docRef.update(updateMap).await()
                }
                knownCatalogKeys.add(mediaKey)
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun upsertSharedCatalogBatch(
        userId: String,
        items: List<MediaItem>,
        extraQuery: String = ""
    ) {
        items.take(12).forEach { item ->
            upsertSharedCatalogItem(userId = userId, item = item, extraQuery = extraQuery)
        }
    }

    suspend fun searchSharedCatalog(
        userId: String,
        query: String,
        limit: Long = 20L
    ): List<MediaItem> {
        val norm = normalizeSearchText(query)
        val tokens = norm.split(' ').filter { it.length >= 2 }
        val compact = if (tokens.size in 2..3) tokens.joinToString("") else ""
        val primaryToken = (listOfNotNull(compact.takeIf { it.length >= 4 }) + tokens)
            .maxByOrNull { it.length }
            ?: return emptyList()
        val path = "shared_catalog"
        return try {
            requireUid(userId)
            val snap = db.collection("shared_catalog")
                .whereEqualTo("visibility", "shared_public")
                .whereArrayContains("searchTokens", primaryToken.take(32))
                .limit(limit.coerceIn(1L, 30L))
                .get()
                .await()

            val docs = snap.toObjects(SharedCatalogDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            docs.filter { doc ->
                val searchable = normalizeSearchText("${doc.title} ${doc.originalTitle}")
                val tokenSet = doc.searchTokens.toSet()
                tokens.all { t -> searchable.contains(t) || tokenSet.contains(t) }
            }
                .sortedByDescending { it.popularity }
                .map { doc ->
                    MediaItem(
                        id = doc.mediaId.toInt(),
                        mediaType = if (doc.mediaType == "tv") "tv" else "movie",
                        title = doc.title.ifBlank { "Untitled" },
                        originalTitle = doc.originalTitle,
                        posterPath = doc.posterPath?.takeIf { it.isNotBlank() },
                        backdropPath = doc.backdropPath?.takeIf { it.isNotBlank() },
                        voteAverage = doc.voteAverage,
                        voteCount = doc.voteCount.toInt(),
                        releaseDate = doc.releaseDate,
                        overview = doc.arabicOverview?.takeIf { it.isNotBlank() } ?: doc.overview,
                        originalLanguage = doc.originalLanguage,
                        popularity = doc.popularity
                    )
                }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            emptyList()
        }
    }

    suspend fun getSharedCatalogItemByKey(userId: String, mediaKey: String): MediaItem? {
        val safeKey = sanitizeId(mediaKey)
        val path = "shared_catalog/$safeKey"
        return try {
            requireUid(userId)
            val snap = db.collection("shared_catalog").document(safeKey).get().await()
            if (!snap.exists()) return null
            val doc = snap.toObject(SharedCatalogDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: return null
            MediaItem(
                id = doc.mediaId.toInt(),
                mediaType = if (doc.mediaType == "tv") "tv" else "movie",
                title = doc.title.ifBlank { "Untitled" },
                originalTitle = doc.originalTitle,
                posterPath = doc.posterPath?.takeIf { it.isNotBlank() },
                backdropPath = doc.backdropPath?.takeIf { it.isNotBlank() },
                voteAverage = doc.voteAverage,
                voteCount = doc.voteCount.toInt(),
                releaseDate = doc.releaseDate,
                overview = doc.arabicOverview?.takeIf { it.isNotBlank() } ?: doc.overview,
                originalLanguage = doc.originalLanguage,
                popularity = doc.popularity
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            null
        }
    }

    suspend fun getSharedCatalogCount(userId: String): Int {
        val path = "shared_catalog"
        return try {
            requireUid(userId)
            val agg = db.collection("shared_catalog")
                .whereEqualTo("visibility", "shared_public")
                .count()
                .get(AggregateSource.SERVER)
                .await()
            agg.count.toInt().coerceAtLeast(0)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            0
        }
    }

    // --- Cloud API Cache (Fallback when API Quota Runs Out) ---

    suspend fun saveApiCache(
        userId: String,
        rawKey: String,
        source: String,
        endpoint: String,
        payload: String,
        ttlMs: Long = 6L * 3600_000L
    ): Result<Unit> {
        if (payload.length < 2 || payload.length > MAX_CACHE_PAYLOAD_CHARS) {
            return Result.success(Unit)
        }
        val safeSource = if (source in VALID_SOURCES) source else "tmdb"
        val cacheKey = sanitizeCacheKey(rawKey, safeSource)
        val path = "users/$userId/api_cache/$cacheKey"
        return try {
            val uid = requireUid(userId)
            val safeEndpoint = sanitizeEndpoint(endpoint)
            val docRef = db.collection("users").document(uid)
                .collection("api_cache").document(cacheKey)
            val expiresAtMs = (System.currentTimeMillis() + ttlMs).coerceAtLeast(0L)

            val exists = if (cacheKey in knownCacheKeys) {
                true
            } else {
                docRef.get().await().exists()
            }

            if (exists) {
                docRef.update(
                    mapOf(
                        "source" to safeSource,
                        "endpoint" to safeEndpoint,
                        "payload" to payload,
                        "payloadSize" to payload.length.toLong(),
                        "expiresAtMs" to expiresAtMs,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "cacheKey" to cacheKey,
                        "source" to safeSource,
                        "endpoint" to safeEndpoint,
                        "payload" to payload,
                        "payloadSize" to payload.length.toLong(),
                        "expiresAtMs" to expiresAtMs,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            knownCacheKeys.add(cacheKey)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun getApiCache(userId: String, rawKey: String, source: String): String? {
        val safeSource = if (source in VALID_SOURCES) source else "tmdb"
        val cacheKey = sanitizeCacheKey(rawKey, safeSource)
        val path = "users/$userId/api_cache/$cacheKey"
        return try {
            val uid = requireUid(userId)
            val snap = db.collection("users").document(uid)
                .collection("api_cache").document(cacheKey)
                .get()
                .await()
            if (!snap.exists()) return null
            knownCacheKeys.add(cacheKey)
            val doc = snap.toObject(CloudApiCacheDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            doc?.payload?.takeIf { it.isNotBlank() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            null
        }
    }

    suspend fun getCacheSummary(userId: String): Result<Pair<Int, Long>> {
        val path = "users/$userId/api_cache"
        return try {
            val uid = requireUid(userId)
            val snap = db.collection("users").document(uid)
                .collection("api_cache")
                .get()
                .await()
            var latestMs = 0L
            snap.documents.forEach { doc ->
                knownCacheKeys.add(doc.id)
                val ts = doc.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                val ms = ts?.toDate()?.time ?: 0L
                if (ms > latestMs) latestMs = ms
            }
            Result.success(snap.size() to latestMs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun clearApiCache(userId: String): Result<Int> {
        val path = "users/$userId/api_cache"
        return try {
            val uid = requireUid(userId)
            val snap = db.collection("users").document(uid)
                .collection("api_cache")
                .get()
                .await()
            var deleted = 0
            snap.documents.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { doc -> batch.delete(doc.reference) }
                batch.commit().await()
                deleted += chunk.size
            }
            knownCacheKeys.clear()
            Result.success(deleted)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Viewing Profiles Sync ---

    suspend fun fetchProfiles(userId: String): Result<List<UserProfile>> {
        val path = "users/$userId/profiles"
        return try {
            val uid = requireUid(userId)
            val snap = db.collection("users").document(uid)
                .collection("profiles")
                .get()
                .await()
            val list = snap.toObjects(CloudProfileDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .filter { it.id.isNotBlank() && it.name.isNotBlank() }
                .map { UserProfile(id = it.id, name = it.name, colorHex = it.colorHex) }
            Result.success(list)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun upsertProfile(userId: String, profile: UserProfile): Result<Unit> {
        val pid = sanitizeId(profile.id)
        val path = "users/$userId/profiles/$pid"
        return try {
            val uid = requireUid(userId)
            val docRef = db.collection("users").document(uid)
                .collection("profiles").document(pid)
            val safeName = profile.name.trim().take(24).ifBlank { "Guest" }
            val exists = docRef.get().await().exists()
            if (exists) {
                docRef.update(
                    mapOf(
                        "name" to safeName,
                        "colorHex" to profile.colorHex,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "name" to safeName,
                        "colorHex" to profile.colorHex,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteProfile(userId: String, profileId: String): Result<Unit> {
        val pid = sanitizeId(profileId)
        val path = "users/$userId/profiles/$pid"
        return try {
            val uid = requireUid(userId)
            db.collection("users").document(uid)
                .collection("profiles").document(pid)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Watchlist Sync ---

    suspend fun fetchAllWatchlist(userId: String): Result<Map<String, Map<String, WatchlistEntry>>> {
        val path = "users/$userId/watchlist"
        return try {
            val uid = requireUid(userId)
            val snap = db.collection("users").document(uid)
                .collection("watchlist")
                .get()
                .await()
            val grouped = linkedMapOf<String, LinkedHashMap<String, WatchlistEntry>>()
            snap.toObjects(CloudWatchlistDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .forEach { doc ->
                    val mediaId = doc.mediaId.toInt()
                    if (mediaId <= 0) return@forEach
                    val mt = if (doc.mediaType == "tv") "tv" else "movie"
                    val entry = WatchlistEntry(
                        id = mediaId,
                        mediaType = mt,
                        title = doc.title,
                        originalTitle = doc.originalTitle,
                        posterPath = doc.posterPath?.takeIf { it.isNotBlank() },
                        year = doc.year
                    )
                    grouped.getOrPut(doc.profileId.ifBlank { "default" }) { linkedMapOf() }[entry.key] = entry
                }
            Result.success(grouped)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun upsertWatchlistItem(
        userId: String,
        profileId: String,
        entry: WatchlistEntry
    ): Result<Unit> {
        val pid = sanitizeId(profileId)
        val mt = if (entry.mediaType == "tv") "tv" else "movie"
        val docId = sanitizeId("${pid}_${mt}_${entry.id}")
        val path = "users/$userId/watchlist/$docId"
        return try {
            val uid = requireUid(userId)
            val docRef = db.collection("users").document(uid)
                .collection("watchlist").document(docId)
            val safeTitle = entry.title.trim().take(200).ifBlank { "Untitled" }
            val safeOrig = entry.originalTitle.trim().take(200)
            val safeYear = entry.year.trim().take(10)
            val safePoster = entry.posterPath?.trim()?.take(200)?.takeIf { it.isNotBlank() }

            val exists = docRef.get().await().exists()
            if (exists) {
                val update = buildMap<String, Any> {
                    put("title", safeTitle)
                    put("originalTitle", safeOrig)
                    if (safePoster != null) put("posterPath", safePoster)
                    put("year", safeYear)
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.update(update).await()
            } else {
                val create = buildMap<String, Any> {
                    put("userId", uid)
                    put("profileId", pid)
                    put("mediaId", entry.id.toLong())
                    put("mediaType", mt)
                    put("title", safeTitle)
                    put("originalTitle", safeOrig)
                    if (safePoster != null) put("posterPath", safePoster)
                    put("year", safeYear)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.set(create).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteWatchlistItem(
        userId: String,
        profileId: String,
        mediaKey: String
    ): Result<Unit> {
        val pid = sanitizeId(profileId)
        val docId = sanitizeId("${pid}_$mediaKey")
        val path = "users/$userId/watchlist/$docId"
        return try {
            val uid = requireUid(userId)
            db.collection("users").document(uid)
                .collection("watchlist").document(docId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    // --- Ratings Sync ---

    suspend fun fetchAllRatings(userId: String): Result<Map<String, Map<String, Int>>> {
        val path = "users/$userId/ratings"
        return try {
            val uid = requireUid(userId)
            val snap = db.collection("users").document(uid)
                .collection("ratings")
                .get()
                .await()
            val grouped = linkedMapOf<String, LinkedHashMap<String, Int>>()
            snap.toObjects(CloudRatingDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .forEach { doc ->
                    val score = doc.score.toInt()
                    if (score in 1..10 && doc.mediaKey.isNotBlank()) {
                        grouped.getOrPut(doc.profileId.ifBlank { "default" }) { linkedMapOf() }[doc.mediaKey] = score
                    }
                }
            Result.success(grouped)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
    }

    suspend fun upsertRating(
        userId: String,
        profileId: String,
        mediaKey: String,
        score: Int
    ): Result<Unit> {
        val pid = sanitizeId(profileId)
        val mk = sanitizeId(mediaKey)
        val docId = sanitizeId("${pid}_$mk")
        val path = "users/$userId/ratings/$docId"
        return try {
            val uid = requireUid(userId)
            val safeScore = score.coerceIn(1, 10).toLong()
            val docRef = db.collection("users").document(uid)
                .collection("ratings").document(docId)
            val exists = docRef.get().await().exists()
            if (exists) {
                docRef.update(
                    mapOf(
                        "score" to safeScore,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "profileId" to pid,
                        "mediaKey" to mk,
                        "score" to safeScore,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteRating(
        userId: String,
        profileId: String,
        mediaKey: String
    ): Result<Unit> {
        val pid = sanitizeId(profileId)
        val mk = sanitizeId(mediaKey)
        val docId = sanitizeId("${pid}_$mk")
        val path = "users/$userId/ratings/$docId"
        return try {
            val uid = requireUid(userId)
            db.collection("users").document(uid)
                .collection("ratings").document(docId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
