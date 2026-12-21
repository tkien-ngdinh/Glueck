package com.glueck.app.features.g3_tracking_chat.ui

import android.app.NotificationManager
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckWordmarkStyle
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.navigation.ScreenId
import com.glueck.app.core.ui.GlueckAvatar
import com.glueck.app.core.ui.GlueckCircleIconButton
import com.glueck.app.core.ui.GlueckTealIconBox

/** TAB04 - Theo dõi & chăm sóc, Glueck Figma nodes 2873:628 and 2873:636. */
@Composable
internal fun TrackingHubHeader(onOpenChat: () -> Unit, onOpenAccount: () -> Unit) {
    val context = LocalContext.current
    val manager = remember(context) { context.getSystemService(NotificationManager::class.java) }
    var hasNotifications by remember { mutableStateOf(false) }
    LifecycleResumeEffect(manager) {
        hasNotifications = manager?.activeNotifications?.isNotEmpty() == true
        onPauseOrDispose { }
    }
    val settingsLabel = stringResource(R.string.app_settings_title)
    val inset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Row(
        Modifier.fillMaxWidth().statusBarsPadding()
            .padding(start = 16.dp, top = (52.dp - inset).coerceAtLeast(0.dp), end = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlueckTealIconBox(
                iconRes = R.drawable.ic_nav_tracking, sizeDp = 44, iconSizeDp = 26,
                cornerRadiusDp = 14.dp, useBrandMark = true,
            )
            Text(stringResource(R.string.app_name), style = GlueckWordmarkStyle, color = JournalColors.ink)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            GlueckCircleIconButton(R.drawable.ic_bell, stringResource(R.string.g3_hub_notification_settings),
                showDot = hasNotifications, onClick = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        runCatching { context.startActivity(intent) }.onFailure { onOpenAccount() }
                    } else onOpenAccount()
                })
            GlueckCircleIconButton(R.drawable.ic_chat, stringResource(R.string.g3_chat), onClick = onOpenChat)
            Box(Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onOpenAccount)
                .semantics { contentDescription = settingsLabel }, contentAlignment = Alignment.Center) {
                GlueckAvatar(initials = "GL", avatarRes = R.drawable.avatar_minh_anh, sizeDp = 44.dp)
            }
        }
    }
}

private data class HubEntry(val screen: ScreenId, val title: Int, val subtitle: Int, val icon: ImageVector)

private val careEntries get() = listOf(
    HubEntry(ScreenId.S07, R.string.g3_journal, R.string.g3_hub_journal_detail, Icons.Outlined.Description),
    HubEntry(ScreenId.S08, R.string.g3_growth, R.string.g3_hub_maternal_detail, Icons.Outlined.FavoriteBorder),
    HubEntry(ScreenId.S20, R.string.g3_goals, R.string.g3_hub_goals_detail, Icons.Outlined.Flag),
    HubEntry(ScreenId.S25, R.string.g3_chat, R.string.g3_hub_chat_detail, Icons.Outlined.Forum),
)

@Composable
internal fun TrackingHub(demo: Boolean, open: (ScreenId) -> Unit) {
    Column(
        Modifier.fillMaxSize().background(JournalColors.canvas).verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().heightIn(min = 106.dp).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            JournalText(stringResource(R.string.g3_home), 28, FontWeight.Bold, line = 34, textAlign = TextAlign.Center)
            JournalText(stringResource(R.string.g3_hub_description), 16, color = JournalColors.secondary,
                modifier = Modifier.widthIn(max = 320.dp), line = 24, textAlign = TextAlign.Center)
        }
        if (demo) JournalText(stringResource(R.string.g3_demo_data), 13, color = JournalColors.teal)
        TrackingVisitCard { open(ScreenId.S06) }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            JournalText(stringResource(R.string.g3_hub_tools), 15, FontWeight.SemiBold,
                JournalColors.secondary, Modifier.padding(start = 4.dp), line = 20)
            JournalCard(radius = 24, padding = 0, gap = 0) {
                Column(Modifier.padding(horizontal = 1.dp, vertical = 5.dp)) {
                    careEntries.forEachIndexed { index, entry ->
                        if (index != 0) HorizontalDivider(Modifier.padding(start = 76.dp, end = 16.dp), color = JournalColors.line)
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 86.dp).clickable(role = Role.Button) { open(entry.screen) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(Modifier.size(48.dp).background(GlueckTheme.colors.brandSoft,
                                RoundedCornerShape(15.dp)), contentAlignment = Alignment.Center) {
                                Icon(entry.icon, null, Modifier.size(24.dp), tint = JournalColors.teal)
                            }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                JournalText(stringResource(entry.title), 17, FontWeight.SemiBold, line = 22)
                                JournalText(stringResource(entry.subtitle), 14, color = JournalColors.secondary, line = 20)
                            }
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(24.dp), tint = JournalColors.teal)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackingVisitCard(open: () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    val colors = GlueckTheme.colors
    val gradient = Brush.linearGradient(listOf(colors.brandGradientStart, colors.brandGradientEnd))
    val glowColor = colors.navGlowCenter.copy(alpha = .26f)
    Surface(open, Modifier.fillMaxWidth(), shape = shape, color = Color.Transparent) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 108.dp).background(gradient)
                .drawWithCache {
                    val glow = Brush.radialGradient(
                        listOf(glowColor, Color.Transparent),
                        center = Offset(size.width, 0f), radius = 108.dp.toPx(),
                    )
                    onDrawBehind { drawRect(glow) }
                }.padding(20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(48.dp).background(colors.heroBadgeSurface, RoundedCornerShape(15.dp)),
                contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Event, null, Modifier.size(24.dp), tint = colors.heroBadgeText)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                JournalText(stringResource(R.string.g3_visit), 20, FontWeight.Bold, colors.onBrandAction, line = 26)
                JournalText(stringResource(R.string.g3_hub_visit_detail), 14, color = colors.onBrandAction.copy(alpha = .90f), line = 20)
            }
            Box(Modifier.size(34.dp).background(colors.onBrandAction.copy(alpha = .17f), CircleShape),
                contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = colors.onBrandAction)
            }
        }
    }
}

