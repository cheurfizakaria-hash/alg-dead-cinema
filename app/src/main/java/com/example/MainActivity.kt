package com.example

import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import coil.Coil
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.example.data.*
import com.example.ui.AlgDeadUiState
import com.example.ui.AlgDeadViewModel
import com.example.ui.auth.attemptAutoSignIn
import com.example.ui.auth.authStateFlow
import com.example.ui.auth.onGoogleSignInClicked
import com.example.ui.auth.signOutFromCloud
import com.example.ui.components.*
import com.example.ui.screens.*
import com.example.ui.theme.*
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configurePersistentImageCache(applicationContext)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        setContent {
            val activityContext = LocalContext.current
            val firebaseReady = remember(activityContext) {
                runCatching { FirebaseApp.getApps(activityContext).isNotEmpty() }.getOrDefault(false)
            }
            val auth = remember(firebaseReady) {
                if (firebaseReady) runCatching { Firebase.auth }.getOrNull() else null
            }
            val currentUser: FirebaseUser? by (auth?.authStateFlow() ?: remember { emptyFlow() })
                .collectAsStateWithLifecycle(initialValue = auth?.currentUser)

            val vm: AlgDeadViewModel = viewModel(
                factory = viewModelFactory {
                    initializer {
                        val app = checkNotNull(this[APPLICATION_KEY]) {
                            "APPLICATION_KEY missing from CreationExtras"
                        }
                        val cloudRepo = if (firebaseReady && auth != null) {
                            runCatching {
                                val databaseId = app.getString(R.string.firestore_database_id)
                                val db = FirebaseFirestore.getInstance(databaseId)
                                CloudCacheRepository(db = db, auth = auth)
                            }.getOrNull()
                        } else null
                        AlgDeadViewModel(
                            localStore = LocalStore(app),
                            localCache = LocalCacheRepository(app),
                            cloudCache = cloudRepo
                        )
                    }
                }
            )
            val state by vm.uiState.collectAsStateWithLifecycle()

            // Non-blocking silent sign-in attempt on startup for returning users
            LaunchedEffect(auth) {
                if (auth != null && auth.currentUser == null) {
                    val cm = CredentialManager.create(activityContext)
                    attemptAutoSignIn(
                        context = activityContext,
                        credentialManager = cm,
                        scope = this,
                        onAuthSuccess = {},
                        onUnauthenticated = {}
                    )
                }
            }

            LaunchedEffect(currentUser?.uid) {
                val u = currentUser
                vm.onGoogleUserChanged(
                    userId = u?.uid,
                    displayName = u?.displayName,
                    email = u?.email
                )
            }

            LaunchedEffect(state.isDarkMode) {
                enableEdgeToEdge(
                    statusBarStyle = if (state.isDarkMode) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    },
                    navigationBarStyle = if (state.isDarkMode) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    }
                )
            }

            var showIntro by remember { mutableStateOf(true) }

            AlgDeadTheme(darkTheme = state.isDarkMode) {
                Box(modifier = Modifier.fillMaxSize()) {
                    AlgDeadAppRoot(vm = vm, state = state)
                    if (showIntro) {
                        NetflixIntroOverlay(onFinished = { showIntro = false })
                    }
                }
            }
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_RUNNING_LOW || level >= TRIM_MEMORY_UI_HIDDEN) {
            runCatching { Coil.imageLoader(applicationContext).memoryCache?.trimMemory(level) }
        }
    }

    companion object {
        @Volatile
        private var imageLoaderConfigured = false

        private fun configurePersistentImageCache(appContext: Context) {
            if (imageLoaderConfigured) return
            imageLoaderConfigured = true
            val loader = ImageLoader.Builder(appContext)
                .memoryCache {
                    MemoryCache.Builder(appContext)
                        .maxSizePercent(0.20)
                        .build()
                }
                .diskCache {
                    DiskCache.Builder()
                        .directory(appContext.cacheDir.resolve("algdead_image_cache"))
                        .maxSizeBytes(160L * 1024L * 1024L) // 160 MB persistent poster & backdrop cache
                        .build()
                }
                .allowRgb565(true) // Cuts opaque JPEG poster RAM usage in half with zero visible loss
                .respectCacheHeaders(false)
                .crossfade(160)
                .build()
            Coil.setImageLoader(loader)
        }
    }
}

