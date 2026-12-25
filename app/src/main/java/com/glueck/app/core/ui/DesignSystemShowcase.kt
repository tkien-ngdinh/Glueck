package com.glueck.app.core.ui

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTextStyles
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.designsystem.GlueckWordmarkStyle
import com.glueck.app.core.designsystem.scaledForEasyMode
import com.glueck.app.core.navigation.AppRoute

/**
 * Reference UI showcase screens (S13, S04, S07, S01, S12) and missing-avatar sub-state sample
 * aligned 1:1 with Figma 28:106 across Light/Dark and EasyMode.
 */

private const val FIGMA_PREVIEW_DEVICE = "spec:width=412dp,height=915dp,dpi=420"

@Composable
private fun showcaseNavItems(): List<GlueckNavItem> = AppRoute.topLevelRoutes.map { destination ->
    GlueckNavItem(
        id = destination.route,
        label = stringResource(destination.labelRes),
        selectedIcon = destination.selectedIcon,
        unselectedIcon = destination.icon,
        iconRes = destination.iconRes,
        selectedIconRes = destination.selectedIconRes,
        iconSizeDp = if (destination == AppRoute.Medication) 32 else 24,
    )
}

@Composable
fun ShowcaseS13FamilyHome(
    modifier: Modifier = Modifier,
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            GlueckBottomBar(
                items = showcaseNavItems(),
                selectedId = AppRoute.FamilyHome.route,
                onSelect = {},
                showLabels = false,
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .glueckPageBackground(showBottomGlow = true)
                .statusBarsPadding()
                .padding(
                    start = spacing.screenPadding,
                    end = spacing.screenPadding,
                    top = 11.dp,
                ),
        ) {
            // Top header: Glueck mark (44dp) + wordmark + bell / chat / photo avatar (44dp) -> y=52..96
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
                        contentDescription = null,
                        bordered = false,
                        showDot = true,
                    )
                    GlueckCircleIconButton(
                        iconRes = R.drawable.ic_chat,
                        contentDescription = null,
                        bordered = false,
                    )
                    GlueckAvatar(
                        initials = "MA",
                        avatarRes = R.drawable.avatar_minh_anh,
                        sizeDp = 44.dp,
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Search + AI Ask pill (borderless outer surface, keep ring border on Ask button) -> y=114..170
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surface,
                border = null,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp),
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
                            .glueckAskMesh(),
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

            Spacer(modifier = Modifier.height(18.dp))

            val isEasyMode = GlueckTheme.isEasyMode
            val heroShape = RoundedCornerShape(30.dp)

            // Hero gradient card (181dp target height, 30dp corner radius, 42sp countdown) -> y=188..369
            Surface(
                shape = heroShape,
                color = Color.Transparent,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 181.dp)
                    .clip(heroShape)
                    .glueckHeroMesh(cornerRadius = 30.dp),
            ) {
                if (isEasyMode) {
                    Column(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ShowcaseS13HeroHeader(isDark = isDark)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text(
                                    text = stringResource(R.string.showcase_s13_hero_starts_in),
                                    style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                                    color = Color(0xFFCAF0E9),
                                )
                                Text(
                                    text = stringResource(R.string.showcase_s13_hero_countdown),
                                    style = MaterialTheme.typography.displayLarge,
                                    color = extended.onHeroGradient,
                                )
                            }
                            Column(
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(spacing.xs),
                            ) {
                                Text(
                                    text = stringResource(R.string.showcase_s13_hero_window),
                                    style = MaterialTheme.typography.titleMedium.copy(letterSpacing = 0.sp),
                                    color = extended.heroBadgeText,
                                )
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = extended.heroBadgeSurface,
                                ) {
                                    Text(
                                        text = stringResource(R.string.showcase_s13_hero_confirmed),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = extended.heroBadgeText,
                                        modifier = Modifier.padding(horizontal = spacing.md, vertical = 4.dp),
                                    )
                                }
                            }
                        }
                        ShowcaseS13HeroProgressBar(isDark = isDark)
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(181.dp),
                    ) {
                        ShowcaseS13HeroHeader(
                            isDark = isDark,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(start = 18.dp, end = 18.dp, top = 18.dp),
                        )
                        Text(
                            text = stringResource(R.string.showcase_s13_hero_starts_in),
                            style = GlueckTextStyles.body13Regular.copy(
                                letterSpacing = (-0.51).sp,
                                lineHeight = 16.sp,
                            ),
                            color = Color(0xFFCAF0E9),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(start = 18.dp, top = 74.dp),
                        )
                        Text(
                            text = stringResource(R.string.showcase_s13_hero_countdown),
                            style = MaterialTheme.typography.displayLarge,
                            color = extended.onHeroGradient,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(start = 18.dp, top = 81.dp),
                        )
                        Column(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 85.dp, end = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = stringResource(R.string.showcase_s13_hero_window),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    letterSpacing = 0.sp,
                                    lineHeight = 20.sp,
                                ),
                                color = extended.heroBadgeText,
                            )
                            Spacer(modifier = Modifier.height(7.dp))
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = extended.heroBadgeSurface,
                                modifier = Modifier.size(width = 89.dp, height = 24.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = stringResource(R.string.showcase_s13_hero_confirmed),
                                        style = MaterialTheme.typography.labelMedium.copy(letterSpacing = (-0.56).sp),
                                        color = extended.heroBadgeText,
                                    )
                                }
                            }
                        }
                        ShowcaseS13HeroProgressBar(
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
                )
                Text(
                    text = stringResource(R.string.showcase_s13_see_all),
                    style = MaterialTheme.typography.labelLarge,
                    color = extended.textMuted,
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
                    ShowcaseCareFeatureCard(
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
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                    )
                    ShowcaseCareFeatureCard(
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
                        onClick = {},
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
                                    vertical = if (isEasyMode) 14.dp else 14.dp,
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
                        onClick = {},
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
                                    vertical = if (isEasyMode) 14.dp else 14.dp,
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
                    // Tile 3: Lịch khám (two-tone standalone artwork, no tint)
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface,
                        border = null,
                        shadowElevation = if (isDark) 0.dp else 1.dp,
                        onClick = {},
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
                                    vertical = if (isEasyMode) 14.dp else 14.dp,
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
                )
                Text(
                    text = stringResource(R.string.showcase_s13_view_schedule),
                    style = MaterialTheme.typography.labelLarge,
                    color = extended.textMuted,
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            GlueckCard(
                modifier = Modifier.heightIn(min = 244.dp),
                shape = RoundedCornerShape(26.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                border = null,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    ShowcaseTimelineItem(
                        time = "15:18",
                        title = stringResource(R.string.showcase_s13_tl_1_title),
                        subtitle = stringResource(R.string.showcase_s13_tl_1_sub),
                        badge = stringResource(R.string.showcase_s13_tl_1_badge),
                        tone = GlueckBadgeTone.Teal,
                        active = true,
                        showTopLine = false,
                        showBottomLine = true,
                    )
                    ShowcaseTimelineItem(
                        time = "16:20",
                        title = stringResource(R.string.showcase_s13_tl_2_title),
                        subtitle = stringResource(R.string.showcase_s13_tl_2_sub),
                        badge = stringResource(R.string.showcase_s13_tl_2_badge),
                        tone = GlueckBadgeTone.Neutral,
                        active = false,
                        showTopLine = true,
                        showBottomLine = true,
                    )
                    ShowcaseTimelineItem(
                        time = "18:40",
                        title = stringResource(R.string.showcase_s13_tl_3_title),
                        subtitle = stringResource(R.string.showcase_s13_tl_3_sub),
                        badge = stringResource(R.string.showcase_s13_tl_3_badge),
                        tone = GlueckBadgeTone.Neutral,
                        active = false,
                        showTopLine = true,
                        showBottomLine = false,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = if (isDark) Color(0xFF182D2F) else Color(0xFFEAF8F5),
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
                )
                Text(
                    text = stringResource(R.string.showcase_s13_edit),
                    style = MaterialTheme.typography.labelLarge,
                    color = extended.textMuted,
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                GlueckCard(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 120.dp),
                    border = null,
                    onClick = {},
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
                        text = "Minh Anh",
                        style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                        color = MaterialTheme.colorScheme.onSurface,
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
                        .heightIn(min = 120.dp),
                    border = null,
                    onClick = {},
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
                        text = stringResource(R.string.showcase_s13_profile_2_name),
                        style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.showcase_s13_profile_2_sub),
                        style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                        color = extended.textMuted,
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Bottom upcoming banner (104dp height, neutral left -> teal & warm right glow)
            val bannerShape = RoundedCornerShape(26.dp)
            Surface(
                shape = bannerShape,
                color = Color.Transparent,
                border = null,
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
            Spacer(modifier = Modifier.height(innerPadding.calculateBottomPadding() + spacing.md))
            Box(modifier = Modifier.height(1.dp).testTag("scroll_bottom_anchor"))
        }
    }
}

@Composable
private fun ShowcaseS13HeroHeader(
    isDark: Boolean,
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
                    text = stringResource(R.string.showcase_s13_hero_title),
                    style = MaterialTheme.typography.titleMedium.copy(
                        letterSpacing = (-0.37).sp,
                        lineHeight = 20.sp,
                    ),
                    color = extended.onHeroGradient,
                )
                Text(
                    text = stringResource(R.string.showcase_s13_hero_sub),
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
private fun ShowcaseS13HeroProgressBar(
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
private fun ShowcaseCareFeatureCard(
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
    modifier: Modifier = Modifier,
) {
    val extended = GlueckTheme.colors
    GlueckCard(
        modifier = modifier.heightIn(min = 140.dp),
        contentPadding = if (isEasyMode) PaddingValues(horizontal = 14.dp, vertical = 10.dp) else PaddingValues(14.dp),
        border = null,
        onClick = {},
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
                    textStyle = GlueckTextStyles.badge11Bold.copy(letterSpacing = badgeLetterSpacingSp.sp).scaledForEasyMode(),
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
                    textStyle = GlueckTextStyles.badge11Bold.copy(letterSpacing = badgeLetterSpacingSp.sp).scaledForEasyMode(),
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
private fun ShowcaseTimelineItem(
    time: String,
    title: String,
    subtitle: String,
    badge: String,
    tone: GlueckBadgeTone,
    active: Boolean,
    showTopLine: Boolean,
    showBottomLine: Boolean,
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

@Composable
fun ShowcaseS04MedicationSchedule(
    modifier: Modifier = Modifier,
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            GlueckBottomBar(
                items = showcaseNavItems(),
                selectedId = AppRoute.Medication.route,
                onSelect = {},
                showLabels = false,
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .glueckPageBackground(showBottomGlow = true)
                .statusBarsPadding()
                .padding(
                    start = spacing.screenPadding,
                    end = spacing.screenPadding,
                    top = 11.dp,
                ),
        ) {
            // Top utility row -> y=52..96
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlueckCircleIconButton(
                    iconRes = R.drawable.ic_search,
                    contentDescription = null,
                    bordered = false,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlueckCircleIconButton(
                        iconRes = R.drawable.ic_bell,
                        contentDescription = null,
                        bordered = false,
                        showDot = true,
                    )
                    GlueckAvatar(
                        initials = "MA",
                        avatarRes = R.drawable.avatar_minh_anh,
                        sizeDp = 44.dp,
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = stringResource(R.string.showcase_s04_title),
                style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )

            Spacer(modifier = Modifier.height(12.dp))

            GlueckSegmentedTabs(
                options = listOf(
                    stringResource(R.string.showcase_s04_tab_today),
                    stringResource(R.string.showcase_s04_tab_past),
                    stringResource(R.string.showcase_s04_tab_upcoming),
                ),
                selectedIndex = selectedTab,
                onSelect = { selectedTab = it },
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Overview card -> y=236..570 (borderless)
            GlueckCard(
                modifier = Modifier.heightIn(min = 334.dp),
                shape = RoundedCornerShape(26.dp),
                contentPadding = PaddingValues(20.dp),
                border = null,
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = 12.dp, height = 24.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(extended.sectionAccentOverview),
                            )
                            Text(
                                text = stringResource(R.string.showcase_s04_overview),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        ShowcaseFilterPill(text = stringResource(R.string.showcase_s04_month))
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = extended.raisedSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 160.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(6.dp),
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                        ) {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.surface,
                                shadowElevation = 1.dp,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 148.dp),
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.showcase_s04_confirmed),
                                        style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                                        color = extended.textMuted,
                                    )
                                    Text(
                                        text = "14",
                                        style = GlueckTextStyles.stat34Medium.scaledForEasyMode(),
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    GlueckStatusBadge(text = "↑ 8%", tone = GlueckBadgeTone.Teal)
                                    Text(
                                        text = stringResource(R.string.showcase_s04_vs_last_week),
                                        style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                                        color = extended.textMuted,
                                    )
                                }
                            }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 148.dp)
                                    .padding(horizontal = 14.dp, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.showcase_s04_remaining),
                                    style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                                    color = extended.textMuted,
                                )
                                Text(
                                    text = "3",
                                    style = GlueckTextStyles.stat34Medium.copy(letterSpacing = (-1.57).sp).scaledForEasyMode(),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                GlueckStatusBadge(text = "↓ 5%", tone = GlueckBadgeTone.Teal)
                                Text(
                                    text = stringResource(R.string.showcase_s04_vs_last_week),
                                    style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                                    color = extended.textMuted,
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.showcase_s04_weekly_progress),
                                style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.showcase_s04_weekly_sub),
                                style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                                color = extended.textMuted,
                            )
                        }
                        Box(
                            contentAlignment = Alignment.TopCenter,
                            modifier = Modifier.height(spacing.minTouchTarget),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, extended.cardBorder),
                                onClick = {},
                                modifier = Modifier.size(width = 77.dp, height = 38.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = stringResource(R.string.showcase_s04_details),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // 3-segment progress bar matching Figma flat inner joints and rounded outer caps
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(0.57f)
                                .height(10.dp)
                                .clip(RoundedCornerShape(topStart = 5.dp, bottomStart = 5.dp))
                                .background(if (isDark) Color(0xFFF5F5F7) else Color(0xFF006B6D)),
                        )
                        Box(
                            modifier = Modifier
                                .weight(0.31f)
                                .height(10.dp)
                                .background(Color(0xFF8BE2E3)),
                        )
                        Box(
                            modifier = Modifier
                                .weight(0.12f)
                                .height(10.dp)
                                .clip(RoundedCornerShape(topEnd = 5.dp, bottomEnd = 5.dp))
                                .background(if (isDark) Color(0xFF183435) else Color(0xFFCAF0E9)),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Next up card -> y=586..904 (borderless)
            GlueckCard(
                modifier = Modifier.heightIn(min = 318.dp),
                shape = RoundedCornerShape(26.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 16.dp),
                border = null,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = 12.dp, height = 24.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(extended.sectionAccentNext),
                            )
                            Text(
                                text = stringResource(R.string.showcase_s04_next_up),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        Text(
                            text = stringResource(R.string.showcase_s04_next_count),
                            style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                            color = extended.textMuted,
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    ShowcaseMedDoseRow(
                        name = stringResource(R.string.showcase_s04_dose_a),
                        subtitle = stringResource(R.string.showcase_s04_next_1_sub),
                        time = "19:30",
                        status = stringResource(R.string.showcase_s04_due_soon),
                        tone = GlueckBadgeTone.Teal,
                        highlightedIcon = true,
                        highlightedRow = false,
                    )
                    ShowcaseMedDoseRow(
                        name = stringResource(R.string.showcase_s04_dose_b),
                        subtitle = stringResource(R.string.showcase_s04_next_2_sub),
                        time = "20:00",
                        status = stringResource(R.string.showcase_s04_waiting),
                        tone = GlueckBadgeTone.Teal,
                        highlightedIcon = true,
                        highlightedRow = true,
                    )
                    ShowcaseMedDoseRow(
                        name = stringResource(R.string.showcase_s04_dose_c),
                        subtitle = stringResource(R.string.showcase_s04_next_3_sub),
                        time = "21:00",
                        status = stringResource(R.string.showcase_s04_scheduled),
                        tone = GlueckBadgeTone.Neutral,
                        highlightedIcon = false,
                        highlightedRow = false,
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Past doses card -> y=920..1312 (borderless)
            GlueckCard(
                modifier = Modifier.heightIn(min = 392.dp),
                shape = RoundedCornerShape(26.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 16.dp),
                border = null,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = 12.dp, height = 24.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(extended.sectionAccentPast),
                            )
                            Text(
                                text = stringResource(R.string.showcase_s04_tab_past),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        ShowcaseFilterPill(
                            text = stringResource(R.string.showcase_s04_filter_all),
                            minWidthDp = 98.dp,
                        )
                    }

                    ShowcaseMedDoseRow(
                        name = stringResource(R.string.showcase_s04_dose_a),
                        subtitle = stringResource(R.string.showcase_s04_dose_1_sub),
                        time = "08:00",
                        status = stringResource(R.string.showcase_s04_action_taken),
                        tone = GlueckBadgeTone.Teal,
                        highlightedIcon = false,
                        highlightedRow = false,
                    )
                    ShowcaseMedDoseRow(
                        name = stringResource(R.string.showcase_s04_dose_b),
                        subtitle = stringResource(R.string.showcase_s04_dose_2_sub),
                        time = "12:00",
                        status = stringResource(R.string.showcase_s04_action_taken),
                        tone = GlueckBadgeTone.Teal,
                        highlightedIcon = false,
                        highlightedRow = false,
                    )
                    ShowcaseMedDoseRow(
                        name = stringResource(R.string.showcase_s04_dose_c),
                        subtitle = stringResource(R.string.showcase_s04_dose_3_sub),
                        time = "20:00",
                        status = stringResource(R.string.showcase_s04_skipped),
                        tone = GlueckBadgeTone.Danger,
                        highlightedIcon = false,
                        highlightedRow = false,
                    )

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp)
                            .heightIn(min = spacing.minTouchTarget),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, extended.cardBorder),
                            onClick = {},
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = stringResource(R.string.showcase_s04_view_full),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(innerPadding.calculateBottomPadding() + spacing.md))
            Box(modifier = Modifier.height(1.dp).testTag("scroll_bottom_anchor"))
        }
    }
}

@Composable
private fun ShowcaseFilterPill(
    text: String,
    minWidthDp: Dp = 110.dp,
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extended.cardBorder),
        modifier = Modifier
            .widthIn(min = minWidthDp)
            .height(36.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = spacing.md, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.xs, Alignment.CenterHorizontally),
        ) {
            Text(
                text = text,
                style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Icon(
                painter = painterResource(R.drawable.ic_chevron_down),
                contentDescription = null,
                tint = extended.textSecondary,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@Composable
private fun ShowcaseMedDoseRow(
    name: String,
    subtitle: String,
    time: String,
    status: String,
    tone: GlueckBadgeTone,
    highlightedIcon: Boolean,
    highlightedRow: Boolean,
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 80.dp)
            .then(
                if (highlightedRow) {
                    Modifier
                        .clip(MaterialTheme.shapes.small)
                        .background(extended.raisedSurface)
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (highlightedIcon) {
            GlueckTealIconBox(
                iconRes = R.drawable.ic_nav_meds,
                sizeDp = 60,
                iconSizeDp = 24,
                cornerRadiusDp = 18.dp,
                useDoseMesh = true,
            )
        } else {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = extended.raisedSurface,
                border = null,
                modifier = Modifier.size(60.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_nav_meds),
                        contentDescription = null,
                        tint = extended.textMuted,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = name,
                style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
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
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = time,
                style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                color = MaterialTheme.colorScheme.onSurface,
            )
            GlueckStatusBadge(
                text = status,
                tone = tone,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                shape = RoundedCornerShape(8.dp),
            )
        }
    }
}

@Composable
fun ShowcaseS07HealthLogForm(
    modifier: Modifier = Modifier,
    usePhotoAvatar: Boolean = true,
    onSave: () -> Unit = {},
    onBack: () -> Unit = {},
    onHistory: () -> Unit = {},
    onSaveValues: (systolic: Int, diastolic: Int, date: String, timeSlot: Int) -> Unit = { _, _, _, _ -> },
    saveEnabled: Boolean = true,
    errorMessage: String? = null,
    metricActions: List<Pair<String, () -> Unit>> = emptyList(),
    profileName: String? = null,
    initialDateText: String = "18/12",
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors
    val defaultMetric = stringResource(R.string.showcase_s07_metric_bp)
    var choosingMetric by rememberSaveable { mutableStateOf(false) }
    var metric by rememberSaveable(defaultMetric) { mutableStateOf(defaultMetric) }
    var systolic by rememberSaveable { mutableStateOf("120 mmHg") }
    var diastolic by rememberSaveable { mutableStateOf("80 mmHg") }
    var dateText by rememberSaveable(initialDateText) { mutableStateOf(initialDateText) }
    var timeSlot by rememberSaveable { mutableIntStateOf(0) }
    var saveFeedbackCount by rememberSaveable { mutableIntStateOf(0) }
    var inputError by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .glueckPageBackground(showBottomGlow = true)
            .statusBarsPadding()
            .imePadding(),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = spacing.screenPadding, end = spacing.screenPadding, top = 11.dp, bottom = spacing.md),
        ) {
            // Top bar -> y=52..96
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlueckCircleIconButton(
                    iconRes = R.drawable.ic_chevron_left,
                    contentDescription = null,
                    sizeDp = 48.dp,
                    bordered = false,
                    onClick = onBack,
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.heightIn(min = spacing.minTouchTarget),
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = null,
                        onClick = onHistory,
                        modifier = Modifier.size(width = 132.dp, height = 40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = stringResource(R.string.showcase_s07_history),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Title -> y=112..152
            Text(
                text = stringResource(R.string.showcase_s07_title),
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onBackground,
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Avatar row -> y=166..240
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                Box(modifier = Modifier.size(width = 76.dp, height = 74.dp)) {
                    GlueckAvatar(
                        initials = "MA",
                        avatarRes = if (usePhotoAvatar && metricActions.isEmpty()) R.drawable.avatar_minh_anh else null,
                        sizeDp = 72.dp,
                    )
                    Surface(
                        shape = CircleShape,
                        color = extended.inverseCta,
                        border = BorderStroke(2.dp, MaterialTheme.colorScheme.background),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(32.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.ic_camera),
                                contentDescription = null,
                                tint = extended.onInverseCta,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
                Column {
                    Text(
                        text = profileName ?: if (metricActions.isEmpty()) "Nguyễn Minh Anh" else stringResource(R.string.g3_profile_current),
                        style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = stringResource(R.string.showcase_s07_profile_sub),
                        style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                        color = extended.textMuted,
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Keep the four fields on the Figma cadence and give the segmented selector its own gap.
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (metricActions.isEmpty()) {
                    GlueckLabeledInputBox(
                        value = metric,
                        onValueChange = { metric = it },
                        label = stringResource(R.string.showcase_s07_metric_label),
                        pillShape = true,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(stringResource(R.string.showcase_s07_metric_label), style = MaterialTheme.typography.labelLarge)
                        Box {
                            Surface(onClick = { choosingMetric = true }, modifier = Modifier.fillMaxWidth(),
                                shape = CircleShape, color = MaterialTheme.colorScheme.surface) {
                                Row(Modifier.heightIn(min = 52.dp).padding(horizontal = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(defaultMetric, style = MaterialTheme.typography.bodyLarge)
                                    Icon(painterResource(R.drawable.ic_chevron_right), null, Modifier.size(18.dp))
                                }
                            }
                            androidx.compose.material3.DropdownMenu(choosingMetric, { choosingMetric = false }) {
                                androidx.compose.material3.DropdownMenuItem(
                                    { Text(defaultMetric) }, { choosingMetric = false },
                                )
                                metricActions.forEach { (title, action) ->
                                    androidx.compose.material3.DropdownMenuItem({ Text(title) }, {
                                        choosingMetric = false
                                        action()
                                    })
                                }
                            }
                        }
                    }
                }

                GlueckLabeledInputBox(
                    value = systolic,
                    onValueChange = { systolic = it },
                    label = stringResource(R.string.showcase_s07_systolic_label),
                    leadingPillText = "HA",
                    pillShape = true,
                    inputTestTag = "s07_systolic_input",
                    trailingBadge = {
                        GlueckStatusBadge(
                            text = stringResource(R.string.showcase_s07_entered),
                            tone = GlueckBadgeTone.Success,
                            bordered = false,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        )
                    },
                )

                GlueckLabeledInputBox(
                    value = diastolic,
                    onValueChange = { diastolic = it },
                    label = stringResource(R.string.showcase_s07_diastolic_label),
                    pillShape = true,
                )

                GlueckLabeledInputBox(
                    value = dateText,
                    onValueChange = { dateText = it },
                    label = stringResource(R.string.showcase_s07_date_label),
                    pillShape = true,
                )

                Column(
                    modifier = Modifier.padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = stringResource(R.string.showcase_s07_time_of_day),
                        style = GlueckTextStyles.label13Medium.scaledForEasyMode(),
                        color = extended.textSecondary,
                    )
                    GlueckSegmentedTabs(
                        options = listOf(
                            stringResource(R.string.showcase_s07_morning),
                            stringResource(R.string.showcase_s07_noon),
                            stringResource(R.string.showcase_s07_evening),
                        ),
                        selectedIndex = timeSlot,
                        onSelect = { timeSlot = it },
                        compactLabelSize = true,
                    )
                }
                if (inputError || errorMessage != null) {
                    Text(
                        text = errorMessage ?: stringResource(R.string.showcase_s07_invalid_bp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        // Bottom CTA pinned to safe bottom area (y=831..885, 123dp below Thời điểm)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = spacing.screenPadding, end = spacing.screenPadding, top = spacing.sm, bottom = 30.dp),
        ) {
            Button(
                onClick = {
                    val systolicValue = systolic.filter(Char::isDigit).toIntOrNull()
                    val diastolicValue = diastolic.filter(Char::isDigit).toIntOrNull()
                    if (systolicValue == null || diastolicValue == null || systolicValue !in 40..250 || diastolicValue !in 20..150) {
                        inputError = true
                    } else {
                        inputError = false
                        saveFeedbackCount++
                        onSave()
                        onSaveValues(systolicValue, diastolicValue, dateText, timeSlot)
                    }
                },
                enabled = saveEnabled,
                shape = RoundedCornerShape(999.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = extended.saveCtaSurface,
                    contentColor = extended.onSaveCta,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp),
            ) {
                Text(
                    text = stringResource(R.string.showcase_s07_action_save),
                    style = MaterialTheme.typography.titleMedium.copy(letterSpacing = (-0.33).sp),
                    color = extended.onSaveCta,
                )
            }
        }
    }
}

/**
 * S01 · Hồ sơ sức khỏe matching Figma 2062:215 (Light) / 2062:428 (Dark).
 */
@Composable
fun ShowcaseS01HealthProfileSample(
    modifier: Modifier = Modifier,
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    var selectedSection by rememberSaveable { mutableIntStateOf(0) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            GlueckBottomBar(
                items = showcaseNavItems(),
                selectedId = AppRoute.ProfilesComms.route,
                onSelect = {},
                showLabels = false,
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .glueckPageBackground(showBottomGlow = true)
                .statusBarsPadding()
                .padding(
                    start = spacing.screenPadding,
                    end = spacing.screenPadding,
                    top = 11.dp,
                ),
        ) {
            // Top bar -> y=52..96
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlueckCircleIconButton(
                    iconRes = R.drawable.ic_bell,
                    contentDescription = null,
                    bordered = false,
                )
                Spacer(modifier = Modifier.width(spacing.sm))
                GlueckCircleIconButton(
                    iconRes = R.drawable.ic_sliders_horizontal,
                    contentDescription = null,
                    bordered = false,
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Profile Hero + overlapping 100dp Avatar -> y=112..308
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(196.dp),
            ) {
                val profileHeroShape = RoundedCornerShape(30.dp)
                Surface(
                    shape = profileHeroShape,
                    color = Color.Transparent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .clip(profileHeroShape)
                        .glueckProfileHeroMesh(cornerRadius = 30.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(spacing.lg),
                        contentAlignment = Alignment.TopEnd,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = extended.onHeroGradient.copy(alpha = 0.22f),
                            border = BorderStroke(1.dp, extended.onHeroGradient.copy(alpha = 0.3f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = spacing.md, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_crown),
                                    contentDescription = null,
                                    tint = extended.onHeroGradient,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = stringResource(R.string.showcase_s01_badge),
                                    style = MaterialTheme.typography.labelMedium.copy(letterSpacing = (-0.66).sp),
                                    color = extended.onHeroGradient,
                                )
                            }
                        }
                    }
                }
                GlueckAvatar(
                    initials = "MA",
                    avatarRes = R.drawable.avatar_minh_anh,
                    sizeDp = 100.dp,
                    borderWidth = 4.dp,
                    borderColor = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .padding(start = 18.dp)
                        .offset(y = 96.dp),
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Name & subtitle -> y=323..387
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Nguyễn Minh Anh",
                    style = MaterialTheme.typography.displaySmall.copy(letterSpacing = (-1.31).sp),
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.showcase_s01_sub),
                    style = MaterialTheme.typography.bodyLarge,
                    color = extended.textMuted,
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Compact tab row -> y=404..448
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf(
                    stringResource(R.string.showcase_s01_tab_overview),
                    stringResource(R.string.showcase_s01_tab_profile),
                    stringResource(R.string.showcase_s01_tab_docs),
                ).forEachIndexed { index, label ->
                    val isSelected = selectedSection == index
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.surface else Color.Transparent,
                        border = if (isSelected) BorderStroke(1.dp, extended.cardBorder) else null,
                        shadowElevation = if (isSelected) 1.dp else 0.dp,
                        onClick = { selectedSection = index },
                        modifier = Modifier.heightIn(min = 44.dp),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = spacing.sm),
                        ) {
                            Text(
                                text = label,
                                style = (if (isSelected) {
                                    GlueckTextStyles.title15SemiBold
                                } else {
                                    GlueckTextStyles.label15Medium
                                }).scaledForEasyMode(),
                                color = if (isSelected) MaterialTheme.colorScheme.onSurface else extended.textMuted,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 2 tinted stat tiles (WCAG AA compliant in both Light & Dark, borderless) -> y=464..588
            GlueckCard(
                modifier = Modifier.heightIn(min = 124.dp),
                contentPadding = PaddingValues(6.dp),
                border = null,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = extended.statTintPrimary,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 112.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(spacing.xs),
                        ) {
                            Text(
                                text = stringResource(R.string.showcase_s01_stat_doses),
                                style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                                color = if (isDark) Color(0xFFB4B4BB) else extended.textMuted,
                            )
                            Text(
                                text = "12",
                                style = GlueckTextStyles.stat30Medium.scaledForEasyMode(),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.showcase_s01_stat_doses_sub),
                                style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                                color = if (isDark) Color(0xFFB4B4BB) else extended.textMuted,
                            )
                        }
                    }
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = extended.statTintSecondary,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 112.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(spacing.xs),
                        ) {
                            Text(
                                text = stringResource(R.string.showcase_s01_stat_logs),
                                style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                                color = if (isDark) Color(0xFFB4B4BB) else extended.textMuted,
                            )
                            Text(
                                text = "10/12",
                                style = GlueckTextStyles.stat30Medium.copy(letterSpacing = (-0.77).sp).scaledForEasyMode(),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.showcase_s01_stat_logs_sub),
                                style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                                color = if (isDark) Color(0xFFB4B4BB) else extended.textMuted,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(13.dp))

            // Group 1: Hồ sơ (264dp height, borderless) -> y=604..868
            GlueckCard(
                modifier = Modifier.heightIn(min = 264.dp),
                shape = RoundedCornerShape(26.dp),
                contentPadding = PaddingValues(20.dp),
                border = null,
            ) {
                Column(verticalArrangement = Arrangement.Top) {
                    Text(
                        text = stringResource(R.string.showcase_s01_section_account),
                        style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                        color = extended.textMuted,
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    ShowcaseProfileMenuRow(
                        iconRes = R.drawable.ic_nav_profiles,
                        label = stringResource(R.string.showcase_s01_row_personal),
                        valueText = null,
                        iconBg = if (isDark) Color(0xFF172C2F) else Color(0xFFEAF8F5),
                        iconTint = if (isDark) Color(0xFF8BE2E3) else Color(0xFF006B6D),
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    ShowcaseProfileMenuRow(
                        iconRes = R.drawable.ic_vault_box,
                        label = stringResource(R.string.showcase_s01_row_doctors),
                        valueText = stringResource(R.string.showcase_s01_row_doctors_val),
                        iconBg = if (isDark) Color(0xFFF5F5F7) else Color(0xFF101828),
                        iconTint = if (isDark) Color(0xFF1C1C1E) else Color.White,
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    ShowcaseProfileMenuRow(
                        iconRes = R.drawable.ic_shield_outline,
                        label = stringResource(R.string.showcase_s01_row_offline),
                        valueText = stringResource(R.string.showcase_s01_row_offline_val),
                        iconBg = if (isDark) Color(0xFF1B332A) else Color(0xFFECFDF3),
                        iconTint = if (isDark) Color(0xFF75E0A7) else Color(0xFF067647),
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Group 2: Tùy chọn (264dp height, borderless) -> y=884..1148
            GlueckCard(
                modifier = Modifier.heightIn(min = 264.dp),
                shape = RoundedCornerShape(26.dp),
                contentPadding = PaddingValues(20.dp),
                border = null,
            ) {
                Column(verticalArrangement = Arrangement.Top) {
                    Text(
                        text = stringResource(R.string.showcase_s01_section_options),
                        style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                        color = extended.textMuted,
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    ShowcaseProfileMenuRow(
                        iconRes = R.drawable.ic_sliders_horizontal,
                        label = stringResource(R.string.showcase_s01_row_settings),
                        valueText = null,
                        iconBg = if (isDark) Color(0xFF172D2F) else Color(0xFFEAF8F5),
                        iconTint = if (isDark) Color(0xFF8BE2E3) else Color(0xFF006B6D),
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    ShowcaseProfileMenuRow(
                        iconRes = R.drawable.ic_globe,
                        label = stringResource(R.string.showcase_s01_row_language),
                        valueText = stringResource(R.string.showcase_s01_row_language_val),
                        iconBg = if (isDark) Color(0xFF3B2C1B) else Color(0xFFFEF6EE),
                        iconTint = Color(0xFFF79009),
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    ShowcaseProfileMenuRow(
                        iconRes = R.drawable.ic_help_circle,
                        label = stringResource(R.string.showcase_s01_row_help),
                        valueText = null,
                        iconBg = if (isDark) Color(0xFF1B3230) else Color(0xFFF0FDF9),
                        iconTint = if (isDark) Color(0xFF49C8C3) else Color(0xFF006B6D),
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Logout button (52dp pill, borderless) -> y=1164..1216
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surface,
                border = null,
                onClick = {},
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_logout),
                        contentDescription = null,
                        tint = extended.danger,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.showcase_s01_logout),
                        style = MaterialTheme.typography.titleMedium,
                        color = extended.danger,
                    )
                }
            }
            Spacer(modifier = Modifier.height(innerPadding.calculateBottomPadding() + spacing.md))
            Box(modifier = Modifier.height(1.dp).testTag("scroll_bottom_anchor"))
        }
    }
}

@Composable
private fun ShowcaseProfileMenuRow(
    @DrawableRes iconRes: Int,
    label: String,
    valueText: String?,
    iconBg: Color,
    iconTint: Color,
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Surface(
            shape = MaterialTheme.shapes.small,
            color = iconBg,
            modifier = Modifier.size(44.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Text(
            text = label,
            style = GlueckTextStyles.label15Medium.scaledForEasyMode(),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (valueText != null) {
            Text(
                text = valueText,
                style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                color = extended.textMuted,
            )
        }
        Icon(
            painter = painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            tint = extended.textMuted,
            modifier = Modifier.size(18.dp),
        )
    }
}

/**
 * S12 · Thẻ thông tin khẩn cấp matching Figma 2062:1389 (Light) / 2062:1500 (Dark).
 */
@Composable
fun ShowcaseS12EmergencyCard(
    modifier: Modifier = Modifier,
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    var allergiesShared by rememberSaveable { mutableStateOf(true) }
    var medsShared by rememberSaveable { mutableStateOf(true) }
    var minimalShare by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .glueckPageBackground(showBottomGlow = true)
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(start = spacing.screenPadding, end = spacing.screenPadding, top = 11.dp, bottom = spacing.screenPadding),
    ) {
        // Back button -> y=52..96
        GlueckCircleIconButton(
            iconRes = R.drawable.ic_chevron_left,
            contentDescription = null,
            sizeDp = 48.dp,
            bordered = false,
        )

        Spacer(modifier = Modifier.height(7.dp))

        // Title -> y=114..154
        Text(
            text = stringResource(R.string.showcase_s12_title),
            style = MaterialTheme.typography.displaySmall.copy(letterSpacing = (-0.88).sp),
            color = MaterialTheme.colorScheme.onBackground,
        )

        Spacer(modifier = Modifier.height(10.dp))

        // ICE Card matching Figma 2062:1519 (380x98, red/pink 1dp border, 64dp outer ring #FEE4E2 + 52dp red core) -> y=170..268
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, if (isDark) Color(0xFF7F413E) else Color(0xFFFECDCA)),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 98.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.cardPadding, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.lg),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFFEE4E2)),
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFD92D20)),
                    ) {
                        Text(
                            text = stringResource(R.string.showcase_s12_sos_label),
                            style = GlueckTextStyles.label14Bold.scaledForEasyMode(),
                            color = Color.White,
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(R.string.showcase_s12_sos_title),
                        style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.showcase_s12_sos_sub),
                        style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                        color = extended.textMuted,
                    )
                    Text(
                        text = stringResource(R.string.showcase_s12_ice_updated),
                        style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                        color = extended.textMuted,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(17.dp))

        Text(
            text = stringResource(R.string.showcase_s12_trusted_title),
            style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
            color = extended.textMuted,
            modifier = Modifier.padding(start = 4.dp),
        )

        Spacer(modifier = Modifier.height(16.dp))

        // Contact card -> y=320..468 (148dp, borderless)
        GlueckCard(
            modifier = Modifier.heightIn(min = 148.dp),
            shape = RoundedCornerShape(26.dp),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 18.dp),
            border = null,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.md),
                ) {
                    GlueckAvatar(
                        initials = "M",
                        avatarRes = R.drawable.avatar_me,
                        sizeDp = 44.dp,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.showcase_s12_contact_1_name),
                            style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.showcase_s12_contact_1_sub),
                            style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                            color = extended.textMuted,
                        )
                    }
                    Icon(
                        painter = painterResource(R.drawable.ic_chevron_right),
                        contentDescription = null,
                        tint = extended.textMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.md),
                ) {
                    GlueckAvatar(
                        initials = "HA",
                        avatarRes = R.drawable.avatar_ha,
                        sizeDp = 44.dp,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.showcase_s12_contact_2_name),
                            style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.showcase_s12_contact_2_sub),
                            style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                            color = extended.textMuted,
                        )
                    }
                    Text(
                        text = stringResource(R.string.showcase_s12_add_contact),
                        style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(17.dp))

        Text(
            text = stringResource(R.string.showcase_s12_medical_section),
            style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
            color = extended.textMuted,
            modifier = Modifier.padding(start = 4.dp),
        )

        Spacer(modifier = Modifier.height(16.dp))

        // Share card -> y=520..743 (223dp, borderless)
        GlueckCard(
            modifier = Modifier.heightIn(min = 223.dp),
            shape = RoundedCornerShape(26.dp),
            contentPadding = PaddingValues(start = 18.dp, end = 21.dp, top = 18.dp, bottom = 19.dp),
            border = null,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(21.dp)) {
                ShowcaseSafetyToggleRow(
                    iconRes = R.drawable.ic_shield_check,
                    iconBg = if (isDark) Color(0xFF172C2F) else Color(0xFFEAF8F5),
                    iconTint = if (isDark) Color(0xFF8BE2E3) else Color(0xFF006B6D),
                    title = stringResource(R.string.showcase_s12_row_1_title),
                    subtitle = stringResource(R.string.showcase_s12_row_1_sub),
                    checked = allergiesShared,
                    onCheckedChange = { allergiesShared = it },
                )
                ShowcaseSafetyToggleRow(
                    iconRes = R.drawable.ic_lock,
                    iconBg = if (isDark) Color(0xFF182D2F) else Color(0xFFEAF8F5),
                    iconTint = if (isDark) Color(0xFF8BE2E3) else Color(0xFF006B6D),
                    title = stringResource(R.string.showcase_s12_row_2_title),
                    subtitle = stringResource(R.string.showcase_s12_row_2_sub),
                    checked = medsShared,
                    onCheckedChange = { medsShared = it },
                )
                ShowcaseSafetyToggleRow(
                    iconRes = R.drawable.ic_nav_profiles,
                    iconBg = if (isDark) Color(0xFF392234) else Color(0xFFFDF2FA),
                    iconTint = if (isDark) Color(0xFFF472B6) else Color(0xFFDB2777),
                    title = stringResource(R.string.showcase_s12_row_3_title),
                    subtitle = stringResource(R.string.showcase_s12_row_3_sub),
                    checked = minimalShare,
                    onCheckedChange = { minimalShare = it },
                )
            }
        }
    }
}

