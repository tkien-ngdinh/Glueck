package com.glueck.app.features.g5_experience_location.ui.reading

import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.DirectionsCar
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.LocalCafe
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTextStyles
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.designsystem.scaledForEasyMode
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.navigation.ScreenId
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.core.ui.GlueckTealIconBox
import com.glueck.app.core.ui.UiState
import com.glueck.app.core.ui.glueckPageBackground
import com.glueck.app.core.ui.glueckProfileHeroMesh
import com.glueck.app.features.g5_experience_location.data.MIN_ARTICLE_SUMMARY_BODY_CHARS
import com.glueck.app.features.g5_experience_location.model.ArticleAiSummary
import com.glueck.app.features.g5_experience_location.model.ReadingTopic
import com.glueck.app.features.g5_experience_location.model.TopicPreference
import com.glueck.app.features.g5_experience_location.model.TrustedArticle
import com.glueck.app.features.g5_experience_location.ui.common.G5BodyText
import com.glueck.app.features.g5_experience_location.ui.common.G5ChoiceChip
import com.glueck.app.features.g5_experience_location.ui.common.G5StateHost
import com.glueck.app.features.g5_experience_location.ui.common.G5TtsSpeaker
import java.util.Locale

@Composable
fun TrustedReadingRoute(
    onBack: () -> Unit,
    onOpenScreen: (GlueckScreen, String?) -> Unit = { _, _ -> },
    viewModel: TrustedReadingViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val topic by viewModel.selectedTopic.collectAsStateWithLifecycle()
    val ageGroup by viewModel.selectedAgeGroup.collectAsStateWithLifecycle()
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val expandedId by viewModel.expandedArticleId.collectAsStateWithLifecycle()
    val savedIds by viewModel.savedArticleIds.collectAsStateWithLifecycle()
    val showSavedOnly by viewModel.showSavedOnly.collectAsStateWithLifecycle()
    val selectedSource by viewModel.selectedSourceArticle.collectAsStateWithLifecycle()
    val speakingId by viewModel.speakingArticleId.collectAsStateWithLifecycle()
    val topicPreferences by viewModel.topicPreferences.collectAsStateWithLifecycle()
    val scrollPositions by viewModel.scrollPositions.collectAsStateWithLifecycle()
    val aiSummaries by viewModel.aiSummaries.collectAsStateWithLifecycle()
    val summarizingIds by viewModel.summarizingIds.collectAsStateWithLifecycle()
    val summaryErrorRes by viewModel.summaryErrorRes.collectAsStateWithLifecycle()
    val summaryConsentMissingIds by viewModel.summaryConsentMissingIds.collectAsStateWithLifecycle()
    val savedScrollOffsetPx = scrollPositions[TrustedReadingViewModel.FEED_SCROLL_KEY]?.scrollOffsetPx ?: 0

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val ttsSpeaker = remember(context) {
        G5TtsSpeaker(context) { utteranceId -> viewModel.stopSpeaking(utteranceId) }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.clearConsentErrors()
            } else if (event == Lifecycle.Event.ON_STOP) {
                viewModel.stopSpeaking()
                ttsSpeaker.stop()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.stopSpeaking()
            ttsSpeaker.shutdown()
        }
    }

    val latestState by rememberUpdatedState(state)
    val latestAiSummaries by rememberUpdatedState(aiSummaries)
    LaunchedEffect(speakingId) {
        val targetId = speakingId
        if (targetId == null) {
            ttsSpeaker.stop()
        } else {
            val articles = (latestState as? UiState.Success)?.data.orEmpty()
            val article = articles.firstOrNull { it.articleId == targetId }
            if (article != null) {
                val aiNote = latestAiSummaries[article.articleId]?.summaryText.orEmpty()
                val speechText = listOf(article.title, aiNote.ifBlank { article.summary }, article.body)
                    .filter { it.isNotBlank() }
                    .joinToString(". ")
                val started = ttsSpeaker.speak(speechText, article.articleId)
                if (!started) viewModel.stopSpeaking(article.articleId)
            } else {
                viewModel.stopSpeaking()
            }
        }
    }

    TrustedReadingScreen(
        state = state,
        selectedTopic = topic,
        selectedAgeGroup = ageGroup,
        searchQuery = searchQuery,
        expandedArticleId = expandedId,
        savedArticleIds = savedIds,
        showSavedOnly = showSavedOnly,
        selectedSourceArticle = selectedSource,
        speakingArticleId = speakingId,
        topicPreferences = topicPreferences,
        savedScrollOffsetPx = savedScrollOffsetPx,
        aiSummaries = aiSummaries,
        summarizingIds = summarizingIds,
        summaryErrorRes = summaryErrorRes,
        summaryConsentMissingIds = summaryConsentMissingIds,
        onBack = onBack,
        onRetry = viewModel::retry,
        onSelectTopic = viewModel::selectTopic,
        onSelectAgeGroup = viewModel::selectAgeGroup,
        onSearchQueryChange = viewModel::updateSearchQuery,
        onToggleArticle = viewModel::toggleArticle,
        onToggleSaveArticle = viewModel::toggleSaveArticle,
        onToggleSavedOnly = viewModel::toggleSavedOnly,
        onOpenSource = viewModel::openArticleSource,
        onCloseSource = viewModel::closeArticleSource,
        onToggleSpeak = viewModel::toggleSpeakArticle,
        onHideTopic = viewModel::hideTopic,
        onRestoreTopic = viewModel::restoreTopic,
        onSummarizeArticle = { article, forceRefresh ->
            viewModel.requestAiSummary(article, forceRefresh = forceRefresh)
        },
        onOpenPrivacy = {
            onOpenScreen(GlueckScreen.byScreenId(ScreenId.S16), null)
        },
        onSaveScrollOffset = { offsetPx ->
            viewModel.saveScrollPosition(
                articleId = TrustedReadingViewModel.FEED_SCROLL_KEY,
                itemIndex = 0,
                offsetPx = offsetPx,
            )
        },
    )
}

