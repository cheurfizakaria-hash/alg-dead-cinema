package com.example.data

import androidx.compose.runtime.Immutable
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil

object ApiEndpoints {
    const val TMDB_BASE = "https://api.themoviedb.org/3"
    const val FANART_BASE = "https://webservice.fanart.tv/v3"
    const val POLLINATIONS_AI_URL = "https://text.pollinations.ai/openai"

    const val IMG = "https://image.tmdb.org/t/p/w500"
    const val IMG_BIG = "https://image.tmdb.org/t/p/w1280"
    const val IMG_ORIG = "https://image.tmdb.org/t/p/original"
    const val IMG_PROVIDER = "https://image.tmdb.org/t/p/w300"
    const val IMG_CAST = "https://image.tmdb.org/t/p/w185"
}

@Immutable
data class AppRegion(val code: String, val name: String, val flag: String)

val SUPPORTED_REGIONS = listOf(
    AppRegion("US", "الولايات المتحدة", "🇺🇸"),
    AppRegion("MA", "المغرب", "🇲🇦"),
    AppRegion("DZ", "الجزائر", "🇩🇿"),
    AppRegion("TN", "تونس", "🇹🇳"),
    AppRegion("EG", "مصر", "🇪🇬"),
    AppRegion("SA", "السعودية", "🇸🇦"),
    AppRegion("AE", "الإمارات", "🇦🇪"),
    AppRegion("FR", "فرنسا", "🇫🇷"),
    AppRegion("GB", "بريطانيا", "🇬🇧")
)

fun regionNameOf(code: String): String =
    SUPPORTED_REGIONS.firstOrNull { it.code == code }?.name ?: code

fun regionFlagOf(code: String): String =
    SUPPORTED_REGIONS.firstOrNull { it.code == code }?.flag ?: "🌍"

data class PlatformRule(val canon: String, val patterns: List<String>)

// Exact canonical platform rules preserved from the original ALG DEAD source
val PLATFORM_RULES = listOf(
    PlatformRule("Netflix", listOf("netflix")),
    PlatformRule("Prime Video", listOf("amazon prime video", "prime video")),
    PlatformRule("Disney+", listOf("disney plus", "disney+")),
    PlatformRule("Apple TV+", listOf("apple tv plus", "apple tv+")),
    PlatformRule("Max", listOf("max", "hbo max")),
    PlatformRule("Hulu", listOf("hulu")),
    PlatformRule("Paramount+", listOf("paramount plus", "paramount+")),
    PlatformRule("Peacock", listOf("peacock")),
    PlatformRule("Shahid", listOf("shahid")),
    PlatformRule("OSN+", listOf("osn+", "osn plus")),
    PlatformRule("STARZPLAY", listOf("starzplay")),
    PlatformRule("Crunchyroll", listOf("crunchyroll")),
    PlatformRule("Viu", listOf("viu")),
    PlatformRule("WeTV", listOf("wetv")),
    PlatformRule("TOD", listOf("tod"))
)

val PLATFORM_DISPLAY_ORDER = listOf(
    "Netflix", "Prime Video", "Disney+", "Apple TV+", "Max", "Hulu",
    "Paramount+", "Peacock", "Shahid", "OSN+", "STARZPLAY",
    "Crunchyroll", "Viu", "WeTV", "TOD"
)

data class PlatformMatch(val canon: String, val score: Int)

private val EXCLUDED_PLATFORM_REGEX = Regex(
    "(with ads|ad[- ]?supported|ad[- ]?free|basic|essential|standard|premium|mobile|lite|student|trial)",
    RegexOption.IGNORE_CASE
)

fun matchPlatformName(raw: String?): PlatformMatch? {
    val n = raw.orEmpty().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ").trim()
    if (n.isEmpty()) return null
    if (EXCLUDED_PLATFORM_REGEX.containsMatchIn(n)) return null
    var best: PlatformMatch? = null
    for (rule in PLATFORM_RULES) {
        for (pat in rule.patterns) {
            val escaped = Regex.escape(pat)
            val wordBoundary = Regex("(^|[^a-z0-9])$escaped([^a-z0-9]|$)", RegexOption.IGNORE_CASE)
            val score = when {
                n == pat -> 100
                n.startsWith("$pat ") || n.endsWith(" $pat") ||
                    n == pat.replace("plus", "+") || n == pat.replace("+", " plus") -> 85
                wordBoundary.containsMatchIn(n) -> 70
                else -> 0
            }
            if (score > 0 && (best == null || score > best.score)) {
                best = PlatformMatch(rule.canon, score)
            }
        }
    }
    return best
}

