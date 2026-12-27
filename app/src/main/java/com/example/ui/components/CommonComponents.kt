package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.data.*
import com.example.ui.theme.*

private val POSTER_BOTTOM_SCRIM = Brush.verticalGradient(
    listOf(Color.Transparent, Color(0xBB05070B))
)
private val TOP10_RANK_STROKE = Stroke(width = 5.5f, join = StrokeJoin.Round)

fun Modifier.shimmerBackground(): Modifier = composed {
    val c = LocalCinemaColors.current
    val transition = rememberInfiniteTransition(label = "shimmer")
    val translate by transition.animateFloat(
        initialValue = -300f,
        targetValue = 900f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmerX"
    )
    background(
        Brush.linearGradient(
            colors = listOf(c.shimmerBase, c.shimmerHighlight, c.shimmerBase),
            start = Offset(translate, 0f),
            end = Offset(translate + 320f, 320f)
        )
    )
}

@Composable
fun BrandLogoPill(modifier: Modifier = Modifier) {
    Text(
        text = "ALG DEAD",
        color = CrimsonPrimary,
        fontFamily = DisplayLatinFontFamily,
        fontWeight = FontWeight.Black,
        fontSize = 18.sp,
        letterSpacing = 1.6.sp,
        maxLines = 1,
        modifier = modifier
    )
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actionText: String? = null,
    onActionClick: (() -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.5.sp,
                        letterSpacing = (-0.2).sp
                    ),
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = LocalCinemaColors.current.mutedText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (trailingContent != null) {
            trailingContent()
        } else if (actionText != null && onActionClick != null) {
            TextButton(
                onClick = onActionClick,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(
                    text = actionText,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = LocalCinemaColors.current.mutedText
                )
                Icon(
                    imageVector = Icons.Rounded.ChevronLeft,
                    contentDescription = null,
                    tint = LocalCinemaColors.current.mutedText,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun PosterCard(
    item: MediaItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cardWidth: Dp = 140.dp,
    isBookmarked: Boolean = false
) {
    val c = LocalCinemaColors.current
    val interaction = remember { MutableInteractionSource() }
    val imgUrl = remember(item.posterPath) { posterUrl(item.posterPath) }
    val captionText = remember(item.isUpcoming, item.mediaType, item.year) {
        buildString {
            append(if (item.isUpcoming) "قريباً" else if (item.mediaType == "tv") "مسلسل" else "فيلم")
            if (item.year.isNotBlank()) append(" • ${item.year}")
        }
    }

    Column(
        modifier = modifier
            .width(cardWidth)
            .cinemaPressScale(interaction, pressedScale = 0.94f, enableHaptics = true)
            .clip(RoundedCornerShape(8.dp))
            .clickable(interactionSource = interaction, indication = ripple(), onClick = onClick)
            .testTag("poster_card_${item.key}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(8.dp))
                .background(c.shimmerBase)
        ) {
            AsyncImage(
                model = imgUrl,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

                // Subtle bottom vignette for crisp badge readability
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .align(Alignment.BottomCenter)
                        .background(POSTER_BOTTOM_SCRIM)
                )

                // Rating pill (Gold IMDb aesthetic)
                item.ratingText?.let { r ->
                    Surface(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(7.dp),
                        shape = RoundedCornerShape(7.dp),
                        color = ImdbGold
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "★",
                                color = Color(0xFF140E00),
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Black
                            )
                            Text(
                                text = r,
                                color = Color(0xFF140E00),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = DisplayLatinFontFamily
                            )
                        }
                    }
                }

                // Top-start contextual badge: Platform OR Smart OR New
                when {
                    item.platformBadge != null -> {
                        Surface(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(7.dp)
                                .widthIn(max = 88.dp),
                            shape = RoundedCornerShape(7.dp),
                            color = Color(0xCC0D111A),
                            border = BorderStroke(0.5.dp, Color.White.copy(alpha = 0.2f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (!item.platformBadge.logoUrl.isNullOrBlank()) {
                                    AsyncImage(
                                        model = item.platformBadge.logoUrl,
                                        contentDescription = null,
                                        modifier = Modifier
                                            .size(13.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(Color.White)
                                    )
                                }
                                Text(
                                    text = item.platformBadge.name,
                                    color = Color.White,
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    item.isSmart -> {
                        Surface(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(7.dp),
                            shape = RoundedCornerShape(7.dp),
                            color = OrangeSmart
                        ) {
                            Text(
                                text = "✨ ذكي",
                                color = Color.White,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    item.isNew -> {
                        Surface(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(7.dp),
                            shape = RoundedCornerShape(7.dp),
                            color = CrimsonPrimary
                        ) {
                            Text(
                                text = "NEW",
                                color = Color.White,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = DisplayLatinFontFamily,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    else -> {
                        androidx.compose.animation.AnimatedVisibility(
                            visible = isBookmarked,
                            enter = scaleIn(MotionTokens.BouncySpring) + fadeIn(MotionTokens.effectsTween(180)),
                            exit = scaleOut(MotionTokens.effectsTween(140)) + fadeOut(MotionTokens.effectsTween(140)),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(7.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = CrimsonPrimary.copy(alpha = 0.92f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Bookmark,
                                    contentDescription = "في قائمتك",
                                    tint = Color.White,
                                    modifier = Modifier
                                        .padding(4.dp)
                                        .size(13.dp)
                                )
                            }
                        }
                    }
                }

                // Bottom countdown pill for upcoming items
                if (item.isUpcoming && item.countdown.isNotBlank()) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp),
                        shape = RoundedCornerShape(7.dp),
                        color = CrimsonPrimary,
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = "⏳ ${item.countdown}",
                            color = Color.White,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                // Bottom media type badge
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp),
                    shape = RoundedCornerShape(6.dp),
                    color = Color(0xC2090D16)
                ) {
                    Text(
                        text = if (item.isUpcoming) "قريباً" else if (item.mediaType == "tv") "مسلسل" else "فيلم",
                        color = Color.White.copy(alpha = 0.95f),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            // Clean minimal Netflix-style bottom caption directly on pure black
            Spacer(Modifier.height(5.dp))
            Text(
                text = item.title,
                fontFamily = DisplayLatinFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.5.sp,
                lineHeight = 14.sp,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.92f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp)
            )
            Text(
                text = captionText,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = c.mutedText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp)
            )
        }
}

@Composable
fun Top10PosterCard(
    item: MediaItem,
    rank: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = LocalCinemaColors.current
    val interaction = remember { MutableInteractionSource() }
    val numOffset = if (rank >= 10) 12.dp else 4.dp
    val imgUrl = remember(item.posterPath) { posterUrl(item.posterPath) }
    val rankFontSize = if (rank >= 10) 114.sp else 132.sp
    val rankLetterSpacing = if (rank >= 10) (-12).sp else 0.sp
    val strokeColor = if (c.isDark) Color(0xFFB3B3B3) else Color(0xFF475569)

    // Iconic Netflix Top 10 silhouette: huge outlined rank numeral standing beside & overlapping poster
    Box(
        modifier = modifier
            .width(172.dp)
            .height(188.dp)
            .cinemaPressScale(interaction, pressedScale = 0.94f, enableHaptics = true)
            .clip(RoundedCornerShape(10.dp))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .testTag("top10_card_$rank")
    ) {
        // Oversized outlined rank numeral positioned behind the poster edge
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset(x = (-numOffset), y = 10.dp)
        ) {
            Text(
                text = "$rank",
                style = TextStyle(
                    fontFamily = DisplayLatinFontFamily,
                    fontSize = rankFontSize,
                    fontWeight = FontWeight.Black,
                    letterSpacing = rankLetterSpacing,
                    color = Color.Black
                )
            )
            Text(
                text = "$rank",
                style = TextStyle(
                    fontFamily = DisplayLatinFontFamily,
                    fontSize = rankFontSize,
                    fontWeight = FontWeight.Black,
                    letterSpacing = rankLetterSpacing,
                    drawStyle = TOP10_RANK_STROKE,
                    color = strokeColor
                )
            )
        }

        // Crisp borderless poster overlapping the numeral
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(116.dp)
                .height(172.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(c.shimmerBase)
        ) {
            AsyncImage(
                model = imgUrl,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (item.isNew) {
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 0.dp),
                    shape = RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp),
                    color = CrimsonPrimary
                ) {
                    Text(
                        text = "وصل حديثاً",
                        color = Color.White,
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
            item.ratingText?.let { r ->
                Surface(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(5.dp),
                    shape = RoundedCornerShape(5.dp),
                    color = Color(0xCC000000)
                ) {
                    Text(
                        text = "★ $r",
                        color = ImdbGold,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = DisplayLatinFontFamily,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun PlatformLogoTile(
    provider: PlatformProvider,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tileSize: Dp = 74.dp
) {
    val c = LocalCinemaColors.current
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .width(tileSize + 10.dp)
            .cinemaPressScale(interaction, pressedScale = 0.92f, enableHaptics = true)
            .clip(RoundedCornerShape(16.dp))
            .clickable(interactionSource = interaction, indication = ripple(), onClick = onClick)
            .padding(vertical = 4.dp)
            .testTag("platform_tile_${provider.providerName}"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Surface(
            modifier = Modifier.size(tileSize),
            shape = RoundedCornerShape(20.dp),
            color = if (c.isDark) Color(0xFF1A2030) else Color.White,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
            shadowElevation = if (c.isDark) 6.dp else 4.dp
        ) {
            AsyncImage(
                model = providerLogoUrl(provider.logoPath),
                contentDescription = provider.providerName,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(8.dp)
                    .clip(RoundedCornerShape(12.dp))
            )
        }
        Text(
            text = provider.providerName,
            fontFamily = DisplayLatinFontFamily,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.9f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun EmptyStateView(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val c = LocalCinemaColors.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = CrimsonPrimary.copy(alpha = 0.85f),
                modifier = Modifier
                    .padding(18.dp)
                    .size(34.dp)
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = c.mutedText,
                textAlign = TextAlign.Center
            )
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(6.dp))
            Button(
                onClick = onAction,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = CrimsonPrimary),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(actionLabel, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun PosterRowSkeleton() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        repeat(3) {
            Box(
                modifier = Modifier
                    .width(136.dp)
                    .height(210.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .shimmerBackground()
            )
        }
    }
}