@Composable
fun TrustedReadingScreen(
    state: UiState<List<TrustedArticle>>,
    selectedTopic: ReadingTopic,
    selectedAgeGroup: String? = null,
    searchQuery: String = "",
    expandedArticleId: String?,
    savedArticleIds: Set<String> = emptySet(),
    showSavedOnly: Boolean = false,
    selectedSourceArticle: TrustedArticle? = null,
    speakingArticleId: String? = null,
    topicPreferences: Map<ReadingTopic, TopicPreference> = emptyMap(),
    savedScrollOffsetPx: Int = 0,
    aiSummaries: Map<String, ArticleAiSummary> = emptyMap(),
    summarizingIds: Set<String> = emptySet(),
    summaryErrorRes: Map<String, Int> = emptyMap(),
    summaryConsentMissingIds: Set<String> = emptySet(),
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onSelectTopic: (ReadingTopic) -> Unit,
    onSelectAgeGroup: (String?) -> Unit = {},
    onSearchQueryChange: (String) -> Unit = {},
    onToggleArticle: (String) -> Unit,
    onToggleSaveArticle: (String) -> Unit = {},
    onToggleSavedOnly: () -> Unit = {},
    onOpenSource: (TrustedArticle) -> Unit = {},
    onCloseSource: () -> Unit = {},
    onToggleSpeak: (String) -> Unit = {},
    onHideTopic: (ReadingTopic, String) -> Unit = { _, _ -> },
    onRestoreTopic: (ReadingTopic) -> Unit = {},
    onSummarizeArticle: (TrustedArticle, Boolean) -> Unit = { _, _ -> },
    onOpenPrivacy: () -> Unit = {},
    onSaveScrollOffset: (Int) -> Unit = {},
) {
    val extended = GlueckTheme.colors
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    val isEasy = GlueckTheme.isEasyMode
    val screenBg = if (isDark) Color(0xFF111112) else Color(0xFFF4F4F5)
    val cardBg = if (isDark) Color(0xFF1C1C1E) else Color.White
    val onScreenBg = if (isDark) Color(0xFFF5F5F7) else Color(0xFF101828)
    val pillBorderColor = if (isDark) Color(0xFF2C2C2E) else Color(0xFFE4E7EC)
    val listScrollState = rememberScrollState()
    var hasRestoredScroll by remember { mutableStateOf(false) }

    // Restore saved reading scroll offset once content is measured and ready.
    LaunchedEffect(hasRestoredScroll, state is UiState.Success, savedScrollOffsetPx) {
        if (hasRestoredScroll || state !is UiState.Success) return@LaunchedEffect
        if (savedScrollOffsetPx > 0) {
            withTimeoutOrNull(1_500L) {
                snapshotFlow { listScrollState.maxValue }.first { it > 0 }
            }
            if (listScrollState.maxValue > 0) {
                listScrollState.scrollTo(savedScrollOffsetPx.coerceAtMost(listScrollState.maxValue))
            }
        }
        hasRestoredScroll = true
    }

    // Persist scroll position when scrolling settles and on screen exit (only after restore).
    LaunchedEffect(listScrollState) {
        snapshotFlow { listScrollState.isScrollInProgress }
            .distinctUntilChanged()
            .filter { !it }
            .collect {
                if (hasRestoredScroll) {
                    onSaveScrollOffset(listScrollState.value)
                }
            }
    }
    DisposableEffect(listScrollState) {
        onDispose {
            if (hasRestoredScroll) {
                onSaveScrollOffset(listScrollState.value)
            }
        }
    }

    // Maintain topic state parameter hook cleanly
    val activeTopicFilter = selectedTopic

    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (isDark) {
                    Modifier.glueckPageBackground(showBottomGlow = true)
                } else {
                    Modifier.background(screenBg)
                },
            )
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(listScrollState)
                .padding(start = 16.dp, end = 16.dp, top = 11.dp),
        ) {
            // Top bar: Back + centered brand box (Figma S15 2062:6173 / 2062:6310)
            Box(modifier = Modifier.fillMaxWidth()) {
                Surface(
                    shape = CircleShape,
                    color = cardBg,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onBack)
                        .align(Alignment.CenterStart),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_chevron_left),
                            contentDescription = stringResource(R.string.nav_back),
                            tint = onScreenBg,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                GlueckTealIconBox(
                    iconRes = R.drawable.ic_nav_tracking,
                    sizeDp = 44,
                    iconSizeDp = 26,
                    cornerRadiusDp = 14.dp,
                    useBrandMark = true,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = stringResource(R.string.g5_s15_header_title),
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontSize = if (isEasy) 31.sp else 28.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.74).sp,
                ),
                color = onScreenBg,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { heading() },
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.g5_s15_header_subtitle),
                style = GlueckTextStyles.body15Regular.scaledForEasyMode().copy(
                    letterSpacing = (-0.33).sp,
                ),
                color = extended.textMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Search bar card (h=60.dp, RoundedCornerShape(30.dp))
            Surface(
                shape = RoundedCornerShape(30.dp),
                color = cardBg,
                border = BorderStroke(1.dp, if (isDark) Color(0xFF28282B) else Color(0xFFE4ECF7)),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 60.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 17.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .glueckProfileHeroMesh(cornerRadius = 16.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_sparkle),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Spacer(modifier = Modifier.size(12.dp))
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = stringResource(R.string.g5_s15_search_hint),
                                style = GlueckTextStyles.body15Regular.scaledForEasyMode(),
                                color = extended.textMuted,
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = onSearchQueryChange,
                            singleLine = true,
                            textStyle = GlueckTextStyles.body15Regular.scaledForEasyMode().copy(
                                color = onScreenBg,
                            ),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(modifier = Modifier.size(8.dp))
                    Surface(
                        shape = CircleShape,
                        color = if (isDark) Color.White else Color(0xFF00091A),
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onRetry),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.ArrowUpward,
                                contentDescription = stringResource(R.string.g5_s15_search_hint),
                                tint = if (isDark) Color(0xFF101828) else Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                G5ChoiceChip(
                    label = stringResource(R.string.g5_s15_age_all),
                    selected = selectedAgeGroup == null,
                    onClick = { onSelectAgeGroup(null) },
                )
                G5ChoiceChip(
                    label = stringResource(R.string.g5_s15_age_elderly),
                    selected = selectedAgeGroup == "ELDERLY",
                    onClick = { onSelectAgeGroup("ELDERLY") },
                )
                G5ChoiceChip(
                    label = stringResource(R.string.g5_s15_age_adult),
                    selected = selectedAgeGroup == "ADULT",
                    onClick = { onSelectAgeGroup("ADULT") },
                )
            }

            val hiddenTopics = topicPreferences.values.filter { it.hidden }
            if (hiddenTopics.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    hiddenTopics.forEach { pref ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.g5_s15_hidden_topic_banner,
                                    stringResource(readingTopicLabelRes(pref.topic)),
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.textMuted,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { onRestoreTopic(pref.topic) }) {
                                Text(text = stringResource(R.string.g5_s15_restore_topic_action))
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            G5StateHost(state = state, onRetry = onRetry, emptyRes = R.string.g5_s15_empty) { articles ->
                Column {
                val filtered = articles
                val recommendReasonText = stringResource(R.string.g5_s15_recommend_reason)
                val hideReasonText = stringResource(R.string.g5_s15_hide_topic_reason)

                if (filtered.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(26.dp),
                        color = cardBg,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            G5BodyText(text = stringResource(R.string.g5_s15_empty), muted = true)
                            if (showSavedOnly || searchQuery.isNotBlank() || activeTopicFilter != ReadingTopic.ALL) {
                                TextButton(
                                    onClick = {
                                        onSearchQueryChange("")
                                        if (showSavedOnly) onToggleSavedOnly()
                                        onSelectTopic(ReadingTopic.ALL)
                                    },
                                ) {
                                    Text(text = stringResource(R.string.g5_s15_view_all))
                                }
                            }
                        }
                    }
                } else {
                    val featured = filtered.first()
                    val featuredExpanded = expandedArticleId == featured.articleId
                    val featuredSaved = savedArticleIds.contains(featured.articleId)
                    val featuredSpeaking = speakingArticleId == featured.articleId

                    // Featured Article Card (minHeight = 124.dp, r = 26.dp)
                    Surface(
                        shape = RoundedCornerShape(26.dp),
                        color = cardBg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 124.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (isDark) Color(0xFF43311B) else Color(0xFFFEF0C7)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.LocalCafe,
                                        contentDescription = null,
                                        tint = if (isDark) Color(0xFFFDBA74) else Color(0xFFB54708),
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = featured.title,
                                        style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                                        color = onScreenBg,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val updatedLabel = stringResource(
                                        R.string.g5_s15_updated_short,
                                        featured.publishedDateLabel,
                                    )
                                    Text(
                                        text = "${featured.sourceOrganization} - $updatedLabel",
                                        style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                                        color = extended.textMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (featured.isRead) {
                                    GlueckStatusBadge(
                                        text = stringResource(R.string.g5_s15_read_badge),
                                        tone = GlueckBadgeTone.Success,
                                    )
                                }
                            }

                            AnimatedVisibility(visible = featuredExpanded) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text(
                                        text = "${stringResource(readingTopicLabelRes(featured.topic))} - $recommendReasonText",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = extended.textMuted,
                                    )
                                    ArticleAiSummaryCard(
                                        article = featured,
                                        summary = aiSummaries[featured.articleId],
                                        isLoading = featured.articleId in summarizingIds,
                                        errorRes = summaryErrorRes[featured.articleId],
                                        consentMissing = featured.articleId in summaryConsentMissingIds,
                                        onSummarize = { onSummarizeArticle(featured, false) },
                                        onRefresh = { onSummarizeArticle(featured, true) },
                                        onOpenPrivacy = onOpenPrivacy,
                                    )
                                    G5BodyText(text = featured.summary)
                                    G5BodyText(text = featured.body, muted = true)
                                    val isFeaturedHidden = topicPreferences[featured.topic]?.hidden == true
                                    TextButton(
                                        onClick = {
                                            if (isFeaturedHidden) {
                                                onRestoreTopic(featured.topic)
                                            } else {
                                                onHideTopic(featured.topic, hideReasonText)
                                            }
                                        },
                                    ) {
                                        Text(
                                            text = stringResource(
                                                if (isFeaturedHidden) R.string.g5_s15_restore_topic_action
                                                else R.string.g5_s15_hide_topic_action,
                                            ),
                                        )
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Verified,
                                                contentDescription = null,
                                                tint = extended.success,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            GlueckStatusBadge(
                                                text = featured.verifiedBy,
                                                tone = GlueckBadgeTone.Success,
                                            )
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = if (featuredSaved) extended.brandSoft else cardBg,
                                            border = BorderStroke(1.dp, pillBorderColor),
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(999.dp))
                                                .clickable { onToggleSaveArticle(featured.articleId) },
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            ) {
                                                Icon(
                                                    imageVector = if (featuredSaved) {
                                                        Icons.Rounded.Bookmark
                                                    } else {
                                                        Icons.Rounded.BookmarkBorder
                                                    },
                                                    contentDescription = null,
                                                    tint = if (featuredSaved) MaterialTheme.colorScheme.primary else onScreenBg,
                                                    modifier = Modifier.size(15.dp),
                                                )
                                                Text(
                                                    text = stringResource(
                                                        if (featuredSaved) R.string.g5_s15_action_saved else R.string.g5_s15_action_save,
                                                    ),
                                                    style = GlueckTextStyles.badge11SemiBold.scaledForEasyMode(),
                                                    color = onScreenBg,
                                                )
                                            }
                                        }
                                    }
                                    HorizontalDivider(color = pillBorderColor.copy(alpha = 0.6f))
                                }
                            }

                            ReadingActionPillGroup(
                                isEasy = isEasy,
                                pills = listOf(
                                    ReadingActionPillSpec(
                                        label = stringResource(R.string.g5_s15_action_read),
                                        active = featuredExpanded,
                                        onClick = { onToggleArticle(featured.articleId) },
                                    ),
                                    ReadingActionPillSpec(
                                        label = stringResource(
                                            if (featuredSpeaking) {
                                                R.string.g5_s15_action_stop_listen
                                            } else {
                                                R.string.g5_s15_action_listen
                                            },
                                        ),
                                        active = featuredSpeaking,
                                        onClick = { onToggleSpeak(featured.articleId) },
                                    ),
                                    ReadingActionPillSpec(
                                        label = stringResource(R.string.g5_s15_action_open_source),
                                        active = false,
                                        onClick = { onOpenSource(featured) },
                                    ),
                                    ReadingActionPillSpec(
                                        label = stringResource(
                                            if (featured.articleId in summarizingIds) {
                                                R.string.g5_s15_ai_summarizing
                                            } else {
                                                R.string.g5_s15_ai_summarize
                                            },
                                        ),
                                        active = aiSummaries.containsKey(featured.articleId),
                                        onClick = { onSummarizeArticle(featured, false) },
                                    ),
                                ),
                                cardBg = cardBg,
                                onSurface = onScreenBg,
                                borderColor = pillBorderColor,
                            )
                        }
                    }

                    val listArticles = filtered.drop(1)
                    if (listArticles.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(16.dp))

                        // Single List Card (natural height so 1–2 live articles have no empty gap; 4 items ~= 284dp)
                        Surface(
                            shape = RoundedCornerShape(26.dp),
                            color = cardBg,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(24.dp),
                            ) {
                                listArticles.forEachIndexed { idx, article ->
                                    val isExpanded = expandedArticleId == article.articleId
                                    val isSaved = savedArticleIds.contains(article.articleId)
                                    val isSpeaking = speakingArticleId == article.articleId

                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 44.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .clickable { onToggleArticle(article.articleId) },
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            val iconBoxBg = when (idx % 4) {
                                                0 -> if (isDark) Color(0xFF172C2F) else Color(0xFFEAF8F5)
                                                1 -> if (isDark) Color(0xFF183435) else Color(0xFFCAF0E9)
                                                2 -> if (isDark) Color(0xFFF5F5F7) else Color(0xFF101828)
                                                else -> if (isDark) Color(0xFF163536) else Color(0xFFEBE9FE)
                                            }
                                            val iconTint = when (idx % 4) {
                                                0 -> if (isDark) Color(0xFF8BE2E3) else Color(0xFF006B6D)
                                                1 -> if (isDark) Color(0xFF8BE2E3) else Color(0xFF005556)
                                                2 -> if (isDark) Color(0xFF101828) else Color.White
                                                else -> if (isDark) Color(0xFF8BE2E3) else Color(0xFF006B6D)
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .size(44.dp)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(iconBoxBg),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                when (idx % 4) {
                                                    0 -> Icon(
                                                        imageVector = Icons.Outlined.DirectionsCar,
                                                        contentDescription = null,
                                                        tint = iconTint,
                                                        modifier = Modifier.size(20.dp),
                                                    )
                                                    1 -> Icon(
                                                        imageVector = Icons.Outlined.Inventory2,
                                                        contentDescription = null,
                                                        tint = iconTint,
                                                        modifier = Modifier.size(20.dp),
                                                    )
                                                    2 -> Icon(
                                                        imageVector = Icons.Outlined.AccountBalanceWallet,
                                                        contentDescription = null,
                                                        tint = iconTint,
                                                        modifier = Modifier.size(20.dp),
                                                    )
                                                    else -> Icon(
                                                        painter = painterResource(R.drawable.ic_shield_outline),
                                                        contentDescription = null,
                                                        tint = iconTint,
                                                        modifier = Modifier.size(20.dp),
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.size(14.dp))
                                            Text(
                                                text = article.title,
                                                style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                                                color = onScreenBg,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f),
                                            )
                                            if (article.isRead) {
                                                GlueckStatusBadge(
                                                    text = stringResource(R.string.g5_s15_read_badge),
                                                    tone = GlueckBadgeTone.Success,
                                                )
                                                Spacer(modifier = Modifier.size(6.dp))
                                            }
                                            Icon(
                                                painter = painterResource(R.drawable.ic_chevron_right),
                                                contentDescription = null,
                                                tint = extended.textMuted,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }

                                        AnimatedVisibility(visible = isExpanded) {
                                            Column(
                                                modifier = Modifier.padding(top = 2.dp),
                                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                Text(
                                                    text = "${stringResource(readingTopicLabelRes(article.topic))} - $recommendReasonText",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = extended.textMuted,
                                                )
                                                ArticleAiSummaryCard(
                                                    article = article,
                                                    summary = aiSummaries[article.articleId],
                                                    isLoading = article.articleId in summarizingIds,
                                                    errorRes = summaryErrorRes[article.articleId],
                                                    consentMissing = article.articleId in summaryConsentMissingIds,
                                                    onSummarize = { onSummarizeArticle(article, false) },
                                                    onRefresh = { onSummarizeArticle(article, true) },
                                                    onOpenPrivacy = onOpenPrivacy,
                                                )
                                                G5BodyText(text = article.summary)
                                                G5BodyText(text = article.body, muted = true)
                                                val isArticleHidden = topicPreferences[article.topic]?.hidden == true
                                                TextButton(
                                                    onClick = {
                                                        if (isArticleHidden) {
                                                            onRestoreTopic(article.topic)
                                                        } else {
                                                            onHideTopic(article.topic, hideReasonText)
                                                        }
                                                    },
                                                ) {
                                                    Text(
                                                        text = stringResource(
                                                            if (isArticleHidden) R.string.g5_s15_restore_topic_action
                                                            else R.string.g5_s15_hide_topic_action,
                                                        ),
                                                    )
                                                }
                                                ReadingActionPillGroup(
                                                    isEasy = isEasy,
                                                    pills = listOf(
                                                        ReadingActionPillSpec(
                                                            label = stringResource(
                                                                if (isSaved) R.string.g5_s15_action_saved else R.string.g5_s15_action_save,
                                                            ),
                                                            active = isSaved,
                                                            onClick = { onToggleSaveArticle(article.articleId) },
                                                        ),
                                                        ReadingActionPillSpec(
                                                            label = stringResource(
                                                                if (isSpeaking) R.string.g5_s15_action_stop_listen else R.string.g5_s15_action_listen,
                                                            ),
                                                            active = isSpeaking,
                                                            onClick = { onToggleSpeak(article.articleId) },
                                                        ),
                                                        ReadingActionPillSpec(
                                                            label = stringResource(R.string.g5_s15_action_open_source),
                                                            active = false,
                                                            onClick = { onOpenSource(article) },
                                                        ),
                                                        ReadingActionPillSpec(
                                                            label = stringResource(
                                                                if (article.articleId in summarizingIds) {
                                                                    R.string.g5_s15_ai_summarizing
                                                                } else {
                                                                    R.string.g5_s15_ai_summarize
                                                                },
                                                            ),
                                                            active = aiSummaries.containsKey(article.articleId),
                                                            onClick = { onSummarizeArticle(article, false) },
                                                        ),
                                                    ),
                                                    cardBg = cardBg,
                                                    onSurface = onScreenBg,
                                                    borderColor = pillBorderColor,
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
            }

            Spacer(modifier = Modifier.height(16.dp))
        }

        // Bottom CTA Pill (h=54.dp, r=27.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
        ) {
            val ctaText = when {
                showSavedOnly -> stringResource(R.string.g5_s15_view_all)
                savedArticleIds.isNotEmpty() -> stringResource(R.string.g5_s15_view_saved, savedArticleIds.size)
                else -> stringResource(R.string.g5_s15_view_saved_pill)
            }
            Surface(
                shape = RoundedCornerShape(27.dp),
                color = if (isDark) Color(0xFF006B6D) else Color(0xFF101828),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp)
                    .clip(RoundedCornerShape(27.dp))
                    .clickable(onClick = onToggleSavedOnly),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = ctaText,
                        style = GlueckTextStyles.title16Medium.scaledForEasyMode().copy(
                            fontWeight = FontWeight.SemiBold,
                        ),
                        color = Color.White,
                    )
                }
            }
        }
    }

    if (selectedSourceArticle != null) {
        val context = LocalContext.current
        AlertDialog(
            onDismissRequest = onCloseSource,
            title = {
                Text(
                    text = stringResource(R.string.g5_s15_source_dialog_title),
                    style = MaterialTheme.typography.titleMedium,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = selectedSourceArticle.title,
                        style = MaterialTheme.typography.titleSmall,
                    )
                    G5BodyText(
                        text = stringResource(
                            R.string.g5_s15_source_org_label,
                            selectedSourceArticle.sourceOrganization,
                        ),
                    )
                    G5BodyText(
                        text = selectedSourceArticle.verifiedBy,
                        muted = true,
                    )
                    G5BodyText(
                        text = stringResource(
                            R.string.g5_s15_source_ref_label,
                            selectedSourceArticle.referenceCode,
                        ),
                        muted = true,
                    )
                    G5BodyText(
                        text = stringResource(
                            R.string.g5_s15_source_date_label,
                            selectedSourceArticle.publishedDateLabel,
                        ),
                        muted = true,
                    )
                    if (selectedSourceArticle.sourceUrl.isNotBlank()) {
                        G5BodyText(
                            text = stringResource(
                                R.string.g5_s15_source_url_label,
                                selectedSourceArticle.sourceUrl,
                            ),
                            muted = true,
                        )
                    }
                    val hideReason = stringResource(R.string.g5_s15_hide_topic_reason)
                    val isHidden = topicPreferences[selectedSourceArticle.topic]?.hidden == true
                    TextButton(
                        onClick = {
                            if (isHidden) {
                                onRestoreTopic(selectedSourceArticle.topic)
                            } else {
                                onHideTopic(selectedSourceArticle.topic, hideReason)
                            }
                            onCloseSource()
                        },
                    ) {
                        Text(
                            text = stringResource(
                                if (isHidden) R.string.g5_s15_restore_topic_action
                                else R.string.g5_s15_hide_topic_action,
                            ),
                        )
                    }
                }
            },
            confirmButton = {
                if (selectedSourceArticle.sourceUrl.isNotBlank()) {
                    val uri = runCatching { Uri.parse(selectedSourceArticle.sourceUrl.trim()) }.getOrNull()
                    val isSafeWebUrl = uri?.scheme?.lowercase() in setOf("http", "https")
                    TextButton(
                        enabled = isSafeWebUrl && uri != null,
                        onClick = {
                            if (isSafeWebUrl && uri != null) {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                                }
                            }
                            onCloseSource()
                        },
                    ) {
                        Text(text = stringResource(R.string.g5_s15_open_in_browser))
                    }
                } else {
                    TextButton(onClick = onCloseSource) {
                        Text(text = stringResource(R.string.g5_s12_close))
                    }
                }
            },
            dismissButton = if (selectedSourceArticle.sourceUrl.isNotBlank()) {
                {
                    TextButton(onClick = onCloseSource) {
                        Text(text = stringResource(R.string.g5_s12_close))
                    }
                }
            } else {
                null
            },
        )
    }
}

