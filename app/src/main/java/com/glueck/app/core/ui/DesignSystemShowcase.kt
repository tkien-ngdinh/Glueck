package com.glueck.app.core.ui

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTheme

/**
 * Reference UI showcase screens (S13, S04, S07, S12) and Loopra-to-Glueck sample (S01)
 * using mock data so all 5 feature packages can align on Figma tokens, Light/Dark, and EasyMode.
 */

private const val FIGMA_PREVIEW_DEVICE = "spec:width=412dp,height=915dp,dpi=420"

@Composable
private fun ShowcaseCircleIconButton(
    @DrawableRes iconRes: Int,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    showDot: Boolean = false,
) {
    val extended = GlueckTheme.colors
    Box(modifier = modifier) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, extended.cardBorder),
            modifier = Modifier.size(44.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = contentDescription,
                    tint = extended.textSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        if (showDot) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 6.dp, end = 6.dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(extended.dotIndicator),
            )
        }
    }
}

@Composable
private fun Modifier.showcaseHeroMesh(): Modifier {
    val extended = GlueckTheme.colors
    return drawBehind {
        val w = size.width
        val h = size.height
        drawRect(color = extended.heroGradientStart)
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    extended.heroGlowBottomLeft,
                    extended.heroGlowBottomLeft.copy(alpha = 0.45f),
                    Color.Transparent,
                ),
                center = Offset(w * 0.12f, h * 0.88f),
                radius = w * 0.72f,
            ),
        )
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    extended.heroGradientEnd,
                    extended.heroGradientMid.copy(alpha = 0.75f),
                    Color.Transparent,
                ),
                center = Offset(w * 0.62f, h * 0.94f),
                radius = w * 0.78f,
            ),
        )
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    extended.heroGradientEnd,
                    extended.heroGlowTopRight.copy(alpha = 0.85f),
                    Color.Transparent,
                ),
                center = Offset(w * 0.92f, h * 0.92f),
                radius = w * 0.62f,
            ),
        )
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    extended.heroGlowTopRight,
                    extended.heroGradientMid.copy(alpha = 0.45f),
                    Color.Transparent,
                ),
                center = Offset(w * 0.92f, h * 0.08f),
                radius = w * 0.72f,
            ),
        )
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    extended.heroGradientStart,
                    extended.heroGradientStart.copy(alpha = 0.65f),
                    Color.Transparent,
                ),
                center = Offset(w * 0.14f, h * 0.12f),
                radius = w * 0.56f,
            ),
        )
    }
}

@Composable
private fun Modifier.showcaseAskMesh(): Modifier {
    val extended = GlueckTheme.colors
    return drawBehind {
        val w = size.width
        val h = size.height
        drawRect(color = extended.heroGradientStart)
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    extended.heroGradientMid,
                    extended.heroGlowBottomLeft.copy(alpha = 0.5f),
                    Color.Transparent,
                ),
                center = Offset(w * 0.48f, h * 0.85f),
                radius = w * 0.75f,
            ),
        )
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    extended.heroAccentWarm,
                    Color.Transparent,
                ),
                center = Offset(w * 0.86f, h * 0.15f),
                radius = w * 0.60f,
            ),
        )
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    extended.heroGradientEnd,
                    Color.Transparent,
                ),
                center = Offset(w * 0.85f, h * 0.88f),
                radius = w * 0.65f,
            ),
        )
    }
}

@Composable
private fun ShowcaseTealIconBox(
    @DrawableRes iconRes: Int,
    modifier: Modifier = Modifier,
    sizeDp: Int = 44,
    iconSizeDp: Int = 22,
    useMesh: Boolean = false,
) {
    val extended = GlueckTheme.colors
    val bgModifier = if (useMesh) {
        Modifier.showcaseHeroMesh()
    } else {
        Modifier.background(
            Brush.linearGradient(
                colors = listOf(
                    MaterialTheme.colorScheme.primary,
                    extended.heroGradientMid,
                ),
            ),
        )
    }
    Surface(
        shape = MaterialTheme.shapes.small,
        color = Color.Transparent,
        modifier = modifier
            .size(sizeDp.dp)
            .clip(MaterialTheme.shapes.small)
            .then(bgModifier),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = extended.onHeroGradient,
                modifier = Modifier.size(iconSizeDp.dp),
            )
        }
    }
}