private val SAFE_IMG_REGEX = Regex("^/[a-zA-Z0-9_-]+\\.(jpg|jpeg|png|webp|svg|gif|avif)$", RegexOption.IGNORE_CASE)
private val FANART_EXT_REGEX = Regex("\\.(jpg|jpeg|png|webp|svg)$", RegexOption.IGNORE_CASE)
private val IMDB_ID_REGEX = Regex("^tt\\d{5,12}$")
private val DATE_FORMAT_TL = object : ThreadLocal<SimpleDateFormat>() {
    override fun initialValue(): SimpleDateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
}

fun safeImgPath(path: String?): String? {
    if (path.isNullOrBlank()) return null
    return if (SAFE_IMG_REGEX.matches(path)) path else null
}

fun posterUrl(path: String?): String? = safeImgPath(path)?.let { "${ApiEndpoints.IMG}$it" }
fun backdropUrl(path: String?): String? = safeImgPath(path)?.let { "${ApiEndpoints.IMG_BIG}$it" }
// w1280 is crisp Full HD on mobile while cutting download & decoded RAM dramatically vs 4K original
fun detailBackdropUrl(path: String?): String? = safeImgPath(path)?.let { "${ApiEndpoints.IMG_BIG}$it" }
fun providerLogoUrl(path: String?): String? = safeImgPath(path)?.let { "${ApiEndpoints.IMG_PROVIDER}$it" }
fun castProfileUrl(path: String?): String? = safeImgPath(path)?.let { "${ApiEndpoints.IMG_CAST}$it" }

fun safeFanartUrl(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    var trimmed = raw.trim().take(600)
    return try {
        if (trimmed.startsWith("http://", ignoreCase = true)) {
            trimmed = "https://" + trimmed.substring(7)
        }
        val uri = URI(trimmed)
        if (!uri.scheme.equals("https", ignoreCase = true)) return null
        val host = uri.host?.lowercase(Locale.ROOT) ?: return null
        if (!(host == "fanart.tv" || host.endsWith(".fanart.tv"))) return null
        val path = uri.path ?: return null
        if (!FANART_EXT_REGEX.containsMatchIn(path)) return null
        trimmed
    } catch (_: Exception) {
        null
    }
}

fun safeImdbLink(imdbId: String?): String {
    if (imdbId == null || !IMDB_ID_REGEX.matches(imdbId)) {
        return "https://www.imdb.com/"
    }
    return "https://www.imdb.com/title/$imdbId/"
}

fun hasDistinctOriginal(en: String, orig: String): Boolean =
    en.isNotBlank() && orig.isNotBlank() && en.trim().lowercase(Locale.ROOT) != orig.trim().lowercase(Locale.ROOT)

fun countdownText(dateStr: String?): String {
    if (dateStr.isNullOrBlank()) return ""
    return try {
        val sdf = DATE_FORMAT_TL.get() ?: SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val parsed: Date = sdf.parse(dateStr.take(10)) ?: return ""
        val diff = ceil((parsed.time - System.currentTimeMillis()) / 86_400_000.0).toInt()
        when {
            diff < 0 -> "صدر"
            diff == 0 -> "اليوم"
            diff == 1 -> "غداً"
            else -> "بعد $diff يوم"
        }
    } catch (_: Exception) {
        ""
    }
}

@Immutable
data class PlatformBadge(
    val name: String,
    val logoUrl: String?
)

@Immutable
data class MediaItem(
    val id: Int,
    val mediaType: String, // "movie" or "tv"
    val title: String,
    val originalTitle: String,
    val posterPath: String? = null,
    val backdropPath: String? = null,
    val voteAverage: Double = 0.0,
    val voteCount: Int = 0,
    val releaseDate: String = "",
    val overview: String = "",
    val originalLanguage: String = "",
    val popularity: Double = 0.0,
    val imdbId: String? = null,
    val tvdbId: Int? = null,
    val isUpcoming: Boolean = false,
    val isSmart: Boolean = false,
    val isNew: Boolean = false,
    val platformBadge: PlatformBadge? = null
) {
    val key: String = "${if (mediaType == "tv") "tv" else "movie"}_$id"
    val year: String = releaseDate.take(4)
    val showOriginal: Boolean = hasDistinctOriginal(title, originalTitle)
    val ratingText: String? = if (voteAverage > 0.0) String.format(Locale.US, "%.1f", voteAverage) else null
    val countdown: String get() = if (isUpcoming) countdownText(releaseDate) else ""
}

@Immutable
data class PlatformProvider(
    val providerName: String,
    val movieId: Int?,
    val tvId: Int?,
    val logoPath: String?,
    val displayPriority: Int
)