@Composable
private fun ArticleAiSummaryCard(
    article: TrustedArticle,
    summary: ArticleAiSummary?,
    isLoading: Boolean,
    errorRes: Int?,
    consentMissing: Boolean,
    onSummarize: () -> Unit,
    onRefresh: () -> Unit,
    onOpenPrivacy: () -> Unit,
) {
    val extended = GlueckTheme.colors
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    val borderColor = if (isDark) Color(0xFF254A4E) else Color(0xFFBCEAE3)

    when {
        isLoading -> Surface(
            shape = RoundedCornerShape(22.dp),
            color = extended.brandSoft,
            border = BorderStroke(1.dp, borderColor),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CircularProgressIndicator(
                    color = extended.onBrandSoft,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.g5_s15_ai_summarizing),
                    style = MaterialTheme.typography.bodyMedium,
                    color = extended.onBrandSoft,
                )
            }
        }

        summary != null -> Surface(
            shape = RoundedCornerShape(22.dp),
            color = if (isDark) Color(0xFF162325) else Color.White,
            border = BorderStroke(1.2.dp, borderColor),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = extended.brandSoft,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                tint = extended.onBrandSoft,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = stringResource(R.string.g5_s15_ai_badge),
                                style = GlueckTextStyles.badge11SemiBold.scaledForEasyMode(),
                                color = extended.onBrandSoft,
                            )
                        }
                    }
                    if (summary.fromCache) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = extended.successContainer,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CloudDone,
                                    contentDescription = null,
                                    tint = extended.onSuccessContainer,
                                    modifier = Modifier.size(13.dp),
                                )
                                Text(
                                    text = stringResource(R.string.g5_s15_ai_offline_badge),
                                    style = GlueckTextStyles.badge11SemiBold.scaledForEasyMode(),
                                    color = extended.onSuccessContainer,
                                )
                            }
                        }
                    }
                }
                Text(
                    text = stringResource(R.string.g5_s15_ai_card_title),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = summary.summaryText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = extended.textSecondary,
                )
                HorizontalDivider(color = borderColor)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.g5_s15_ai_disclaimer),
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.onBrandSoft,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onRefresh) {
                        Text(
                            text = stringResource(R.string.g5_s15_ai_refresh),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
        }

        errorRes != null -> Surface(
            shape = RoundedCornerShape(18.dp),
            color = extended.warningContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = stringResource(errorRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = extended.onWarningContainer,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (consentMissing) {
                        TextButton(onClick = onOpenPrivacy) {
                            Text(text = stringResource(R.string.g5_s15_ai_open_privacy))
                        }
                    } else if (article.body.trim().length >= MIN_ARTICLE_SUMMARY_BODY_CHARS) {
                        TextButton(onClick = onSummarize) {
                            Text(text = stringResource(R.string.g5_s15_ai_summarize))
                        }
                    }
                }
            }
        }
    }
}

