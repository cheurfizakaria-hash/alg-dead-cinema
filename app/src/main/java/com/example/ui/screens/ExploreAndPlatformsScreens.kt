package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.*
import com.example.ui.AlgDeadUiState
import com.example.ui.components.*
import com.example.ui.theme.*
import java.util.Locale

@Composable
fun DiscoverScreen(
    onOpenSection: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onSpinRoulette: () -> Unit,
    modifier: Modifier = Modifier
) {
    data class CategoryTile(val id: String, val title: String, val subtitle: String, val icon: ImageVector, val colorA: Long, val colorB: Long)

    val categories = remember {
        listOf(
            CategoryTile("trending", "الأكثر رواجاً", "أفلام ومسلسلات اليوم", Icons.Rounded.LocalFireDepartment, 0xFF7F1D1D, 0xFF1F1218),
            CategoryTile("now_playing", "في السينما الآن", "أحدث عروض الصالات", Icons.Rounded.ConfirmationNumber, 0xFF78350F, 0xFF1F1810),
            CategoryTile("top_rated", "الأعلى تقييماً", "تحف السينما العالمية", Icons.Rounded.Star, 0xFF854D0E, 0xFF1E1A0E),
            CategoryTile("top_tv", "أفضل المسلسلات", "روائع الدراما والتلفاز", Icons.Rounded.Tv, 0xFF1E3A8A, 0xFF111827),
            CategoryTile("top_anime", "أفضل الأنميات", "أيقونات الأنمي الياباني", Icons.Rounded.AutoAwesome, 0xFF581C87, 0xFF171127),
            CategoryTile("popular_movies", "أفلام شائعة", "الأكثر بحثاً ومشاهدة", Icons.Rounded.Movie, 0xFF0F766E, 0xFF0F1D1E),
            CategoryTile("popular_tv", "مسلسلات شائعة", "مواسم يتحدث عنها الجميع", Icons.Rounded.LiveTv, 0xFF1D4ED8, 0xFF101828),
            CategoryTile("action", "أكشن وإثارة", "مغامرات وحماس بلا توقف", Icons.Rounded.Bolt, 0xFF991B1B, 0xFF1D1014),
            CategoryTile("scifi", "خيال علمي", "عوالم المستقبل والفضاء", Icons.Rounded.RocketLaunch, 0xFF0369A1, 0xFF0C1824),
            CategoryTile("comedy", "كوميديا", "ضحك وخفة ظل", Icons.Rounded.SentimentVerySatisfied, 0xFF15803D, 0xFF0D1D14),
            CategoryTile("horror", "رعب وغموض", "تشويق وأجواء مظلمة", Icons.Rounded.NightsStay, 0xFF312E81, 0xFF0E101E),
            CategoryTile("anime", "أنمي شائع", "أحدث حلقات الأنمي", Icons.Rounded.WorkspacePremium, 0xFF9D174D, 0xFF1E1019)
        )
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 158.dp),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 124.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(bottom = 4.dp)) {
                Text(
                    text = "استكشف التصنيفات",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )

                // Quick search trigger
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(onClick = onOpenSearch),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = null, tint = CrimsonPrimary)
                        Text(
                            text = "ابحث عن أي فيلم أو مسلسل بالإنجليزية...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = LocalCinemaColors.current.mutedText,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Roulette featured card
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable(onClick = onSpinRoulette),
                    shape = RoundedCornerShape(18.dp),
                    color = Color.Transparent,
                    border = BorderStroke(1.dp, ImdbGold.copy(alpha = 0.5f))
                ) {
                    Row(
                        modifier = Modifier
                            .background(
                                Brush.horizontalGradient(listOf(Color(0xFF2B1F00), Color(0xFF141824)))
                            )
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = ImdbGold.copy(alpha = 0.18f)
                        ) {
                            Icon(
                                Icons.Rounded.Casino,
                                contentDescription = null,
                                tint = ImdbGold,
                                modifier = Modifier
                                    .padding(10.dp)
                                    .size(26.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "محتار ماذا تشاهد الليلة؟",
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White
                            )
                            Text(
                                text = "جرّب عجلة الاختيار العشوائي لأعلى الأعمال تقييماً",
                                style = MaterialTheme.typography.bodySmall,
                                color = ImdbGoldSoft.copy(alpha = 0.85f)
                            )
                        }
                        Icon(Icons.Rounded.ChevronLeft, contentDescription = null, tint = ImdbGold)
                    }
                }
            }
        }

        items(categories, key = { it.id }, contentType = { "category_tile" }) { cat ->
            val interaction = remember { MutableInteractionSource() }
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(108.dp)
                    .cinemaPressScale(interaction, pressedScale = 0.94f, enableHaptics = true)
                    .clip(RoundedCornerShape(18.dp))
                    .clickable(interactionSource = interaction, indication = ripple()) { onOpenSection(cat.id) }
                    .testTag("discover_cat_${cat.id}"),
                shape = RoundedCornerShape(18.dp),
                color = Color.Transparent,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                shadowElevation = 6.dp
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(listOf(Color(cat.colorA), Color(cat.colorB)))
                        )
                        .padding(14.dp)
                ) {
                    Icon(
                        imageVector = cat.icon,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.16f),
                        modifier = Modifier
                            .size(56.dp)
                            .align(Alignment.BottomStart)
                    )
                    Column(
                        modifier = Modifier.align(Alignment.TopStart),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = cat.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            maxLines = 1
                        )
                        Text(
                            text = cat.subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.78f),
                            maxLines = 2
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PlatformsScreen(
    state: AlgDeadUiState,
    onOpenPlatform: (PlatformProvider) -> Unit,
    onClosePlatformDetail: () -> Unit,
    onSetMode: (PlatformMode) -> Unit,
    onLoadMore: () -> Unit,
    onOpenRegionSheet: () -> Unit,
    onOpenDetails: (MediaItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val selected = state.selectedPlatform
    if (selected != null) {
        BackHandler(onBack = onClosePlatformDetail)
        PlatformDetailContent(
            provider = selected,
            state = state,
            onBack = onClosePlatformDetail,
            onSetMode = onSetMode,
            onLoadMore = onLoadMore,
            onOpenRegionSheet = onOpenRegionSheet,
            onOpenDetails = onOpenDetails,
            modifier = modifier
        )
        return
    }

    val c = LocalCinemaColors.current
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 104.dp),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 124.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "المنصات الأصلية",
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "اكتشف محتوى الاشتراك (flatrate) لكل منصة",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.mutedText
                        )
                    }
                    Surface(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onOpenRegionSheet),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(regionFlagOf(state.regionCode), fontSize = 14.sp)
                            Text(regionNameOf(state.regionCode), style = MaterialTheme.typography.labelMedium)
                            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        if (state.isLoadingProviders && state.providers.isEmpty()) {
            items(8) {
                Box(
                    modifier = Modifier
                        .height(104.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .shimmerBackground()
                )
            }
        } else if (state.providers.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyStateView(
                    icon = Icons.Rounded.TvOff,
                    title = "لا توجد منصات مسجلة في هذه المنطقة",
                    subtitle = "جرّب التبديل إلى الولايات المتحدة أو منطقة أخرى.",
                    actionLabel = "تغيير المنطقة",
                    onAction = onOpenRegionSheet
                )
            }
        } else {
            items(
                items = state.providers,
                key = { it.providerName },
                contentType = { "platform_tile" }
            ) { provider ->
                PlatformLogoTile(
                    provider = provider,
                    onClick = { onOpenPlatform(provider) },
                    tileSize = 80.dp
                )
            }
        }
    }
}