@Composable
fun ShowcaseS13FamilyHome(
    modifier: Modifier = Modifier,
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(spacing.screenPadding),
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        // Top header: Glueck mark + wordmark + bell / chat / avatar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                ShowcaseTealIconBox(
                    iconRes = R.drawable.ic_nav_tracking,
                    sizeDp = 42,
                    iconSizeDp = 22,
                    useMesh = true,
                )
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ShowcaseCircleIconButton(
                    iconRes = R.drawable.ic_bell,
                    contentDescription = null,
                    showDot = true,
                )
                ShowcaseCircleIconButton(
                    iconRes = R.drawable.ic_chat,
                    contentDescription = null,
                )
                Surface(
                    shape = CircleShape,
                    color = extended.brandSoft,
                    border = BorderStroke(1.dp, extended.cardBorder),
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "MA",
                            style = MaterialTheme.typography.labelLarge,
                            color = extended.onBrandSoft,
                        )
                    }
                }
            }
        }

        // Search + AI Ask pill
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, extended.cardBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = spacing.md, end = spacing.xs, top = spacing.xs, bottom = spacing.xs),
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
                        .heightIn(min = 38.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .showcaseAskMesh(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = spacing.md, vertical = spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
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

        // Hero gradient card
        Surface(
            shape = MaterialTheme.shapes.large,
            color = Color.Transparent,
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.large)
                .showcaseHeroMesh(),
        ) {
            Column(
                modifier = Modifier.padding(spacing.cardPadding),
                verticalArrangement = Arrangement.spacedBy(spacing.md),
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
                            modifier = Modifier.size(40.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_nav_care),
                                    contentDescription = null,
                                    tint = extended.onHeroGradient,
                                    modifier = Modifier.size(20.dp),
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
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = extended.onHeroGradient,
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.ic_arrow_up_right),
                                contentDescription = null,
                                tint = extended.heroGradientStart,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Column {
                        Text(
                            text = stringResource(R.string.showcase_s13_hero_starts_in),
                            style = MaterialTheme.typography.bodySmall,
                            color = extended.onHeroGradient.copy(alpha = 0.85f),
                        )
                        Text(
                            text = stringResource(R.string.showcase_s13_hero_countdown),
                            style = MaterialTheme.typography.headlineMedium,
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
                                    if (idx < 2) extended.onHeroGradient else extended.onHeroGradient.copy(alpha = 0.35f),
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
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = stringResource(R.string.showcase_s13_see_all),
                style = MaterialTheme.typography.labelLarge,
                color = extended.textMuted,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            GlueckCard(modifier = Modifier.weight(1f), onClick = {}) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    GlueckStatusBadge(
                        text = stringResource(R.string.showcase_s13_badge_profile),
                        tone = GlueckBadgeTone.Success,
                    )
                    ShowcaseTealIconBox(iconRes = R.drawable.ic_nav_profiles, sizeDp = 54, iconSizeDp = 26)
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
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            GlueckCard(modifier = Modifier.weight(1f), onClick = {}) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    GlueckStatusBadge(
                        text = stringResource(R.string.showcase_s13_badge_today),
                        tone = GlueckBadgeTone.Warning,
                    )
                    ShowcaseTealIconBox(iconRes = R.drawable.ic_nav_meds, sizeDp = 54, iconSizeDp = 26)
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
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            listOf(
                R.drawable.ic_nav_care to R.string.showcase_s13_tile_handoff,
                R.drawable.ic_nav_tracking to R.string.showcase_s13_tile_log,
                R.drawable.ic_calendar to R.string.showcase_s13_tile_visits,
            ).forEach { (iconRes, labelRes) ->
                GlueckCard(modifier = Modifier.weight(1f), onClick = {}) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(spacing.xs),
                    ) {
                        ShowcaseTealIconBox(iconRes = iconRes, sizeDp = 40, iconSizeDp = 20)
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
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
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = stringResource(R.string.showcase_s13_view_schedule),
                style = MaterialTheme.typography.labelLarge,
                color = extended.textMuted,
            )
        }

        GlueckCard {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
                ShowcaseTimelineItem(
                    time = "15:18",
                    title = stringResource(R.string.showcase_s13_tl_1_title),
                    subtitle = stringResource(R.string.showcase_s13_tl_1_sub),
                    badge = stringResource(R.string.showcase_s13_tl_1_badge),
                    tone = GlueckBadgeTone.Success,
                    active = true,
                )
                ShowcaseTimelineItem(
                    time = "16:20",
                    title = stringResource(R.string.showcase_s13_tl_2_title),
                    subtitle = stringResource(R.string.showcase_s13_tl_2_sub),
                    badge = stringResource(R.string.showcase_s13_tl_2_badge),
                    tone = GlueckBadgeTone.Neutral,
                    active = false,
                )
                ShowcaseTimelineItem(
                    time = "18:40",
                    title = stringResource(R.string.showcase_s13_tl_3_title),
                    subtitle = stringResource(R.string.showcase_s13_tl_3_sub),
                    badge = stringResource(R.string.showcase_s13_tl_3_badge),
                    tone = GlueckBadgeTone.Neutral,
                    active = false,
                )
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
                style = MaterialTheme.typography.titleLarge,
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
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            GlueckCard(modifier = Modifier.weight(1f), onClick = {}) {
                Surface(
                    shape = CircleShape,
                    color = extended.brandSoft,
                    modifier = Modifier.size(36.dp),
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
            GlueckCard(modifier = Modifier.weight(1f), onClick = {}) {
                Surface(
                    shape = CircleShape,
                    color = extended.dangerContainer,
                    modifier = Modifier.size(36.dp),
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

        GlueckCard(onClick = {}) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                ShowcaseTealIconBox(iconRes = R.drawable.ic_check, sizeDp = 48, iconSizeDp = 24)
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

@Composable
private fun ShowcaseTimelineItem(
    time: String,
    title: String,
    subtitle: String,
    badge: String,
    tone: GlueckBadgeTone,
    active: Boolean,
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        Text(
            text = time,
            style = MaterialTheme.typography.labelLarge,
            color = if (active) MaterialTheme.colorScheme.onSurface else extended.textMuted,
            modifier = Modifier.width(46.dp),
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
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = extended.textMuted,
                maxLines = 1,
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(spacing.screenPadding),
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        // Top utility row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ShowcaseCircleIconButton(iconRes = R.drawable.ic_search, contentDescription = null)
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
                ShowcaseCircleIconButton(
                    iconRes = R.drawable.ic_bell,
                    contentDescription = null,
                    showDot = true,
                )
                Surface(
                    shape = CircleShape,
                    color = extended.brandSoft,
                    border = BorderStroke(1.dp, extended.cardBorder),
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "MA",
                            style = MaterialTheme.typography.labelLarge,
                            color = extended.onBrandSoft,
                        )
                    }
                }
            }
        }

        Text(
            text = stringResource(R.string.showcase_s04_title),
            style = MaterialTheme.typography.headlineMedium,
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
                                .size(width = 8.dp, height = 18.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(MaterialTheme.colorScheme.primary),
                        )
                        Text(
                            text = stringResource(R.string.showcase_s04_overview),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    GlueckStatusBadge(
                        text = stringResource(R.string.showcase_s04_month),
                        tone = GlueckBadgeTone.Neutral,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = extended.raisedSurface,
                        border = BorderStroke(1.dp, extended.cardBorder),
                        modifier = Modifier.weight(1f),
                    ) {
                        Column(
                            modifier = Modifier.padding(spacing.md),
                            verticalArrangement = Arrangement.spacedBy(spacing.xs),
                        ) {
                            Text(
                                text = stringResource(R.string.showcase_s04_confirmed),
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.textMuted,
                            )
                            Text(
                                text = "14",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            GlueckStatusBadge(text = "+8%", tone = GlueckBadgeTone.Success)
                            Text(
                                text = stringResource(R.string.showcase_s04_vs_last_week),
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.textMuted,
                            )
                        }
                    }
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = extended.raisedSurface,
                        border = BorderStroke(1.dp, extended.cardBorder),
                        modifier = Modifier.weight(1f),
                    ) {
                        Column(
                            modifier = Modifier.padding(spacing.md),
                            verticalArrangement = Arrangement.spacedBy(spacing.xs),
                        ) {
                            Text(
                                text = stringResource(R.string.showcase_s04_remaining),
                                style = MaterialTheme.typography.bodySmall,
                                color = extended.textMuted,
                            )
                            Text(
                                text = "3",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            GlueckStatusBadge(text = "-5%", tone = GlueckBadgeTone.Success)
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
                            .weight(0.55f)
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(extended.progressPrimary),
                    )
                    Box(
                        modifier = Modifier
                            .weight(0.30f)
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(extended.progressSecondary),
                    )
                    Box(
                        modifier = Modifier
                            .weight(0.15f)
                            .height(6.dp)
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
                                .size(width = 8.dp, height = 18.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(MaterialTheme.colorScheme.primary),
                        )
                        Text(
                            text = stringResource(R.string.showcase_s04_next_up),
                            style = MaterialTheme.typography.titleMedium,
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
                    name = "Metformin 500mg",
                    subtitle = stringResource(R.string.showcase_s13_hero_countdown),
                    time = "19:30",
                    status = stringResource(R.string.showcase_s04_due_soon),
                    tone = GlueckBadgeTone.Success,
                    highlighted = true,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ShowcaseMedDoseRow(
                    name = "Amlodipine 5mg",
                    subtitle = stringResource(R.string.showcase_s13_profile_2_name),
                    time = "20:00",
                    status = stringResource(R.string.showcase_s04_waiting),
                    tone = GlueckBadgeTone.Success,
                    highlighted = true,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ShowcaseMedDoseRow(
                    name = "Atorvastatin 20mg",
                    subtitle = "Minh Anh",
                    time = "21:00",
                    status = stringResource(R.string.showcase_s04_scheduled),
                    tone = GlueckBadgeTone.Neutral,
                    highlighted = false,
                )
            }
        }

        // Past doses card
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
                                .size(width = 8.dp, height = 18.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(MaterialTheme.colorScheme.primary),
                        )
                        Text(
                            text = stringResource(R.string.showcase_s04_tab_past),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    GlueckStatusBadge(
                        text = stringResource(R.string.showcase_s04_filter_all),
                        tone = GlueckBadgeTone.Neutral,
                    )
                }

                ShowcaseMedDoseRow(
                    name = "Metformin 500mg",
                    subtitle = stringResource(R.string.showcase_s04_dose_1_sub),
                    time = "08:00",
                    status = stringResource(R.string.showcase_s04_action_taken),
                    tone = GlueckBadgeTone.Success,
                    highlighted = false,
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ShowcaseMedDoseRow(
                    name = "Atorvastatin 20mg",
                    subtitle = stringResource(R.string.showcase_s04_dose_2_sub),
                    time = "20:00",
                    status = stringResource(R.string.showcase_s04_skipped),
                    tone = GlueckBadgeTone.Danger,
                    highlighted = false,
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

        DisclaimerBanner()
    }
}

@Composable
private fun ShowcaseMedDoseRow(
    name: String,
    subtitle: String,
    time: String,
    status: String,
    tone: GlueckBadgeTone,
    highlighted: Boolean,
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (highlighted) {
            ShowcaseTealIconBox(iconRes = R.drawable.ic_nav_meds, sizeDp = 42, iconSizeDp = 20)
        } else {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = extended.raisedSurface,
                border = BorderStroke(1.dp, extended.cardBorder),
                modifier = Modifier.size(42.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_nav_meds),
                        contentDescription = null,
                        tint = extended.textMuted,
                        modifier = Modifier.size(20.dp),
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
                maxLines = 1,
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
private fun ShowcaseLabeledInputBox(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    leadingPillText: String? = null,
    trailingBadge: (@Composable () -> Unit)? = null,
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = extended.textSecondary,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leadingPillText != null) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, extended.cardBorder),
                    modifier = Modifier.size(width = 52.dp, height = 52.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = leadingPillText,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, extended.cardBorder),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 52.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.lg, vertical = spacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    if (trailingBadge != null) {
                        Spacer(modifier = Modifier.width(spacing.sm))
                        trailingBadge()
                    }
                }
            }
        }
    }
}

@Composable
fun ShowcaseS07HealthLogForm(
    modifier: Modifier = Modifier,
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
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(spacing.screenPadding),
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ShowcaseCircleIconButton(
                iconRes = R.drawable.ic_chevron_left,
                contentDescription = null,
            )
            GlueckButton(
                text = stringResource(R.string.showcase_s07_history),
                onClick = {},
                variant = GlueckButtonVariant.Secondary,
                shape = RoundedCornerShape(999.dp),
            )
        }

        Text(
            text = stringResource(R.string.showcase_s07_title),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            Box(modifier = Modifier.size(76.dp)) {
                Surface(
                    shape = CircleShape,
                    color = extended.brandSoft,
                    border = BorderStroke(1.dp, extended.cardBorder),
                    modifier = Modifier.size(72.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "MA",
                            style = MaterialTheme.typography.titleLarge,
                            color = extended.onBrandSoft,
                        )
                    }
                }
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

        ShowcaseLabeledInputBox(
            value = metric,
            onValueChange = { metric = it },
            label = stringResource(R.string.showcase_s07_metric_label),
        )

        ShowcaseLabeledInputBox(
            value = systolic,
            onValueChange = { systolic = it },
            label = stringResource(R.string.showcase_s07_systolic_label),
            leadingPillText = "HA",
            trailingBadge = {
                GlueckStatusBadge(
                    text = stringResource(R.string.showcase_s07_entered),
                    tone = GlueckBadgeTone.Success,
                )
            },
        )

        ShowcaseLabeledInputBox(
            value = diastolic,
            onValueChange = { diastolic = it },
            label = stringResource(R.string.showcase_s07_diastolic_label),
        )

        ShowcaseLabeledInputBox(
            value = dateText,
            onValueChange = { dateText = it },
            label = stringResource(R.string.showcase_s07_date_label),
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

        Spacer(modifier = Modifier.height(spacing.sm))

        GlueckButton(
            text = stringResource(R.string.showcase_s07_action_save),
            onClick = {},
            variant = GlueckButtonVariant.Inverse,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp),
        )
    }
}

/**
 * Sample screen demonstrating Loopra (53 Account · Android) -> Glueck (S01 · Hồ sơ sức khỏe)
 * migration using shared GlueckTheme tokens, GlueckCard, and GlueckSegmentedTabs.
 */
@Composable
fun ShowcaseS01HealthProfileSample(
    modifier: Modifier = Modifier,
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors
    var selectedSection by rememberSaveable { mutableIntStateOf(0) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(spacing.screenPadding),
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ShowcaseCircleIconButton(
                iconRes = R.drawable.ic_bell,
                contentDescription = null,
                showDot = true,
            )
            Spacer(modifier = Modifier.width(spacing.sm))
            ShowcaseCircleIconButton(
                iconRes = R.drawable.ic_globe,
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
                    .showcaseHeroMesh(),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(spacing.md),
                    contentAlignment = Alignment.TopEnd,
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = extended.heroBadgeSurface,
                    ) {
                        Text(
                            text = stringResource(R.string.showcase_s01_badge),
                            style = MaterialTheme.typography.labelMedium,
                            color = extended.heroBadgeText,
                            modifier = Modifier.padding(horizontal = spacing.md, vertical = 4.dp),
                        )
                    }
                }
            }
            Surface(
                shape = CircleShape,
                color = extended.brandSoft,
                border = BorderStroke(4.dp, MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .padding(start = spacing.md)
                    .offset(y = 96.dp)
                    .size(96.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "MA",
                        style = MaterialTheme.typography.headlineSmall,
                        color = extended.onBrandSoft,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(spacing.xl))

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Nguyễn Minh Anh",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = stringResource(R.string.showcase_s01_sub),
                style = MaterialTheme.typography.bodyMedium,
                color = extended.textMuted,
            )
        }

        GlueckSegmentedTabs(
            options = listOf(
                stringResource(R.string.showcase_s01_tab_overview),
                stringResource(R.string.showcase_s01_tab_docs),
                stringResource(R.string.showcase_s01_tab_contacts),
            ),
            selectedIndex = selectedSection,
            onSelect = { selectedSection = it },
        )

        GlueckCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = extended.raisedSurface,
                    modifier = Modifier.weight(1f),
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
                            text = "14",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = extended.raisedSurface,
                    modifier = Modifier.weight(1f),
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
                            text = "8",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        GlueckCard {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
                Text(
                    text = stringResource(R.string.showcase_s01_section_account),
                    style = MaterialTheme.typography.labelLarge,
                    color = extended.textMuted,
                )
                listOf(
                    R.drawable.ic_nav_profiles to R.string.showcase_s01_row_personal,
                    R.drawable.ic_briefcase to R.string.showcase_s01_row_doctors,
                    R.drawable.ic_calendar to R.string.showcase_s01_row_offline,
                ).forEachIndexed { index, (iconRes, labelRes) ->
                    if (index > 0) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.md),
                    ) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = extended.raisedSurface,
                            modifier = Modifier.size(40.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    painter = painterResource(iconRes),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_right),
                            contentDescription = null,
                            tint = extended.textMuted,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ShowcaseS12EmergencyCard(
    modifier: Modifier = Modifier,
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors
    var showMedicalCard by rememberSaveable { mutableStateOf(true) }
    var attachMeds by rememberSaveable { mutableStateOf(true) }
    var autoCheckIn by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(spacing.screenPadding),
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        ShowcaseCircleIconButton(
            iconRes = R.drawable.ic_chevron_left,
            contentDescription = null,
        )

        Text(
            text = stringResource(R.string.showcase_s12_title),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )

        // SOS Hero card matching Figma 2062:1402
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = extended.dangerContainer,
            border = BorderStroke(1.dp, extended.danger.copy(alpha = 0.28f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(spacing.cardPadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.lg),
            ) {
                Surface(
                    shape = CircleShape,
                    color = extended.danger,
                    border = BorderStroke(3.dp, extended.onDanger.copy(alpha = 0.35f)),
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
                    verticalArrangement = Arrangement.spacedBy(spacing.xs),
                ) {
                    Text(
                        text = stringResource(R.string.showcase_s12_sos_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = extended.onDangerContainer,
                    )
                    Text(
                        text = stringResource(R.string.showcase_s12_sos_sub),
                        style = MaterialTheme.typography.bodySmall,
                        color = extended.onDangerContainer.copy(alpha = 0.85f),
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
                    Surface(
                        shape = CircleShape,
                        color = extended.brandSoft,
                        modifier = Modifier.size(44.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "MA",
                                style = MaterialTheme.typography.labelLarge,
                                color = extended.onBrandSoft,
                            )
                        }
                    }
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
                    Surface(
                        shape = CircleShape,
                        color = extended.raisedSurface,
                        border = BorderStroke(1.dp, extended.cardBorder),
                        modifier = Modifier.size(44.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "BS",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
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
                        color = MaterialTheme.colorScheme.primary,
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
            Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
                ShowcaseSafetyToggleRow(
                    iconRes = R.drawable.ic_heart_outline,
                    title = stringResource(R.string.showcase_s12_row_1_title),
                    subtitle = stringResource(R.string.showcase_s12_row_1_sub),
                    checked = showMedicalCard,
                    onCheckedChange = { showMedicalCard = it },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ShowcaseSafetyToggleRow(
                    iconRes = R.drawable.ic_nav_meds,
                    title = stringResource(R.string.showcase_s12_row_2_title),
                    subtitle = stringResource(R.string.showcase_s12_row_2_sub),
                    checked = attachMeds,
                    onCheckedChange = { attachMeds = it },
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                ShowcaseSafetyToggleRow(
                    iconRes = R.drawable.ic_bell,
                    title = stringResource(R.string.showcase_s12_row_3_title),
                    subtitle = stringResource(R.string.showcase_s12_row_3_sub),
                    checked = autoCheckIn,
                    onCheckedChange = { autoCheckIn = it },
                )
            }
        }

        DisclaimerBanner()
    }
}

@Composable
private fun ShowcaseSafetyToggleRow(
    @DrawableRes iconRes: Int,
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
            color = extended.raisedSurface,
            border = BorderStroke(1.dp, extended.cardBorder),
            modifier = Modifier.size(44.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    painter = painterResource(iconRes),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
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
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = MaterialTheme.colorScheme.primary,
            ),
        )
    }
}

/**
 * In-app debug gallery allowing quick inspection of S13, S04, S07, S01, and S12
 * with Light/Dark and EasyMode toggles directly on an emulator or device.
 */
@Composable
fun ShowcaseGalleryOverlay(
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val screens = listOf("S13", "S04", "S07", "S01", "S12")
    var selectedScreen by rememberSaveable { mutableIntStateOf(0) }
    var darkTheme by rememberSaveable { mutableStateOf(false) }
    var easyMode by rememberSaveable { mutableStateOf(false) }

    GlueckTheme(darkTheme = darkTheme, easyMode = easyMode) {
        val spacing = GlueckTheme.spacing
        val extended = GlueckTheme.colors
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, extended.cardBorder),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.screenPadding, vertical = spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(spacing.sm),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                            GlueckButton(
                                text = stringResource(R.string.showcase_gallery_dark),
                                onClick = { darkTheme = !darkTheme },
                                variant = if (darkTheme) GlueckButtonVariant.Primary else GlueckButtonVariant.Secondary,
                                shape = RoundedCornerShape(999.dp),
                            )
                            GlueckButton(
                                text = stringResource(R.string.showcase_gallery_easy),
                                onClick = { easyMode = !easyMode },
                                variant = if (easyMode) GlueckButtonVariant.Primary else GlueckButtonVariant.Secondary,
                                shape = RoundedCornerShape(999.dp),
                            )
                        }
                        GlueckButton(
                            text = stringResource(R.string.showcase_gallery_close),
                            onClick = onClose,
                            variant = GlueckButtonVariant.Secondary,
                            shape = RoundedCornerShape(999.dp),
                        )
                    }
                    GlueckSegmentedTabs(
                        options = screens,
                        selectedIndex = selectedScreen,
                        onSelect = { selectedScreen = it },
                    )
                }
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                when (selectedScreen) {
                    0 -> ShowcaseS13FamilyHome()
                    1 -> ShowcaseS04MedicationSchedule()
                    2 -> ShowcaseS07HealthLogForm()
                    3 -> ShowcaseS01HealthProfileSample()
                    else -> ShowcaseS12EmergencyCard()
                }
            }
        }
    }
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

@Preview(name = "S01 Loopra->Glueck Light", showBackground = true, device = FIGMA_PREVIEW_DEVICE)
@Composable
private fun PreviewS01LightNormal() {
    GlueckTheme(darkTheme = false, easyMode = false) { ShowcaseS01HealthProfileSample() }
}

@Preview(name = "S01 Loopra->Glueck Dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, device = FIGMA_PREVIEW_DEVICE)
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