private fun readingTopicLabelRes(topic: ReadingTopic): Int = when (topic) {
    ReadingTopic.ALL -> R.string.g5_s15_topic_all
    ReadingTopic.ELDERLY_CARE -> R.string.g5_s15_topic_elderly
    ReadingTopic.MEDICATION_SAFETY -> R.string.g5_s15_topic_meds
    ReadingTopic.CHRONIC_CARE -> R.string.g5_s15_topic_chronic
    ReadingTopic.FALL_PREVENTION -> R.string.g5_s15_topic_fall
}

private data class ReadingActionPillSpec(
    val label: String,
    val active: Boolean,
    val onClick: () -> Unit,
)

@Composable
private fun ReadingActionPillGroup(
    isEasy: Boolean,
    pills: List<ReadingActionPillSpec>,
    cardBg: Color,
    onSurface: Color,
    borderColor: Color,
) {
    if (isEasy) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            pills.chunked(2).forEach { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    pair.forEach { spec ->
                        ReadingActionPill(
                            label = spec.label,
                            active = spec.active,
                            cardBg = cardBg,
                            onSurface = onSurface,
                            borderColor = borderColor,
                            onClick = spec.onClick,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            pills.forEach { spec ->
                ReadingActionPill(
                    label = spec.label,
                    active = spec.active,
                    cardBg = cardBg,
                    onSurface = onSurface,
                    borderColor = borderColor,
                    onClick = spec.onClick,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun ReadingActionPill(
    label: String,
    active: Boolean,
    cardBg: Color,
    onSurface: Color,
    borderColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extended = GlueckTheme.colors
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (active) extended.brandSoft else cardBg,
        border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else borderColor),
        modifier = modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
        ) {
            Text(
                text = label,
                style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                color = if (active) extended.onBrandSoft else onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Preview(showBackground = true, locale = "vi")
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "vi")
@Composable
private fun TrustedReadingScreenPreview() {
    GlueckTheme {
        TrustedReadingScreen(
            state = UiState.Success(
                listOf(
                    TrustedArticle(
                        articleId = "art-01",
                        title = "Chuẩn bị hồ sơ đi khám",
                        summary = "Hướng dẫn sắp xếp đơn thuốc và kết quả xét nghiệm.",
                        body = "Mang theo toa thuốc hiện hành và sổ đo huyết áp 7 ngày.",
                        topic = ReadingTopic.ELDERLY_CARE,
                        sourceOrganization = "Nguồn đính kèm",
                        verifiedBy = "BS. CKII Trần Minh Quân",
                        publishedDateLabel = "18/12",
                        referenceCode = "BYT-THH-2026-01",
                        readMinutes = 4,
                    ),
                    TrustedArticle(
                        articleId = "art-02",
                        title = "Sắp xếp hồ sơ",
                        summary = "Phân loại hồ sơ theo từng thành viên.",
                        body = "Đặt hồ sơ mới nhất lên trên.",
                        topic = ReadingTopic.ELDERLY_CARE,
                        sourceOrganization = "Bộ Y tế Việt Nam",
                        verifiedBy = "Hội đồng Chuyên môn",
                        publishedDateLabel = "18/12",
                        referenceCode = "BYT-HS-2026-02",
                        readMinutes = 3,
                    ),
                    TrustedArticle(
                        articleId = "art-03",
                        title = "Theo dõi sinh hoạt",
                        summary = "Đo huyết áp sáng tối.",
                        body = "Ghi chú đầy đủ sau khi nghỉ 5 phút.",
                        topic = ReadingTopic.CHRONIC_CARE,
                        sourceOrganization = "Hội Tim mạch",
                        verifiedBy = "BS. Quân",
                        publishedDateLabel = "11/2026",
                        referenceCode = "BYT-THH-2026-03",
                        readMinutes = 4,
                    ),
                    TrustedArticle(
                        articleId = "art-04",
                        title = "Chuẩn bị tái khám",
                        summary = "Đối chiếu đơn thuốc.",
                        body = "Đúng liều và đúng giờ.",
                        topic = ReadingTopic.MEDICATION_SAFETY,
                        sourceOrganization = "Cục Quản lý Dược",
                        verifiedBy = "DS. Hà",
                        publishedDateLabel = "10/2026",
                        referenceCode = "QLD-AT-2026-08",
                        readMinutes = 3,
                    ),
                    TrustedArticle(
                        articleId = "art-05",
                        title = "Chăm sóc gia đình",
                        summary = "Phòng ngừa té ngã.",
                        body = "Đảm bảo ánh sáng hành lang.",
                        topic = ReadingTopic.FALL_PREVENTION,
                        sourceOrganization = "WHO",
                        verifiedBy = "WHO Guide",
                        publishedDateLabel = "09/2026",
                        referenceCode = "WHO-FALL-2026-03",
                        readMinutes = 3,
                    ),
                ),
            ),
            selectedTopic = ReadingTopic.ALL,
            expandedArticleId = null,
            onBack = {},
            onRetry = {},
            onSelectTopic = {},
            onToggleArticle = {},
        )
    }
}
