package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.absoluteValue
import coil.compose.AsyncImage
import com.example.data.*
import com.example.ui.AlgDeadUiState
import com.example.ui.HeroEnrichment
import com.example.ui.components.*
import com.example.ui.theme.*
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HomeScreen(
    state: AlgDeadUiState,
    onOpenDetails: (MediaItem) -> Unit,
    onToggleWatchlist: (MediaItem) -> Unit,
    onShareItem: (MediaItem) -> Unit,
    onRefresh: () -> Unit,
    onShuffleSmart: () -> Unit,
    onOpenRegionSheet: () -> Unit,
    onOpenPlatform: (PlatformProvider) -> Unit,
    onOpenSection: (String) -> Unit,
    onSpinRoulette: () -> Unit,
    onOpenAi: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalCinemaColors.current
    val listState = rememberLazyListState()

    // Scroll-linked parallax provider read strictly in draw phase (zero recompositions while scrolling)
    val heroParallaxProvider = remember(listState) {
        {
            if (listState.firstVisibleItemIndex <= 1) {
                listState.firstVisibleItemScrollOffset.toFloat().coerceAtMost(800f)
            } else 800f
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 124.dp)
    ) {
        // 1. Signature Netflix Category Pills Bar right under the top header
        item(key = "quick_genres", contentType = "genre_strip") {
            QuickGenreStrip(onOpenSection = onOpenSection)
        }

        // 2. Full-Impact Netflix Hero Billboard
        item(key = "hero_carousel", contentType = "hero") {
            when {
                state.isInitialLoading && state.heroItems.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                            .height(470.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .shimmerBackground()
                    )
                }
                state.heroItems.isNotEmpty() -> {
                    HeroCarousel(
                        items = state.heroItems,
                        isPromo = state.heroIsPromo,
                        enrichments = state.heroEnrichments,
                        watchlist = state.watchlist,
                        scrollOffsetProvider = heroParallaxProvider,
                        onOpenDetails = onOpenDetails,
                        onToggleWatchlist = onToggleWatchlist,
                        onShareItem = onShareItem
                    )
                }
                state.homeError != null -> {
                    EmptyStateView(
                        icon = Icons.Rounded.WifiOff,
                        title = "تعذر تحميل المحتوى",
                        subtitle = state.homeError,
                        actionLabel = "إعادة المحاولة",
                        onAction = onRefresh
                    )
                }
            }
        }

        // 3. Compact live sync & refresh strip neatly under billboard
        item(key = "status_strip") {
            StatusRefreshStrip(
                lastUpdatedMs = state.lastUpdatedMs,
                isRefreshing = state.isRefreshingHome,
                onRefresh = onRefresh
            )
        }

        // 4. Streaming Platforms Hub Row
        item(key = "platforms_row") {
            Spacer(Modifier.height(10.dp))
            SectionHeader(
                title = "المنصات الأصلية الشهيرة",
                subtitle = "محتوى اشتراكي موثّق حسب منطقتك",
                trailingContent = {
                    Surface(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onOpenRegionSheet)
                            .testTag("home_region_picker"),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(regionFlagOf(state.regionCode), fontSize = 14.sp)
                            Text(
                                text = regionNameOf(state.regionCode),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "تغيير المنطقة",
                                tint = c.mutedText,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            )
            if (state.isLoadingProviders && state.providers.isEmpty()) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    repeat(4) {
                        Box(
                            modifier = Modifier
                                .size(74.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .shimmerBackground()
                        )
                    }
                }
            } else {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(
                        items = state.providers,
                        key = { it.providerName },
                        contentType = { "platform_tile" }
                    ) { provider ->
                        PlatformLogoTile(
                            provider = provider,
                            onClick = { onOpenPlatform(provider) }
                        )
                    }
                }
            }
        }

        // 5. Creative Interactive Banner: Movie Roulette + AI Concierge
        item(key = "interactive_duo") {
            Spacer(Modifier.height(14.dp))
            InteractiveDiscoveryBanner(
                onSpinRoulette = onSpinRoulette,
                onOpenAi = onOpenAi
            )
        }

        // 6. Smart 30-Min Recommendations
        item(key = "smart_recs", contentType = "carousel") {
            Spacer(Modifier.height(18.dp))
            SectionHeader(
                title = "اقتراحات ذكية لك",
                subtitle = "مخصّصة حسب ذوق ملفك: ${state.currentProfile.name}",
                trailingContent = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = c.smartBg,
                            border = BorderStroke(1.dp, AmberSmart.copy(alpha = 0.5f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.History,
                                    contentDescription = null,
                                    tint = if (c.isDark) AmberSmart else OrangeSmart,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "بعد ${state.smartMinutesLeft} د",
                                    color = c.smartText,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                        IconButton(
                            onClick = onShuffleSmart,
                            modifier = Modifier.testTag("shuffle_smart_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shuffle,
                                contentDescription = "توليد اقتراحات جديدة",
                                tint = CrimsonPrimary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            )
            if (state.isLoadingSmart && state.smartItems.isEmpty()) {
                PosterRowSkeleton()
            } else {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(
                        items = state.smartItems,
                        key = { "smart_${it.key}" },
                        contentType = { "poster" }
                    ) { item ->
                        PosterCard(
                            item = item,
                            onClick = { onOpenDetails(item) },
                            isBookmarked = state.watchlist.containsKey(item.key)
                        )
                    }
                }
            }
        }

        // 7. Top 10 Today with Sculpted Gold Rank Numerals
        if (state.homeData.top10.isNotEmpty()) {
            item(key = "top_10") {
                Spacer(Modifier.height(22.dp))
                SectionHeader(
                    title = "أفضل 10 أفلام اليوم",
                    subtitle = "الأكثر شعبية وتفاعلاً عالمياً"
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    itemsIndexed(
                        items = state.homeData.top10,
                        key = { _, it -> "t10_${it.key}" },
                        contentType = { _, _ -> "top10_poster" }
                    ) { index, item ->
                        Top10PosterCard(
                            item = item,
                            rank = index + 1,
                            onClick = { onOpenDetails(item) }
                        )
                    }
                }
            }
        }

        // 8. Upcoming in Cinemas with live Countdown pills
        if (state.homeData.upcoming.isNotEmpty()) {
            item(key = "upcoming") {
                MediaCarouselSection(
                    title = "قريباً في السينما",
                    subtitle = "عدّ تنازلي لأبرز الإصدارات القادمة",
                    items = state.homeData.upcoming,
                    watchlist = state.watchlist,
                    onItemClick = onOpenDetails
                )
            }
        }

        // 9. Box Office
        if (state.homeData.topBoxOffice.isNotEmpty()) {
            item(key = "box_office") {
                MediaCarouselSection(
                    title = "أعلى الإيرادات (بوكس أوفيس)",
                    items = state.homeData.topBoxOffice,
                    watchlist = state.watchlist,
                    onItemClick = onOpenDetails
                )
            }
        }

        // 10. Trending Now
        if (state.homeData.trending.isNotEmpty()) {
            item(key = "trending") {
                MediaCarouselSection(
                    title = "الأكثر رواجاً الآن",
                    items = state.homeData.trending,
                    watchlist = state.watchlist,
                    actionText = "عرض الكل",
                    onActionClick = { onOpenSection("trending") },
                    onItemClick = onOpenDetails
                )
            }
        }

        // 11. Now Playing
        if (state.homeData.nowPlaying.isNotEmpty()) {
            item(key = "now_playing") {
                MediaCarouselSection(
                    title = "في السينما الآن",
                    items = state.homeData.nowPlaying,
                    watchlist = state.watchlist,
                    actionText = "عرض الكل",
                    onActionClick = { onOpenSection("now_playing") },
                    onItemClick = onOpenDetails
                )
            }
        }

        // 12. Top Rated Movies
        if (state.homeData.topRated.isNotEmpty()) {
            item(key = "top_rated") {
                MediaCarouselSection(
                    title = "الأعلى تقييماً في التاريخ",
                    items = state.homeData.topRated,
                    watchlist = state.watchlist,
                    actionText = "عرض الكل",
                    onActionClick = { onOpenSection("top_rated") },
                    onItemClick = onOpenDetails
                )
            }
        }

        // 13. Top TV
        if (state.homeData.topTv.isNotEmpty()) {
            item(key = "top_tv") {
                MediaCarouselSection(
                    title = "أفضل المسلسلات",
                    items = state.homeData.topTv,
                    watchlist = state.watchlist,
                    actionText = "عرض الكل",
                    onActionClick = { onOpenSection("top_tv") },
                    onItemClick = onOpenDetails
                )
            }
        }

        // 14. Top Anime
        if (state.homeData.topAnime.isNotEmpty()) {
            item(key = "top_anime") {
                MediaCarouselSection(
                    title = "أفضل الأنميات",
                    items = state.homeData.topAnime,
                    watchlist = state.watchlist,
                    actionText = "عرض الكل",
                    onActionClick = { onOpenSection("top_anime") },
                    onItemClick = onOpenDetails
                )
            }
        }

        // 15. Popular TV
        if (state.homeData.popularTv.isNotEmpty()) {
            item(key = "popular_tv") {
                MediaCarouselSection(
                    title = "مسلسلات شائعة",
                    items = state.homeData.popularTv,
                    watchlist = state.watchlist,
                    actionText = "عرض الكل",
                    onActionClick = { onOpenSection("popular_tv") },
                    onItemClick = onOpenDetails
                )
            }
        }

        // 16. Popular Anime
        if (state.homeData.anime.isNotEmpty()) {
            item(key = "popular_anime") {
                MediaCarouselSection(
                    title = "أنمي شائع",
                    items = state.homeData.anime,
                    watchlist = state.watchlist,
                    actionText = "عرض الكل",
                    onActionClick = { onOpenSection("anime") },
                    onItemClick = onOpenDetails
                )
            }
        }
    }
}

@Composable
private fun StatusRefreshStrip(
    lastUpdatedMs: Long,
    isRefreshing: Boolean,
    onRefresh: () -> Unit
) {
    val c = LocalCinemaColors.current
    val timeText = remember(lastUpdatedMs) {
        if (lastUpdatedMs <= 0L) "جاري الاتصال بالخادم..."
        else {
            val formatted = SimpleDateFormat("HH:mm", Locale.US).format(Date(lastUpdatedMs))
            "آخر تحديث $formatted • تلقائي كل 5 د"
        }
    }

    val angle = if (isRefreshing) {
        val spinInf = rememberInfiniteTransition(label = "refreshSpin")
        spinInf.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
            label = "angle"
        ).value
    } else 0f

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (isRefreshing) AmberSmart else EmeraldBright)
            )
            Text(
                text = if (isRefreshing) "جاري تحديث البيانات الحية..." else timeText,
                style = MaterialTheme.typography.labelSmall,
                color = c.mutedText
            )
        }
        Surface(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(999.dp))
                .clickable(enabled = !isRefreshing, onClick = onRefresh)
                .testTag("manual_refresh_btn"),
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "تحديث",
                    tint = CrimsonPrimary,
                    modifier = Modifier
                        .size(14.dp)
                        .graphicsLayer { rotationZ = angle }
                )
                Text(
                    text = "تحديث",
                    style = MaterialTheme.typography.labelSmall,
                    color = CrimsonPrimary
                )
            }
        }
    }
}

