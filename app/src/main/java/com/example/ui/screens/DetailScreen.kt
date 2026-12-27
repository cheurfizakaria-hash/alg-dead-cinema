package com.example.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.example.data.*
import com.example.ui.AlgDeadUiState
import com.example.ui.components.EmptyStateView
import com.example.ui.components.PosterCard
import com.example.ui.components.shimmerBackground
import com.example.ui.theme.*
import kotlinx.coroutines.delay
import java.text.NumberFormat
import java.util.Locale

@Composable
fun DetailScreen(
    state: AlgDeadUiState,
    onBack: () -> Unit,
    onToggleWatchlist: (MediaItem) -> Unit,
    onOpenRating: () -> Unit,
    onShare: (MediaDetail) -> Unit,
    onSelectTrailer: (Int, Boolean) -> Unit,
    onOpenLightbox: (List<GalleryImage>, Int) -> Unit,
    onOpenRelated: (MediaItem) -> Unit,
    onOpenRegionSheet: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val c = LocalCinemaColors.current
    val detail = state.detail

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        when {
            state.isLoadingDetail && detail == null -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(400.dp)
                            .shimmerBackground()
                    )
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(Modifier.width(200.dp).height(26.dp).clip(RoundedCornerShape(8.dp)).shimmerBackground())
                        Box(Modifier.fillMaxWidth().height(90.dp).clip(RoundedCornerShape(14.dp)).shimmerBackground())
                        Box(Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(16.dp)).shimmerBackground())
                    }
                }
            }
            detail == null -> {
                EmptyStateView(
                    icon = Icons.Rounded.ErrorOutline,
                    title = "تعذر تحميل التفاصيل",
                    subtitle = state.detailError ?: "تحقق من الاتصال بالإنترنت وحاول مجدداً.",
                    actionLabel = "رجوع",
                    onAction = onBack,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
            else -> {
                val listState = rememberLazyListState()
                val inWatchlist = state.watchlist.containsKey(detail.key)
                val userRating = state.ratings[detail.key]

                // Auto-rotating backdrops just like original HTML
                var activeBackdropIdx by remember(detail.backdrops) { mutableIntStateOf(0) }
                LaunchedEffect(detail.backdrops.size, state.lightboxStartIndex) {
                    if (detail.backdrops.size > 1 && state.lightboxStartIndex == null) {
                        while (true) {
                            delay(6500L)
                            activeBackdropIdx = (activeBackdropIdx + 1) % detail.backdrops.size
                        }
                    }
                }

                val bgList = remember(detail.backdrops, detail.backdropPath, detail.posterPath) {
                    detail.backdrops.ifEmpty {
                        listOfNotNull(detailBackdropUrl(detail.backdropPath ?: detail.posterPath))
                    }
                }
                val currentBgUrl = bgList.getOrNull(activeBackdropIdx)

                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 110.dp)
                ) {
                    // 1. Full-bleed Parallax Backdrop Carousel + Overlapping Glass Card
                    item(key = "detail_hero", contentType = "detail_hero") {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(430.dp)
                                    .background(Color.Black)
                            ) {
                                if (!currentBgUrl.isNullOrBlank()) {
                                    Crossfade(
                                        targetState = currentBgUrl,
                                        animationSpec = tween(550),
                                        label = "backdropCrossfade"
                                    ) { url ->
                                        AsyncImage(
                                            model = url,
                                            contentDescription = detail.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .graphicsLayer {
                                                    val offset = if (listState.firstVisibleItemIndex == 0) {
                                                        listState.firstVisibleItemScrollOffset.toFloat()
                                                    } else 900f
                                                    translationY = offset * 0.24f
                                                    scaleX = 1.04f
                                                    scaleY = 1.04f
                                                }
                                        )
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                0f to Color(0x66000000),
                                                0.42f to Color(0x14000000),
                                                0.78f to MaterialTheme.colorScheme.background.copy(alpha = 0.88f),
                                                1f to MaterialTheme.colorScheme.background
                                            )
                                        )
                                )

                                // Backdrop pagination dots
                                if (bgList.size > 1) {
                                    Row(
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .statusBarsPadding()
                                            .padding(start = 16.dp, top = 18.dp),
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        bgList.take(8).forEachIndexed { idx, _ ->
                                            val active = idx == activeBackdropIdx
                                            val dotW by animateDpAsState(if (active) 22.dp else 8.dp, label = "bdW")
                                            Box(
                                                modifier = Modifier
                                                    .height(7.dp)
                                                    .width(dotW)
                                                    .clip(CircleShape)
                                                    .background(if (active) ImdbGold else Color.White.copy(alpha = 0.5f))
                                                    .clickable { activeBackdropIdx = idx }
                                            )
                                        }
                                    }
                                }
                            }

                            // Glassmorphic overlapping Poster + Title / Fanart Logo card
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 290.dp, start = 14.dp, end = 14.dp),
                                shape = RoundedCornerShape(24.dp),
                                color = c.glassSurface,
                                border = BorderStroke(1.dp, c.glassBorder),
                                shadowElevation = 12.dp
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    verticalAlignment = Alignment.Bottom
                                ) {
                                    Surface(
                                        modifier = Modifier
                                            .width(114.dp)
                                            .aspectRatio(2f / 3f),
                                        shape = RoundedCornerShape(16.dp),
                                        border = BorderStroke(2.dp, Color.White.copy(alpha = 0.75f)),
                                        shadowElevation = 10.dp
                                    ) {
                                        AsyncImage(
                                            model = posterUrl(detail.posterPath),
                                            contentDescription = detail.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }

                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(bottom = 2.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        if (!detail.fanartLogo.isNullOrBlank()) {
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = Color(0x880D121D),
                                                border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.2f))
                                            ) {
                                                AsyncImage(
                                                    model = detail.fanartLogo,
                                                    contentDescription = detail.title,
                                                    contentScale = ContentScale.Fit,
                                                    modifier = Modifier
                                                        .heightIn(max = 58.dp)
                                                        .widthIn(max = 190.dp)
                                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                                )
                                            }
                                        } else {
                                            Text(
                                                text = detail.title,
                                                fontFamily = DisplayLatinFontFamily,
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 20.sp,
                                                lineHeight = 25.sp,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        if (detail.showOriginal) {
                                            Text(
                                                text = detail.originalTitle,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = c.mutedText,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (detail.year.isNotBlank()) MetaChip(Icons.Rounded.CalendarMonth, detail.year)
                                            MetaChip(
                                                if (detail.mediaType == "tv") Icons.Rounded.Tv else Icons.Rounded.Movie,
                                                if (detail.mediaType == "tv") "مسلسل" else "فيلم"
                                            )
                                            if (state.isCloudConnected) {
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = Color(0xFF22C55E).copy(alpha = 0.16f),
                                                    border = BorderStroke(0.7.dp, Color(0xFF22C55E).copy(alpha = 0.45f)),
                                                    modifier = Modifier.testTag("detail_cloud_archived_badge")
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                                    ) {
                                                        Icon(
                                                            Icons.Rounded.CloudDone,
                                                            contentDescription = "مؤرشف سحابياً",
                                                            tint = Color(0xFF22C55E),
                                                            modifier = Modifier.size(12.dp)
                                                        )
                                                        Text(
                                                            text = "مؤرشف",
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = Color(0xFF22C55E)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 2. Tactile Tilted Stat Pills
                    item(key = "detail_badges") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(9.dp)
                        ) {
                            detail.ratingText?.let { r ->
                                item {
                                    TactileBadge(
                                        text = "★ $r / 10",
                                        bg = Brush.linearGradient(listOf(Color(0xFFFFF3B0), ImdbGold, ImdbGoldDark)),
                                        contentColor = Color(0xFF231400),
                                        tilt = -1.5f
                                    )
                                }
                            }
                            if (detail.voteCount > 0) {
                                item {
                                    val formatted = NumberFormat.getIntegerInstance(Locale.US).format(detail.voteCount)
                                    TactileBadge(
                                        text = "$formatted تصويت",
                                        bg = Brush.linearGradient(listOf(Color(0xFFDBEAFE), Color(0xFF93C5FD))),
                                        contentColor = Color(0xFF1E3A8A),
                                        tilt = 1.2f
                                    )
                                }
                            }
                            detail.runtimeText?.let { rt ->
                                item {
                                    TactileBadge(
                                        text = "⏱ $rt",
                                        bg = Brush.linearGradient(listOf(Color(0xFFEDE9FE), Color(0xFFC4B5FD))),
                                        contentColor = Color(0xFF4C1D95),
                                        tilt = -1f
                                    )
                                }
                            }
                            detail.numberOfSeasons?.let { sn ->
                                item {
                                    TactileBadge(
                                        text = "$sn مواسم",
                                        bg = Brush.linearGradient(listOf(Color(0xFFD1FAE5), Color(0xFF6EE7B7))),
                                        contentColor = Color(0xFF064E3B),
                                        tilt = 1.5f
                                    )
                                }
                            }
                            if (detail.popularity > 0) {
                                item {
                                    TactileBadge(
                                        text = "🔥 ${detail.popularity.toInt()}",
                                        bg = Brush.linearGradient(listOf(Color(0xFFFEE2E2), Color(0xFFFCA5A5))),
                                        contentColor = Color(0xFF7F1D1D),
                                        tilt = -1f
                                    )
                                }
                            }
                        }
                    }

                    // 3. Fanart Clearart showcase sticker (if fetched)
                    if (!detail.fanartClearart.isNullOrBlank()) {
                        item(key = "detail_clearart") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 4.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                AsyncImage(
                                    model = detail.fanartClearart,
                                    contentDescription = null,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.heightIn(max = 104.dp)
                                )
                            }
                        }
                    }

                    // 4. Primary Action Row (Watchlist + Rate + Share)
                    item(key = "detail_actions") {
                        val watchInteraction = remember { MutableInteractionSource() }
                        val rateInteraction = remember { MutableInteractionSource() }
                        val haptics = LocalHapticFeedback.current

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onToggleWatchlist(detail.toMediaItem())
                                },
                                interactionSource = watchInteraction,
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (inWatchlist) Color(0xFF262626) else Color.White,
                                    contentColor = if (inWatchlist) Color.White else Color.Black
                                ),
                                border = if (inWatchlist) BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)) else null,
                                modifier = Modifier
                                    .weight(1.2f)
                                    .heightIn(min = 48.dp)
                                    .cinemaPressScale(watchInteraction, pressedScale = 0.94f)
                                    .popOnToggle(inWatchlist)
                                    .testTag("detail_watchlist_btn")
                            ) {
                                Icon(
                                    imageVector = if (inWatchlist) Icons.Rounded.Check else Icons.Rounded.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(21.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = if (inWatchlist) "في قائمتي" else "حفظ لقائمتي",
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1
                                )
                            }

                            Button(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onOpenRating()
                                },
                                interactionSource = rateInteraction,
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (userRating != null) EmeraldLive else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    contentColor = if (userRating != null) Color.White else MaterialTheme.colorScheme.onSurface
                                ),
                                border = if (userRating != null) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 50.dp)
                                    .cinemaPressScale(rateInteraction, pressedScale = 0.94f)
                                    .popOnToggle(userRating)
                                    .testTag("detail_rate_btn")
                            ) {
                                Icon(
                                    imageVector = if (userRating != null) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (userRating != null) "$userRating/10" else "قيّم العمل",
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1
                                )
                            }

                            IconButton(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onShare(detail)
                                },
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                                    .heightIn(min = 50.dp)
                                    .widthIn(min = 50.dp)
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = "مشاركة")
                            }
                        }
                    }

                    // 5. YouTube Trailer Player + Multi-Trailer Chips
                    item(key = "detail_trailer") {
                        Spacer(Modifier.height(10.dp))
                        TrailerSection(
                            trailers = detail.trailers,
                            selectedIndex = state.selectedTrailerIndex,
                            isPlaying = state.isPlayingTrailer,
                            fallbackBackdrop = currentBgUrl,
                            onSelectTrailer = onSelectTrailer
                        )
                    }

                    // 6. Genres Pills
                    if (detail.genres.isNotEmpty()) {
                        item(key = "detail_genres") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(detail.genres) { genre ->
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f))
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(6.dp)
                                                    .clip(CircleShape)
                                                    .background(CrimsonPrimary)
                                            )
                                            Text(
                                                text = genre,
                                                fontFamily = DisplayLatinFontFamily,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 7. Where to Watch section
                    item(key = "detail_wtw") {
                        WhereToWatchSection(
                            regionCode = state.regionCode,
                            watchData = detail.watchProvidersByRegion[state.regionCode],
                            onChangeRegion = onOpenRegionSheet
                        )
                    }

                    // 8. Arabic Overview Card
                    item(key = "detail_overview") {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(0.9.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f))
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = CrimsonPrimary.copy(alpha = 0.14f),
                                    border = BorderStroke(0.8.dp, CrimsonPrimary.copy(alpha = 0.35f))
                                ) {
                                    Text(
                                        text = "القصة",
                                        color = CrimsonPrimary,
                                        style = MaterialTheme.typography.labelLarge,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                    )
                                }
                                Text(
                                    text = detail.displayOverview,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.92f)
                                )
                            }
                        }
                    }

                    // 9. Cast Row
                    if (detail.cast.isNotEmpty()) {
                        item(key = "detail_cast") {
                            DetailSectionTitle("طاقم التمثيل")
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(
                                    items = detail.cast,
                                    key = { it.id },
                                    contentType = { "cast_member" }
                                ) { member ->
                                    Column(
                                        modifier = Modifier.width(86.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Surface(
                                            modifier = Modifier.size(72.dp),
                                            shape = CircleShape,
                                            color = c.shimmerBase,
                                            border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.35f)),
                                            shadowElevation = 4.dp
                                        ) {
                                            AsyncImage(
                                                model = castProfileUrl(member.profilePath),
                                                contentDescription = member.name,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                        Text(
                                            text = member.name,
                                            fontFamily = DisplayLatinFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onBackground,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = TextAlign.Center
                                        )
                                        if (member.character.isNotBlank()) {
                                            Text(
                                                text = member.character,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = c.mutedText,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 10. TV Seasons Row
                    if (detail.seasons.isNotEmpty()) {
                        item(key = "detail_seasons") {
                            DetailSectionTitle("المواسم (${detail.seasons.size})")
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(detail.seasons, key = { it.id }) { season ->
                                    Surface(
                                        modifier = Modifier.width(114.dp),
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f))
                                    ) {
                                        Column {
                                            AsyncImage(
                                                model = posterUrl(season.posterPath),
                                                contentDescription = season.name,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .aspectRatio(2f / 3f)
                                                    .background(c.shimmerBase)
                                            )
                                            Column(
                                                modifier = Modifier.padding(8.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally
                                            ) {
                                                Text(
                                                    text = season.name,
                                                    fontFamily = DisplayLatinFontFamily,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 11.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${season.episodeCount} حلقة${if (season.airDate.length >= 4) " • ${season.airDate.take(4)}" else ""}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = c.mutedText,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 11. Production Info Grid
                    item(key = "detail_info_grid") {
                        ProductionInfoGrid(
                            detail = detail,
                            onOpenImdb = { imdbId ->
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(safeImdbLink(imdbId)))
                                runCatching { context.startActivity(intent) }
                            }
                        )
                    }

                    // 12. Image Gallery Row (tapping opens Swipeable Lightbox)
                    if (detail.galleryImages.isNotEmpty()) {
                        item(key = "detail_gallery") {
                            DetailSectionTitle("معرض الصور (${detail.galleryImages.size})")
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                itemsIndexed(detail.galleryImages) { idx, img ->
                                    Surface(
                                        modifier = Modifier
                                            .height(112.dp)
                                            .width(if (img.isPortrait) 80.dp else 188.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable { onOpenLightbox(detail.galleryImages, idx) },
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                                        shadowElevation = 4.dp
                                    ) {
                                        AsyncImage(
                                            model = img.url,
                                            contentDescription = "صورة ${idx + 1}",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 13. Similar & Recommended Works
                    if (detail.recommendations.isNotEmpty()) {
                        item(key = "detail_recs") {
                            DetailSectionTitle("أعمال مشابهة ومقترحة")
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(detail.recommendations, key = { "rec_${it.key}" }) { rec ->
                                    PosterCard(
                                        item = rec,
                                        onClick = { onOpenRelated(rec) },
                                        isBookmarked = state.watchlist.containsKey(rec.key)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Floating glass back button with safe status bar padding
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(14.dp)
                .clip(CircleShape)
                .background(Color(0xA60B0F18))
                .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape)
                .testTag("detail_back_btn")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "رجوع",
                tint = Color.White
            )
        }
    }
}

@Composable
private fun MetaChip(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Surface(
        shape = RoundedCornerShape(9.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.8f),
        border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, contentDescription = null, tint = CrimsonPrimary, modifier = Modifier.size(12.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun TactileBadge(
    text: String,
    bg: Brush,
    contentColor: Color,
    tilt: Float
) {
    Surface(
        modifier = Modifier.rotate(tilt),
        shape = RoundedCornerShape(13.dp),
        color = Color.Transparent,
        border = BorderStroke(1.5.dp, Color.White.copy(alpha = 0.85f)),
        shadowElevation = 5.dp
    ) {
        Box(
            modifier = Modifier
                .background(bg)
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Text(
                text = text,
                color = contentColor,
                fontFamily = DisplayLatinFontFamily,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun DetailSectionTitle(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 14.dp, end = 14.dp, top = 18.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(18.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(CrimsonPrimary)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun TrailerSection(
    trailers: List<TrailerVideo>,
    selectedIndex: Int,
    isPlaying: Boolean,
    fallbackBackdrop: String?,
    onSelectTrailer: (Int, Boolean) -> Unit
) {
    val context = LocalContext.current
    val active = trailers.getOrNull(selectedIndex)

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp)
                .aspectRatio(16f / 9f),
            shape = RoundedCornerShape(18.dp),
            color = Color.Black,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
            shadowElevation = 8.dp
        ) {
            if (isPlaying && active != null) {
                key(active.key) {
                    AndroidView(
                        factory = { ctx ->
                            WebView(ctx).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.mediaPlaybackRequiresUserGesture = false
                                settings.cacheMode = WebSettings.LOAD_DEFAULT
                                webChromeClient = WebChromeClient()
                                webViewClient = WebViewClient()
                                val html = """
                                    <html><body style="margin:0;background:#000;">
                                    <iframe width="100%" height="100%" style="border:0;position:fixed;inset:0;"
                                      src="https://www.youtube.com/embed/${active.key}?autoplay=1&rel=0&modestbranding=1&playsinline=1"
                                      allow="autoplay; encrypted-media; picture-in-picture; fullscreen"
                                      allowfullscreen></iframe>
                                    </body></html>
                                """.trimIndent()
                                loadDataWithBaseURL("https://www.youtube-nocookie.com", html, "text/html", "utf-8", null)
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            } else {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (!fallbackBackdrop.isNullOrBlank()) {
                        AsyncImage(
                            model = fallbackBackdrop,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0x78000000))
                    )
                    if (active == null) {
                        Text(
                            text = "لا يوجد تريلر رسمي متاح لهذا العمل",
                            color = Color.White,
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    } else {
                        Column(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { onSelectTrailer(selectedIndex, true) },
                                shape = RoundedCornerShape(999.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = CrimsonPrimary),
                                contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("شاهد التريلر الرسمي", fontWeight = FontWeight.ExtraBold)
                            }
                            Text(
                                text = active.name,
                                color = Color.White.copy(alpha = 0.9f),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 20.dp)
                            )
                        }

                        // External YouTube fallback button
                        Surface(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(10.dp)
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=${active.key}"))
                                    runCatching { context.startActivity(intent) }
                                },
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xBB0F172A)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Rounded.OpenInNew, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                Text("YouTube", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        if (trailers.size > 1) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(trailers) { idx, t ->
                    FilterChip(
                        selected = idx == selectedIndex,
                        onClick = { onSelectTrailer(idx, true) },
                        label = { Text(t.name.take(32), maxLines = 1) },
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
}

@Composable
private fun WhereToWatchSection(
    regionCode: String,
    watchData: RegionWatchData?,
    onChangeRegion: () -> Unit
) {
    val c = LocalCinemaColors.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .height(18.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(CrimsonPrimary)
                )
                Text(
                    text = "أين تشاهد هذا العمل؟",
                    style = MaterialTheme.typography.titleMedium
                )
            }
            TextButton(onClick = onChangeRegion, modifier = Modifier.heightIn(min = 48.dp)) {
                Text("${regionFlagOf(regionCode)} ${regionNameOf(regionCode)}", style = MaterialTheme.typography.labelLarge)
            }
        }

        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(0.9.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f))
        ) {
            if (watchData == null || watchData.isEmpty) {
                Text(
                    text = "لا توجد منصات مسجلة في ${regionNameOf(regionCode)} حالياً — جرّب تغيير المنطقة.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.mutedText,
                    modifier = Modifier.padding(14.dp)
                )
            } else {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ProviderGroup("مشاهدة باشتراك (Streaming)", watchData.flatrate)
                    ProviderGroup("مجاني", watchData.free)
                    ProviderGroup("مع إعلانات", watchData.ads)
                    ProviderGroup("للإيجار", watchData.rent)
                    ProviderGroup("للشراء", watchData.buy)
                }
            }
        }
    }
}

@Composable
private fun ProviderGroup(label: String, items: List<WatchProviderInfo>) {
    if (items.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = LocalCinemaColors.current.mutedText
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(items, key = { it.providerId }) { p ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AsyncImage(
                            model = providerLogoUrl(p.logoPath),
                            contentDescription = p.providerName,
                            modifier = Modifier
                                .size(24.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color.White)
                        )
                        Text(
                            text = p.providerName,
                            fontFamily = DisplayLatinFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProductionInfoGrid(
    detail: MediaDetail,
    onOpenImdb: (String) -> Unit
) {
    val nf = remember { NumberFormat.getIntegerInstance(Locale.US) }
    val pairs = buildList {
        if (detail.status.isNotBlank()) add(Triple("الحالة", detail.status, false))
        if (detail.releaseDate.isNotBlank()) add(Triple("تاريخ الإصدار", detail.releaseDate, false))
        if (detail.mediaType == "movie" && (detail.runtime ?: 0) > 0) add(Triple("المدة", "${detail.runtime} دقيقة", false))
        if (detail.mediaType == "tv" && (detail.numberOfEpisodes ?: 0) > 0) add(Triple("عدد الحلقات", "${detail.numberOfEpisodes}", false))
        if (detail.mediaType == "tv" && (detail.numberOfSeasons ?: 0) > 0) add(Triple("عدد المواسم", "${detail.numberOfSeasons}", false))
        if (detail.originalLanguage.isNotBlank()) add(Triple("اللغة الأصلية", detail.originalLanguage.uppercase(Locale.US), false))
        if (detail.budget > 0) add(Triple("الميزانية", "$${nf.format(detail.budget)}", false))
        if (detail.revenue > 0) add(Triple("الإيرادات", "$${nf.format(detail.revenue)}", false))
        if (detail.productionCompany.isNotBlank()) add(Triple("الإنتاج", detail.productionCompany, false))
        detail.imdbId?.let { add(Triple("IMDb", it, true)) }
    }
    if (pairs.isEmpty()) return

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        pairs.chunked(2).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowItems.forEach { (label, valText, isImdb) ->
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .then(if (isImdb) Modifier.clickable { onOpenImdb(valText) } else Modifier),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(
                            0.8.dp,
                            if (isImdb) ImdbGold.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = LocalCinemaColors.current.mutedText
                            )
                            Text(
                                text = if (isImdb) "$valText ↗" else valText,
                                fontFamily = DisplayLatinFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp,
                                color = if (isImdb) ImdbGold else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (rowItems.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}