@Composable
private fun ShowcaseSafetyToggleRow(
    @DrawableRes iconRes: Int,
    iconBg: Color,
    iconTint: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Surface(
            shape = MaterialTheme.shapes.small,
            color = iconBg,
            modifier = Modifier.size(44.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                color = extended.textMuted,
            )
        }
        GlueckSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

/**
 * Sample sub-state demonstrating Loopra (54 Personal info · Android) -> Glueck (S07)
 * missing-avatar initials fallback ("MA") when no profile photo is uploaded yet.
 */
@Composable
fun ShowcaseS07MissingAvatarSample(
    modifier: Modifier = Modifier,
) {
    ShowcaseS07HealthLogForm(
        modifier = modifier,
        usePhotoAvatar = false,
    )
}

@Preview(name = "S13 Light Normal", showBackground = true, device = FIGMA_PREVIEW_DEVICE)
@Composable
private fun PreviewS13LightNormal() {
    GlueckTheme(darkTheme = false, easyMode = false) { ShowcaseS13FamilyHome() }
}

@Preview(name = "S13 Dark Normal", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, device = FIGMA_PREVIEW_DEVICE)
@Composable
private fun PreviewS13DarkNormal() {
    GlueckTheme(darkTheme = true, easyMode = false) { ShowcaseS13FamilyHome() }
}

@Preview(name = "S13 Light EasyMode", showBackground = true, device = FIGMA_PREVIEW_DEVICE)
@Composable
private fun PreviewS13LightEasy() {
    GlueckTheme(darkTheme = false, easyMode = true) { ShowcaseS13FamilyHome() }
}

@Preview(name = "S13 Dark EasyMode", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, device = FIGMA_PREVIEW_DEVICE)
@Composable
private fun PreviewS13DarkEasy() {
    GlueckTheme(darkTheme = true, easyMode = true) { ShowcaseS13FamilyHome() }
}

@Preview(name = "S04 Light Normal", showBackground = true, device = FIGMA_PREVIEW_DEVICE)
@Composable
private fun PreviewS04LightNormal() {
    GlueckTheme(darkTheme = false, easyMode = false) { ShowcaseS04MedicationSchedule() }
}

@Preview(name = "S04 Dark Normal", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, device = FIGMA_PREVIEW_DEVICE)
@Composable
private fun PreviewS04DarkNormal() {
    GlueckTheme(darkTheme = true, easyMode = false) { ShowcaseS04MedicationSchedule() }
}

@Preview(name = "S04 Light EasyMode", showBackground = true, device = FIGMA_PREVIEW_DEVICE)
@Composable
private fun PreviewS04LightEasy() {
    GlueckTheme(darkTheme = false, easyMode = true) { ShowcaseS04MedicationSchedule() }
}

@Preview(name = "S04 Dark EasyMode", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, device = FIGMA_PREVIEW_DEVICE)
@Composable
private fun PreviewS04DarkEasy() {
    GlueckTheme(darkTheme = true, easyMode = true) { ShowcaseS04MedicationSchedule() }
}

@Preview(name = "S07 Light Normal", showBackground = true, device = FIGMA_PREVIEW_DEVICE)
@Composable
private fun PreviewS07LightNormal() {
    GlueckTheme(darkTheme = false, easyMode = false) { ShowcaseS07HealthLogForm() }
}

@Preview(name = "S07 Dark Normal", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, device = FIGMA_PREVIEW_DEVICE)
@Composable
private fun PreviewS07DarkNormal() {
    GlueckTheme(darkTheme = true, easyMode = false) { ShowcaseS07HealthLogForm() }
}

@Preview(name = "S07 Light EasyMode", showBackground = true, device = FIGMA_PREVIEW_DEVICE)
@Composable
private fun PreviewS07LightEasy() {
    GlueckTheme(darkTheme = false, easyMode = true) { ShowcaseS07HealthLogForm() }
}

@Preview(name = "S07 Dark EasyMode", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, device = FIGMA_PREVIEW_DEVICE)
@Composable
private fun PreviewS07DarkEasy() {
    GlueckTheme(darkTheme = true, easyMode = true) { ShowcaseS07HealthLogForm() }
}

@Preview(name = "S07 MissingAvatar Light", showBackground = true, device = FIGMA_PREVIEW_DEVICE)
@Composable
private fun PreviewS07MissingAvatarLight() {
    GlueckTheme(darkTheme = false, easyMode = false) { ShowcaseS07MissingAvatarSample() }
}

@Preview(name = "S07 MissingAvatar Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, device = FIGMA_PREVIEW_DEVICE)
@Composable
private fun PreviewS07MissingAvatarDark() {
    GlueckTheme(darkTheme = true, easyMode = false) { ShowcaseS07MissingAvatarSample() }
}

@Preview(name = "S01 Light Normal", showBackground = true, device = FIGMA_PREVIEW_DEVICE)
@Composable
private fun PreviewS01LightNormal() {
    GlueckTheme(darkTheme = false, easyMode = false) { ShowcaseS01HealthProfileSample() }
}

@Preview(name = "S01 Dark Normal", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, device = FIGMA_PREVIEW_DEVICE)
@Composable
private fun PreviewS01DarkNormal() {
    GlueckTheme(darkTheme = true, easyMode = false) { ShowcaseS01HealthProfileSample() }
}

@Preview(name = "S12 Light Normal", showBackground = true, device = FIGMA_PREVIEW_DEVICE)
@Composable
private fun PreviewS12LightNormal() {
    GlueckTheme(darkTheme = false, easyMode = false) { ShowcaseS12EmergencyCard() }
}

@Preview(name = "S12 Dark Normal", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, device = FIGMA_PREVIEW_DEVICE)
@Composable
private fun PreviewS12DarkNormal() {
    GlueckTheme(darkTheme = true, easyMode = false) { ShowcaseS12EmergencyCard() }
}