private val HERO_NETFLIX_SCRIM = Brush.verticalGradient(
    0f to Color(0x33000000),
    0.45f to Color.Transparent,
    0.72f to Color(0xB8000000),
    1f to Color(0xF8000000)
)

@Composable
private fun HeroCarousel(
    items: List<MediaItem>,
    isPromo: Boolean,
    enrichments: Map<String, HeroEnrichment>,
    watchlist: Map<String, WatchlistEntry>,
    scrollOffsetProvider: () -> Float,
    onOpenDetails: (MediaItem) -> Unit,
    onToggleWatchlist: (MediaItem) -> Unit,
    onShareItem: (MediaItem) -> Unit
) {
    val pagerState = rememberPagerState(pageCount = { items.size })

    // Auto advance every 7 seconds just like the original HTML
    LaunchedEffect(items.size) {
        if (items.size > 1) {
            while (true) {
                delay(7000L)
                if (!pagerState.isScrollInProgress) {
                    val next = (pagerState.currentPage + 1) % items.size
                    pagerState.animateScrollToPage(
                        next,
                        animationSpec = tween(durationMillis = 600, easing = FastOutSlowInEasing)
                    )
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(485.dp)
                .clip(RoundedCornerShape(16.dp))
                .border(
                    0.8.dp,
                    Color.White.copy(alpha = 0.14f),
                    RoundedCornerShape(16.dp)
                )
        ) {
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                val item = items[page]
                val enrich = enrichments[item.key]
                // Prefer high-res vertical poster or fanart backdrop for tall Netflix mobile billboard
                val bgUrl = remember(item.posterPath, item.backdropPath, enrich?.fanartBackdrop) {
                    enrich?.fanartBackdrop ?: posterUrl(item.posterPath ?: item.backdropPath)
                }
                val inWatchlist = watchlist.containsKey(item.key)

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            val pageOffset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction).coerceIn(-1f, 1f)
                            val absOffset = pageOffset.absoluteValue
                            val pageScale = 1f - (0.04f * absOffset)
                            scaleX = pageScale
                            scaleY = pageScale
                            alpha = 1f - (0.22f * absOffset)
                        }
                ) {
                    AsyncImage(
                        model = bgUrl,
                        contentDescription = item.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val pageOffset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction).coerceIn(-1f, 1f)
                                translationY = scrollOffsetProvider() * 0.22f
                                translationX = pageOffset * 70f
                                scaleX = 1.04f
                                scaleY = 1.04f
                            }
                    )

                    // Seamless pure-black Netflix vertical vignette
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(HERO_NETFLIX_SCRIM)
                    )

                    // Top-end share button & clean series/film badge
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 12.dp)
                            .align(Alignment.TopCenter),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = Color(0x99000000)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = "N",
                                    color = CrimsonPrimary,
                                    fontFamily = DisplayLatinFontFamily,
                                    fontWeight = FontWeight.Black,
                                    fontSize = 12.sp
                                )
                                Text(
                                    text = if (isPromo) {
                                        val cd = item.countdown
                                        if (cd.isNotBlank()) "قريباً • $cd" else "قريباً"
                                    } else if (item.mediaType == "tv") "مسلسل رائج" else "فيلم رائج",
                                    color = Color.White,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        IconButton(
                            onClick = { onShareItem(item) },
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color(0x66000000))
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = "مشاركة",
                                tint = Color.White,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    // Centered Netflix billboard identity + iconic White Play & Charcoal My List buttons
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 16.dp, vertical = 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (!enrich?.fanartLogo.isNullOrBlank()) {
                            AsyncImage(
                                model = enrich?.fanartLogo,
                                contentDescription = item.title,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .heightIn(max = 78.dp)
                                    .widthIn(max = 260.dp)
                            )
                        } else {
                            Text(
                                text = item.title,
                                color = Color.White,
                                fontFamily = DisplayLatinFontFamily,
                                fontWeight = FontWeight.Black,
                                fontSize = 27.sp,
                                lineHeight = 31.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )
                        }

                        // Minimalist dot-separated metadata line
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Text(
                                text = if (item.mediaType == "tv") "مسلسل" else "فيلم",
                                color = Color.White.copy(alpha = 0.92f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (item.year.isNotBlank()) {
                                Text("•", color = CrimsonPrimary, fontSize = 12.sp, fontWeight = FontWeight.Black)
                                Text(
                                    text = if (isPromo && item.releaseDate.isNotBlank()) item.releaseDate else item.year,
                                    color = Color.White.copy(alpha = 0.92f),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            item.ratingText?.let { r ->
                                Text("•", color = CrimsonPrimary, fontSize = 12.sp, fontWeight = FontWeight.Black)
                                Text(
                                    text = "★ $r",
                                    color = ImdbGold,
                                    fontFamily = DisplayLatinFontFamily,
                                    fontWeight = FontWeight.Black,
                                    fontSize = 12.sp
                                )
                            }
                        }

                        // Iconic Netflix Side-by-Side Buttons (White Play + Frosted Charcoal My List)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val playInteraction = remember { MutableInteractionSource() }
                            val watchInteraction = remember { MutableInteractionSource() }
                            val haptics = LocalHapticFeedback.current

                            Button(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onOpenDetails(item)
                                },
                                interactionSource = playInteraction,
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color.White,
                                    contentColor = Color.Black
                                ),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .cinemaPressScale(playInteraction, pressedScale = 0.95f)
                                    .testTag("hero_play_btn")
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(24.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("تشغيل التفاصيل", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                            }

                            Button(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onToggleWatchlist(item)
                                },
                                interactionSource = watchInteraction,
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (inWatchlist) Color(0xD9333333) else Color(0xB82B2B2B),
                                    contentColor = Color.White
                                ),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .cinemaPressScale(watchInteraction, pressedScale = 0.95f)
                                    .popOnToggle(inWatchlist)
                                    .testTag("hero_watchlist_btn")
                            ) {
                                Icon(
                                    imageVector = if (inWatchlist) Icons.Rounded.Check else Icons.Rounded.Add,
                                    contentDescription = "قائمة المشاهدة",
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = if (inWatchlist) "في قائمتي" else if (isPromo) "ذكّرني" else "قائمتي",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    }
                }
            }

            // Crisp slim pagination dots at bottom of billboard
            if (items.size > 1) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(items.size) { index ->
                        val active = pagerState.currentPage == index
                        val width by animateDpAsState(
                            targetValue = if (active) 22.dp else 6.dp,
                            animationSpec = MotionTokens.SpatialDpSpring,
                            label = "dotW"
                        )
                        Box(
                            modifier = Modifier
                                .height(4.dp)
                                .width(width)
                                .clip(CircleShape)
                                .background(
                                    if (active) Color.White else Color.White.copy(alpha = 0.35f)
                                )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickGenreStrip(onOpenSection: (String) -> Unit) {
    val chips = remember {
        listOf(
            Triple("action", "أكشن", Icons.Rounded.LocalFireDepartment),
            Triple("scifi", "خيال علمي", Icons.Rounded.RocketLaunch),
            Triple("horror", "رعب", Icons.Rounded.NightsStay),
            Triple("comedy", "كوميديا", Icons.Rounded.SentimentVerySatisfied),
            Triple("anime", "أنمي", Icons.Rounded.AutoAwesome),
            Triple("top_tv", "مسلسلات", Icons.Rounded.Tv),
            Triple("top_rated", "الأعلى تقييماً", Icons.Rounded.Star)
        )
    }

    LazyRow(
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(chips, key = { it.first }, contentType = { "genre_chip" }) { (id, label, _) ->
            val interaction = remember { MutableInteractionSource() }

            Surface(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .cinemaPressScale(interaction, pressedScale = 0.92f, enableHaptics = true)
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(interactionSource = interaction, indication = ripple()) {
                        onOpenSection(id)
                    }
                    .testTag("genre_chip_$id"),
                shape = RoundedCornerShape(999.dp),
                color = if (LocalCinemaColors.current.isDark) Color(0xFF141414) else MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(
                    0.9.dp,
                    if (LocalCinemaColors.current.isDark) Color.White.copy(alpha = 0.28f) else MaterialTheme.colorScheme.outline
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 15.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            }
        }
    }
}

@Composable
private fun InteractiveDiscoveryBanner(
    onSpinRoulette: () -> Unit,
    onOpenAi: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val rouletteInteraction = remember { MutableInteractionSource() }
        val aiInteraction = remember { MutableInteractionSource() }

        // Movie Roulette Card
        Surface(
            modifier = Modifier
                .weight(1f)
                .cinemaPressScale(rouletteInteraction, pressedScale = 0.94f, enableHaptics = true)
                .clip(RoundedCornerShape(18.dp))
                .clickable(interactionSource = rouletteInteraction, indication = ripple(), onClick = onSpinRoulette)
                .testTag("roulette_card_btn"),
            shape = RoundedCornerShape(18.dp),
            color = Color.Transparent,
            border = BorderStroke(1.dp, ImdbGold.copy(alpha = 0.45f))
        ) {
            Box(
                modifier = Modifier
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF281D00), Color(0xFF1A1404), Color(0xFF0F131E))
                        )
                    )
                    .padding(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Casino,
                        contentDescription = null,
                        tint = ImdbGold,
                        modifier = Modifier.size(26.dp)
                    )
                    Text(
                        text = "حيرة المشاهدة؟",
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = "اختر لي فيلماً عشوائياً",
                        color = ImdbGoldSoft.copy(alpha = 0.85f),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }

        // AI Concierge Card
        Surface(
            modifier = Modifier
                .weight(1f)
                .cinemaPressScale(aiInteraction, pressedScale = 0.94f, enableHaptics = true)
                .clip(RoundedCornerShape(18.dp))
                .clickable(interactionSource = aiInteraction, indication = ripple(), onClick = onOpenAi)
                .testTag("ai_banner_btn"),
            shape = RoundedCornerShape(18.dp),
            color = Color.Transparent,
            border = BorderStroke(1.dp, CrimsonPrimary.copy(alpha = 0.55f))
        ) {
            Box(
                modifier = Modifier
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF33080D), Color(0xFF1C0C14), Color(0xFF0F131E))
                        )
                    )
                    .padding(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = Color(0xFFFF6B73),
                        modifier = Modifier.size(26.dp)
                    )
                    Text(
                        text = "المساعد السينمائي",
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = "توصيات ذكية حسب ذوقك",
                        color = Color.White.copy(alpha = 0.78f),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }
    }
}

@Composable
private fun MediaCarouselSection(
    title: String,
    items: List<MediaItem>,
    watchlist: Map<String, WatchlistEntry>,
    onItemClick: (MediaItem) -> Unit,
    subtitle: String? = null,
    actionText: String? = null,
    onActionClick: (() -> Unit)? = null
) {
    Column(modifier = Modifier.padding(top = 20.dp)) {
        SectionHeader(
            title = title,
            subtitle = subtitle,
            actionText = actionText,
            onActionClick = onActionClick
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(
                items = items,
                key = { "${title}_${it.key}" },
                contentType = { "poster" }
            ) { item ->
                PosterCard(
                    item = item,
                    onClick = { onItemClick(item) },
                    isBookmarked = watchlist.containsKey(item.key)
                )
            }
        }
    }
}