@Composable
private fun AlgDeadAppRoot(
    vm: AlgDeadViewModel,
    state: AlgDeadUiState
) {
    val context = LocalContext.current
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    LaunchedEffect(state.showDrawer) {
        if (state.showDrawer && drawerState.isClosed) drawerState.open()
        else if (!state.showDrawer && drawerState.isOpen) drawerState.close()
    }
    LaunchedEffect(drawerState.currentValue) {
        if (drawerState.isClosed && state.showDrawer) vm.setShowDrawer(false)
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = state.detailKey == null && !state.isSearchOpen,
        drawerContent = {
            AlgDeadDrawerContent(
                state = state,
                onSelectHome = {
                    vm.selectTab(AppTab.HOME)
                    scope.launch { drawerState.close() }
                },
                onSelectPlatforms = {
                    vm.selectTab(AppTab.PLATFORMS)
                    scope.launch { drawerState.close() }
                },
                onSelectWatchlist = {
                    vm.selectTab(AppTab.WATCHLIST)
                    scope.launch { drawerState.close() }
                },
                onOpenAi = {
                    scope.launch { drawerState.close() }
                    vm.setShowAiSheet(true)
                },
                onOpenProfiles = {
                    scope.launch { drawerState.close() }
                    vm.setShowProfileSheet(true)
                },
                onOpenSection = { id ->
                    vm.openSection(id)
                    scope.launch { drawerState.close() }
                },
                onToggleTheme = vm::toggleDarkMode,
                onCheckNewOnly = {
                    scope.launch { drawerState.close() }
                    vm.checkNewItemsOnly()
                },
                onForceRefreshAll = {
                    scope.launch { drawerState.close() }
                    vm.refreshHome(manual = true, deltaOnly = false)
                },
                onClearCache = {
                    vm.clearAllCache()
                },
                onConnectGoogle = {
                    val credentialManager = CredentialManager.create(context)
                    onGoogleSignInClicked(
                        context = context,
                        credentialManager = credentialManager,
                        scope = scope,
                        onAuthSuccess = {
                            vm.showToast("✅ تم ربط حساب Google للمزامنة السحابية", "gold")
                        },
                        onAuthError = { msg ->
                            vm.showToast("⚠️ $msg", "red")
                        }
                    )
                },
                onSyncCloud = {
                    scope.launch { drawerState.close() }
                    vm.syncNowToCloud()
                },
                onDisconnectGoogle = {
                    val credentialManager = CredentialManager.create(context)
                    scope.launch {
                        drawerState.close()
                        signOutFromCloud(credentialManager, scope) {
                            vm.showToast("تم تسجيل الخروج من Google", "gray")
                        }
                    }
                },
                onClose = { scope.launch { drawerState.close() } }
            )
        }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            // Subtle breathing ambient aurora radial glow
            AmbientAuroraBackdrop(
                isDarkMode = state.isDarkMode,
                modifier = Modifier.align(Alignment.TopCenter)
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
            ) {
                // Sleek Top App Bar
                AlgDeadTopBar(
                    isDarkMode = state.isDarkMode,
                    watchlistCount = state.watchlist.size,
                    isCloudFallback = state.isCloudFallback,
                    isSyncingCloud = state.isSyncingCloud,
                    localCacheCount = state.localCacheCount,
                    cloudCacheCount = state.cloudCacheCount + state.sharedCloudCount,
                    onOpenDrawer = { vm.setShowDrawer(true) },
                    onOpenSearch = vm::openSearch,
                    onOpenWatchlist = { vm.selectTab(AppTab.WATCHLIST) },
                    onToggleTheme = vm::toggleDarkMode
                )

                // Smart Cache Fallback Banner (shown automatically when API quota runs out or offline)
                AnimatedVisibility(visible = state.isCloudFallback) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp)
                            .testTag("cloud_fallback_banner"),
                        shape = RoundedCornerShape(14.dp),
                        color = ImdbGold.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, ImdbGold.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Inventory2,
                                contentDescription = "وضع التخزين الاحتياطي",
                                tint = ImdbGold,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (state.isQuotaExceeded) {
                                    "نفدت حصة API — يتم العرض من التخزين المحفوظ (${state.localCacheCount})"
                                } else {
                                    "يتم عرض البيانات المحفوظة (${state.localCacheCount})"
                                },
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                                maxLines = 2
                            )
                            TextButton(
                                onClick = vm::checkNewItemsOnly,
                                modifier = Modifier.testTag("cloud_retry_btn")
                            ) {
                                Text("فحص الجديد", color = ImdbGold, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                            }
                        }
                    }
                }

                // Active Content Switcher with smooth animated transitions
                Box(modifier = Modifier.weight(1f)) {
                    AnimatedContent(
                        targetState = Triple(state.activeSectionId, state.activeTab, state.selectedPlatform?.providerName),
                        transitionSpec = {
                            val fromTab = initialState.second.ordinal
                            val toTab = targetState.second.ordinal
                            val isSectionChange = initialState.first != targetState.first
                            if (isSectionChange) {
                                (fadeIn(MotionTokens.effectsTween(260)) + slideInVertically(MotionTokens.SpatialIntOffsetSpring) { it / 18 }) togetherWith
                                    (fadeOut(MotionTokens.effectsTween(180)))
                            } else if (toTab >= fromTab) {
                                (fadeIn(MotionTokens.effectsTween(260)) + slideInHorizontally(MotionTokens.SpatialIntOffsetSpring) { -it / 10 }) togetherWith
                                    (fadeOut(MotionTokens.effectsTween(180)) + slideOutHorizontally(MotionTokens.effectsTween(180)) { it / 14 })
                            } else {
                                (fadeIn(MotionTokens.effectsTween(260)) + slideInHorizontally(MotionTokens.SpatialIntOffsetSpring) { it / 10 }) togetherWith
                                    (fadeOut(MotionTokens.effectsTween(180)) + slideOutHorizontally(MotionTokens.effectsTween(180)) { -it / 14 })
                            }
                        },
                        label = "mainContent"
                    ) { (sectionId, tab, _) ->
                        when {
                            sectionId != null -> {
                                SectionListScreen(
                                    title = state.activeSectionTitle.orEmpty(),
                                    items = state.sectionItems,
                                    isLoading = state.isLoadingSection,
                                    watchlist = state.watchlist,
                                    onBack = vm::closeSection,
                                    onOpenDetails = { vm.openDetails(it.id, it.mediaType) }
                                )
                            }
                            tab == AppTab.HOME -> {
                                HomeScreen(
                                    state = state,
                                    onOpenDetails = { vm.openDetails(it.id, it.mediaType) },
                                    onToggleWatchlist = vm::toggleWatchlist,
                                    onShareItem = { shareMedia(context, it.title, it.year, it.mediaType) },
                                    onRefresh = vm::checkNewItemsOnly,
                                    onShuffleSmart = { vm.loadSmartRecommendations(force = true, shuffle = true) },
                                    onOpenRegionSheet = { vm.setShowRegionSheet(true) },
                                    onOpenPlatform = vm::openPlatform,
                                    onOpenSection = vm::openSection,
                                    onSpinRoulette = vm::spinMovieRoulette,
                                    onOpenAi = { vm.setShowAiSheet(true) }
                                )
                            }
                            tab == AppTab.DISCOVER -> {
                                DiscoverScreen(
                                    onOpenSection = vm::openSection,
                                    onOpenSearch = vm::openSearch,
                                    onSpinRoulette = vm::spinMovieRoulette
                                )
                            }
                            tab == AppTab.PLATFORMS -> {
                                PlatformsScreen(
                                    state = state,
                                    onOpenPlatform = vm::openPlatform,
                                    onClosePlatformDetail = vm::closePlatformDetail,
                                    onSetMode = vm::setPlatformMode,
                                    onLoadMore = vm::loadMorePlatformContent,
                                    onOpenRegionSheet = { vm.setShowRegionSheet(true) },
                                    onOpenDetails = { vm.openDetails(it.id, it.mediaType) }
                                )
                            }
                            tab == AppTab.WATCHLIST -> {
                                WatchlistScreen(
                                    state = state,
                                    onOpenDetails = { vm.openDetails(it.id, it.mediaType) },
                                    onRemoveEntry = vm::removeWatchlistEntry,
                                    onOpenProfileSheet = { vm.setShowProfileSheet(true) }
                                )
                            }
                        }
                    }
                }
            }

            // Sleek Netflix-style Edge-to-Edge Translucent Bottom Navigation Bar
            if (state.detailKey == null && !state.isSearchOpen) {
                FloatingBottomNavBar(
                    activeTab = state.activeTab,
                    watchlistCount = state.watchlist.size,
                    onSelectTab = vm::selectTab,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }

            // Floating AI Assistant FAB with soft pulsing crimson halo
            AnimatedVisibility(
                visible = state.detailKey == null && !state.isSearchOpen,
                enter = scaleIn(MotionTokens.BouncySpring) + fadeIn(MotionTokens.effectsTween(220)),
                exit = scaleOut(MotionTokens.effectsTween(160)) + fadeOut(MotionTokens.effectsTween(160)),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .navigationBarsPadding()
                    .padding(start = 18.dp, bottom = 92.dp)
            ) {
                val fabInteraction = remember { MutableInteractionSource() }
                val haptics = LocalHapticFeedback.current

                Box(contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .size(62.dp)
                            .clip(CircleShape)
                            .background(CrimsonPrimary.copy(alpha = 0.22f))
                    )
                    FloatingActionButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            vm.setShowAiSheet(true)
                        },
                        interactionSource = fabInteraction,
                        containerColor = CrimsonPrimary,
                        contentColor = Color.White,
                        shape = CircleShape,
                        elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 10.dp),
                        modifier = Modifier
                            .cinemaPressScale(fabInteraction, pressedScale = 0.90f)
                            .testTag("ai_fab")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = "مساعد الأفلام الذكي",
                            modifier = Modifier.size(25.dp)
                        )
                    }
                }
            }

            // Full-Screen Detail Screen Overlay with silky spring slide + fade transition
            AnimatedVisibility(
                visible = state.detailKey != null,
                enter = slideInVertically(
                    initialOffsetY = { it / 7 },
                    animationSpec = MotionTokens.SpatialIntOffsetSpring
                ) + fadeIn(MotionTokens.effectsTween(260)) + scaleIn(initialScale = 0.96f, animationSpec = MotionTokens.SpatialSpring),
                exit = slideOutVertically(
                    targetOffsetY = { it / 7 },
                    animationSpec = MotionTokens.effectsTween(210)
                ) + fadeOut(MotionTokens.effectsTween(180)) + scaleOut(targetScale = 0.97f, animationSpec = MotionTokens.effectsTween(180))
            ) {
                DetailScreen(
                    state = state,
                    onBack = vm::closeDetails,
                    onToggleWatchlist = vm::toggleWatchlist,
                    onOpenRating = { vm.setShowRatingDialog(true) },
                    onShare = { d -> shareMedia(context, d.title, d.year, d.mediaType, d.imdbId) },
                    onSelectTrailer = vm::selectTrailer,
                    onOpenLightbox = vm::openLightbox,
                    onOpenRelated = { rec -> vm.openDetails(rec.id, rec.mediaType, pushCurrentToBackStack = true) },
                    onOpenRegionSheet = { vm.setShowRegionSheet(true) }
                )
            }

            // Full-Screen Live Search Overlay
            AnimatedVisibility(
                visible = state.isSearchOpen,
                enter = fadeIn(tween(200)) + scaleIn(initialScale = 0.97f),
                exit = fadeOut(tween(160)) + scaleOut(targetScale = 0.97f)
            ) {
                SearchOverlay(
                    state = state,
                    onQueryChange = vm::onSearchQueryChange,
                    onSubmit = { q -> vm.submitSearch(q, forceLiveApi = false) },
                    onForceLiveSearch = { vm.submitSearch(state.searchQuery, forceLiveApi = true) },
                    onRemoveRecent = vm::removeRecentSearch,
                    onClose = vm::closeSearch,
                    onOpenDetails = { vm.openDetails(it.id, it.mediaType) },
                    onConnectCloudVault = {
                        val credentialManager = CredentialManager.create(context)
                        onGoogleSignInClicked(
                            context = context,
                            credentialManager = credentialManager,
                            scope = scope,
                            onAuthSuccess = {
                                vm.showToast("✅ تم تفعيل المخزون السحابي المشترك", "gold")
                            },
                            onAuthError = { msg ->
                                vm.showToast("⚠️ $msg", "red")
                            }
                        )
                    }
                )
            }

            // Floating Toast Notifications
            ToastOverlayHost(
                toasts = state.toasts,
                onDismiss = vm::dismissToast,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = if (state.detailKey != null) 26.dp else 94.dp)
            )
        }
    }

    // Bottom Sheets & Dialogs
    if (state.showAiSheet) {
        AiAssistantSheet(
            state = state,
            onSend = vm::sendAiMessage,
            onClear = vm::clearAiChat,
            onDismiss = { vm.setShowAiSheet(false) }
        )
    }

    if (state.showProfileSheet) {
        ProfileManagerSheet(
            state = state,
            onSwitch = vm::switchProfile,
            onCreate = vm::createProfile,
            onDelete = vm::deleteProfile,
            onDismiss = { vm.setShowProfileSheet(false) }
        )
    }

    if (state.showRegionSheet) {
        RegionPickerSheet(
            selectedCode = state.regionCode,
            onSelect = vm::setRegion,
            onDismiss = { vm.setShowRegionSheet(false) }
        )
    }

    if (state.showRatingDialog && state.detail != null) {
        val d = state.detail!!
        RatingDialog(
            title = d.title,
            currentRating = state.ratings[d.key],
            onSave = { vm.setRating(d.key, it) },
            onDismiss = { vm.setShowRatingDialog(false) }
        )
    }

    if (state.showRouletteDialog) {
        MovieRouletteDialog(
            pick = state.roulettePick,
            isSpinning = state.isRouletteSpinning,
            onRespin = vm::spinMovieRoulette,
            onOpen = { item -> vm.openDetails(item.id, item.mediaType) },
            onDismiss = vm::dismissRoulette
        )
    }

    if (state.lightboxStartIndex != null && state.lightboxImages.isNotEmpty()) {
        GalleryLightboxDialog(
            images = state.lightboxImages,
            startIndex = state.lightboxStartIndex!!,
            onDismiss = vm::closeLightbox
        )
    }
}

