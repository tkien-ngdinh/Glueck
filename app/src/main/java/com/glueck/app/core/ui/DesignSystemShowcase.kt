package com.glueck.app.core.ui

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.designsystem.GlueckWordmarkStyle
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
        modifier = modifier
            .fillMaxSize()
            .glueckPageBackground(),
        containerColor = Color.Transparent,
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
                .padding(
                    start = spacing.screenPadding,
                    end = spacing.screenPadding,
                    top = spacing.md,
                    bottom = innerPadding.calculateBottomPadding() + spacing.md,
                )
                .statusBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(spacing.lg),
        ) {
            // Top header: Glueck mark (44dp) + wordmark + bell / chat / photo avatar (44dp)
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
                        iconSizeDp = 24,
                        useMesh = true,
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
                        showDot = true,
                    )
                    GlueckCircleIconButton(
                        iconRes = R.drawable.ic_chat,
                        contentDescription = null,
                    )
                    GlueckAvatar(
                        initials = "MA",
                        avatarRes = R.drawable.avatar_minh_anh,
                        sizeDp = 44.dp,
                    )
                }
            }

            // Search + AI Ask pill (56dp container, 87x46 Ask button)
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, extended.cardBorder),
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
                        style = MaterialTheme.typography.bodyMedium,
                        color = extended.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color.Transparent,
                        border = BorderStroke(2.dp, extended.heroGlowTopRight.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .widthIn(min = 86.dp)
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

            // Hero gradient card (181dp target height, 42sp countdown)
            Surface(
                shape = MaterialTheme.shapes.large,
                color = Color.Transparent,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 181.dp)
                    .clip(MaterialTheme.shapes.large)
                    .glueckHeroMesh(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = spacing.cardPadding, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f),
                        ) {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = extended.onHeroGradient.copy(alpha = 0.18f),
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
                                    style = MaterialTheme.typography.titleMedium,
                                    color = extended.onHeroGradient,
                                )
                                Text(
                                    text = stringResource(R.string.showcase_s13_hero_sub),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extended.onHeroGradient.copy(alpha = 0.85f),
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
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                text = stringResource(R.string.showcase_s13_hero_starts_in),
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.onHeroGradient.copy(alpha = 0.85f),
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
                                style = MaterialTheme.typography.titleSmall,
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

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        repeat(4) { idx ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(4.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (idx < 2) {
                                            if (isDark) extended.heroBadgeText else extended.onHeroGradient
                                        } else {
                                            extended.onHeroGradient.copy(alpha = 0.35f)
                                        },
                                    ),
                            )
                        }
                    }
                }
            }

            // Care section
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.showcase_s13_care_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.showcase_s13_see_all),
                    style = MaterialTheme.typography.labelLarge,
                    color = extended.textMuted,
                )
            }

            val isEasyMode = MaterialTheme.typography.titleMedium.fontSize.value >= 18f
            val largeCardIconSize = if (isEasyMode) 54 else 70
            val largeCardMedsIconSize = if (isEasyMode) 54 else 72
            val smallTileIconSize = if (isEasyMode) 46 else 52

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                GlueckCard(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .heightIn(min = 140.dp),
                    onClick = {},
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top,
                    ) {
                        GlueckStatusBadge(
                            text = stringResource(R.string.showcase_s13_badge_profile),
                            tone = GlueckBadgeTone.Success,
                        )
                        GlueckTealIconBox(
                            iconRes = R.drawable.ic_family_users,
                            sizeDp = largeCardIconSize,
                            iconSizeDp = if (isEasyMode) 26 else 34,
                        )
                    }
                    Spacer(modifier = Modifier.height(spacing.sm))
                    Text(
                        text = stringResource(R.string.showcase_s13_card_family),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.showcase_s13_card_family_sub),
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.textMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                GlueckCard(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .heightIn(min = 140.dp),
                    onClick = {},
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top,
                    ) {
                        GlueckStatusBadge(
                            text = stringResource(R.string.showcase_s13_badge_today),
                            tone = GlueckBadgeTone.Warning,
                        )
                        GlueckTealIconBox(
                            iconRes = R.drawable.ic_nav_meds,
                            sizeDp = largeCardMedsIconSize,
                            iconSizeDp = if (isEasyMode) 26 else 34,
                        )
                    }
                    Spacer(modifier = Modifier.height(spacing.sm))
                    Text(
                        text = stringResource(R.string.showcase_s13_card_meds),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.showcase_s13_card_meds_sub),
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.textMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                listOf(
                    R.drawable.ic_nav_care to R.string.showcase_s13_tile_handoff,
                    R.drawable.ic_nav_tracking to R.string.showcase_s13_tile_log,
                    R.drawable.ic_calendar to R.string.showcase_s13_tile_visits,
                ).forEach { (iconRes, labelRes) ->
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, extended.cardBorder),
                        shadowElevation = 2.dp,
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
                                    vertical = if (isEasyMode) 14.dp else spacing.cardPadding,
                                ),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(spacing.sm, Alignment.CenterVertically),
                        ) {
                            GlueckTealIconBox(
                                iconRes = iconRes,
                                sizeDp = smallTileIconSize,
                                iconSizeDp = if (isEasyMode) 22 else 24,
                            )
                            Text(
                                text = stringResource(labelRes),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            // Today timeline
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.showcase_s13_today_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.showcase_s13_view_schedule),
                    style = MaterialTheme.typography.labelLarge,
                    color = extended.textMuted,
                )
            }

            GlueckCard {
                Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                    ShowcaseTimelineItem(
                        time = "15:18",
                        title = stringResource(R.string.showcase_s13_tl_1_title),
                        subtitle = stringResource(R.string.showcase_s13_tl_1_sub),
                        badge = stringResource(R.string.showcase_s13_tl_1_badge),
                        tone = GlueckBadgeTone.Success,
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
                    Spacer(modifier = Modifier.height(spacing.sm))
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = extended.brandSoft,
                        modifier = Modifier.fillMaxWidth(),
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
                                style = MaterialTheme.typography.labelMedium,
                                color = extended.onBrandSoft,
                            )
                        }
                    }
                }
            }

            // Family profiles
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.showcase_s13_profiles_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.showcase_s13_edit),
                    style = MaterialTheme.typography.labelLarge,
                    color = extended.textMuted,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                GlueckCard(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 120.dp),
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
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.showcase_s13_profile_1_sub),
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.textMuted,
                    )
                }
                GlueckCard(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 120.dp),
                    onClick = {},
                ) {
                    Surface(
                        shape = CircleShape,
                        color = extended.dangerContainer,
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.ic_heart_outline),
                                contentDescription = null,
                                tint = extended.onDangerContainer,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(spacing.sm))
                    Text(
                        text = stringResource(R.string.showcase_s13_profile_2_name),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.showcase_s13_profile_2_sub),
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.textMuted,
                    )
                }
            }

            // Bottom upcoming banner (104dp height, subtle gradient surface, 56dp icon box)
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = Color.Transparent,
                border = BorderStroke(1.dp, extended.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 104.dp)
                    .clip(MaterialTheme.shapes.medium)
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.surface,
                                extended.statTintPrimary,
                                extended.bannerWarmTint,
                            ),
                        ),
                    ),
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
                            tone = GlueckBadgeTone.Success,
                        )
                        Text(
                            text = stringResource(R.string.showcase_s13_upcoming_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, extended.cardBorder),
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
            .height(IntrinsicSize.Min)
            .background(
                color = if (active) extended.raisedSurface else Color.Transparent,
                shape = MaterialTheme.shapes.small,
            )
            .padding(horizontal = spacing.xs, vertical = spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        Text(
            text = time,
            style = MaterialTheme.typography.labelLarge,
            color = if (active) MaterialTheme.colorScheme.onSurface else extended.textMuted,
            modifier = Modifier.width(46.dp),
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxHeight(),
        ) {
            Box(
                modifier = Modifier
                    .width(2.dp)
                    .weight(1f)
                    .background(if (showTopLine) extended.borderStrong else Color.Transparent),
            )
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .then(
                        if (active) {
                            Modifier.background(MaterialTheme.colorScheme.primary)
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
                .padding(vertical = spacing.xs),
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
                style = MaterialTheme.typography.bodySmall,
                color = extended.textMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        GlueckStatusBadge(text = badge, tone = tone)
    }
}

@Composable
fun ShowcaseS04MedicationSchedule(
    modifier: Modifier = Modifier,
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .glueckPageBackground(),
        containerColor = Color.Transparent,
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
                .padding(
                    start = spacing.screenPadding,
                    end = spacing.screenPadding,
                    top = spacing.md,
                    bottom = innerPadding.calculateBottomPadding() + spacing.md,
                )
                .statusBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            // Top utility row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlueckCircleIconButton(iconRes = R.drawable.ic_search, contentDescription = null)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlueckCircleIconButton(
                        iconRes = R.drawable.ic_bell,
                        contentDescription = null,
                        showDot = true,
                    )
                    GlueckAvatar(
                        initials = "MA",
                        avatarRes = R.drawable.avatar_minh_anh,
                        sizeDp = 44.dp,
                    )
                }
            }

            Text(
                text = stringResource(R.string.showcase_s04_title),
                style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )

            GlueckSegmentedTabs(
                options = listOf(
                    stringResource(R.string.showcase_s04_tab_today),
                    stringResource(R.string.showcase_s04_tab_past),
                    stringResource(R.string.showcase_s04_tab_upcoming),
                ),
                selectedIndex = selectedTab,
                onSelect = { selectedTab = it },
            )

            // Overview card
            GlueckCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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

                    // Shared container with elevated left sub-card + flat right metric
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = extended.raisedSurface,
                        modifier = Modifier.fillMaxWidth(),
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
                                modifier = Modifier.weight(1f),
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = spacing.md, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = stringResource(R.string.showcase_s04_confirmed),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = extended.textMuted,
                                    )
                                    Text(
                                        text = "14",
                                        style = MaterialTheme.typography.displayMedium.copy(
                                            fontWeight = FontWeight.Medium,
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    GlueckStatusBadge(text = "↑ 8%", tone = GlueckBadgeTone.Success)
                                    Text(
                                        text = stringResource(R.string.showcase_s04_vs_last_week),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = extended.textMuted,
                                    )
                                }
                            }
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = spacing.md, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.showcase_s04_remaining),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extended.textMuted,
                                )
                                Text(
                                    text = "3",
                                    style = MaterialTheme.typography.displayMedium.copy(
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                GlueckStatusBadge(text = "↓ 5%", tone = GlueckBadgeTone.Success)
                                Text(
                                    text = stringResource(R.string.showcase_s04_vs_last_week),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = extended.textMuted,
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.showcase_s04_weekly_progress),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.showcase_s04_weekly_sub),
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.textMuted,
                            )
                        }
                        GlueckButton(
                            text = stringResource(R.string.showcase_s04_details),
                            onClick = {},
                            variant = GlueckButtonVariant.Secondary,
                            shape = RoundedCornerShape(999.dp),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(0.57f)
                                .height(10.dp)
                                .clip(CircleShape)
                                .background(extended.progressPrimary),
                        )
                        Box(
                            modifier = Modifier
                                .weight(0.31f)
                                .height(10.dp)
                                .clip(CircleShape)
                                .background(extended.progressSecondary),
                        )
                        Box(
                            modifier = Modifier
                                .weight(0.12f)
                                .height(10.dp)
                                .clip(CircleShape)
                                .background(extended.brandSoft),
                        )
                    }
                }
            }

            // Next up card
            GlueckCard {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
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
                            style = MaterialTheme.typography.bodySmall,
                            color = extended.textMuted,
                        )
                    }

                    ShowcaseMedDoseRow(
                        name = stringResource(R.string.showcase_s04_dose_a),
                        subtitle = stringResource(R.string.showcase_s04_next_1_sub),
                        time = "19:30",
                        status = stringResource(R.string.showcase_s04_due_soon),
                        tone = GlueckBadgeTone.Success,
                        highlightedIcon = true,
                        highlightedRow = false,
                    )
                    ShowcaseMedDoseRow(
                        name = stringResource(R.string.showcase_s04_dose_b),
                        subtitle = stringResource(R.string.showcase_s04_next_2_sub),
                        time = "20:00",
                        status = stringResource(R.string.showcase_s04_waiting),
                        tone = GlueckBadgeTone.Success,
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

            // Past doses card (3 items: 08:00, 12:00, 20:00)
            GlueckCard {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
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
                                    .background(extended.sectionAccentPast),
                            )
                            Text(
                                text = stringResource(R.string.showcase_s04_tab_past),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        ShowcaseFilterPill(text = stringResource(R.string.showcase_s04_filter_all))
                    }

                    ShowcaseMedDoseRow(
                        name = stringResource(R.string.showcase_s04_dose_a),
                        subtitle = stringResource(R.string.showcase_s04_dose_1_sub),
                        time = "08:00",
                        status = stringResource(R.string.showcase_s04_action_taken),
                        tone = GlueckBadgeTone.Success,
                        highlightedIcon = false,
                        highlightedRow = false,
                    )
                    ShowcaseMedDoseRow(
                        name = stringResource(R.string.showcase_s04_dose_b),
                        subtitle = stringResource(R.string.showcase_s04_dose_2_sub),
                        time = "12:00",
                        status = stringResource(R.string.showcase_s04_action_taken),
                        tone = GlueckBadgeTone.Success,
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

                    GlueckButton(
                        text = stringResource(R.string.showcase_s04_view_full),
                        onClick = {},
                        variant = GlueckButtonVariant.Secondary,
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun ShowcaseFilterPill(
    text: String,
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, extended.cardBorder),
        modifier = Modifier
            .widthIn(min = 110.dp)
            .height(36.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = spacing.md, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.xs, Alignment.CenterHorizontally),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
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
            .then(
                if (highlightedRow) {
                    Modifier
                        .clip(MaterialTheme.shapes.small)
                        .background(extended.raisedSurface)
                } else {
                    Modifier
                },
            )
            .padding(horizontal = spacing.sm, vertical = spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (highlightedIcon) {
            GlueckTealIconBox(iconRes = R.drawable.ic_nav_meds, sizeDp = 60, iconSizeDp = 24)
        } else {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = extended.raisedSurface,
                border = BorderStroke(1.dp, extended.cardBorder),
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
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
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
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            GlueckStatusBadge(text = status, tone = tone)
        }
    }
}

@Composable
fun ShowcaseS07HealthLogForm(
    modifier: Modifier = Modifier,
    usePhotoAvatar: Boolean = true,
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors
    val defaultMetric = stringResource(R.string.showcase_s07_metric_bp)
    var metric by rememberSaveable(defaultMetric) { mutableStateOf(defaultMetric) }
    var systolic by rememberSaveable { mutableStateOf("120 mmHg") }
    var diastolic by rememberSaveable { mutableStateOf("80 mmHg") }
    var dateText by rememberSaveable { mutableStateOf("18/12") }
    var timeSlot by rememberSaveable { mutableIntStateOf(0) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .glueckPageBackground()
            .statusBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.screenPadding, vertical = spacing.md),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlueckCircleIconButton(
                    iconRes = R.drawable.ic_chevron_left,
                    contentDescription = null,
                )
                GlueckButton(
                    text = stringResource(R.string.showcase_s07_history),
                    onClick = {},
                    variant = GlueckButtonVariant.Secondary,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .widthIn(min = 132.dp)
                        .heightIn(min = 40.dp),
                )
            }

            Text(
                text = stringResource(R.string.showcase_s07_title),
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onBackground,
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                Box(modifier = Modifier.size(76.dp)) {
                    GlueckAvatar(
                        initials = "MA",
                        avatarRes = if (usePhotoAvatar) R.drawable.avatar_minh_anh else null,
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
                        text = "Nguyễn Minh Anh",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = stringResource(R.string.showcase_s07_profile_sub),
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.textMuted,
                    )
                }
            }

            GlueckLabeledInputBox(
                value = metric,
                onValueChange = { metric = it },
                label = stringResource(R.string.showcase_s07_metric_label),
                pillShape = true,
            )

            GlueckLabeledInputBox(
                value = systolic,
                onValueChange = { systolic = it },
                label = stringResource(R.string.showcase_s07_systolic_label),
                leadingPillText = "HA",
                pillShape = true,
                trailingBadge = {
                    GlueckStatusBadge(
                        text = stringResource(R.string.showcase_s07_entered),
                        tone = GlueckBadgeTone.Success,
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

            Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                Text(
                    text = stringResource(R.string.showcase_s07_time_of_day),
                    style = MaterialTheme.typography.labelLarge,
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
                )
            }
        }

        // Bottom CTA pinned to safe bottom area (380x54 pill, Light #101828 / Dark #006B6D)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = spacing.screenPadding, end = spacing.screenPadding, top = spacing.sm, bottom = 30.dp),
        ) {
            Button(
                onClick = {},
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
                    style = MaterialTheme.typography.titleMedium,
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
        modifier = modifier
            .fillMaxSize()
            .glueckPageBackground(),
        containerColor = Color.Transparent,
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
                .padding(
                    start = spacing.screenPadding,
                    end = spacing.screenPadding,
                    top = spacing.md,
                    bottom = innerPadding.calculateBottomPadding() + spacing.md,
                )
                .statusBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlueckCircleIconButton(
                    iconRes = R.drawable.ic_bell,
                    contentDescription = null,
                )
                Spacer(modifier = Modifier.width(spacing.sm))
                GlueckCircleIconButton(
                    iconRes = R.drawable.ic_sliders,
                    contentDescription = null,
                )
            }

            Box(modifier = Modifier.fillMaxWidth()) {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = Color.Transparent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .clip(MaterialTheme.shapes.large)
                        .glueckHeroMesh(),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(spacing.md),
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
                                    style = MaterialTheme.typography.labelMedium,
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
                        .padding(start = spacing.md)
                        .offset(y = 92.dp),
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Nguyễn Minh Anh",
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Text(
                    text = stringResource(R.string.showcase_s01_sub),
                    style = MaterialTheme.typography.bodyMedium,
                    color = extended.textMuted,
                )
            }

            // Compact tab row matching Figma 278x44 (only active tab has pill background)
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
                            modifier = Modifier.padding(horizontal = spacing.lg, vertical = spacing.sm),
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (isSelected) MaterialTheme.colorScheme.onSurface else extended.textMuted,
                            )
                        }
                    }
                }
            }

            // 2 tinted stat tiles (112dp height)
            GlueckCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = extended.statTintPrimary,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 112.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(spacing.md),
                            verticalArrangement = Arrangement.spacedBy(spacing.xs),
                        ) {
                            Text(
                                text = stringResource(R.string.showcase_s01_stat_doses),
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.textMuted,
                            )
                            Text(
                                text = "12",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.showcase_s01_stat_doses_sub),
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.textMuted,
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
                            modifier = Modifier.padding(spacing.md),
                            verticalArrangement = Arrangement.spacedBy(spacing.xs),
                        ) {
                            Text(
                                text = stringResource(R.string.showcase_s01_stat_logs),
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.textMuted,
                            )
                            Text(
                                text = "10/12",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.showcase_s01_stat_logs_sub),
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.textMuted,
                            )
                        }
                    }
                }
            }

            // Group 1: Hồ sơ
            GlueckCard {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
                    Text(
                        text = stringResource(R.string.showcase_s01_section_account),
                        style = MaterialTheme.typography.labelLarge,
                        color = extended.textMuted,
                    )
                    ShowcaseProfileMenuRow(
                        iconRes = R.drawable.ic_nav_profiles,
                        label = stringResource(R.string.showcase_s01_row_personal),
                        valueText = null,
                        iconBg = extended.brandSoft,
                        iconTint = extended.onBrandSoft,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ShowcaseProfileMenuRow(
                        iconRes = R.drawable.ic_folder,
                        label = stringResource(R.string.showcase_s01_row_doctors),
                        valueText = stringResource(R.string.showcase_s01_row_doctors_val),
                        iconBg = if (isDark) extended.raisedSurface else extended.inverseCta,
                        iconTint = if (isDark) MaterialTheme.colorScheme.onSurface else extended.onInverseCta,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ShowcaseProfileMenuRow(
                        iconRes = R.drawable.ic_shield_check,
                        label = stringResource(R.string.showcase_s01_row_offline),
                        valueText = stringResource(R.string.showcase_s01_row_offline_val),
                        iconBg = extended.successContainer,
                        iconTint = extended.onSuccessContainer,
                    )
                }
            }

            // Group 2: Tùy chọn
            GlueckCard {
                Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
                    Text(
                        text = stringResource(R.string.showcase_s01_section_options),
                        style = MaterialTheme.typography.labelLarge,
                        color = extended.textMuted,
                    )
                    ShowcaseProfileMenuRow(
                        iconRes = R.drawable.ic_sliders,
                        label = stringResource(R.string.showcase_s01_row_settings),
                        valueText = null,
                        iconBg = extended.brandSoft,
                        iconTint = extended.onBrandSoft,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ShowcaseProfileMenuRow(
                        iconRes = R.drawable.ic_globe,
                        label = stringResource(R.string.showcase_s01_row_language),
                        valueText = stringResource(R.string.showcase_s01_row_language_val),
                        iconBg = extended.warningContainer,
                        iconTint = extended.onWarningContainer,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ShowcaseProfileMenuRow(
                        iconRes = R.drawable.ic_help_circle,
                        label = stringResource(R.string.showcase_s01_row_help),
                        valueText = null,
                        iconBg = extended.brandSoft,
                        iconTint = extended.onBrandSoft,
                    )
                }
            }

            // Logout button (52dp pill)
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, extended.cardBorder),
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
                        style = MaterialTheme.typography.titleSmall,
                        color = extended.danger,
                    )
                }
            }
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
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (valueText != null) {
            Text(
                text = valueText,
                style = MaterialTheme.typography.bodySmall,
                color = extended.textMuted,
            )
        }
        Icon(
            painter = painterResource(R.drawable.ic_arrow_right),
            contentDescription = null,
            tint = extended.textMuted,
            modifier = Modifier.size(16.dp),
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
    var allergiesShared by rememberSaveable { mutableStateOf(true) }
    var medsShared by rememberSaveable { mutableStateOf(true) }
    var minimalShare by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .glueckPageBackground()
            .verticalScroll(rememberScrollState())
            .padding(start = spacing.screenPadding, end = spacing.screenPadding, top = 12.dp, bottom = spacing.screenPadding)
            .statusBarsPadding()
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        GlueckCircleIconButton(
            iconRes = R.drawable.ic_chevron_left,
            contentDescription = null,
        )

        Text(
            text = stringResource(R.string.showcase_s12_title),
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.onBackground,
        )

        // ICE Card matching Figma 2062:1402 (380x98, 64dp ICE circle)
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = extended.dangerContainer.copy(alpha = 0.55f),
            border = BorderStroke(1.dp, extended.danger.copy(alpha = 0.25f)),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 98.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.cardPadding, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.lg),
            ) {
                Surface(
                    shape = CircleShape,
                    color = extended.danger,
                    border = BorderStroke(3.dp, extended.onDanger.copy(alpha = 0.45f)),
                    modifier = Modifier.size(64.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = stringResource(R.string.showcase_s12_sos_label),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = extended.onDanger,
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(R.string.showcase_s12_sos_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.showcase_s12_sos_sub),
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.textMuted,
                    )
                    Text(
                        text = stringResource(R.string.showcase_s12_ice_updated),
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.textMuted,
                    )
                }
            }
        }

        Text(
            text = stringResource(R.string.showcase_s12_trusted_title),
            style = MaterialTheme.typography.labelLarge,
            color = extended.textMuted,
        )

        GlueckCard {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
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
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.showcase_s12_contact_1_sub),
                            style = MaterialTheme.typography.bodySmall,
                            color = extended.textMuted,
                        )
                    }
                    Icon(
                        painter = painterResource(R.drawable.ic_arrow_right),
                        contentDescription = null,
                        tint = extended.textMuted,
                        modifier = Modifier.size(16.dp),
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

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
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.showcase_s12_contact_2_sub),
                            style = MaterialTheme.typography.bodySmall,
                            color = extended.textMuted,
                        )
                    }
                    Text(
                        text = stringResource(R.string.showcase_s12_add_contact),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        Text(
            text = stringResource(R.string.showcase_s12_medical_section),
            style = MaterialTheme.typography.labelLarge,
            color = extended.textMuted,
        )

        GlueckCard {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ShowcaseSafetyToggleRow(
                    iconRes = R.drawable.ic_shield_check,
                    iconBg = extended.brandSoft,
                    iconTint = extended.onBrandSoft,
                    title = stringResource(R.string.showcase_s12_row_1_title),
                    subtitle = stringResource(R.string.showcase_s12_row_1_sub),
                    checked = allergiesShared,
                    onCheckedChange = { allergiesShared = it },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ShowcaseSafetyToggleRow(
                    iconRes = R.drawable.ic_lock,
                    iconBg = extended.brandSoft,
                    iconTint = extended.onBrandSoft,
                    title = stringResource(R.string.showcase_s12_row_2_title),
                    subtitle = stringResource(R.string.showcase_s12_row_2_sub),
                    checked = medsShared,
                    onCheckedChange = { medsShared = it },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ShowcaseSafetyToggleRow(
                    iconRes = R.drawable.ic_nav_profiles,
                    iconBg = extended.shareAccentContainer,
                    iconTint = extended.onShareAccentContainer,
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
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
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
