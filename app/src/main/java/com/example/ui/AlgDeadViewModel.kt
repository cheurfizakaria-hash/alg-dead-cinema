package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.ceil
import kotlin.math.max
import kotlin.random.Random

data class HeroEnrichment(
    val arabicOverview: String? = null,
    val fanartBackdrop: String? = null,
    val fanartLogo: String? = null
)

data class AlgDeadUiState(
    val isDarkMode: Boolean = true,
    val activeTab: AppTab = AppTab.HOME,
    val regionCode: String = "US",
    val isRefreshingHome: Boolean = false,
    val isInitialLoading: Boolean = true,
    val lastUpdatedMs: Long = 0L,
    val homeError: String? = null,
    val homeData: HomeData = HomeData(),
    val newKeys: Set<String> = emptySet(),
    val heroItems: List<MediaItem> = emptyList(),
    val heroIsPromo: Boolean = true,
    val heroEnrichments: Map<String, HeroEnrichment> = emptyMap(),

    // Smart 30-min recommendations
    val smartItems: List<MediaItem> = emptyList(),
    val isLoadingSmart: Boolean = false,
    val smartMinutesLeft: Int = 30,

    // Platforms
    val providers: List<PlatformProvider> = emptyList(),
    val isLoadingProviders: Boolean = false,
    val selectedPlatform: PlatformProvider? = null,
    val platformMode: PlatformMode = PlatformMode.MOVIES,
    val platformItems: List<MediaItem> = emptyList(),
    val platformPage: Int = 1,
    val platformHasMore: Boolean = false,
    val isLoadingPlatformItems: Boolean = false,

    // Section / Category list
    val activeSectionTitle: String? = null,
    val activeSectionId: String? = null,
    val sectionItems: List<MediaItem> = emptyList(),
    val isLoadingSection: Boolean = false,

    // Search
    val isSearchOpen: Boolean = false,
    val searchQuery: String = "",
    val searchSuggestions: List<MediaItem> = emptyList(),
    val isSearchingSuggestions: Boolean = false,
    val searchResults: List<MediaItem> = emptyList(),
    val isSearchingResults: Boolean = false,
    val hasSubmittedSearch: Boolean = false,
    val lastSearchSource: SearchSource? = null,
    val recentSearches: List<String> = emptyList(),

    // Detail Screen
    val detailKey: String? = null,
    val isLoadingDetail: Boolean = false,
    val detailError: String? = null,
    val detail: MediaDetail? = null,
    val detailBackStack: List<Pair<Int, String>> = emptyList(),
    val selectedTrailerIndex: Int = 0,
    val isPlayingTrailer: Boolean = false,
    val lightboxImages: List<GalleryImage> = emptyList(),
    val lightboxStartIndex: Int? = null,

    // Profiles, Watchlist, Ratings
    val profiles: List<UserProfile> = emptyList(),
    val currentProfileId: String = "default",
    val watchlist: Map<String, WatchlistEntry> = emptyMap(),
    val ratings: Map<String, Int> = emptyMap(),
    val profileWatchlistCounts: Map<String, Int> = emptyMap(),

    // Modals / Sheets
    val showProfileSheet: Boolean = false,
    val showRegionSheet: Boolean = false,
    val showDrawer: Boolean = false,
    val showRatingDialog: Boolean = false,
    val showAiSheet: Boolean = false,
    val showRouletteDialog: Boolean = false,
    val roulettePick: MediaItem? = null,
    val isRouletteSpinning: Boolean = false,

    // AI Assistant
    val aiMessages: List<ChatMessage> = listOf(
        ChatMessage(
            id = 1L,
            isUser = false,
            text = "مرحبا! أنا مساعدك السينمائي في ALG DEAD 🎬\nأخبرني ماذا تحب أن تشاهد (بالعربية أو الإنجليزية) وسأقترح لك أفلاماً ومسلسلات حقيقية بأسمائها الإنجليزية والأصلية مع القصة بالعربية."
        )
    ),
    val isAiSending: Boolean = false,

    // Local Smart Cache & Shared Cloud Vault
    val localCacheCount: Int = 0,
    val apiCallsSaved: Int = 0,
    val lastLocalSyncMs: Long = 0L,
    val sharedCloudCount: Int = 0,
    val sharedCacheHits: Int = 0,
    val userDisplayName: String = "",
    val userEmail: String = "",
    val isCloudConnected: Boolean = false,
    val isCloudFallback: Boolean = false,
    val isQuotaExceeded: Boolean = false,
    val cloudCacheCount: Int = 0,
    val lastCloudSyncMs: Long = 0L,
    val isSyncingCloud: Boolean = false,

    // Toasts
    val toasts: List<ToastNotice> = emptyList()
) {
    val currentProfile: UserProfile
        get() = profiles.firstOrNull { it.id == currentProfileId } ?: UserProfile("default", "Guest")
}