@Immutable
data class WatchProviderInfo(
    val providerId: Int,
    val providerName: String,
    val logoPath: String?
)

@Immutable
data class RegionWatchData(
    val flatrate: List<WatchProviderInfo> = emptyList(),
    val free: List<WatchProviderInfo> = emptyList(),
    val ads: List<WatchProviderInfo> = emptyList(),
    val rent: List<WatchProviderInfo> = emptyList(),
    val buy: List<WatchProviderInfo> = emptyList()
) {
    val isEmpty: Boolean
        get() = flatrate.isEmpty() && free.isEmpty() && ads.isEmpty() && rent.isEmpty() && buy.isEmpty()
}

@Immutable
data class CastMember(
    val id: Int,
    val name: String,
    val character: String,
    val profilePath: String?
)

@Immutable
data class SeasonInfo(
    val id: Int,
    val seasonNumber: Int,
    val name: String,
    val episodeCount: Int,
    val airDate: String,
    val posterPath: String?
)

@Immutable
data class TrailerVideo(
    val key: String,
    val name: String,
    val type: String
)

@Immutable
data class GalleryImage(
    val url: String,
    val isPortrait: Boolean
)

@Immutable
data class FanartAssets(
    val backdrop: String? = null,
    val backdrops: List<String> = emptyList(),
    val poster: String? = null,
    val posters: List<String> = emptyList(),
    val logo: String? = null,
    val clearart: String? = null
)

@Immutable
data class MediaDetail(
    val id: Int,
    val mediaType: String,
    val title: String,
    val originalTitle: String,
    val posterPath: String?,
    val backdropPath: String?,
    val voteAverage: Double,
    val voteCount: Int,
    val releaseDate: String,
    val overview: String,
    val arabicOverview: String? = null,
    val originalLanguage: String,
    val popularity: Double,
    val runtime: Int? = null,
    val episodeRunTime: Int? = null,
    val numberOfSeasons: Int? = null,
    val numberOfEpisodes: Int? = null,
    val status: String = "",
    val budget: Long = 0L,
    val revenue: Long = 0L,
    val productionCompany: String = "",
    val imdbId: String? = null,
    val tvdbId: Int? = null,
    val genres: List<String> = emptyList(),
    val cast: List<CastMember> = emptyList(),
    val seasons: List<SeasonInfo> = emptyList(),
    val trailers: List<TrailerVideo> = emptyList(),
    val galleryImages: List<GalleryImage> = emptyList(),
    val backdrops: List<String> = emptyList(),
    val recommendations: List<MediaItem> = emptyList(),
    val watchProvidersByRegion: Map<String, RegionWatchData> = emptyMap(),
    val fanartLogo: String? = null,
    val fanartClearart: String? = null
) {
    val key: String get() = "${if (mediaType == "tv") "tv" else "movie"}_$id"
    val year: String get() = releaseDate.take(4)
    val showOriginal: Boolean get() = hasDistinctOriginal(title, originalTitle)
    val displayOverview: String get() = arabicOverview?.takeIf { it.isNotBlank() } ?: overview.ifBlank { "لا يوجد وصف متاح." }
    val ratingText: String? get() = if (voteAverage > 0.0) String.format(Locale.US, "%.1f", voteAverage) else null
    val runtimeText: String?
        get() = when {
            mediaType == "movie" && (runtime ?: 0) > 0 -> "$runtime min"
            mediaType == "tv" && (episodeRunTime ?: 0) > 0 -> "$episodeRunTime min/ep"
            else -> null
        }

    fun toMediaItem(): MediaItem = MediaItem(
        id = id,
        mediaType = mediaType,
        title = title,
        originalTitle = originalTitle,
        posterPath = posterPath,
        backdropPath = backdropPath,
        voteAverage = voteAverage,
        voteCount = voteCount,
        releaseDate = releaseDate,
        overview = overview,
        originalLanguage = originalLanguage,
        popularity = popularity,
        imdbId = imdbId,
        tvdbId = tvdbId
    )
}

@Immutable
data class UserProfile(
    val id: String,
    val name: String,
    val colorHex: Long = 0xFFE50914
)

@Immutable
data class WatchlistEntry(
    val id: Int,
    val mediaType: String,
    val title: String,
    val originalTitle: String,
    val posterPath: String?,
    val year: String
) {
    val key: String get() = "${if (mediaType == "tv") "tv" else "movie"}_$id"
    val showOriginal: Boolean get() = hasDistinctOriginal(title, originalTitle)

    fun toMediaItem(): MediaItem = MediaItem(
        id = id,
        mediaType = mediaType,
        title = title,
        originalTitle = originalTitle,
        posterPath = posterPath,
        releaseDate = if (year.isNotBlank()) "$year-01-01" else ""
    )
}

