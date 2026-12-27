package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.data.*
import com.example.ui.AlgDeadUiState
import com.example.ui.theme.*
import kotlin.math.roundToInt

@Composable
fun SearchOverlay(
    state: AlgDeadUiState,
    onQueryChange: (String) -> Unit,
    onSubmit: (String?) -> Unit,
    onForceLiveSearch: () -> Unit,
    onRemoveRecent: (String) -> Unit,
    onClose: () -> Unit,
    onOpenDetails: (MediaItem) -> Unit,
    onConnectCloudVault: (() -> Unit)? = null
) {
    BackHandler(onBack = onClose)
    val focusRequester = remember { FocusRequester() }
    val c = LocalCinemaColors.current

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Search header bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(onClick = onClose, modifier = Modifier.testTag("search_close_btn")) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "رجوع")
                }

                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        placeholder = {
                            Text(
                                "Search movies & series (e.g. Spider-Man)...",
                                fontFamily = DisplayLatinFontFamily,
                                fontSize = 13.5.sp
                            )
                        },
                        trailingIcon = {
                            if (state.searchQuery.isNotEmpty()) {
                                IconButton(onClick = { onQueryChange("") }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "مسح")
                                }
                            } else {
                                Icon(Icons.Rounded.Search, contentDescription = null, tint = CrimsonPrimary)
                            }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { onSubmit(null) }),
                        shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CrimsonPrimary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(focusRequester)
                            .testTag("search_input")
                    )
                }

                IconButton(
                    onClick = { onSubmit(null) },
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(CrimsonPrimary)
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = "بحث", tint = Color.White)
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            when {
                state.isSearchingResults -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = CrimsonPrimary)
                    }
                }
                state.hasSubmittedSearch -> {
                    if (state.searchResults.isEmpty()) {
                        EmptyStateView(
                            icon = Icons.Rounded.SearchOff,
                            title = "لا توجد نتائج مطابقة",
                            subtitle = "جرّب البحث بالاسم الإنجليزي الدقيق للعمل."
                        )
                    } else {
                        val source = state.lastSearchSource
                        val (sourceLabel, sourceColor, sourceIcon) = when (source) {
                            SearchSource.SHARED_CLOUD_EXACT, SearchSource.SHARED_CLOUD_CATALOG -> Triple(
                                "من المخزون السحابي المشترك • بدون API",
                                Color(0xFF22C55E),
                                Icons.Rounded.CloudDone
                            )
                            SearchSource.LOCAL_CACHE -> Triple(
                                "من التخزين المحلي • بدون API",
                                Color(0xFF22C55E),
                                Icons.Rounded.Save
                            )
                            SearchSource.LIVE_API -> Triple(
                                if (state.isCloudConnected) "جُلب من API وحُفظ للجميع" else "جُلب من API وحُفظ محلياً",
                                ImdbGold,
                                Icons.Rounded.Public
                            )
                            null -> Triple("", c.mutedText, Icons.Rounded.Search)
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "نتائج البحث (${state.searchResults.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (sourceLabel.isNotBlank()) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier.testTag("search_source_badge")
                                    ) {
                                        Icon(
                                            imageVector = sourceIcon,
                                            contentDescription = null,
                                            tint = sourceColor,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = sourceLabel,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = sourceColor,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            if (source != SearchSource.LIVE_API) {
                                TextButton(
                                    onClick = onForceLiveSearch,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("search_live_refresh_btn")
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("بحث حي", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 136.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(state.searchResults, key = { "sr_${it.key}" }) { item ->
                                PosterCard(
                                    item = item,
                                    onClick = { onOpenDetails(item) },
                                    modifier = Modifier.fillMaxWidth(),
                                    isBookmarked = state.watchlist.containsKey(item.key)
                                )
                            }
                        }
                    }
                }
                state.searchSuggestions.isNotEmpty() || state.isSearchingSuggestions -> {
                    if (state.isSearchingSuggestions) {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = CrimsonPrimary
                        )
                    }
                    LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
                        items(state.searchSuggestions, key = { "sg_${it.key}" }) { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenDetails(item) }
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                AsyncImage(
                                    model = posterUrl(item.posterPath),
                                    contentDescription = item.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .width(44.dp)
                                        .height(64.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(c.shimmerBase)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        fontFamily = DisplayLatinFontFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = buildString {
                                            if (item.showOriginal) append("${item.originalTitle} • ")
                                            append(item.year.ifBlank { "—" })
                                            append(" • ")
                                            append(if (item.mediaType == "tv") "مسلسل" else "فيلم")
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = c.mutedText,
                                        maxLines = 1
                                    )
                                }
                                item.ratingText?.let { r ->
                                    Text("★ $r", color = ImdbGold, fontWeight = FontWeight.Black, fontSize = 12.sp)
                                }
                            }
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                    }
                }
                else -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (state.isCloudConnected && state.sharedCloudCount > 0) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color(0xFF22C55E).copy(alpha = 0.12f),
                                border = BorderStroke(0.8.dp, Color(0xFF22C55E).copy(alpha = 0.35f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Rounded.CloudDone, contentDescription = null, tint = Color(0xFF22C55E), modifier = Modifier.size(18.dp))
                                    Text(
                                        text = "المخزون السحابي المشترك جاهز (${state.sharedCloudCount} عمل محفوظ)",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        } else if (!state.isCloudConnected && onConnectCloudVault != null) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = CrimsonPrimary.copy(alpha = 0.10f),
                                border = BorderStroke(0.8.dp, CrimsonPrimary.copy(alpha = 0.35f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable(onClick = onConnectCloudVault)
                                    .testTag("search_connect_cloud_btn")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(Icons.Rounded.CloudUpload, contentDescription = null, tint = CrimsonPrimary, modifier = Modifier.size(18.dp))
                                    Text(
                                        text = "اختياري: اربط حساب Google لتفعيل البحث السحابي المشترك",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 2
                                    )
                                    Icon(Icons.Rounded.ChevronLeft, contentDescription = null, tint = CrimsonPrimary, modifier = Modifier.size(18.dp))
                                }
                            }
                        }

                        if (state.recentSearches.isNotEmpty()) {
                            Text("عمليات البحث الأخيرة", style = MaterialTheme.typography.titleSmall)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(state.recentSearches) { q ->
                                    InputChip(
                                        selected = false,
                                        onClick = { onSubmit(q) },
                                        label = { Text(q, fontFamily = DisplayLatinFontFamily) },
                                        trailingIcon = {
                                            IconButton(
                                                onClick = { onRemoveRecent(q) },
                                                modifier = Modifier
                                            ) {
                                                Icon(Icons.Rounded.Close, contentDescription = "حذف", modifier = Modifier.size(15.dp))
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        Text("اقتراحات سريعة", style = MaterialTheme.typography.titleSmall, color = c.mutedText)
                        val quick = listOf("Spider-Man", "Inception", "Interstellar", "Breaking Bad", "Attack on Titan", "Dune")
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(quick) { q ->
                                AssistChip(
                                    onClick = { onSubmit(q) },
                                    label = { Text(q, fontFamily = DisplayLatinFontFamily, fontWeight = FontWeight.Bold) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiAssistantSheet(
    state: AlgDeadUiState,
    onSend: (String) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var input by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val clipboard = LocalClipboardManager.current

    LaunchedEffect(state.aiMessages.size) {
        if (state.aiMessages.isNotEmpty()) {
            listState.animateScrollToItem(state.aiMessages.size - 1)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.84f)
                .navigationBarsPadding()
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = CrimsonPrimary.copy(alpha = 0.16f)
                    ) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = CrimsonPrimary,
                            modifier = Modifier.padding(8.dp).size(20.dp)
                        )
                    }
                    Column {
                        Text("مساعد ALG DEAD الذكي", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "مدعوم ببيانات قائمة المشاهدة الخاصة بك",
                            style = MaterialTheme.typography.labelSmall,
                            color = LocalCinemaColors.current.mutedText
                        )
                    }
                }
                Row {
                    IconButton(onClick = onClear) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = "مسح المحادثة")
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "إغلاق")
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Messages list
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(state.aiMessages, key = { it.id }) { msg ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (msg.isUser) Arrangement.Start else Arrangement.End
                    ) {
                        Surface(
                            modifier = Modifier.widthIn(max = 310.dp),
                            shape = RoundedCornerShape(
                                topStart = 18.dp,
                                topEnd = 18.dp,
                                bottomStart = if (msg.isUser) 4.dp else 18.dp,
                                bottomEnd = if (msg.isUser) 18.dp else 4.dp
                            ),
                            color = if (msg.isUser) CrimsonPrimary else MaterialTheme.colorScheme.surfaceContainer,
                            border = if (msg.isUser) null else BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 13.dp, vertical = 10.dp)) {
                                Text(
                                    text = msg.text,
                                    color = if (msg.isUser) Color.White else MaterialTheme.colorScheme.onSurface,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                if (!msg.isUser && msg.id != 1L) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.End
                                    ) {
                                        TextButton(
                                            onClick = { clipboard.setText(AnnotatedString(msg.text)) },
                                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                        ) {
                                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("نسخ", fontSize = 11.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (state.isAiSending) {
                    item {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(8.dp)
                        ) {
                            CircularProgressIndicator(
                                color = CrimsonPrimary,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                            Text("جاري التفكير في أفضل الاقتراحات...", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }

            // Quick Prompt Chips
            val quickPrompts = remember {
                listOf(
                    "💥 أكشن 2025" to "Best action movies 2025 with English and original titles",
                    "🎬 مثل Dune" to "Movies like Dune",
                    "🚀 خيال علمي" to "Best sci-fi movies",
                    "📺 مسلسلات قصيرة" to "Short and great TV series",
                    "❤️ من قائمتي" to "Suggest from my watchlist"
                )
            }
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(quickPrompts) { (label, prompt) ->
                    AssistChip(
                        onClick = { onSend(prompt) },
                        enabled = !state.isAiSending,
                        label = { Text(label, fontWeight = FontWeight.Bold) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
            }

            // Input Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it.take(300) },
                    placeholder = { Text("Movies like Dune / اقترحلي فيلم...") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (input.isNotBlank()) {
                                onSend(input)
                                input = ""
                            }
                        }
                    ),
                    modifier = Modifier.weight(1f)
                )
                FilledIconButton(
                    onClick = {
                        if (input.isNotBlank()) {
                            onSend(input)
                            input = ""
                        }
                    },
                    enabled = !state.isAiSending && input.isNotBlank(),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = CrimsonPrimary),
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "إرسال", tint = Color.White)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileManagerSheet(
    state: AlgDeadUiState,
    onSwitch: (String) -> Unit,
    onCreate: (String) -> Unit,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var showCreate by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("إدارة الملفات الشخصية", style = MaterialTheme.typography.headlineSmall)
            Text(
                "كل ملف يمتلك قائمة مشاهدة وتقييمات منفصلة تماماً.",
                style = MaterialTheme.typography.bodySmall,
                color = LocalCinemaColors.current.mutedText
            )

            state.profiles.forEach { profile ->
                val active = profile.id == state.currentProfileId
                val count = state.profileWatchlistCounts[profile.id] ?: 0
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onSwitch(profile.id) },
                    shape = RoundedCornerShape(16.dp),
                    color = if (active) CrimsonPrimary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(
                        if (active) 1.5.dp else 0.8.dp,
                        if (active) CrimsonPrimary else MaterialTheme.colorScheme.outline
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(profile.colorHex)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = profile.name.take(1).uppercase(),
                                color = Color.White,
                                fontWeight = FontWeight.Black,
                                fontSize = 19.sp
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(profile.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "$count عنصر في قائمة المشاهدة",
                                style = MaterialTheme.typography.bodySmall,
                                color = LocalCinemaColors.current.mutedText
                            )
                        }
                        if (active) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = "النشط", tint = CrimsonPrimary)
                        }
                        if (state.profiles.size > 1) {
                            IconButton(onClick = { onDelete(profile.id) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "حذف الملف", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }

            if (showCreate) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it.take(24) },
                        placeholder = { Text("مثال: Ahmed / Sara") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            if (newName.isNotBlank()) {
                                onCreate(newName)
                                newName = ""
                                showCreate = false
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonPrimary),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("إنشاء")
                    }
                }
            } else {
                Button(
                    onClick = { showCreate = true },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonPrimary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                ) {
                    Icon(Icons.Rounded.PersonAdd, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("إنشاء ملف شخصي جديد", fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RegionPickerSheet(
    selectedCode: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("اختر المنطقة الجغرافية", style = MaterialTheme.typography.headlineSmall)
            Text(
                "تحدد المنطقة توفر المنصات وقائمة أين تشاهد هذا العمل.",
                style = MaterialTheme.typography.bodySmall,
                color = LocalCinemaColors.current.mutedText
            )
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.heightIn(max = 360.dp)
            ) {
                items(SUPPORTED_REGIONS, key = { it.code }) { reg ->
                    val active = reg.code == selectedCode
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onSelect(reg.code) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (active) CrimsonPrimary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(
                            if (active) 1.5.dp else 0.8.dp,
                            if (active) CrimsonPrimary else MaterialTheme.colorScheme.outline
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(reg.flag, fontSize = 18.sp)
                            Text(
                                text = reg.name,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (active) Icon(Icons.Rounded.Check, contentDescription = null, tint = CrimsonPrimary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
fun RatingDialog(
    title: String,
    currentRating: Int?,
    onSave: (Int?) -> Unit,
    onDismiss: () -> Unit
) {
    var score by remember { mutableFloatStateOf((currentRating ?: 8).toFloat()) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("قيّم العمل", style = MaterialTheme.typography.headlineSmall)
                Text(
                    text = title,
                    fontFamily = DisplayLatinFontFamily,
                    fontWeight = FontWeight.Bold,
                    color = LocalCinemaColors.current.mutedText,
                    textAlign = TextAlign.Center,
                    maxLines = 2
                )
                Surface(
                    shape = CircleShape,
                    color = ImdbGold.copy(alpha = 0.2f),
                    border = BorderStroke(2.dp, ImdbGold)
                ) {
                    Text(
                        text = "${score.roundToInt()}/10",
                        fontFamily = DisplayLatinFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 26.sp,
                        color = ImdbGold,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp)
                    )
                }
                Slider(
                    value = score,
                    onValueChange = { score = it },
                    valueRange = 1f..10f,
                    steps = 8,
                    colors = SliderDefaults.colors(
                        thumbColor = ImdbGold,
                        activeTrackColor = ImdbGold
                    )
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (currentRating != null) {
                        OutlinedButton(
                            onClick = { onSave(null) },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) {
                            Text("مسح")
                        }
                    }
                    Button(
                        onClick = { onSave(score.roundToInt()) },
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonPrimary),
                        modifier = Modifier.weight(1.4f).heightIn(min = 48.dp)
                    ) {
                        Text("حفظ التقييم", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun MovieRouletteDialog(
    pick: MediaItem?,
    isSpinning: Boolean,
    onRespin: () -> Unit,
    onOpen: (MediaItem) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.5.dp, ImdbGold.copy(alpha = 0.6f))
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Rounded.Casino, contentDescription = null, tint = ImdbGold)
                    Text(
                        text = if (isSpinning) "جاري اختيار فيلمك..." else "اختيار الليلة لك!",
                        style = MaterialTheme.typography.titleLarge
                    )
                }

                AnimatedContent(
                    targetState = pick,
                    transitionSpec = { (fadeIn(tween(120)) + scaleIn(initialScale = 0.92f)) togetherWith fadeOut(tween(100)) },
                    label = "rouletteSwap"
                ) { item ->
                    if (item != null) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Surface(
                                modifier = Modifier
                                    .width(160.dp)
                                    .aspectRatio(2f / 3f),
                                shape = RoundedCornerShape(18.dp),
                                shadowElevation = 10.dp,
                                border = BorderStroke(2.dp, ImdbGold.copy(alpha = 0.6f))
                            ) {
                                Box {
                                    AsyncImage(
                                        model = posterUrl(item.posterPath),
                                        contentDescription = item.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    item.ratingText?.let { r ->
                                        Surface(
                                            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                                            shape = RoundedCornerShape(8.dp),
                                            color = ImdbGold
                                        ) {
                                            Text(
                                                "★ $r",
                                                color = Color(0xFF140E00),
                                                fontWeight = FontWeight.Black,
                                                fontSize = 11.5.sp,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            Text(
                                text = item.title,
                                fontFamily = DisplayLatinFontFamily,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 17.sp,
                                textAlign = TextAlign.Center,
                                maxLines = 2
                            )
                            Text(
                                text = "${if (item.mediaType == "tv") "مسلسل" else "فيلم"} • ${item.year.ifBlank { "—" }}",
                                style = MaterialTheme.typography.labelMedium,
                                color = LocalCinemaColors.current.mutedText
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onRespin,
                        enabled = !isSpinning,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("غيره")
                    }
                    Button(
                        onClick = { pick?.let(onOpen) },
                        enabled = !isSpinning && pick != null,
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonPrimary),
                        modifier = Modifier.weight(1.4f).heightIn(min = 48.dp)
                    ) {
                        Text("عرض التفاصيل", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun GalleryLightboxDialog(
    images: List<GalleryImage>,
    startIndex: Int,
    onDismiss: () -> Unit
) {
    val pagerState = rememberPagerState(initialPage = startIndex, pageCount = { images.size })
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xF505070B))
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    AsyncImage(
                        model = images[page].url,
                        contentDescription = "صورة ${page + 1}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                    )
                }
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(16.dp)
                    .clip(CircleShape)
                    .background(Color(0x55FFFFFF))
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "إغلاق", tint = Color.White)
            }

            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 24.dp),
                shape = RoundedCornerShape(999.dp),
                color = Color(0xAA000000),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f))
            ) {
                Text(
                    text = "${pagerState.currentPage + 1} / ${images.size}",
                    color = Color.White,
                    fontFamily = DisplayLatinFontFamily,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 7.dp)
                )
            }
        }
    }
}

@Composable
fun ToastOverlayHost(
    toasts: List<ToastNotice>,
    onDismiss: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        toasts.forEach { toast ->
            val accent = when (toast.accentType) {
                "gold" -> ImdbGold
                "blue" -> SkyVote
                "red" -> CrimsonPrimary
                else -> Color(0xFF94A3B8)
            }
            AnimatedVisibility(
                visible = true,
                enter = fadeIn() + scaleIn(initialScale = 0.94f),
                exit = fadeOut() + scaleOut(targetScale = 0.94f)
            ) {
                Surface(
                    modifier = Modifier
                        .widthIn(max = 360.dp)
                        .clickable { onDismiss(toast.id) },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.6f)),
                    shadowElevation = 10.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(4.dp)
                                .height(20.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(accent)
                        )
                        Text(
                            text = toast.message,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