@Composable
private fun PlatformDetailContent(
    provider: PlatformProvider,
    state: AlgDeadUiState,
    onBack: () -> Unit,
    onSetMode: (PlatformMode) -> Unit,
    onLoadMore: () -> Unit,
    onOpenRegionSheet: () -> Unit,
    onOpenDetails: (MediaItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalCinemaColors.current
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 136.dp),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 124.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Header card
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                    shadowElevation = 4.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "رجوع")
                        }
                        Surface(
                            modifier = Modifier.size(56.dp),
                            shape = RoundedCornerShape(14.dp),
                            color = if (c.isDark) Color(0xFF1F273B) else Color.White,
                            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            AsyncImage(
                                model = providerLogoUrl(provider.logoPath),
                                contentDescription = provider.providerName,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(6.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = provider.providerName,
                                fontFamily = DisplayLatinFontFamily,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 18.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "بث اشتراكي في ${regionFlagOf(state.regionCode)} ${regionNameOf(state.regionCode)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = c.mutedText,
                                modifier = Modifier.clickable(onClick = onOpenRegionSheet)
                            )
                        }
                    }
                }

                // Verified note
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = c.successBg,
                    border = BorderStroke(0.8.dp, EmeraldBright.copy(alpha = 0.35f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Verified, contentDescription = null, tint = EmeraldBright, modifier = Modifier.size(18.dp))
                        Text(
                            text = "جميع الأعمال هنا تابعة لمنصة ${provider.providerName} عبر فلتر TMDB flatrate الرسمي.",
                            color = c.successText,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }

                // Mode chips
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(PlatformMode.entries) { mode ->
                        val active = state.platformMode == mode
                        FilterChip(
                            selected = active,
                            onClick = { onSetMode(mode) },
                            label = { Text(mode.label, fontWeight = FontWeight.Bold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CrimsonPrimary,
                                selectedLabelColor = Color.White
                            ),
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
            }
        }

        if (state.isLoadingPlatformItems && state.platformItems.isEmpty()) {
            items(6) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .shimmerBackground()
                )
            }
        } else if (state.platformItems.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyStateView(
                    icon = Icons.Rounded.Info,
                    title = "لا يوجد محتوى اشتراكي لهذه الفئة",
                    subtitle = "جرّب تغيير المنطقة أو التبديل إلى تبويب آخر.",
                    actionLabel = "تغيير المنطقة",
                    onAction = onOpenRegionSheet
                )
            }
        } else {
            items(state.platformItems, key = { "plat_${it.key}" }) { item ->
                PosterCard(
                    item = item,
                    onClick = { onOpenDetails(item) },
                    cardWidth = 160.dp,
                    modifier = Modifier.fillMaxWidth(),
                    isBookmarked = state.watchlist.containsKey(item.key)
                )
            }

            if (state.platformHasMore) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Button(
                            onClick = onLoadMore,
                            enabled = !state.isLoadingPlatformItems,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = CrimsonPrimary),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            if (state.isLoadingPlatformItems) {
                                CircularProgressIndicator(
                                    color = Color.White,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(
                                text = "تحميل المزيد (صفحة ${state.platformPage + 1})",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SectionListScreen(
    title: String,
    items: List<MediaItem>,
    isLoading: Boolean,
    watchlist: Map<String, WatchlistEntry>,
    onBack: () -> Unit,
    onOpenDetails: (MediaItem) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 136.dp),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 124.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 4.dp)
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "رجوع")
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (isLoading && items.isEmpty()) {
            items(6) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .shimmerBackground()
                )
            }
        } else if (items.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyStateView(
                    icon = Icons.Rounded.MovieFilter,
                    title = "لا توجد عناصر حالياً",
                    subtitle = "حاول مجدداً أو استكشف قسماً آخر."
                )
            }
        } else {
            items(
                items = items,
                key = { "sec_${it.key}" },
                contentType = { "poster" }
            ) { item ->
                PosterCard(
                    item = item,
                    onClick = { onOpenDetails(item) },
                    modifier = Modifier.fillMaxWidth(),
                    isBookmarked = watchlist.containsKey(item.key)
                )
            }
        }
    }
}

