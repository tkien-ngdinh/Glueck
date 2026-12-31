package com.glueck.app.features.g5_experience_location.ui.home

import android.content.Intent
import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.rounded.SyncProblem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.glueck.app.core.ui.GlueckTextField
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.UserSession
import com.glueck.app.core.contracts.SyncConflictItem
import com.glueck.app.core.contracts.SyncConflictResolution
import com.glueck.app.core.designsystem.GlueckTextStyles
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.designsystem.GlueckWordmarkStyle
import com.glueck.app.core.designsystem.scaledForEasyMode
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.navigation.ScreenId
import com.glueck.app.core.ui.GlueckAvatar
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckCard
import com.glueck.app.core.ui.GlueckCircleIconButton
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.core.ui.GlueckTealIconBox
import com.glueck.app.core.ui.SyncConflictDialog
import com.glueck.app.core.ui.UiState
import com.glueck.app.core.ui.glueckAskMesh
import com.glueck.app.core.ui.glueckHeroMesh
import com.glueck.app.core.ui.glueckPageBackground
import com.glueck.app.features.g5_experience_location.model.FamilyHomeSnapshot
import com.glueck.app.features.g5_experience_location.model.FamilyQueueItem
import com.glueck.app.features.g5_experience_location.model.QueueCategory
import com.glueck.app.features.g5_experience_location.model.WidgetPreviewData
import com.glueck.app.features.g5_experience_location.ui.common.G5Notice
import com.glueck.app.features.g5_experience_location.ui.common.G5StateHost
import com.glueck.app.features.g5_experience_location.widget.GlueckWidgetConfigActivity