@Immutable
data class ChatMessage(
    val id: Long,
    val isUser: Boolean,
    val text: String
)

enum class PlatformMode(val key: String, val label: String) {
    MOVIES("movies", "أفلام المنصة"),
    TV("tv", "مسلسلات المنصة"),
    TOP("top", "الأفضل في المنصة"),
    ALL("all", "الكل")
}

data class SectionConfig(
    val id: String,
    val title: String,
    val path: String,
    val params: String = "",
    val forcedMediaType: String? = null
)

// Exact section configurations preserved from the original ALG DEAD source
val SECTION_CONFIGS: Map<String, SectionConfig> = linkedMapOf(
    "trending" to SectionConfig("trending", "الأكثر رواجاً", "/trending/all/day"),
    "now_playing" to SectionConfig("now_playing", "بوكس أوفيس / جديد", "/movie/now_playing", forcedMediaType = "movie"),
    "top_rated" to SectionConfig("top_rated", "الأعلى تقييماً", "/movie/top_rated", forcedMediaType = "movie"),
    "top_tv" to SectionConfig("top_tv", "أفضل المسلسلات", "/tv/top_rated", forcedMediaType = "tv"),
    "top_anime" to SectionConfig(
        "top_anime",
        "أفضل الأنميات",
        "/discover/tv",
        "&with_genres=16&with_origin_country=JP&sort_by=vote_average.desc&vote_count.gte=200",
        forcedMediaType = "tv"
    ),
    "popular_movies" to SectionConfig("popular_movies", "أفلام شائعة", "/movie/popular", forcedMediaType = "movie"),
    "popular_tv" to SectionConfig("popular_tv", "مسلسلات شائعة", "/tv/popular", forcedMediaType = "tv"),
    "anime" to SectionConfig("anime", "أنمي شائع", "/discover/tv", "&with_genres=16&sort_by=popularity.desc", forcedMediaType = "tv"),
    "action" to SectionConfig("action", "أكشن وإثارة", "/discover/movie", "&with_genres=28&sort_by=popularity.desc", forcedMediaType = "movie"),
    "scifi" to SectionConfig("scifi", "خيال علمي", "/discover/movie", "&with_genres=878&sort_by=popularity.desc", forcedMediaType = "movie"),
    "comedy" to SectionConfig("comedy", "كوميديا", "/discover/movie", "&with_genres=35&sort_by=popularity.desc", forcedMediaType = "movie"),
    "horror" to SectionConfig("horror", "رعب وغموض", "/discover/movie", "&with_genres=27&sort_by=popularity.desc", forcedMediaType = "movie")
)

@Immutable
data class HomeData(
    val trending: List<MediaItem> = emptyList(),
    val top10: List<MediaItem> = emptyList(),
    val nowPlaying: List<MediaItem> = emptyList(),
    val topRated: List<MediaItem> = emptyList(),
    val topBoxOffice: List<MediaItem> = emptyList(),
    val popularTv: List<MediaItem> = emptyList(),
    val anime: List<MediaItem> = emptyList(),
    val topTv: List<MediaItem> = emptyList(),
    val topAnime: List<MediaItem> = emptyList(),
    val upcoming: List<MediaItem> = emptyList()
) {
    val isEmpty: Boolean
        get() = trending.isEmpty() && top10.isEmpty() && nowPlaying.isEmpty() &&
            topRated.isEmpty() && topBoxOffice.isEmpty() && popularTv.isEmpty() &&
            anime.isEmpty() && topTv.isEmpty() && topAnime.isEmpty() && upcoming.isEmpty()

    fun allItems(): List<MediaItem> = buildList {
        addAll(trending); addAll(top10); addAll(nowPlaying); addAll(topRated)
        addAll(topBoxOffice); addAll(popularTv); addAll(anime)
        addAll(topTv); addAll(topAnime); addAll(upcoming)
    }
}

@Immutable
data class ToastNotice(
    val id: Long,
    val message: String,
    val accentType: String = "gray" // gold, blue, red, gray
)

enum class AppTab(val label: String) {
    HOME("الرئيسية"),
    DISCOVER("استكشاف"),
    PLATFORMS("المنصات"),
    WATCHLIST("قائمتي")
}

data class HomeSnapshot(
    val ts: Long,
    val knownKeys: Set<String>,
    val top10Keys: List<String>,
    val region: String
)

data class SmartCacheEntry(
    val bucket: Long,
    val profileId: String,
    val items: List<MediaItem>
)