@Composable
private fun AlgDeadTopBar(
    isDarkMode: Boolean,
    watchlistCount: Int,
    isCloudFallback: Boolean,
    isSyncingCloud: Boolean,
    localCacheCount: Int,
    cloudCacheCount: Int,
    onOpenDrawer: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenWatchlist: () -> Unit,
    onToggleTheme: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        IconButton(onClick = onOpenDrawer, modifier = Modifier.testTag("drawer_menu_btn")) {
            Icon(Icons.Rounded.Menu, contentDescription = "القائمة")
        }

        BrandLogoPill()

        Spacer(Modifier.weight(1f))

        // Smart Storage Indicator
        IconButton(
            onClick = onOpenDrawer,
            modifier = Modifier.testTag("topbar_cloud_btn")
        ) {
            Icon(
                imageVector = when {
                    isSyncingCloud -> Icons.Rounded.CloudSync
                    isCloudFallback -> Icons.Rounded.Inventory2
                    cloudCacheCount > 0 -> Icons.Rounded.CloudDone
                    localCacheCount > 0 -> Icons.Rounded.Save
                    else -> Icons.Rounded.CloudQueue
                },
                contentDescription = if (isCloudFallback) {
                    "وضع التخزين الاحتياطي نشط"
                } else {
                    "العناصر المخزّنة ($localCacheCount محلي)"
                },
                tint = when {
                    isCloudFallback -> ImdbGold
                    localCacheCount > 0 || cloudCacheCount > 0 -> Color(0xFF22C55E)
                    else -> LocalCinemaColors.current.mutedText
                },
                modifier = Modifier.size(21.dp)
            )
        }

        IconButton(onClick = onOpenSearch, modifier = Modifier.testTag("topbar_search_btn")) {
            Icon(Icons.Rounded.Search, contentDescription = "بحث")
        }

        // Watchlist badge button
        Surface(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onOpenWatchlist)
                .testTag("topbar_watchlist_btn"),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Bookmark,
                    contentDescription = "قائمة المشاهدة",
                    tint = CrimsonPrimary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "$watchlistCount",
                    fontFamily = DisplayLatinFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        IconButton(onClick = onToggleTheme, modifier = Modifier.testTag("theme_toggle_btn")) {
            Icon(
                imageVector = if (isDarkMode) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                contentDescription = "تبديل المظهر",
                tint = if (isDarkMode) ImdbGold else MaterialTheme.colorScheme.onBackground
            )
        }
    }
}