@Composable
fun G5HomeRoute(
    onOpen: (GlueckScreen, String?) -> Unit,
    onOpenSettings: () -> Unit = {},
    viewModel: G5HomeViewModel = hiltViewModel(),
) {
    val session by viewModel.session.collectAsStateWithLifecycle()
    val easyMode by viewModel.easyMode.collectAsStateWithLifecycle()
    val state by viewModel.state.collectAsStateWithLifecycle()
    val conflicts by viewModel.conflicts.collectAsStateWithLifecycle()
    val showDialog by viewModel.showConflictDialog.collectAsStateWithLifecycle()
    val resolving by viewModel.resolvingAction.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()

    G5HomeScreen(
        session = session,
        easyMode = easyMode,
        state = state,
        conflicts = conflicts,
        showConflictDialog = showDialog,
        resolvingAction = resolving,
        messageRes = message,
        onToggleEasyMode = viewModel::setEasyMode,
        onSignIn = viewModel::signIn,
        onRetry = viewModel::retry,
        onOpenScreen = { screen ->
            val arg = if (screen.argName == "profileId") {
                session.activeProfileId ?: screen.defaultSampleArg
            } else {
                screen.defaultSampleArg
            }
            onOpen(screen, arg)
        },
        onOpenSettings = onOpenSettings,
        onOpenConflictDialog = viewModel::openConflictDialog,
        onDismissConflictDialog = viewModel::dismissConflictDialog,
        onResolveConflict = { conflict, resolution ->
            viewModel.resolveConflict(conflict.operationId, resolution)
        },
        onSimulateDemoConflict = viewModel::simulateSyncConflict,
        onSyncNow = viewModel::syncNow,
        onSelectProfile = viewModel::selectProfile,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun G5HomeScreen(
    session: UserSession,
    easyMode: Boolean,
    state: UiState<FamilyHomeSnapshot>,
    conflicts: List<SyncConflictItem>,
    showConflictDialog: Boolean,
    resolvingAction: SyncConflictResolution?,
    messageRes: Int?,
    onToggleEasyMode: (Boolean) -> Unit,
    onSignIn: (CareRole) -> Unit = {},
    onRetry: () -> Unit,
    onOpenScreen: (GlueckScreen) -> Unit,
    onOpenSettings: () -> Unit = {},
    onOpenConflictDialog: () -> Unit,
    onDismissConflictDialog: () -> Unit,
    onResolveConflict: (SyncConflictItem, SyncConflictResolution) -> Unit,
    onSimulateDemoConflict: () -> Unit,
    onSyncNow: () -> Unit = {},
    onSelectProfile: (String) -> Unit = {},
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    val isEasyMode = GlueckTheme.isEasyMode || easyMode
    val s12Desc = stringResource(R.string.screen_s12_title)
    val s15Desc = stringResource(R.string.screen_s15_title)
    val s24Desc = stringResource(R.string.screen_s24_title)
    val settingsDesc = stringResource(R.string.app_settings_title)
    var showSearchSheet by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var showProfileSheet by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .glueckPageBackground(showBottomGlow = true)
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(
                start = spacing.screenPadding,
                end = spacing.screenPadding,
                top = 11.dp,
            ),
    ) {
        // Header row matching ShowcaseS13FamilyHome / Figma S13 (y=52..96)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                GlueckTealIconBox(
                    iconRes = R.drawable.ic_nav_tracking,
                    sizeDp = 44,
                    iconSizeDp = 26,
                    cornerRadiusDp = 14.dp,
                    useBrandMark = true,
                )
                Text(
                    text = stringResource(R.string.app_name),
                    style = GlueckWordmarkStyle,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlueckCircleIconButton(
                    iconRes = R.drawable.ic_bell,
                    contentDescription = s12Desc,
                    onClick = {
                        if (conflicts.isNotEmpty()) {
                            onOpenConflictDialog()
                        } else {
                            onOpenScreen(GlueckScreen.S12EmergencyCard)
                        }
                    },
                    bordered = false,
                    showDot = true,
                )
                GlueckCircleIconButton(
                    iconRes = R.drawable.ic_chat,
                    contentDescription = s15Desc,
                    onClick = { onOpenScreen(GlueckScreen.S15TrustedReading) },
                    bordered = false,
                )
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onOpenSettings)
                        .semantics { contentDescription = settingsDesc },
                ) {
                    GlueckAvatar(
                        initials = session.displayName.take(2).uppercase().ifBlank { "MA" },
                        avatarRes = R.drawable.avatar_minh_anh,
                        sizeDp = 44.dp,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // Search bar + Ask AI pill (56dp height)
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.surface,
            border = null,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clickable { showSearchSheet = true },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = spacing.lg, end = 5.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_search),
                    contentDescription = null,
                    tint = extended.textMuted,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = stringResource(R.string.showcase_s13_search_hint),
                    style = GlueckTextStyles.body15Regular.scaledForEasyMode(),
                    color = extended.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color.Transparent,
                    border = BorderStroke(1.5.dp, extended.heroGlowTopRight.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .widthIn(min = 87.dp)
                        .heightIn(min = 46.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .glueckAskMesh()
                        .clickable { onOpenScreen(GlueckScreen.S14VietnameseAssistant) },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.xs, Alignment.CenterHorizontally),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_sparkle),
                            contentDescription = null,
                            tint = extended.onHeroGradient,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(R.string.showcase_s13_ask_ai),
                            style = MaterialTheme.typography.labelLarge,
                            color = extended.onHeroGradient,
                        )
                    }
                }
            }
        }

        G5Notice(messageRes)

        if (!session.isSignedIn) {
            Spacer(modifier = Modifier.height(spacing.md))
            GlueckCard(
                shape = RoundedCornerShape(24.dp),
                contentPadding = PaddingValues(16.dp),
                border = null,
            ) {
                Text(
                    text = stringResource(R.string.g5_s13_signed_out),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(modifier = Modifier.height(spacing.sm))
                GlueckButton(
                    text = stringResource(R.string.g5_s13_session_title),
                    onClick = { onSignIn(CareRole.OWNER) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        if (conflicts.isNotEmpty()) {
            Spacer(modifier = Modifier.height(spacing.md))
            GlueckCard(containerColor = extended.dangerContainer) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SyncProblem,
                        contentDescription = null,
                        tint = extended.danger,
                    )
                    Text(
                        text = stringResource(R.string.g5_s13_widget_conflict_alert, conflicts.size),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(modifier = Modifier.height(spacing.xs))
                GlueckButton(
                    text = stringResource(R.string.g5_s13_open_conflict_dialog),
                    onClick = onOpenConflictDialog,
                    variant = GlueckButtonVariant.Danger,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        G5StateHost(state = state, onRetry = onRetry, emptyRes = R.string.g5_s13_queue_empty) { snapshot ->
            val heroProfileLabel = snapshot.profileName.ifBlank { session.displayName.ifBlank { snapshot.profileId } }
            val nextMedTitle = snapshot.widget.nextMedicationTitle?.takeIf { it.isNotBlank() }
            val nextMedTime = snapshot.widget.nextMedicationTime?.takeIf { it.isNotBlank() }
            val heroBadgeText = when {
                conflicts.isNotEmpty() -> stringResource(R.string.g5_s13_urgent_badge)
                nextMedTitle != null -> stringResource(R.string.g5_s13_hero_status_upcoming)
                else -> stringResource(R.string.g5_s13_hero_status_clear)
            }
            val heroSubtitle = if (heroProfileLabel.isNotBlank()) {
                stringResource(R.string.g5_s13_hero_profile_sub, heroProfileLabel)
            } else {
                stringResource(R.string.showcase_s13_hero_sub)
            }
            val heroHeadline = nextMedTitle ?: stringResource(R.string.g5_s13_hero_no_upcoming)
            val heroTimeText = nextMedTime ?: stringResource(R.string.g5_s13_hero_no_time)

            Column {
            // Hero card matching Figma S13 (30dp radius, 181dp fixed height in normal mode), bound to live snapshot
            val heroShape = RoundedCornerShape(30.dp)
            Surface(
                shape = heroShape,
                color = Color.Transparent,
                border = null,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(heroShape)
                    .glueckHeroMesh(cornerRadius = 30.dp)
                    .clickable {
                        if (conflicts.isNotEmpty()) {
                            onOpenConflictDialog()
                        } else {
                            onOpenScreen(GlueckScreen.S04MedicationToday)
                        }
                    },
            ) {
                if (isEasyMode) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(spacing.md),
                    ) {
                        G5HomeHeroHeader(
                            isDark = isDark,
                            title = stringResource(R.string.showcase_s13_hero_title),
                            subtitle = heroSubtitle,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(
                                        if (nextMedTitle != null) R.string.g5_s13_hero_next_dose else R.string.showcase_s13_hero_starts_in,
                                    ),
                                    style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                                    color = Color(0xFFCAF0E9),
                                )
                                Text(
                                    text = heroHeadline,
                                    style = if (nextMedTitle != null) {
                                        MaterialTheme.typography.headlineMedium
                                    } else {
                                        MaterialTheme.typography.titleLarge
                                    },
                                    color = extended.onHeroGradient,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(modifier = Modifier.width(spacing.sm))
                            Column(
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(spacing.xs),
                            ) {
                                Text(
                                    text = heroTimeText,
                                    style = MaterialTheme.typography.titleMedium.copy(letterSpacing = 0.sp),
                                    color = extended.heroBadgeText,
                                )
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = extended.heroBadgeSurface,
                                ) {
                                    Text(
                                        text = heroBadgeText,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = extended.heroBadgeText,
                                        modifier = Modifier.padding(horizontal = spacing.md, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                        G5HomeHeroProgressBar(isDark = isDark)
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(181.dp),
                    ) {
                        G5HomeHeroHeader(
                            isDark = isDark,
                            title = stringResource(R.string.showcase_s13_hero_title),
                            subtitle = heroSubtitle,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(start = 18.dp, end = 18.dp, top = 18.dp),
                        )
                        Column(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(start = 18.dp, end = 136.dp, top = 74.dp),
                        ) {
                            Text(
                                text = stringResource(
                                    if (nextMedTitle != null) R.string.g5_s13_hero_next_dose else R.string.showcase_s13_hero_starts_in,
                                ),
                                style = GlueckTextStyles.body13Regular.copy(
                                    letterSpacing = (-0.51).sp,
                                    lineHeight = 16.sp,
                                ),
                                color = Color(0xFFCAF0E9),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = heroHeadline,
                                style = if (heroHeadline.length <= 10) {
                                    MaterialTheme.typography.displayLarge
                                } else {
                                    MaterialTheme.typography.headlineMedium
                                },
                                color = extended.onHeroGradient,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Column(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 85.dp, end = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = heroTimeText,
                                style = MaterialTheme.typography.titleMedium.copy(
                                    letterSpacing = 0.sp,
                                    lineHeight = 20.sp,
                                ),
                                color = extended.heroBadgeText,
                                maxLines = 1,
                            )
                            Spacer(modifier = Modifier.height(7.dp))
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = extended.heroBadgeSurface,
                                modifier = Modifier.heightIn(min = 24.dp),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                ) {
                                    Text(
                                        text = heroBadgeText,
                                        style = MaterialTheme.typography.labelMedium.copy(letterSpacing = (-0.4).sp),
                                        color = extended.heroBadgeText,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                        G5HomeHeroProgressBar(
                            isDark = isDark,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(start = 18.dp, end = 18.dp, bottom = 18.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(15.dp))

            // Care section -> y=387..415
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.showcase_s13_care_title),
                    style = MaterialTheme.typography.headlineMedium.copy(letterSpacing = (-0.39).sp),
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = stringResource(R.string.showcase_s13_see_all),
                    style = MaterialTheme.typography.labelLarge,
                    color = extended.textMuted,
                    modifier = Modifier.clickable { onOpenScreen(GlueckScreen.S01ProfileTimeline) },
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            val largeCardIconSize = if (isEasyMode) 54 else 70
            val largeCardMedsIconSize = if (isEasyMode) 54 else 72
            val smallTileIconSize = if (isEasyMode) 46 else 54

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    G5CareFeatureCard(
                        badgeText = stringResource(R.string.showcase_s13_badge_profile),
                        badgeTone = GlueckBadgeTone.Success,
                        badgeLetterSpacingSp = -0.88f,
                        iconRes = R.drawable.ic_nav_profiles,
                        iconSizeDp = largeCardIconSize,
                        iconVectorSizeDp = if (isEasyMode) 26 else 32,
                        iconEndPaddingDp = 16.dp,
                        gradientColors = listOf(
                            Color(0xFF096363),
                            Color(0xFF278D8B),
                            Color(0xFF43B5B0),
                        ),
                        title = stringResource(R.string.showcase_s13_card_family),
                        subtitle = stringResource(R.string.showcase_s13_card_family_sub),
                        isEasyMode = isEasyMode,
                        onClick = { onOpenScreen(GlueckScreen.S01ProfileTimeline) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                    G5CareFeatureCard(
                        badgeText = stringResource(R.string.showcase_s13_badge_today),
                        badgeTone = GlueckBadgeTone.Warning,
                        badgeLetterSpacingSp = -0.56f,
                        iconRes = R.drawable.ic_nav_meds,
                        iconSizeDp = largeCardMedsIconSize,
                        iconVectorSizeDp = if (isEasyMode) 26 else 34,
                        iconEndPaddingDp = 12.dp,
                        gradientColors = listOf(
                            Color(0xFF094F50),
                            Color(0xFF268C8A),
                            Color(0xFF43A8A4),
                        ),
                        title = stringResource(R.string.showcase_s13_card_meds),
                        subtitle = stringResource(R.string.showcase_s13_card_meds_sub),
                        isEasyMode = isEasyMode,
                        onClick = { onOpenScreen(GlueckScreen.S04MedicationToday) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                }

                // 3 Small quick tiles -> y=579..697 (borderless)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Tile 1: Bàn giao
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface,
                        border = null,
                        shadowElevation = if (isDark) 0.dp else 1.dp,
                        onClick = { onOpenScreen(GlueckScreen.S09CareTasksHandoff) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .heightIn(min = 118.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    horizontal = if (isEasyMode) 8.dp else spacing.sm,
                                    vertical = 14.dp,
                                ),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(spacing.sm, Alignment.CenterVertically),
                        ) {
                            GlueckTealIconBox(
                                iconRes = R.drawable.ic_nav_care,
                                sizeDp = smallTileIconSize,
                                iconSizeDp = if (isEasyMode) 22 else 24,
                                cornerRadiusDp = 16.dp,
                                gradientColors = listOf(
                                    Color(0xFF045C5C),
                                    Color(0xFF44B8B3),
                                ),
                            )
                            Text(
                                text = stringResource(R.string.showcase_s13_tile_handoff),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                                maxLines = if (isEasyMode) 2 else 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    // Tile 2: Nhật ký
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface,
                        border = null,
                        shadowElevation = if (isDark) 0.dp else 1.dp,
                        onClick = { onOpenScreen(GlueckScreen.S07HealthTracking) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .heightIn(min = 118.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    horizontal = if (isEasyMode) 8.dp else spacing.sm,
                                    vertical = 14.dp,
                                ),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(spacing.sm, Alignment.CenterVertically),
                        ) {
                            GlueckTealIconBox(
                                iconRes = R.drawable.ic_nav_tracking,
                                sizeDp = smallTileIconSize,
                                iconSizeDp = if (isEasyMode) 22 else 24,
                                cornerRadiusDp = 16.dp,
                                gradientColors = listOf(
                                    Color(0xFF075E5F),
                                    Color(0xFF46BAB5),
                                ),
                            )
                            Text(
                                text = stringResource(R.string.showcase_s13_tile_log),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                                maxLines = if (isEasyMode) 2 else 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    // Tile 3: Lịch khám
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface,
                        border = null,
                        shadowElevation = if (isDark) 0.dp else 1.dp,
                        onClick = { onOpenScreen(GlueckScreen.S06VisitJourney) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .heightIn(min = 118.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    horizontal = if (isEasyMode) 8.dp else spacing.sm,
                                    vertical = 14.dp,
                                ),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(spacing.sm, Alignment.CenterVertically),
                        ) {
                            Image(
                                painter = painterResource(R.drawable.ic_calendar_clock_art),
                                contentDescription = null,
                                modifier = Modifier.size(smallTileIconSize.dp),
                            )
                            Text(
                                text = stringResource(R.string.showcase_s13_tile_visits),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                                maxLines = if (isEasyMode) 2 else 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Today timeline -> y=721..749
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.showcase_s13_today_title),
                    style = MaterialTheme.typography.headlineMedium.copy(letterSpacing = (-0.54).sp),
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = stringResource(R.string.showcase_s13_view_schedule),
                    style = MaterialTheme.typography.labelLarge,
                    color = extended.textMuted,
                    modifier = Modifier.clickable { onOpenScreen(GlueckScreen.S04MedicationToday) },
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            GlueckCard(
                modifier = Modifier.heightIn(min = 120.dp),
                shape = RoundedCornerShape(26.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                border = null,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    if (snapshot.queue.isEmpty()) {
                        Text(
                            text = stringResource(R.string.g5_s13_queue_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = extended.textMuted,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 18.dp),
                        )
                    } else {
                        snapshot.queue.forEachIndexed { index, item ->
                            val subtitleWithReason = if (!item.priorityReason.isNullOrBlank()) {
                                "${item.subtitle}\n${item.priorityReason}"
                            } else {
                                item.subtitle
                            }
                            val badgeText = when {
                                item.urgent -> stringResource(R.string.g5_s13_urgent_badge)
                                item.category == QueueCategory.MEDICATION -> stringResource(R.string.g5_s13_cat_med)
                                item.category == QueueCategory.HEALTH -> stringResource(R.string.g5_s13_cat_health)
                                item.category == QueueCategory.LOCATION -> stringResource(R.string.g5_s13_cat_location)
                                item.category == QueueCategory.SYNC -> stringResource(R.string.g5_s13_cat_sync)
                                else -> ""
                            }
                            val badgeTone = when {
                                item.urgent -> GlueckBadgeTone.Danger
                                index == 0 -> GlueckBadgeTone.Teal
                                else -> GlueckBadgeTone.Neutral
                            }
                            val timeSlot = item.timeLabel?.takeIf { it.isNotBlank() } ?: when (item.category) {
                                QueueCategory.SYNC -> "T03"
                                QueueCategory.LOCATION -> "LIVE"
                                QueueCategory.MEDICATION -> snapshot.widget.nextMedicationTime ?: "--:--"
                                QueueCategory.HEALTH -> "•"
                            }
                            G5TimelineItem(
                                time = timeSlot,
                                title = item.title,
                                subtitle = subtitleWithReason,
                                badge = badgeText,
                                tone = badgeTone,
                                active = index == 0,
                                showTopLine = index > 0,
                                showBottomLine = index < snapshot.queue.lastIndex,
                                onClick = {
                                    if (item.category == QueueCategory.SYNC && conflicts.isNotEmpty()) {
                                        onOpenConflictDialog()
                                    } else {
                                        val target = when (item.targetScreen) {
                                            ScreenId.S04 -> GlueckScreen.S04MedicationToday
                                            ScreenId.S06 -> GlueckScreen.S06VisitJourney
                                            ScreenId.S07 -> GlueckScreen.S07HealthTracking
                                            ScreenId.S12 -> GlueckScreen.S12EmergencyCard
                                            ScreenId.S13 -> GlueckScreen.S13HomeWidget
                                            ScreenId.S14 -> GlueckScreen.S14VietnameseAssistant
                                            ScreenId.S15 -> GlueckScreen.S15TrustedReading
                                            ScreenId.S24 -> GlueckScreen.S24LocationSharing
                                            else -> null
                                        }
                                        if (target != null) {
                                            onOpenScreen(target)
                                        }
                                    }
                                },
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = if (isDark) Color(0xFF182D2F) else Color(0xFFEAF8F5),
                        onClick = { onOpenScreen(GlueckScreen.S14VietnameseAssistant) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 100.dp, end = 10.dp)
                            .heightIn(min = 36.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_sparkle),
                                contentDescription = null,
                                tint = extended.onBrandSoft,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = stringResource(R.string.showcase_s13_ai_note),
                                style = GlueckTextStyles.label12Medium.scaledForEasyMode(),
                                color = extended.onBrandSoft,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Family profiles -> y=1031..1059
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.showcase_s13_profiles_title),
                    style = MaterialTheme.typography.headlineMedium.copy(letterSpacing = (-0.28).sp),
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = if (snapshot.availableProfiles.size > 1) {
                        stringResource(R.string.g5_s13_switch_profile)
                    } else {
                        stringResource(R.string.showcase_s13_edit)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = if (snapshot.availableProfiles.size > 1) MaterialTheme.colorScheme.primary else extended.textMuted,
                    modifier = Modifier.clickable {
                        if (snapshot.availableProfiles.size > 1) {
                            showProfileSheet = true
                        } else {
                            onOpenScreen(GlueckScreen.S01ProfileTimeline)
                        }
                    },
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (snapshot.availableProfiles.isNotEmpty()) {
                val visibleCards = snapshot.availableProfiles.take(2)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    visibleCards.forEach { option ->
                        val isSelected = option.profileId == snapshot.profileId
                        GlueckCard(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 110.dp),
                            border = if (isSelected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
                            onClick = { onSelectProfile(option.profileId) },
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = extended.brandSoft,
                                modifier = Modifier.size(40.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_nav_profiles),
                                        contentDescription = null,
                                        tint = extended.onBrandSoft,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(spacing.sm))
                            Text(
                                text = option.displayName.ifBlank { option.profileId },
                                style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = stringResource(
                                    if (isSelected) R.string.g5_s13_selected_badge else R.string.g5_s13_switch_profile,
                                ),
                                style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                                color = if (isSelected) MaterialTheme.colorScheme.primary else extended.textMuted,
                            )
                        }
                    }
                    if (visibleCards.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    GlueckCard(
                        modifier = Modifier
                            .weight(1f)
                            .semantics { contentDescription = s12Desc },
                        border = null,
                        onClick = { onOpenScreen(GlueckScreen.S12EmergencyCard) },
                    ) {
                        Text(
                            text = stringResource(R.string.screen_s12_title),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    GlueckCard(
                        modifier = Modifier
                            .weight(1f)
                            .semantics { contentDescription = s24Desc },
                        border = null,
                        onClick = { onOpenScreen(GlueckScreen.S24LocationSharing) },
                    ) {
                        Text(
                            text = stringResource(R.string.screen_s24_title),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    GlueckCard(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 120.dp)
                            .semantics { contentDescription = s12Desc },
                        border = null,
                        onClick = { onOpenScreen(GlueckScreen.S12EmergencyCard) },
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = extended.brandSoft,
                            modifier = Modifier.size(40.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_briefcase),
                                    contentDescription = null,
                                    tint = extended.onBrandSoft,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(spacing.sm))
                        Text(
                            text = heroProfileLabel.ifBlank { stringResource(R.string.screen_s12_title) },
                            style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(R.string.showcase_s13_profile_1_sub),
                            style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                            color = extended.textMuted,
                        )
                    }
                    GlueckCard(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 120.dp)
                            .semantics { contentDescription = s24Desc },
                        border = null,
                        onClick = { onOpenScreen(GlueckScreen.S24LocationSharing) },
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (isDark) Color(0xFF3B2C1B) else Color(0xFFFEF6EE),
                            modifier = Modifier.size(40.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_heart_outline),
                                    contentDescription = null,
                                    tint = if (isDark) Color(0xFFFDB022) else Color(0xFFF79009),
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(spacing.sm))
                        Text(
                            text = stringResource(R.string.screen_s24_title),
                            style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.g5_s13_location_shortcut_sub),
                            style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                            color = extended.textMuted,
                        )
                    }
                }
            }

            if (showProfileSheet) {
                ModalBottomSheet(
                    onDismissRequest = { showProfileSheet = false },
                    containerColor = MaterialTheme.colorScheme.surface,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = spacing.screenPadding, vertical = spacing.md),
                        verticalArrangement = Arrangement.spacedBy(spacing.sm),
                    ) {
                        Text(
                            text = stringResource(R.string.g5_s13_switch_profile_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        snapshot.availableProfiles.forEach { option ->
                            val isSelected = option.profileId == snapshot.profileId
                            GlueckCard(
                                onClick = {
                                    showProfileSheet = false
                                    onSelectProfile(option.profileId)
                                },
                                border = if (isSelected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = option.displayName.ifBlank { option.profileId },
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    if (isSelected) {
                                        GlueckStatusBadge(
                                            text = stringResource(R.string.g5_s13_selected_badge),
                                            tone = GlueckBadgeTone.Teal,
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(spacing.lg))
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Bottom upcoming banner (104dp height, neutral left -> teal & warm right glow)
            val bannerShape = RoundedCornerShape(26.dp)
            Surface(
                shape = bannerShape,
                color = Color.Transparent,
                border = null,
                onClick = { onOpenScreen(GlueckScreen.S15TrustedReading) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 104.dp)
                    .clip(bannerShape)
                    .drawWithCache {
                        val w = size.width
                        val h = size.height
                        val baseColor = if (isDark) Color(0xFF1C1C1E) else Color.White
                        val tealGlow = Brush.radialGradient(
                            colors = if (isDark) {
                                listOf(
                                    Color(0xFF105556).copy(alpha = 0.85f),
                                    Color(0xFF152E2F).copy(alpha = 0.45f),
                                    Color.Transparent,
                                )
                            } else {
                                listOf(
                                    Color(0xFFEDF9F6),
                                    Color(0xFFFAFDFD).copy(alpha = 0.55f),
                                    Color.Transparent,
                                )
                            },
                            center = Offset(w * 0.78f, h * 0.16f),
                            radius = w * 0.45f,
                        )
                        val warmGlow = Brush.radialGradient(
                            colors = if (isDark) {
                                listOf(
                                    Color(0xFF2D2514).copy(alpha = 0.88f),
                                    Color.Transparent,
                                )
                            } else {
                                listOf(
                                    Color(0xFFF6F7F1),
                                    Color.Transparent,
                                )
                            },
                            center = Offset(w * 0.96f, h * 0.94f),
                            radius = w * 0.36f,
                        )
                        onDrawBehind {
                            drawRect(color = baseColor)
                            drawRect(brush = tealGlow)
                            drawRect(brush = warmGlow)
                        }
                    },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(spacing.cardPadding),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.md),
                ) {
                    GlueckTealIconBox(iconRes = R.drawable.ic_check, sizeDp = 56, iconSizeDp = 26)
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(spacing.xs),
                    ) {
                        GlueckStatusBadge(
                            text = stringResource(R.string.showcase_s13_upcoming_badge),
                            tone = GlueckBadgeTone.Teal,
                            bordered = true,
                            textStyle = GlueckTextStyles.badge11SemiBold.scaledForEasyMode(),
                        )
                        Text(
                            text = stringResource(R.string.showcase_s13_upcoming_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = if (isDark) extended.raisedSurface else Color(0xFFF4F4F5),
                        border = null,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.ic_arrow_right),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            // Compact T03 sync status card below the initial Figma fold
            if (session.isSignedIn) {
                Spacer(modifier = Modifier.height(14.dp))
                val pendingSync = snapshot.widget.pendingSyncCount
                val conflictCount = conflicts.size.coerceAtLeast(snapshot.widget.conflictCount)
                val statusText = when {
                    conflictCount > 0 -> stringResource(R.string.g5_s13_sync_card_conflicts, conflictCount)
                    pendingSync > 0 -> stringResource(R.string.g5_s13_sync_card_pending, pendingSync)
                    else -> stringResource(R.string.g5_s13_sync_card_synced)
                }
                GlueckCard(
                    onClick = {
                        if (conflictCount > 0) onOpenConflictDialog() else onSyncNow()
                    },
                    border = if (conflictCount > 0) BorderStroke(1.dp, extended.danger) else null,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SyncProblem,
                            contentDescription = null,
                            tint = if (conflictCount > 0) extended.danger else extended.onBrandSoft,
                            modifier = Modifier.size(20.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.g5_s13_sync_card_title),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = statusText,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (conflictCount > 0) extended.danger else extended.textMuted,
                            )
                        }
                        GlueckStatusBadge(
                            text = stringResource(
                                if (conflictCount > 0) R.string.g5_s13_sync_action_review
                                else R.string.g5_s13_sync_action_check,
                            ),
                            tone = if (conflictCount > 0) GlueckBadgeTone.Danger else GlueckBadgeTone.Teal,
                        )
                    }
                }

                // Compact C13 home-screen widget configuration entry below the initial Figma fold
                Spacer(modifier = Modifier.height(12.dp))
                val widgetContext = LocalContext.current
                GlueckCard(
                    onClick = {
                        runCatching {
                            widgetContext.startActivity(
                                Intent(widgetContext, GlueckWidgetConfigActivity::class.java),
                            )
                        }
                    },
                    border = null,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(spacing.md),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.GridView,
                            contentDescription = null,
                            tint = extended.onBrandSoft,
                            modifier = Modifier.size(20.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.g5_widget_home_card_title),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.g5_widget_home_card_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.textMuted,
                            )
                        }
                        GlueckStatusBadge(
                            text = stringResource(R.string.g5_widget_home_card_action),
                            tone = GlueckBadgeTone.Teal,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(236.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .testTag("scroll_bottom_anchor"),
            )
            }
        }

        if (showSearchSheet) {
            val searchEntries = listOf(
                Triple(stringResource(R.string.screen_s01_title), stringResource(R.string.screen_s01_desc), GlueckScreen.S01ProfileTimeline),
                Triple(stringResource(R.string.screen_s04_title), stringResource(R.string.screen_s04_desc), GlueckScreen.S04MedicationToday),
                Triple(stringResource(R.string.screen_s06_title), stringResource(R.string.screen_s06_desc), GlueckScreen.S06VisitJourney),
                Triple(stringResource(R.string.screen_s09_title), stringResource(R.string.screen_s09_desc), GlueckScreen.S09CareTasksHandoff),
                Triple(stringResource(R.string.screen_s12_title), stringResource(R.string.screen_s12_desc), GlueckScreen.S12EmergencyCard),
                Triple(stringResource(R.string.screen_s15_title), stringResource(R.string.screen_s15_desc), GlueckScreen.S15TrustedReading),
                Triple(stringResource(R.string.screen_s24_title), stringResource(R.string.screen_s24_desc), GlueckScreen.S24LocationSharing),
            )
            val trimmed = searchQuery.trim()
            val filtered = if (trimmed.isEmpty()) searchEntries else searchEntries.filter {
                it.first.contains(trimmed, ignoreCase = true) || it.second.contains(trimmed, ignoreCase = true)
            }
            ModalBottomSheet(
                onDismissRequest = { showSearchSheet = false },
                containerColor = MaterialTheme.colorScheme.surface,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.screenPadding, vertical = spacing.sm)
                        .padding(bottom = spacing.xxl),
                    verticalArrangement = Arrangement.spacedBy(spacing.md),
                ) {
                    Text(
                        text = stringResource(R.string.showcase_s13_search_hint),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    GlueckTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        label = stringResource(R.string.showcase_s13_search_hint),
                        placeholder = stringResource(R.string.showcase_s13_search_hint),
                        singleLine = true,
                    )
                    filtered.forEach { (title, desc, screen) ->
                        GlueckCard(
                            onClick = {
                                showSearchSheet = false
                                searchQuery = ""
                                onOpenScreen(screen)
                            },
                        ) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = desc,
                                style = MaterialTheme.typography.bodyMedium,
                                color = extended.textSecondary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        if (showConflictDialog && conflicts.isNotEmpty()) {
            val conflict = conflicts.first()
            SyncConflictDialog(
                conflict = conflict,
                onKeepLocal = { onResolveConflict(conflict, SyncConflictResolution.KEEP_LOCAL) },
                onKeepServer = { onResolveConflict(conflict, SyncConflictResolution.KEEP_SERVER) },
                onDismiss = onDismissConflictDialog,
                resolvingAction = resolvingAction,
            )
        }
    }
}

@Composable
private fun G5HomeHeroHeader(
    isDark: Boolean,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    val extended = GlueckTheme.colors
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f),
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = extended.onHeroGradient.copy(alpha = 0.16f),
                modifier = Modifier.size(44.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_nav_care),
                        contentDescription = null,
                        tint = extended.onHeroGradient,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        letterSpacing = (-0.37).sp,
                        lineHeight = 20.sp,
                    ),
                    color = extended.onHeroGradient,
                )
                Text(
                    text = subtitle,
                    style = GlueckTextStyles.body13Regular.copy(
                        letterSpacing = (-0.43).sp,
                        lineHeight = 16.sp,
                    ).scaledForEasyMode(),
                    color = Color(0xFFCAF0E9),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Surface(
            shape = CircleShape,
            color = if (isDark) MaterialTheme.colorScheme.surface else extended.onHeroGradient,
            modifier = Modifier.size(44.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(R.drawable.ic_arrow_up_right),
                    contentDescription = null,
                    tint = if (isDark) MaterialTheme.colorScheme.onSurface else extended.heroBadgeText,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun G5HomeHeroProgressBar(
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    val extended = GlueckTheme.colors
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        repeat(4) { idx ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(5.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            idx < 2 -> if (isDark) Color(0xFF1C1C1E) else extended.onHeroGradient
                            idx == 2 -> extended.onHeroGradient.copy(alpha = 0.35f)
                            else -> if (isDark) {
                                extended.onHeroGradient.copy(alpha = 0.22f)
                            } else {
                                extended.onHeroGradient.copy(alpha = 0.35f)
                            }
                        },
                    ),
            )
        }
    }
}

@Composable
private fun G5CareFeatureCard(
    badgeText: String,
    badgeTone: GlueckBadgeTone,
    badgeLetterSpacingSp: Float,
    @DrawableRes iconRes: Int,
    iconSizeDp: Int,
    iconVectorSizeDp: Int,
    iconEndPaddingDp: Dp,
    gradientColors: List<Color>,
    title: String,
    subtitle: String,
    isEasyMode: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val extended = GlueckTheme.colors
    GlueckCard(
        modifier = modifier.heightIn(min = 140.dp),
        contentPadding = if (isEasyMode) {
            PaddingValues(horizontal = 14.dp, vertical = 10.dp)
        } else {
            PaddingValues(14.dp)
        },
        border = null,
        onClick = onClick,
    ) {
        if (isEasyMode) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                GlueckStatusBadge(
                    text = badgeText,
                    tone = badgeTone,
                    bordered = false,
                    textStyle = GlueckTextStyles.badge11Bold
                        .copy(letterSpacing = badgeLetterSpacingSp.sp)
                        .scaledForEasyMode(),
                )
                GlueckTealIconBox(
                    iconRes = iconRes,
                    sizeDp = iconSizeDp,
                    iconSizeDp = iconVectorSizeDp,
                    cornerRadiusDp = 20.dp,
                    gradientColors = gradientColors,
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                color = extended.textMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(112.dp),
            ) {
                GlueckStatusBadge(
                    text = badgeText,
                    modifier = Modifier.align(Alignment.TopStart),
                    tone = badgeTone,
                    bordered = false,
                    textStyle = GlueckTextStyles.badge11Bold
                        .copy(letterSpacing = badgeLetterSpacingSp.sp)
                        .scaledForEasyMode(),
                )
                GlueckTealIconBox(
                    iconRes = iconRes,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 7.dp, end = iconEndPaddingDp),
                    sizeDp = iconSizeDp,
                    iconSizeDp = iconVectorSizeDp,
                    cornerRadiusDp = 20.dp,
                    gradientColors = gradientColors,
                )
                Column(modifier = Modifier.align(Alignment.BottomStart)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = subtitle,
                        style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                        color = extended.textMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun G5TimelineItem(
    time: String,
    title: String,
    subtitle: String,
    badge: String,
    tone: GlueckBadgeTone,
    active: Boolean,
    showTopLine: Boolean,
    showBottomLine: Boolean,
    onClick: () -> Unit,
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = if (active) 62.dp else 52.dp)
            .height(IntrinsicSize.Min)
            .background(
                color = if (active) extended.raisedSurface else Color.Transparent,
                shape = MaterialTheme.shapes.small,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = if (active) 10.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        Text(
            text = time,
            style = (if (!showTopLine) {
                GlueckTextStyles.label13SemiBold.copy(letterSpacing = 0.sp)
            } else {
                GlueckTextStyles.label13SemiBold
            }).scaledForEasyMode(),
            color = if (active) MaterialTheme.colorScheme.onSurface else extended.textMuted,
            modifier = Modifier.width(44.dp),
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxHeight(),
        ) {
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .weight(if (active) 0.45f else 1f)
                    .background(if (showTopLine) extended.borderStrong else Color.Transparent),
            )
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .then(
                        if (active) {
                            Modifier
                                .background(extended.onHeroGradient)
                                .border(2.dp, extended.onBrandSoft, CircleShape)
                        } else {
                            Modifier
                                .background(MaterialTheme.colorScheme.surface)
                                .border(1.5.dp, extended.borderStrong, CircleShape)
                        },
                    ),
            )
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .weight(1f)
                    .background(if (showBottomLine) extended.borderStrong else Color.Transparent),
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                color = extended.textMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        GlueckStatusBadge(
            text = badge,
            tone = tone,
            textStyle = GlueckTextStyles.badge11Bold.scaledForEasyMode(),
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
            shape = RoundedCornerShape(8.dp),
        )
    }
}

@Preview(showBackground = true, locale = "vi")
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "vi")
@Composable
private fun G5HomeScreenPreview() {
    GlueckTheme {
        G5HomeScreen(
            session = UserSession(
                uid = "demo-user-01",
                displayName = "Minh Anh",
                email = "minhanh@example.com",
                isSignedIn = true,
                activeProfileId = "profile-grandpa-01",
                defaultRole = CareRole.OWNER,
            ),
            easyMode = false,
            state = UiState.Success(
                FamilyHomeSnapshot(
                    profileId = "profile-grandpa-01",
                    profileName = "Minh Anh",
                    queue = listOf(
                        FamilyQueueItem(
                            id = "q1",
                            title = "Chuẩn bị hồ sơ khám",
                            subtitle = "Minh Anh · Phòng khám",
                            category = QueueCategory.HEALTH,
                            urgent = true,
                            targetScreen = ScreenId.S06,
                        ),
                    ),
                    widget = WidgetPreviewData(
                        profileName = "Minh Anh",
                        nextMedicationTitle = "Nhắc lịch chăm sóc",
                        nextMedicationTime = "15:10 – 15:30",
                        pendingSyncCount = 0,
                        conflictCount = 0,
                        activeLocationShareCount = 1,
                    ),
                ),
            ),
            conflicts = emptyList(),
            showConflictDialog = false,
            resolvingAction = null,
            messageRes = null,
            onToggleEasyMode = {},
            onRetry = {},
            onOpenScreen = {},
            onOpenConflictDialog = {},
            onDismissConflictDialog = {},
            onResolveConflict = { _, _ -> },
            onSimulateDemoConflict = {},
        )
    }
}