@Composable
fun WatchlistScreen(
    state: AlgDeadUiState,
    onOpenDetails: (MediaItem) -> Unit,
    onRemoveEntry: (WatchlistEntry) -> Unit,
    onOpenProfileSheet: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalCinemaColors.current
    var filter by remember { mutableStateOf("all") } // all, movie, tv, rated

    val allEntries = remember(state.watchlist) { state.watchlist.values.toList().reversed() }
    val filteredEntries = remember(allEntries, filter, state.ratings) {
        when (filter) {
            "movie" -> allEntries.filter { it.mediaType == "movie" }
            "tv" -> allEntries.filter { it.mediaType == "tv" }
            "rated" -> allEntries.filter { state.ratings.containsKey(it.key) }
            else -> allEntries
        }
    }

    val moviesCount = remember(allEntries) { allEntries.count { it.mediaType == "movie" } }
    val tvCount = remember(allEntries) { allEntries.count { it.mediaType == "tv" } }
    val ratedCount = state.ratings.size
    val avgRating = remember(state.ratings) {
        if (state.ratings.isEmpty()) "—"
        else String.format(Locale.US, "%.1f", state.ratings.values.average())
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 136.dp),
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 124.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "قائمة المشاهدة",
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "خاصة بالملف الشخصي: ${state.currentProfile.name}",
                            style = MaterialTheme.typography.bodySmall,
                            color = c.mutedText
                        )
                    }
                    Surface(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(onClick = onOpenProfileSheet),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(Color(state.currentProfile.colorHex)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = state.currentProfile.name.take(1).uppercase(),
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Black
                                )
                            }
                            Text(state.currentProfile.name, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }

                // Personal cinema stats strip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatMiniCard("أفلام", "$moviesCount", CrimsonPrimary, Modifier.weight(1f))
                    StatMiniCard("مسلسلات", "$tvCount", SkyVote, Modifier.weight(1f))
                    StatMiniCard("مقيّمة", "$ratedCount", EmeraldBright, Modifier.weight(1f))
                    StatMiniCard("المتوسط", avgRating, ImdbGold, Modifier.weight(1f))
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val chips = listOf(
                        "all" to "الكل (${allEntries.size})",
                        "movie" to "أفلام ($moviesCount)",
                        "tv" to "مسلسلات ($tvCount)",
                        "rated" to "المقيّمة"
                    )
                    items(chips, key = { it.first }) { (key, label) ->
                        FilterChip(
                            selected = filter == key,
                            onClick = { filter = key },
                            label = { Text(label, fontWeight = FontWeight.Bold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = CrimsonPrimary,
                                selectedLabelColor = Color.White
                            ),
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
            }
        }

        if (filteredEntries.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyStateView(
                    icon = Icons.Rounded.BookmarkBorder,
                    title = if (allEntries.isEmpty()) "قائمتك فارغة حالياً" else "لا توجد عناصر تطابق هذا الفلتر",
                    subtitle = "افتح أي فيلم أو مسلسل واضغط على زر الحفظ لإضافته إلى قائمة ${state.currentProfile.name}."
                )
            }
        } else {
            items(
                items = filteredEntries,
                key = { "wl_${it.key}" },
                contentType = { "watchlist_poster" }
            ) { entry ->
                val userScore = state.ratings[entry.key]
                val mediaItem = remember(entry) { entry.toMediaItem() }
                Box {
                    PosterCard(
                        item = mediaItem,
                        onClick = { onOpenDetails(mediaItem) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (userScore != null) {
                        Surface(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(7.dp),
                            shape = RoundedCornerShape(7.dp),
                            color = EmeraldLive
                        ) {
                            Text(
                                text = "★ $userScore/10",
                                color = Color.White,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Black,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = { onRemoveEntry(entry) },
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(2.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(0xCC0D111A)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "إزالة من القائمة",
                                tint = Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatMiniCard(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(0.8.dp, accent.copy(alpha = 0.28f))
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                fontFamily = DisplayLatinFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 18.sp,
                color = accent
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = LocalCinemaColors.current.mutedText,
                maxLines = 1
            )
        }
    }
}