@Composable
private fun FloatingBottomNavBar(
    activeTab: AppTab,
    watchlistCount: Int,
    onSelectTab: (AppTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalCinemaColors.current
    val haptics = LocalHapticFeedback.current
    val navItems = remember {
        listOf(
            Triple(AppTab.HOME, Icons.Rounded.Home, "الرئيسية"),
            Triple(AppTab.DISCOVER, Icons.Rounded.Explore, "استكشاف"),
            Triple(AppTab.PLATFORMS, Icons.Rounded.Tv, "المنصات"),
            Triple(AppTab.WATCHLIST, Icons.Rounded.Bookmark, "قائمتي")
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(
                if (c.isDark) Color(0xEC0A0A0A) else Color(0xF5FFFFFF)
            )
            .navigationBarsPadding()
    ) {
        // Ultra-thin hairline divider matching Netflix mobile bottom bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.6.dp)
                .background(if (c.isDark) Color.White.copy(alpha = 0.14f) else Color(0xFFE5E7EB))
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            navItems.forEach { (tab, icon, label) ->
                val selected = tab == activeTab
                val interaction = remember { MutableInteractionSource() }
                val iconScale by animateFloatAsState(
                    targetValue = if (selected) 1.12f else 1f,
                    animationSpec = MotionTokens.BouncySpring,
                    label = "navIconScale"
                )
                val targetTint = if (selected) {
                    if (c.isDark) Color.White else CrimsonPrimary
                } else {
                    if (c.isDark) Color(0xFF8C8C8C) else Color(0xFF64748B)
                }
                val iconColor by animateColorAsState(
                    targetValue = targetTint,
                    animationSpec = MotionTokens.effectsTween(180),
                    label = "navIconColor"
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .cinemaPressScale(interaction, pressedScale = 0.90f)
                        .clickable(
                            interactionSource = interaction,
                            indication = null
                        ) {
                            if (!selected) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectTab(tab)
                            }
                        }
                        .testTag("nav_tab_${tab.name.lowercase()}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    // Subtle crimson active top bar tick
                    Box(
                        modifier = Modifier
                            .width(if (selected) 20.dp else 0.dp)
                            .height(2.dp)
                            .clip(CircleShape)
                            .background(if (selected) CrimsonPrimary else Color.Transparent)
                    )
                    Spacer(Modifier.height(4.dp))
                    Box {
                        Icon(
                            imageVector = icon,
                            contentDescription = label,
                            tint = iconColor,
                            modifier = Modifier
                                .size(23.dp)
                                .graphicsLayer {
                                    scaleX = iconScale
                                    scaleY = iconScale
                                }
                        )
                        if (tab == AppTab.WATCHLIST && watchlistCount > 0) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(CrimsonPrimary)
                                    .align(Alignment.TopEnd)
                                    .popOnToggle(watchlistCount)
                            )
                        }
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = label,
                        fontSize = 10.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = iconColor,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun AlgDeadDrawerContent(
    state: AlgDeadUiState,
    onSelectHome: () -> Unit,
    onSelectPlatforms: () -> Unit,
    onSelectWatchlist: () -> Unit,
    onOpenAi: () -> Unit,
    onOpenProfiles: () -> Unit,
    onOpenSection: (String) -> Unit,
    onToggleTheme: () -> Unit,
    onCheckNewOnly: () -> Unit,
    onForceRefreshAll: () -> Unit,
    onClearCache: () -> Unit,
    onConnectGoogle: () -> Unit,
    onSyncCloud: () -> Unit,
    onDisconnectGoogle: () -> Unit,
    onClose: () -> Unit
) {
    ModalDrawerSheet(
        drawerContainerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.widthIn(max = 312.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                BrandLogoPill()
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.Close, contentDescription = "إغلاق")
                }
            }

            // Profile Card
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onOpenProfiles),
                shape = RoundedCornerShape(16.dp),
                color = CrimsonPrimary.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, CrimsonPrimary.copy(alpha = 0.35f))
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(state.currentProfile.colorHex)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            state.currentProfile.name.take(1).uppercase(),
                            color = Color.White,
                            fontWeight = FontWeight.Black,
                            fontSize = 18.sp
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("الملف الشخصي الحالي", style = MaterialTheme.typography.labelSmall, color = LocalCinemaColors.current.mutedText)
                        Text(state.currentProfile.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(Icons.Rounded.SwitchAccount, contentDescription = "تبديل الملف", tint = CrimsonPrimary)
                }
            }

            Spacer(Modifier.height(8.dp))

            // Smart Local Cache (Cache-First + Delta Fetch) & Persistent Image Cache Card
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(
                    1.dp,
                    if (state.isCloudFallback) ImdbGold.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                )
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (state.isCloudFallback) Icons.Rounded.Inventory2 else Icons.Rounded.Save,
                            contentDescription = "حالة التخزين الذكي",
                            tint = if (state.isCloudFallback) ImdbGold else Color(0xFF22C55E),
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "التخزين الذكي والصور",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "حفظ دائم للبيانات والبوسترات (250MB)",
                                style = MaterialTheme.typography.labelSmall,
                                color = LocalCinemaColors.current.mutedText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "المخزّن: ${state.localCacheCount} • وُفّر: ${state.apiCallsSaved} طلب",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onCheckNewOnly,
                            enabled = !state.isRefreshingHome,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("drawer_check_new_btn")
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("الجديد فقط", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onForceRefreshAll,
                            enabled = !state.isRefreshingHome,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("drawer_refresh_all_btn")
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "تحديث الكل", modifier = Modifier.size(16.dp))
                        }
                        OutlinedButton(
                            onClick = onClearCache,
                            enabled = !state.isRefreshingHome && (state.localCacheCount > 0 || state.cloudCacheCount > 0),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("drawer_cloud_clear_btn")
                        ) {
                            Icon(Icons.Rounded.DeleteSweep, contentDescription = "مسح الكاش", modifier = Modifier.size(16.dp))
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.28f))

                    // Shared Cloud Vault Row (cross-user movie/search pool)
                    if (!state.isCloudConnected) {
                        TextButton(
                            onClick = onConnectGoogle,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("drawer_connect_google_btn"),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp), tint = CrimsonPrimary)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "تفعيل المخزون السحابي المشترك (Google)",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = CrimsonPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "المخزون السحابي المشترك (${state.sharedCloudCount} عمل)",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = Color(0xFF22C55E),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "وفّر ${state.sharedCacheHits} طلب عبر السحابة • ${state.userEmail.ifBlank { state.userDisplayName }}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = LocalCinemaColors.current.mutedText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = onSyncCloud,
                                enabled = !state.isSyncingCloud,
                                modifier = Modifier.testTag("drawer_cloud_sync_btn")
                            ) {
                                Icon(Icons.Rounded.CloudSync, contentDescription = "مزامنة السحابة", tint = Color(0xFF22C55E))
                            }
                            IconButton(
                                onClick = onDisconnectGoogle,
                                modifier = Modifier.testTag("drawer_sign_out_btn")
                            ) {
                                Icon(Icons.Rounded.Logout, contentDescription = "فصل الحساب", tint = LocalCinemaColors.current.mutedText)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            DrawerRowItem(Icons.Rounded.Home, "الرئيسية", onSelectHome)
            DrawerRowItem(Icons.Rounded.Tv, "المنصات الأصلية", onSelectPlatforms)
            DrawerRowItem(Icons.Rounded.Bookmark, "قائمة المشاهدة (${state.watchlist.size})", onSelectWatchlist)
            DrawerRowItem(Icons.Rounded.AutoAwesome, "مساعد الأفلام الذكي", onOpenAi)
            DrawerRowItem(
                if (state.isDarkMode) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                if (state.isDarkMode) "تفعيل الوضع النهاري" else "تفعيل الوضع الليلي",
                onToggleTheme
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp, horizontal = 14.dp))
            Text(
                "التصنيفات والأقسام",
                style = MaterialTheme.typography.labelMedium,
                color = LocalCinemaColors.current.mutedText,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)
            )

            DrawerRowItem(Icons.Rounded.LocalFireDepartment, "الأكثر رواجاً") { onOpenSection("trending") }
            DrawerRowItem(Icons.Rounded.ConfirmationNumber, "بوكس أوفيس / جديد") { onOpenSection("now_playing") }
            DrawerRowItem(Icons.Rounded.Star, "الأعلى تقييماً") { onOpenSection("top_rated") }
            DrawerRowItem(Icons.Rounded.Tv, "أفضل المسلسلات") { onOpenSection("top_tv") }
            DrawerRowItem(Icons.Rounded.AutoAwesome, "أفضل الأنميات") { onOpenSection("top_anime") }
            DrawerRowItem(Icons.Rounded.Movie, "أفلام شائعة") { onOpenSection("popular_movies") }
            DrawerRowItem(Icons.Rounded.LiveTv, "مسلسلات شائعة") { onOpenSection("popular_tv") }
            DrawerRowItem(Icons.Rounded.WorkspacePremium, "أنمي") { onOpenSection("anime") }
            DrawerRowItem(Icons.Rounded.Bolt, "أكشن") { onOpenSection("action") }
            DrawerRowItem(Icons.Rounded.RocketLaunch, "خيال علمي") { onOpenSection("scifi") }
            DrawerRowItem(Icons.Rounded.SentimentVerySatisfied, "كوميديا") { onOpenSection("comedy") }
            DrawerRowItem(Icons.Rounded.NightsStay, "رعب") { onOpenSection("horror") }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun DrawerRowItem(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, contentDescription = null, tint = CrimsonPrimary, modifier = Modifier.size(20.dp))
        Text(label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

private fun shareMedia(
    context: Context,
    title: String,
    year: String,
    mediaType: String,
    imdbId: String? = null
) {
    val typeLabel = if (mediaType == "tv") "مسلسل" else "فيلم"
    val link = if (!imdbId.isNullOrBlank()) "\n${safeImdbLink(imdbId)}" else ""
    val text = "أنصحك بمشاهدة $typeLabel: $title${if (year.isNotBlank()) " ($year)" else ""}$link\nعبر تطبيق ALG DEAD"
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    runCatching { context.startActivity(Intent.createChooser(intent, "مشاركة عبر")) }
}