class AlgDeadViewModel(
    private val localStore: LocalStore,
    private val localCache: LocalCacheRepository,
    private val cloudCache: CloudCacheRepository? = null
) : ViewModel() {

    private var cloudWriteScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var activeUserId: String? = null
    private var activeDisplayName: String? = null
    private var activeEmail: String? = null

    private val _uiState = MutableStateFlow(AlgDeadUiState())
    val uiState: StateFlow<AlgDeadUiState> = _uiState.asStateFlow()

    private val savedApiCounter = AtomicInteger(0)
    private val sharedHitCounter = AtomicInteger(0)

    @Volatile
    private var lastFallbackToastMs: Long = 0L
    @Volatile
    private var lastSummaryRefreshMs: Long = 0L
    @Volatile
    private var lastCatalogCountRefreshMs: Long = 0L

    private val repository = MediaRepository(
        localStore = localStore,
        localCache = localCache,
        cloudCache = cloudCache,
        currentUserIdProvider = { activeUserId },
        cacheScope = cloudWriteScope,
        onCacheHit = {
            val total = savedApiCounter.incrementAndGet()
            _uiState.update { it.copy(apiCallsSaved = total) }
        },
        onSharedCacheHit = {
            val total = savedApiCounter.incrementAndGet()
            val sharedTotal = sharedHitCounter.incrementAndGet()
            _uiState.update { it.copy(apiCallsSaved = total, sharedCacheHits = sharedTotal) }
        },
        onCloudCacheUpdated = {
            val now = System.currentTimeMillis()
            if (now - lastSummaryRefreshMs > 12_000L) {
                lastSummaryRefreshMs = now
                refreshCloudCacheSummary()
            } else {
                _uiState.update { it.copy(lastCloudSyncMs = now) }
            }
        },
        onSharedCatalogUpdated = {
            val now = System.currentTimeMillis()
            if (now - lastCatalogCountRefreshMs > 10_000L) {
                lastCatalogCountRefreshMs = now
                refreshSharedVaultCount()
            }
        },
        onFallbackUsed = { quotaHit, fromCloud ->
            _uiState.update { it.copy(isCloudFallback = true, isQuotaExceeded = quotaHit) }
            val now = System.currentTimeMillis()
            if (now - lastFallbackToastMs > 30_000L) {
                lastFallbackToastMs = now
                val msg = when {
                    quotaHit && fromCloud -> "⚡ انتهى مخزن المفتاح مؤقتاً — التحويل التلقائي للمخزن السحابي نشط"
                    quotaHit -> "⚡ انتهى مخزن المفتاح مؤقتاً — التحويل التلقائي للتخزين المحفوظ نشط"
                    fromCloud -> "☁️ جُلب تلقائياً من المخزن السحابي بدون استهلاك المفتاح"
                    else -> "💾 جُلب تلقائياً من النسخة المحفوظة بدون استهلاك المفتاح"
                }
                showToast(msg, "gold")
            }
        },
        onLiveApiRecovered = {
            if (_uiState.value.isCloudFallback || _uiState.value.isQuotaExceeded) {
                _uiState.update { it.copy(isCloudFallback = false, isQuotaExceeded = false) }
            }
        }
    )

    private var smartBucket: Long = -1L
    private var smartExtraSeed: Int = 0
    private var searchSuggestJob: Job? = null
    private var toastSeq: Long = 1L
    private var chatSeq: Long = 10L
    private var detailJob: Job? = null
    private var platformJob: Job? = null
    private var sectionJob: Job? = null

    init {
        val profiles = localStore.getProfiles()
        val savedId = localStore.getCurrentProfileId()
        val activeId = if (profiles.any { it.id == savedId }) savedId else profiles.first().id
        val wl = localStore.getWatchlist(activeId)
        val rt = localStore.getRatings(activeId)
        val counts = profiles.associate { it.id to localStore.getWatchlist(it.id).size }

        _uiState.update {
            it.copy(
                isDarkMode = localStore.isDarkMode(),
                regionCode = localStore.getRegion(),
                profiles = profiles,
                currentProfileId = activeId,
                watchlist = wl,
                ratings = rt,
                profileWatchlistCounts = counts,
                recentSearches = localStore.getRecentSearches(),
                smartMinutesLeft = computeSmartMinutesLeft()
            )
        }

        // Observe persistent local Room cache stats reactively
        viewModelScope.launch {
            localCache.cacheCountFlow.collect { count ->
                _uiState.update { it.copy(localCacheCount = count) }
            }
        }
        viewModelScope.launch {
            localCache.latestUpdatedFlow.collect { ts ->
                if (ts != null && ts > 0L) {
                    _uiState.update { it.copy(lastLocalSyncMs = ts) }
                }
            }
        }

        loadProviders()
        refreshHome(manual = false, deltaOnly = false)
        loadSmartRecommendations(force = false)
        startPeriodicLoops()
    }

    override fun onCleared() {
        cloudWriteScope.cancel()
        super.onCleared()
    }

    fun onGoogleUserChanged(userId: String?, displayName: String?, email: String?) {
        if (userId == activeUserId) return
        activeUserId = userId
        activeDisplayName = displayName
        activeEmail = email
        if (userId.isNullOrBlank()) {
            _uiState.update {
                it.copy(
                    isCloudConnected = false,
                    userDisplayName = "",
                    userEmail = "",
                    cloudCacheCount = 0,
                    sharedCloudCount = 0,
                    lastCloudSyncMs = 0L,
                    isSyncingCloud = false
                )
            }
            return
        }
        _uiState.update {
            it.copy(
                isCloudConnected = true,
                userDisplayName = displayName.orEmpty().ifBlank { email.orEmpty().substringBefore("@") },
                userEmail = email.orEmpty()
            )
        }
        bootstrapCloudSync(userId)
    }

    private fun bootstrapCloudSync(uid: String) {
        val repo = cloudCache ?: return
        viewModelScope.launch {
            if (activeUserId != uid) return@launch
            _uiState.update { it.copy(isSyncingCloud = true) }
            val stateSnap = _uiState.value
            repo.ensureUserAccount(
                userId = uid,
                displayName = activeDisplayName,
                regionCode = stateSnap.regionCode,
                darkMode = stateSnap.isDarkMode
            )

            // Sync profiles: pull from cloud if present, otherwise seed cloud with local profiles
            val cloudProfiles = repo.fetchProfiles(uid).getOrNull().orEmpty()
            val mergedProfiles = if (cloudProfiles.isNotEmpty()) {
                val byId = linkedMapOf<String, UserProfile>()
                cloudProfiles.forEach { byId[it.id] = it }
                stateSnap.profiles.forEach { localP ->
                    if (!byId.containsKey(localP.id)) {
                        byId[localP.id] = localP
                        repo.upsertProfile(uid, localP)
                    }
                }
                byId.values.toList()
            } else {
                stateSnap.profiles.forEach { repo.upsertProfile(uid, it) }
                stateSnap.profiles
            }
            localStore.saveProfiles(mergedProfiles)

            // Sync watchlist across profiles
            val cloudWl = repo.fetchAllWatchlist(uid).getOrNull().orEmpty()
            mergedProfiles.forEach { p ->
                val localMap = localStore.getWatchlist(p.id)
                val remoteMap = cloudWl[p.id].orEmpty()
                val merged = linkedMapOf<String, WatchlistEntry>()
                merged.putAll(remoteMap)
                localMap.forEach { (k, entry) ->
                    if (!merged.containsKey(k)) {
                        merged[k] = entry
                        repo.upsertWatchlistItem(uid, p.id, entry)
                    }
                }
                localStore.saveWatchlist(p.id, merged)
            }

            // Sync ratings across profiles
            val cloudRt = repo.fetchAllRatings(uid).getOrNull().orEmpty()
            mergedProfiles.forEach { p ->
                val localMap = localStore.getRatings(p.id)
                val remoteMap = cloudRt[p.id].orEmpty()
                val merged = linkedMapOf<String, Int>()
                merged.putAll(remoteMap)
                localMap.forEach { (k, score) ->
                    if (!merged.containsKey(k)) {
                        merged[k] = score
                        repo.upsertRating(uid, p.id, k, score)
                    }
                }
                localStore.saveRatings(p.id, merged)
            }

            val activeId = if (mergedProfiles.any { it.id == _uiState.value.currentProfileId }) {
                _uiState.value.currentProfileId
            } else {
                mergedProfiles.first().id
            }
            val activeCounts = mergedProfiles.associate { it.id to localStore.getWatchlist(it.id).size }

            _uiState.update {
                it.copy(
                    profiles = mergedProfiles,
                    currentProfileId = activeId,
                    watchlist = localStore.getWatchlist(activeId),
                    ratings = localStore.getRatings(activeId),
                    profileWatchlistCounts = activeCounts,
                    isSyncingCloud = false
                )
            }
            refreshCloudCacheSummary()
            refreshSharedVaultCount()
        }
    }

    private fun refreshSharedVaultCount() {
        val uid = activeUserId ?: return
        val repo = cloudCache ?: return
        cloudWriteScope.launch {
            val count = repo.getSharedCatalogCount(uid)
            _uiState.update { it.copy(sharedCloudCount = max(count, it.sharedCloudCount)) }
        }
    }

    private fun refreshCloudCacheSummary() {
        val uid = activeUserId ?: return
        val repo = cloudCache ?: return
        cloudWriteScope.launch {
            val res = repo.getCacheSummary(uid)
            res.onSuccess { (count, latestMs) ->
                _uiState.update {
                    it.copy(
                        cloudCacheCount = count,
                        lastCloudSyncMs = if (latestMs > 0L) latestMs else it.lastCloudSyncMs
                    )
                }
                repo.updatePreferences(
                    userId = uid,
                    regionCode = _uiState.value.regionCode,
                    darkMode = _uiState.value.isDarkMode,
                    cacheCount = count
                )
            }
        }
    }

    fun checkNewItemsOnly() {
        refreshHome(manual = true, deltaOnly = true)
    }

    fun syncNowToCloud() {
        val uid = activeUserId
        val repo = cloudCache
        if (uid.isNullOrBlank() || repo == null) {
            checkNewItemsOnly()
            return
        }
        if (_uiState.value.isSyncingCloud) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncingCloud = true) }
            showToast("☁️ جاري المزامنة السحابية...", "blue")
            val region = _uiState.value.regionCode
            repository.fetchAllHomeData(region, deltaOnly = true, forceRefresh = false)
            repository.loadProviders(region)
            repo.updatePreferences(
                userId = uid,
                regionCode = region,
                darkMode = _uiState.value.isDarkMode
            )
            val summary = repo.getCacheSummary(uid).getOrNull()
            _uiState.update {
                it.copy(
                    isSyncingCloud = false,
                    cloudCacheCount = summary?.first ?: it.cloudCacheCount,
                    lastCloudSyncMs = summary?.second?.takeIf { ms -> ms > 0L } ?: System.currentTimeMillis()
                )
            }
            showToast("✅ تمت المزامنة السحابية (${_uiState.value.cloudCacheCount} عنصر)", "gold")
        }
    }

    fun clearAllCache() {
        viewModelScope.launch {
            val localDeleted = localCache.clearAll()
            savedApiCounter.set(0)
            var cloudDeleted = 0
            val uid = activeUserId
            val repo = cloudCache
            if (!uid.isNullOrBlank() && repo != null) {
                cloudDeleted = repo.clearApiCache(uid).getOrDefault(0)
                repo.updatePreferences(
                    userId = uid,
                    regionCode = _uiState.value.regionCode,
                    darkMode = _uiState.value.isDarkMode,
                    cacheCount = 0
                )
            }
            _uiState.update {
                it.copy(
                    apiCallsSaved = 0,
                    cloudCacheCount = 0,
                    isCloudFallback = false,
                    isQuotaExceeded = false
                )
            }
            val msg = if (cloudDeleted > 0) {
                "🗑️ تم مسح التخزين المحلي ($localDeleted) والسحابي ($cloudDeleted)"
            } else {
                "🗑️ تم مسح $localDeleted عنصر من التخزين المحلي"
            }
            showToast(msg, "gray")
        }
    }

    private fun startPeriodicLoops() {
        // Smart 30-min countdown & rotation ticker
        viewModelScope.launch {
            while (true) {
                delay(60_000L)
                val mins = computeSmartMinutesLeft()
                _uiState.update { it.copy(smartMinutesLeft = mins) }
                val bucket = currentSmartBucket()
                if (bucket != smartBucket && smartBucket >= 0L) {
                    loadSmartRecommendations(force = true)
                    showToast("✨ تم تحديث الاقتراحات الذكية تلقائياً", "blue")
                }
            }
        }
        // Incremental delta check every 30 minutes (saves API quota dramatically)
        viewModelScope.launch {
            while (true) {
                delay(30 * 60_000L)
                refreshHome(manual = false, deltaOnly = true)
            }
        }
    }

    private fun currentSmartBucket(): Long = System.currentTimeMillis() / (30L * 60_000L)

    private fun computeSmartMinutesLeft(): Int {
        val now = System.currentTimeMillis()
        val period = 30L * 60_000L
        val next = (now / period + 1L) * period
        return max(1, ceil((next - now) / 60_000.0).toInt())
    }

    fun showToast(message: String, type: String = "gray") {
        val id = toastSeq++
        val notice = ToastNotice(id, message, type)
        _uiState.update { s ->
            s.copy(toasts = (s.toasts + notice).takeLast(3))
        }
        viewModelScope.launch {
            delay(4200L)
            _uiState.update { s -> s.copy(toasts = s.toasts.filterNot { it.id == id }) }
        }
    }

    fun dismissToast(id: Long) {
        _uiState.update { s -> s.copy(toasts = s.toasts.filterNot { it.id == id }) }
    }

    fun toggleDarkMode() {
        val next = !_uiState.value.isDarkMode
        localStore.setDarkMode(next)
        _uiState.update { it.copy(isDarkMode = next) }
        val uid = activeUserId
        if (!uid.isNullOrBlank() && cloudCache != null) {
            cloudWriteScope.launch {
                cloudCache.updatePreferences(uid, _uiState.value.regionCode, next)
            }
        }
        showToast(if (next) "🌙 تم تفعيل الوضع السينمائي الليلي" else "☀️ تم تفعيل الوضع النهاري", "blue")
    }

    fun selectTab(tab: AppTab) {
        _uiState.update {
            it.copy(
                activeTab = tab,
                activeSectionTitle = null,
                activeSectionId = null,
                selectedPlatform = if (tab == AppTab.PLATFORMS) it.selectedPlatform else null
            )
        }
    }

    fun setRegion(code: String) {
        if (SUPPORTED_REGIONS.none { it.code == code }) return
        localStore.setRegion(code)
        _uiState.update { it.copy(regionCode = code, showRegionSheet = false) }
        val uid = activeUserId
        if (!uid.isNullOrBlank() && cloudCache != null) {
            cloudWriteScope.launch {
                cloudCache.updatePreferences(uid, code, _uiState.value.isDarkMode)
            }
        }
        loadProviders()
        refreshHome(manual = false, deltaOnly = false)
        _uiState.value.selectedPlatform?.let { p ->
            loadPlatformContent(p, reset = true)
        }
        showToast("🌍 المنطقة: ${regionFlagOf(code)} ${regionNameOf(code)}", "blue")
    }

    fun refreshHome(manual: Boolean = true, deltaOnly: Boolean = false) {
        if (_uiState.value.isRefreshingHome) return
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshingHome = true, homeError = null) }
            try {
                val region = _uiState.value.regionCode
                val data = repository.fetchAllHomeData(
                    regionCode = region,
                    deltaOnly = deltaOnly,
                    forceRefresh = manual && !deltaOnly
                )
                if (data.isEmpty) {
                    _uiState.update {
                        it.copy(
                            isRefreshingHome = false,
                            isInitialLoading = false,
                            homeError = if (it.homeData.isEmpty) "تعذر تحميل البيانات. تحقق من الاتصال بالإنترنت." else null
                        )
                    }
                    if (manual) showToast("⚠️ تعذر التحديث، تحقق من الاتصال", "red")
                    return@launch
                }

                // Snapshot diffing matching original HTML
                val prev = localStore.getSnapshot()
                val regionChanged = prev != null && prev.region != region
                val isFirst = prev == null || prev.ts == 0L || regionChanged
                val prevKnown = prev?.knownKeys ?: emptySet()
                val allItems = data.allItems()
                val newKeys = if (!isFirst) {
                    allItems.filterNot { it.isUpcoming }.map { it.key }.filter { it !in prevKnown }.toSet()
                } else emptySet()

                val newTop10Keys = data.top10.map { it.key }
                val rankingChanged = !isFirst && prev != null && prev.top10Keys.isNotEmpty() && prev.top10Keys != newTop10Keys

                val upHero = data.upcoming.filter { it.backdropPath != null || it.posterPath != null }.take(5)
                val heroIsPromo = upHero.isNotEmpty()
                val heroItems = if (heroIsPromo) upHero else data.trending.filter { it.backdropPath != null || it.posterPath != null }.take(5)

                val flaggedData = data.copy(
                    trending = data.trending.map { it.copy(isNew = it.key in newKeys) },
                    top10 = data.top10.map { it.copy(isNew = it.key in newKeys) },
                    nowPlaying = data.nowPlaying.map { it.copy(isNew = it.key in newKeys) },
                    topRated = data.topRated.map { it.copy(isNew = it.key in newKeys) },
                    topBoxOffice = data.topBoxOffice.map { it.copy(isNew = it.key in newKeys) },
                    popularTv = data.popularTv.map { it.copy(isNew = it.key in newKeys) },
                    anime = data.anime.map { it.copy(isNew = it.key in newKeys) },
                    topTv = data.topTv.map { it.copy(isNew = it.key in newKeys) },
                    topAnime = data.topAnime.map { it.copy(isNew = it.key in newKeys) }
                )

                val nextKnown = (prevKnown + allItems.map { it.key }).toList().takeLast(2000).toSet()
                localStore.saveSnapshot(HomeSnapshot(System.currentTimeMillis(), nextKnown, newTop10Keys, region))

                _uiState.update {
                    it.copy(
                        isRefreshingHome = false,
                        isInitialLoading = false,
                        lastUpdatedMs = System.currentTimeMillis(),
                        homeData = flaggedData,
                        newKeys = newKeys,
                        heroItems = heroItems,
                        heroIsPromo = heroIsPromo,
                        homeError = null
                    )
                }

                // Enrich hero items ONLY if not already enriched in memory/cache (saves API calls!)
                enrichHeroItems(heroItems, onlyMissing = deltaOnly || !manual)

                // Permanently archive all Home movies/TV series into local & shared vault (deduplicated)
                repository.archiveItemsPermanently(allItems, maxCloudItems = 20)

                if (!isFirst) {
                    val news = allItems.filter { !it.isUpcoming && it.key in newKeys }
                        .distinctBy { it.key }
                        .sortedByDescending { it.popularity }
                        .take(2)
                    news.forEach { it ->
                        showToast("🎬 جديد: ${it.title}${if (it.year.isNotBlank()) " (${it.year})" else ""}", "gold")
                    }
                    if (rankingChanged) showToast("📊 تم تحديث ترتيب أفضل 10 أفلام", "blue")
                }

                if (manual) {
                    if (deltaOnly) {
                        val msg = if (newKeys.isNotEmpty()) {
                            "✨ تم جلب ${newKeys.size} عمل جديد فقط وحفظ الباقي"
                        } else {
                            "💾 لا توجد أعمال جديدة — يتم العرض من التخزين"
                        }
                        showToast(msg, "blue")
                    } else {
                        showToast("✅ تم تحديث جميع القوائم وحفظها في التخزين", "gray")
                        loadSmartRecommendations(force = true)
                        _uiState.value.selectedPlatform?.let { p -> loadPlatformContent(p, reset = true) }
                    }
                }
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        isRefreshingHome = false,
                        isInitialLoading = false,
                        homeError = if (it.homeData.isEmpty) "تعذر الاتصال بالخادم" else null
                    )
                }
                if (manual) showToast("⚠️ فشل التحديث، حاول مجدداً", "red")
            }
        }
    }

    private fun enrichHeroItems(items: List<MediaItem>, onlyMissing: Boolean = true) {
        items.forEach { item ->
            if (onlyMissing && _uiState.value.heroEnrichments.containsKey(item.key)) return@forEach
            viewModelScope.launch {
                val arOv = repository.fetchArabicOverview(item.mediaType, item.id, item.overview)
                val tvdb = if (item.mediaType == "tv") repository.fetchTvdbId(item.id) else null
                val fa = repository.fetchFanart(item.mediaType, item.id, item.imdbId, tvdb, item.originalLanguage)
                _uiState.update { s ->
                    val next = s.heroEnrichments.toMutableMap()
                    next[item.key] = HeroEnrichment(
                        arabicOverview = arOv.takeIf { it.isNotBlank() },
                        fanartBackdrop = fa?.backdrop,
                        fanartLogo = fa?.logo
                    )
                    s.copy(heroEnrichments = next)
                }
                if (arOv.isNotBlank()) {
                    repository.indexMediaItemToSharedCatalog(item, arabicOverview = arOv)
                }
            }
        }
    }

    fun loadSmartRecommendations(force: Boolean = false, shuffle: Boolean = false) {
        val bucket = currentSmartBucket()
        val profileId = _uiState.value.currentProfileId
        if (shuffle) {
            smartExtraSeed += Random.nextInt(1, 50)
        }
        if (!force && !shuffle) {
            val cached = localStore.getSmartCache()
            if (cached != null && cached.bucket == bucket && cached.profileId == profileId && cached.items.isNotEmpty()) {
                smartBucket = bucket
                _uiState.update { it.copy(smartItems = cached.items, smartMinutesLeft = computeSmartMinutesLeft()) }
                return
            }
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingSmart = true) }
            val wlList = _uiState.value.watchlist.values.toList()
            val items = repository.buildSmartRecommendations(bucket, profileId, wlList, smartExtraSeed)
            smartBucket = bucket
            if (items.isNotEmpty() && !shuffle) {
                localStore.saveSmartCache(SmartCacheEntry(bucket, profileId, items))
            }
            if (items.isNotEmpty()) {
                repository.archiveItemsPermanently(items, maxCloudItems = 12)
            }
            _uiState.update {
                it.copy(
                    smartItems = items,
                    isLoadingSmart = false,
                    smartMinutesLeft = computeSmartMinutesLeft()
                )
            }
            if (shuffle && items.isNotEmpty()) {
                showToast("🎲 تم توليد تشكيلة ذكية جديدة لك!", "gold")
            }
        }
    }

    fun loadProviders() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingProviders = true) }
            val list = repository.loadProviders(_uiState.value.regionCode)
            _uiState.update { it.copy(providers = list, isLoadingProviders = false) }
        }
    }

    fun openPlatform(provider: PlatformProvider) {
        val defaultMode = if (provider.movieId != null) PlatformMode.MOVIES else PlatformMode.TV
        _uiState.update {
            it.copy(
                activeTab = AppTab.PLATFORMS,
                selectedPlatform = provider,
                platformMode = defaultMode,
                platformItems = emptyList(),
                platformPage = 1,
                platformHasMore = true,
                activeSectionTitle = null,
                activeSectionId = null
            )
        }
        loadPlatformContent(provider, reset = true)
    }

    fun closePlatformDetail() {
        _uiState.update { it.copy(selectedPlatform = null) }
    }

    fun setPlatformMode(mode: PlatformMode) {
        val provider = _uiState.value.selectedPlatform ?: return
        if (_uiState.value.platformMode == mode) return
        _uiState.update { it.copy(platformMode = mode, platformPage = 1, platformHasMore = true, platformItems = emptyList()) }
        loadPlatformContent(provider, reset = true)
    }

    fun loadMorePlatformContent() {
        val s = _uiState.value
        val provider = s.selectedPlatform ?: return
        if (s.isLoadingPlatformItems || !s.platformHasMore) return
        _uiState.update { it.copy(platformPage = s.platformPage + 1) }
        loadPlatformContent(provider, reset = false)
    }

    private fun loadPlatformContent(provider: PlatformProvider, reset: Boolean) {
        platformJob?.cancel()
        platformJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingPlatformItems = true) }
            val page = if (reset) 1 else _uiState.value.platformPage
            val (items, hasMore) = repository.loadPlatformContent(
                provider = provider,
                regionCode = _uiState.value.regionCode,
                mode = _uiState.value.platformMode,
                page = page
            )
            if (items.isNotEmpty()) {
                repository.archiveItemsPermanently(items, maxCloudItems = 15)
            }
            _uiState.update { s ->
                val combined = if (reset) items else (s.platformItems + items).distinctBy { it.key }
                s.copy(
                    platformItems = combined,
                    platformPage = page,
                    platformHasMore = hasMore,
                    isLoadingPlatformItems = false
                )
            }
        }
    }

    fun openSection(sectionId: String) {
        val cfg = SECTION_CONFIGS[sectionId] ?: return
        sectionJob?.cancel()
        _uiState.update {
            it.copy(
                activeSectionId = sectionId,
                activeSectionTitle = cfg.title,
                sectionItems = emptyList(),
                isLoadingSection = true,
                showDrawer = false,
                selectedPlatform = null
            )
        }
        sectionJob = viewModelScope.launch {
            val items = repository.loadSection(cfg)
            if (items.isNotEmpty()) {
                repository.archiveItemsPermanently(items, maxCloudItems = 15)
            }
            _uiState.update { it.copy(sectionItems = items, isLoadingSection = false) }
        }
    }

    fun closeSection() {
        _uiState.update { it.copy(activeSectionId = null, activeSectionTitle = null, sectionItems = emptyList()) }
    }

    // Search
    fun openSearch() {
        _uiState.update { it.copy(isSearchOpen = true) }
    }

    fun closeSearch() {
        searchSuggestJob?.cancel()
        _uiState.update {
            it.copy(
                isSearchOpen = false,
                searchSuggestions = emptyList(),
                isSearchingSuggestions = false
            )
        }
    }

    fun onSearchQueryChange(query: String) {
        val capped = query.take(80)
        _uiState.update { it.copy(searchQuery = capped, hasSubmittedSearch = false, lastSearchSource = null) }
        searchSuggestJob?.cancel()
        if (capped.trim().length < 2) {
            _uiState.update { it.copy(searchSuggestions = emptyList(), isSearchingSuggestions = false) }
            return
        }
        searchSuggestJob = viewModelScope.launch {
            delay(180L)
            _uiState.update { it.copy(isSearchingSuggestions = true) }
            // Zero-API typing suggestions: strictly check Local Archive & Shared Cloud Vault only!
            val resp = repository.searchMultiSmart(capped, forceLiveApi = false, allowLiveApi = false)
            _uiState.update {
                it.copy(
                    searchSuggestions = resp.items.take(8),
                    lastSearchSource = if (resp.items.isNotEmpty()) resp.source else null,
                    isSearchingSuggestions = false
                )
            }
        }
    }

    fun submitSearch(overrideQuery: String? = null, forceLiveApi: Boolean = false) {
        val q = (overrideQuery ?: _uiState.value.searchQuery).trim()
        if (q.isEmpty()) return
        searchSuggestJob?.cancel()
        val updatedRecent = (listOf(q) + _uiState.value.recentSearches.filterNot { it.equals(q, ignoreCase = true) }).take(8)
        localStore.saveRecentSearches(updatedRecent)

        _uiState.update {
            it.copy(
                searchQuery = q,
                recentSearches = updatedRecent,
                isSearchingResults = true,
                hasSubmittedSearch = true,
                lastSearchSource = null,
                searchSuggestions = emptyList()
            )
        }
        viewModelScope.launch {
            val resp = repository.searchMultiSmart(q, forceLiveApi = forceLiveApi)
            _uiState.update {
                it.copy(
                    searchResults = resp.items,
                    lastSearchSource = resp.source,
                    isSearchingResults = false
                )
            }
            when {
                resp.source == SearchSource.SHARED_CLOUD_EXACT || resp.source == SearchSource.SHARED_CLOUD_CATALOG -> {
                    showToast("☁️ جُلب من المخزون السحابي المشترك بدون استهلاك API", "gold")
                }
                resp.source == SearchSource.LIVE_API && resp.items.isNotEmpty() && _uiState.value.isCloudConnected -> {
                    showToast("✨ تم حفظ النتائج في المخزون السحابي ليستفيد منها الجميع", "blue")
                }
            }
        }
    }

    fun removeRecentSearch(q: String) {
        val updated = _uiState.value.recentSearches.filterNot { it == q }
        localStore.saveRecentSearches(updated)
        _uiState.update { it.copy(recentSearches = updated) }
    }

    // Details
    fun openDetails(id: Int, mediaType: String, pushCurrentToBackStack: Boolean = false) {
        val mt = if (mediaType == "tv") "tv" else "movie"
        val current = _uiState.value.detail
        val nextStack = if (pushCurrentToBackStack && current != null) {
            _uiState.value.detailBackStack + (current.id to current.mediaType)
        } else {
            emptyList()
        }
        detailJob?.cancel()
        _uiState.update {
            it.copy(
                detailKey = "${mt}_$id",
                isLoadingDetail = true,
                detailError = null,
                detail = null,
                detailBackStack = nextStack,
                selectedTrailerIndex = 0,
                isPlayingTrailer = false,
                isSearchOpen = false,
                showRouletteDialog = false
            )
        }
        detailJob = viewModelScope.launch {
            val d = repository.fetchDetails(id, mt)
            if (d == null) {
                _uiState.update { it.copy(isLoadingDetail = false, detailError = "تعذر تحميل تفاصيل هذا العمل.") }
                return@launch
            }
            _uiState.update { it.copy(detail = d, isLoadingDetail = false) }

            // Index opened movie/TV summary into the shared cloud catalog so future searches hit the vault
            repository.indexMediaItemToSharedCatalog(
                MediaItem(
                    id = d.id,
                    mediaType = d.mediaType,
                    title = d.title,
                    originalTitle = d.originalTitle,
                    posterPath = d.posterPath,
                    backdropPath = d.backdropPath,
                    voteAverage = d.voteAverage,
                    voteCount = d.voteCount,
                    releaseDate = d.releaseDate,
                    overview = d.overview,
                    originalLanguage = d.originalLanguage,
                    popularity = d.popularity
                )
            )

            // Async enrich Arabic overview + Fanart HD assets
            launch {
                val arOv = repository.fetchArabicOverview(mt, id, d.overview)
                if (arOv.isNotBlank()) {
                    _uiState.update { s ->
                        if (s.detail?.id == id && s.detail.mediaType == mt) {
                            s.copy(detail = s.detail.copy(arabicOverview = arOv))
                        } else s
                    }
                    repository.indexMediaItemToSharedCatalog(
                        MediaItem(
                            id = d.id,
                            mediaType = d.mediaType,
                            title = d.title,
                            originalTitle = d.originalTitle,
                            posterPath = d.posterPath,
                            backdropPath = d.backdropPath,
                            voteAverage = d.voteAverage,
                            voteCount = d.voteCount,
                            releaseDate = d.releaseDate,
                            overview = d.overview,
                            originalLanguage = d.originalLanguage,
                            popularity = d.popularity
                        ),
                        arabicOverview = arOv
                    )
                }
            }
            launch {
                val fa = repository.fetchFanart(mt, id, d.imdbId, d.tvdbId, d.originalLanguage) ?: return@launch
                _uiState.update { s ->
                    val cur = s.detail ?: return@update s
                    if (cur.id != id || cur.mediaType != mt) return@update s
                    val mergedBacks = (fa.backdrops + cur.backdrops).distinct().take(12)
                    s.copy(
                        detail = cur.copy(
                            backdrops = mergedBacks,
                            fanartLogo = fa.logo,
                            fanartClearart = fa.clearart
                        )
                    )
                }
            }
        }
    }

    fun closeDetails() {
        val stack = _uiState.value.detailBackStack
        if (stack.isNotEmpty()) {
            val (prevId, prevType) = stack.last()
            _uiState.update { it.copy(detailBackStack = stack.dropLast(1)) }
            openDetails(prevId, prevType, pushCurrentToBackStack = false)
            return
        }
        detailJob?.cancel()
        _uiState.update {
            it.copy(
                detailKey = null,
                detail = null,
                isLoadingDetail = false,
                detailError = null,
                isPlayingTrailer = false,
                lightboxStartIndex = null
            )
        }
    }

    fun selectTrailer(index: Int, autoPlay: Boolean = true) {
        _uiState.update { it.copy(selectedTrailerIndex = index, isPlayingTrailer = autoPlay) }
    }

    fun openLightbox(images: List<GalleryImage>, index: Int) {
        _uiState.update { it.copy(lightboxImages = images, lightboxStartIndex = index.coerceIn(0, (images.size - 1).coerceAtLeast(0))) }
    }

    fun closeLightbox() {
        _uiState.update { it.copy(lightboxStartIndex = null) }
    }

    // Watchlist & Ratings
    fun toggleWatchlist(item: MediaItem) {
        val k = item.key
        val current = _uiState.value.watchlist.toMutableMap()
        val pid = _uiState.value.currentProfileId
        val addedEntry: WatchlistEntry?
        val added = if (current.containsKey(k)) {
            current.remove(k)
            addedEntry = null
            false
        } else {
            val entry = WatchlistEntry(
                id = item.id,
                mediaType = item.mediaType,
                title = item.title,
                originalTitle = item.originalTitle,
                posterPath = item.posterPath,
                year = item.year
            )
            current[k] = entry
            addedEntry = entry
            true
        }
        localStore.saveWatchlist(pid, current)
        val uid = activeUserId
        if (!uid.isNullOrBlank() && cloudCache != null) {
            cloudWriteScope.launch {
                if (addedEntry != null) {
                    cloudCache.upsertWatchlistItem(uid, pid, addedEntry)
                } else {
                    cloudCache.deleteWatchlistItem(uid, pid, k)
                }
            }
        }
        _uiState.update { s ->
            val counts = s.profileWatchlistCounts.toMutableMap()
            counts[pid] = current.size
            s.copy(watchlist = current, profileWatchlistCounts = counts)
        }
        showToast(if (added) "✅ أُضيف إلى قائمة المشاهدة" else "🗑️ أُزيل من قائمة المشاهدة", if (added) "gold" else "gray")
    }

    fun removeWatchlistEntry(entry: WatchlistEntry) {
        val current = _uiState.value.watchlist.toMutableMap()
        current.remove(entry.key)
        val pid = _uiState.value.currentProfileId
        localStore.saveWatchlist(pid, current)
        val uid = activeUserId
        if (!uid.isNullOrBlank() && cloudCache != null) {
            cloudWriteScope.launch {
                cloudCache.deleteWatchlistItem(uid, pid, entry.key)
            }
        }
        _uiState.update { s ->
            val counts = s.profileWatchlistCounts.toMutableMap()
            counts[pid] = current.size
            s.copy(watchlist = current, profileWatchlistCounts = counts)
        }
        showToast("🗑️ أُزيل من قائمتك", "gray")
    }

    fun setRating(mediaKey: String, score: Int?) {
        val current = _uiState.value.ratings.toMutableMap()
        val pid = _uiState.value.currentProfileId
        val uid = activeUserId
        if (score == null || score !in 1..10) {
            current.remove(mediaKey)
            if (!uid.isNullOrBlank() && cloudCache != null) {
                cloudWriteScope.launch { cloudCache.deleteRating(uid, pid, mediaKey) }
            }
            showToast("تم مسح تقييمك", "gray")
        } else {
            current[mediaKey] = score
            if (!uid.isNullOrBlank() && cloudCache != null) {
                cloudWriteScope.launch { cloudCache.upsertRating(uid, pid, mediaKey, score) }
            }
            showToast("⭐ تم حفظ تقييمك: $score/10", "gold")
        }
        localStore.saveRatings(pid, current)
        _uiState.update { it.copy(ratings = current, showRatingDialog = false) }
    }

    // Profiles
    fun switchProfile(id: String) {
        if (_uiState.value.profiles.none { it.id == id }) return
        localStore.setCurrentProfileId(id)
        val wl = localStore.getWatchlist(id)
        val rt = localStore.getRatings(id)
        _uiState.update {
            it.copy(
                currentProfileId = id,
                watchlist = wl,
                ratings = rt,
                showProfileSheet = false
            )
        }
        loadSmartRecommendations(force = true)
        val name = _uiState.value.currentProfile.name
        showToast("👤 الملف النشط: $name", "blue")
    }

    fun createProfile(rawName: String) {
        val name = rawName.trim().take(24)
        if (name.isEmpty()) return
        val id = "u${System.currentTimeMillis().toString(36)}${Random.nextInt(100, 999)}"
        val color = LocalStore.PROFILE_COLORS[_uiState.value.profiles.size % LocalStore.PROFILE_COLORS.size]
        val newProfile = UserProfile(id, name, color)
        val nextProfiles = _uiState.value.profiles + newProfile
        localStore.saveProfiles(nextProfiles)
        val uid = activeUserId
        if (!uid.isNullOrBlank() && cloudCache != null) {
            cloudWriteScope.launch { cloudCache.upsertProfile(uid, newProfile) }
        }
        _uiState.update { s ->
            val counts = s.profileWatchlistCounts.toMutableMap()
            counts[id] = 0
            s.copy(profiles = nextProfiles, profileWatchlistCounts = counts)
        }
        switchProfile(id)
        showToast("✅ تم إنشاء ملف \"$name\" بنجاح", "gold")
    }

    fun deleteProfile(id: String) {
        val currentProfiles = _uiState.value.profiles
        if (currentProfiles.size <= 1) return
        val nextProfiles = currentProfiles.filterNot { it.id == id }
        localStore.saveProfiles(nextProfiles)
        localStore.deleteProfileData(id)
        val uid = activeUserId
        if (!uid.isNullOrBlank() && cloudCache != null) {
            cloudWriteScope.launch { cloudCache.deleteProfile(uid, id) }
        }
        val nextActive = if (_uiState.value.currentProfileId == id) nextProfiles.first().id else _uiState.value.currentProfileId
        localStore.setCurrentProfileId(nextActive)
        val counts = nextProfiles.associate { it.id to localStore.getWatchlist(it.id).size }
        _uiState.update {
            it.copy(
                profiles = nextProfiles,
                currentProfileId = nextActive,
                watchlist = localStore.getWatchlist(nextActive),
                ratings = localStore.getRatings(nextActive),
                profileWatchlistCounts = counts
            )
        }
        loadSmartRecommendations(force = true)
        showToast("🗑️ تم حذف الملف الشخصي", "gray")
    }

    // Movie Roulette ("اختر لي فيلماً")
    fun spinMovieRoulette() {
        val s = _uiState.value
        val pool = (s.homeData.trending + s.homeData.topRated + s.homeData.topTv + s.smartItems + s.homeData.topBoxOffice)
            .filter { it.posterPath != null }
            .distinctBy { it.key }
        if (pool.isEmpty()) {
            showToast("انتظر قليلاً حتى يتم تحميل الأفلام", "gray")
            return
        }
        _uiState.update { it.copy(showRouletteDialog = true, isRouletteSpinning = true) }
        viewModelScope.launch {
            repeat(8) {
                delay(75L)
                _uiState.update { st -> st.copy(roulettePick = pool.random()) }
            }
            val finalPick = pool.filter { it.voteAverage >= 7.0 }.ifEmpty { pool }.random()
            _uiState.update { it.copy(roulettePick = finalPick, isRouletteSpinning = false) }
        }
    }

    fun dismissRoulette() {
        _uiState.update { it.copy(showRouletteDialog = false, isRouletteSpinning = false) }
    }

    // Modals toggles
    fun setShowProfileSheet(show: Boolean) = _uiState.update { it.copy(showProfileSheet = show) }
    fun setShowRegionSheet(show: Boolean) = _uiState.update { it.copy(showRegionSheet = show) }
    fun setShowDrawer(show: Boolean) = _uiState.update { it.copy(showDrawer = show) }
    fun setShowRatingDialog(show: Boolean) = _uiState.update { it.copy(showRatingDialog = show) }
    fun setShowAiSheet(show: Boolean) = _uiState.update { it.copy(showAiSheet = show) }

    // AI Assistant
    fun sendAiMessage(text: String) {
        val clean = text.trim().take(300)
        if (clean.isEmpty() || _uiState.value.isAiSending) return
        val userMsg = ChatMessage(chatSeq++, isUser = true, text = clean)
        val nextHistory = _uiState.value.aiMessages + userMsg
        _uiState.update { it.copy(aiMessages = nextHistory, isAiSending = true) }
        viewModelScope.launch {
            val reply = repository.askMovieAssistant(
                history = nextHistory.drop(1), // keep user/assistant turns
                watchlist = _uiState.value.watchlist.values.toList()
            )
            val botMsg = ChatMessage(chatSeq++, isUser = false, text = reply)
            _uiState.update { it.copy(aiMessages = it.aiMessages + botMsg, isAiSending = false) }
        }
    }

    fun clearAiChat() {
        _uiState.update {
            it.copy(
                aiMessages = listOf(
                    ChatMessage(
                        id = chatSeq++,
                        isUser = false,
                        text = "تم بدء محادثة جديدة ✨ اسألني عن أي فيلم أو مسلسل أو نوع تحبه!"
                    )
                )
            )
        }
    }
}
