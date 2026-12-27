package com.example.data

import android.content.Context
import kotlinx.coroutines.flow.Flow
import java.security.MessageDigest

class LocalCacheRepository(
    private val dao: ApiCacheDao,
    private val catalogDao: LocalCatalogDao? = null
) {

    constructor(context: Context) : this(
        dao = LocalApiCacheDatabase.getInstance(context).apiCacheDao(),
        catalogDao = LocalApiCacheDatabase.getInstance(context).localCatalogDao()
    )

    val cacheCountFlow: Flow<Int> = dao.observeCount()
    val latestUpdatedFlow: Flow<Long?> = dao.observeLatestUpdatedAt()
    val catalogCountFlow: Flow<Int>? = catalogDao?.observeCount()

    companion object {
        fun keyFor(raw: String, source: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(raw.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
            val safeSource = source.replace(Regex("[^a-zA-Z0-9_]"), "").take(16).ifBlank { "api" }
            return "${safeSource}_${digest.take(40)}"
        }
    }

    suspend fun get(rawKey: String, source: String): ApiCacheEntity? {
        return runCatching { dao.getByKey(keyFor(rawKey, source)) }.getOrNull()
    }

    suspend fun put(
        rawKey: String,
        source: String,
        endpoint: String,
        payload: String,
        ttlMs: Long
    ) {
        if (payload.length < 2) return
        val now = System.currentTimeMillis()
        val entry = ApiCacheEntity(
            cacheKey = keyFor(rawKey, source),
            source = source,
            endpoint = CloudCacheRepository.sanitizeEndpoint(endpoint),
            payload = payload,
            updatedAtMs = now,
            expiresAtMs = now + ttlMs
        )
        runCatching { dao.upsert(entry) }
    }

    suspend fun upsertCatalogItems(
        items: List<MediaItem>,
        arabicOverviewOverride: String? = null,
        extraQuery: String = ""
    ) {
        val cDao = catalogDao ?: return
        if (items.isEmpty()) return
        val now = System.currentTimeMillis()
        val normExtra = CloudCacheRepository.normalizeSearchText(extraQuery)
        val entities = items.filter { it.id > 0 }.map { item ->
            val mt = if (item.mediaType == "tv") "tv" else "movie"
            val mediaKey = "${mt}_${item.id}"
            val existing = runCatching { cDao.getByKey(mediaKey) }.getOrNull()
            val normTitle = CloudCacheRepository.normalizeSearchText(item.title)
            val normOrig = CloudCacheRepository.normalizeSearchText(item.originalTitle)
            val compactTitle = normTitle.replace(" ", "")
            val compactOrig = normOrig.replace(" ", "")
            val mergedSearchable = listOf(
                existing?.searchableText.orEmpty(),
                normTitle,
                normOrig,
                compactTitle,
                compactOrig,
                normExtra,
                normExtra.replace(" ", "")
            )
                .filter { it.isNotBlank() }
                .flatMap { it.split(' ') }
                .filter { it.length >= 2 }
                .distinct()
                .joinToString(" ")

            LocalCatalogEntity(
                mediaKey = mediaKey,
                mediaId = item.id,
                mediaType = mt,
                title = item.title.ifBlank { existing?.title ?: "Untitled" },
                originalTitle = item.originalTitle.ifBlank { existing?.originalTitle.orEmpty() },
                posterPath = item.posterPath ?: existing?.posterPath,
                backdropPath = item.backdropPath ?: existing?.backdropPath,
                voteAverage = if (item.voteAverage > 0.0) item.voteAverage else existing?.voteAverage ?: 0.0,
                voteCount = maxOf(item.voteCount, existing?.voteCount ?: 0),
                releaseDate = item.releaseDate.ifBlank { existing?.releaseDate.orEmpty() },
                overview = arabicOverviewOverride?.takeIf { it.isNotBlank() }
                    ?: item.overview.ifBlank { existing?.overview.orEmpty() },
                originalLanguage = item.originalLanguage.ifBlank { existing?.originalLanguage.orEmpty() },
                popularity = maxOf(item.popularity, existing?.popularity ?: 0.0),
                searchableText = mergedSearchable.take(500),
                updatedAtMs = now
            )
        }
        if (entities.isNotEmpty()) {
            runCatching { cDao.upsertAll(entities) }
        }
    }

    suspend fun searchCatalog(query: String, limit: Int = 20): List<MediaItem> {
        val cDao = catalogDao ?: return emptyList()
        val norm = CloudCacheRepository.normalizeSearchText(query)
        val tokens = norm.split(' ').filter { it.length >= 2 }
        if (tokens.isEmpty()) return emptyList()
        val primary = tokens.maxByOrNull { it.length } ?: return emptyList()
        val rows = runCatching { cDao.searchByToken(primary, limit * 2) }.getOrDefault(emptyList())
        return rows.filter { row ->
            tokens.all { t -> row.searchableText.contains(t) }
        }
            .take(limit)
            .map { row ->
                MediaItem(
                    id = row.mediaId,
                    mediaType = row.mediaType,
                    title = row.title,
                    originalTitle = row.originalTitle,
                    posterPath = row.posterPath,
                    backdropPath = row.backdropPath,
                    voteAverage = row.voteAverage,
                    voteCount = row.voteCount,
                    releaseDate = row.releaseDate,
                    overview = row.overview,
                    originalLanguage = row.originalLanguage,
                    popularity = row.popularity
                )
            }
    }

    suspend fun getCatalogItemByKey(mediaKey: String): MediaItem? {
        val cDao = catalogDao ?: return null
        val row = runCatching { cDao.getByKey(mediaKey) }.getOrNull() ?: return null
        return MediaItem(
            id = row.mediaId,
            mediaType = row.mediaType,
            title = row.title,
            originalTitle = row.originalTitle,
            posterPath = row.posterPath,
            backdropPath = row.backdropPath,
            voteAverage = row.voteAverage,
            voteCount = row.voteCount,
            releaseDate = row.releaseDate,
            overview = row.overview,
            originalLanguage = row.originalLanguage,
            popularity = row.popularity
        )
    }

    suspend fun getCount(): Int = runCatching { dao.getCount() }.getOrDefault(0)

    suspend fun clearAll(): Int {
        val cacheDel = runCatching { dao.clearAll() }.getOrDefault(0)
        runCatching { catalogDao?.clearAll() }
        return cacheDel
    }
}
