package com.glueck.app.core.ui

import android.content.res.Configuration
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glueck.app.R
import com.glueck.app.core.data.AppLanguagePreference
import com.glueck.app.core.data.AppThemeMode
import com.glueck.app.core.designsystem.GlueckTextStyles
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.designsystem.scaledForEasyMode

const val APP_SETTINGS_ROUTE = "app_settings"

@Composable
fun SettingsScreen(
    themeMode: AppThemeMode,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    languagePreference: AppLanguagePreference,
    onSelectLanguage: (AppLanguagePreference) -> Unit,
    easyMode: Boolean,
    onToggleEasyMode: (Boolean) -> Unit,
    onBack: () -> Unit,
    onSignOut: () -> Unit = {},
) {
    val extended = GlueckTheme.colors

    var careReminders by rememberSaveable { mutableStateOf(true) }
    var familyNotifications by rememberSaveable { mutableStateOf(true) }
    var voiceRequests by rememberSaveable { mutableStateOf(true) }
    var biometricUnlock by rememberSaveable { mutableStateOf(true) }
    var assistantMessageCount by rememberSaveable { mutableIntStateOf(12) }
    var showLanguageDialog by rememberSaveable { mutableStateOf(false) }

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    val isEasy = GlueckTheme.isEasyMode || easyMode
    val screenBg = if (isDark) Color(0xFF111112) else Color(0xFFF4F4F5)
    val cardBg = if (isDark) Color(0xFF1C1C1E) else Color.White
    val onScreenBg = if (isDark) Color(0xFFF5F5F7) else Color(0xFF101828)
    val dangerColor = if (isDark) Color(0xFFFDA29B) else Color(0xFFB42318)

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
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 11.dp, bottom = 24.dp),
    ) {
        // Header matching Figma APP-SETTINGS (2062:9391 / 2062:9540, y=52..100)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
        ) {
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
            Text(
                text = stringResource(R.string.app_settings_title),
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = if (isEasy) 24.sp else 22.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.72).sp,
                ),
                color = onScreenBg,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.Center)
                    .semantics { heading() },
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Section: Hiển thị
        SettingsSectionLabel(
            text = stringResource(R.string.app_settings_section_display),
            color = if (isDark) Color(0xFF9A9AA1) else Color(0xFF667085),
        )

        Spacer(modifier = Modifier.height(11.dp))

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = cardBg,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 68.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 15.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SettingsVectorIconBox(
                    icon = Icons.Rounded.WbSunny,
                    bgColor = if (isDark) Color(0xFFF5F5F7) else Color(0xFF101828),
                    iconTint = if (isDark) Color(0xFF111112) else Color.White,
                )
                Spacer(modifier = Modifier.size(12.dp))
                Text(
                    text = stringResource(R.string.app_settings_theme_label),
                    style = GlueckTextStyles.title15SemiBold.scaledForEasyMode().copy(
                        letterSpacing = (-0.56).sp,
                    ),
                    color = onScreenBg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                ThemeSegmentedPill(
                    selected = themeMode,
                    isDark = isDark,
                    onSelect = onSelectThemeMode,
                )
            }
        }

        Spacer(modifier = Modifier.height(9.dp))

        // Section: Trải nghiệm
        SettingsSectionLabel(
            text = stringResource(R.string.app_settings_section_experience),
            color = if (isDark) Color(0xFF9A9AA1) else Color(0xFF667085),
        )

        Spacer(modifier = Modifier.height(9.dp))

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = cardBg,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 296.dp),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SettingsSwitchRow(
                    iconRes = R.drawable.ic_bell,
                    bgColor = if (isDark) Color(0xFF172C2F) else Color(0xFFEAF8F5),
                    iconTint = if (isDark) Color(0xFF8BE2E3) else Color(0xFF006B6D),
                    title = stringResource(R.string.app_settings_care_reminders),
                    titleColor = onScreenBg,
                    checked = careReminders,
                    onCheckedChange = { careReminders = it },
                )
                SettingsSwitchRow(
                    iconRes = R.drawable.ic_sparkle,
                    bgColor = if (isDark) Color(0xFF163536) else Color(0xFFEBE9FE),
                    iconTint = if (isDark) Color(0xFF8BE2E3) else Color(0xFF006B6D),
                    title = stringResource(R.string.app_settings_large_text),
                    titleColor = onScreenBg,
                    checked = easyMode,
                    onCheckedChange = onToggleEasyMode,
                )
                SettingsSwitchRow(
                    iconRes = R.drawable.ic_shield_outline,
                    bgColor = if (isDark) Color(0xFF183435) else Color(0xFFCAF0E9),
                    iconTint = if (isDark) Color(0xFF8BE2E3) else Color(0xFF006B6D),
                    title = stringResource(R.string.app_settings_family_notifications),
                    subtitle = stringResource(R.string.app_settings_family_notifications_sub),
                    titleColor = onScreenBg,
                    checked = familyNotifications,
                    onCheckedChange = { familyNotifications = it },
                )
                SettingsVectorSwitchRow(
                    icon = Icons.Outlined.Mic,
                    bgColor = if (isDark) Color(0xFF42243B) else Color(0xFFFCE7F6),
                    iconTint = if (isDark) Color(0xFFF472B6) else Color(0xFFC11574),
                    title = stringResource(R.string.app_settings_voice_requests),
                    titleColor = onScreenBg,
                    checked = voiceRequests,
                    onCheckedChange = { voiceRequests = it },
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { assistantMessageCount = 0 },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SettingsVectorIconBox(
                        icon = Icons.Outlined.DeleteOutline,
                        bgColor = if (isDark) Color(0xFF28282B) else Color(0xFFF2F4F7),
                        iconTint = if (isDark) Color(0xFF9A9AA1) else Color(0xFF667085),
                    )
                    Spacer(modifier = Modifier.size(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.app_settings_clear_assistant),
                            style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                            color = onScreenBg,
                        )
                        Text(
                            text = stringResource(R.string.app_settings_clear_assistant_sub, assistantMessageCount),
                            style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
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
        }

        Spacer(modifier = Modifier.height(9.dp))

        // Section: Bảo mật
        SettingsSectionLabel(
            text = stringResource(R.string.app_settings_section_security),
            color = if (isDark) Color(0xFF9A9AA1) else Color(0xFF667085),
        )

        Spacer(modifier = Modifier.height(10.dp))

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = cardBg,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 180.dp),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SettingsSwitchRow(
                    iconRes = R.drawable.ic_lock,
                    bgColor = if (isDark) Color(0xFF172C2F) else Color(0xFFEAF8F5),
                    iconTint = if (isDark) Color(0xFF8BE2E3) else Color(0xFF006B6D),
                    title = stringResource(R.string.app_settings_biometric),
                    titleColor = onScreenBg,
                    checked = biometricUnlock,
                    onCheckedChange = { biometricUnlock = it },
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(role = Role.Button) { showLanguageDialog = true },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SettingsVectorIconBox(
                        icon = Icons.Outlined.Language,
                        bgColor = if (isDark) Color(0xFF183435) else Color(0xFFCAF0E9),
                        iconTint = if (isDark) Color(0xFF8BE2E3) else Color(0xFF006B6D),
                    )
                    Spacer(modifier = Modifier.size(12.dp))
                    Text(
                        text = stringResource(R.string.app_settings_language_label),
                        style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                        color = onScreenBg,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        painter = painterResource(R.drawable.ic_chevron_right),
                        contentDescription = null,
                        tint = extended.textMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp)),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SettingsVectorIconBox(
                        icon = Icons.Outlined.Smartphone,
                        bgColor = if (isDark) Color(0xFF183435) else Color(0xFFCAF0E9),
                        iconTint = if (isDark) Color(0xFF8BE2E3) else Color(0xFF006B6D),
                    )
                    Spacer(modifier = Modifier.size(12.dp))
                    Text(
                        text = stringResource(R.string.app_settings_devices),
                        style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                        color = onScreenBg,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        text = stringResource(R.string.app_settings_devices_sub),
                        style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                        color = extended.textMuted,
                    )
                    Spacer(modifier = Modifier.size(6.dp))
                    Icon(
                        painter = painterResource(R.drawable.ic_chevron_right),
                        contentDescription = null,
                        tint = extended.textMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onSignOut),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SettingsDrawableIconBox(
                        iconRes = R.drawable.ic_logout,
                        bgColor = if (isDark) Color(0xFF422323) else Color(0xFFFEE4E2),
                        iconTint = dangerColor,
                    )
                    Spacer(modifier = Modifier.size(12.dp))
                    Text(
                        text = stringResource(R.string.app_settings_logout),
                        style = GlueckTextStyles.title15SemiBold.scaledForEasyMode().copy(
                            letterSpacing = (-0.47).sp,
                        ),
                        color = dangerColor,
                    )
                }
            }
        }
    }

    if (showLanguageDialog) {
        LanguagePickerDialog(
            currentPreference = languagePreference,
            onSelectPreference = {
                showLanguageDialog = false
                onSelectLanguage(it)
            },
            easyMode = easyMode,
            onToggleEasyMode = onToggleEasyMode,
            onDismiss = { showLanguageDialog = false },
        )
    }
}

@Composable
private fun SettingsSectionLabel(
    text: String,
    color: Color,
) {
    Text(
        text = text,
        style = GlueckTextStyles.label13SemiBold.scaledForEasyMode().copy(
            letterSpacing = (-0.49).sp,
        ),
        color = color,
        modifier = Modifier
            .padding(start = 4.dp)
            .semantics { heading() },
    )
}

@Composable
private fun SettingsDrawableIconBox(
    @DrawableRes iconRes: Int,
    bgColor: Color,
    iconTint: Color,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        modifier = Modifier.size(38.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun SettingsVectorIconBox(
    icon: ImageVector,
    bgColor: Color,
    iconTint: Color,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        modifier = Modifier.size(38.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    @DrawableRes iconRes: Int,
    bgColor: Color,
    iconTint: Color,
    title: String,
    titleColor: Color,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String? = null,
) {
    val extended = GlueckTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsDrawableIconBox(iconRes = iconRes, bgColor = bgColor, iconTint = iconTint)
        Spacer(modifier = Modifier.size(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                color = titleColor,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                    color = extended.textMuted,
                )
            }
        }
        GlueckSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

@Composable
private fun SettingsVectorSwitchRow(
    icon: ImageVector,
    bgColor: Color,
    iconTint: Color,
    title: String,
    titleColor: Color,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsVectorIconBox(icon = icon, bgColor = bgColor, iconTint = iconTint)
        Spacer(modifier = Modifier.size(12.dp))
        Text(
            text = title,
            style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
            color = titleColor,
            modifier = Modifier.weight(1f),
        )
        GlueckSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}

@Composable
private fun ThemeSegmentedPill(
    selected: AppThemeMode,
    isDark: Boolean,
    onSelect: (AppThemeMode) -> Unit,
) {
    val trackBg = if (isDark) Color(0xFF28282B) else Color(0xFFF2F4F7)
    val activeBg = if (isDark) Color(0xFFF5F5F7) else Color(0xFF141B2B)
    val activeTextColor = if (isDark) Color(0xFF111112) else Color.White
    val inactiveTextColor = if (isDark) Color(0xFF9A9AA1) else Color(0xFF667085)

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = trackBg,
        modifier = Modifier
            .widthIn(min = 171.dp)
            .heightIn(min = 36.dp),
    ) {
        Row(
            modifier = Modifier.padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(
                AppThemeMode.LIGHT to R.string.app_settings_theme_light,
                AppThemeMode.DARK to R.string.app_settings_theme_dark,
                AppThemeMode.SYSTEM to R.string.app_settings_theme_system,
            ).forEach { (mode, labelRes) ->
                val isSelected = selected == mode
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .heightIn(min = 30.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .background(if (isSelected) activeBg else Color.Transparent)
                        .clickable { onSelect(mode) }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = stringResource(labelRes),
                        style = GlueckTextStyles.label13SemiBold.scaledForEasyMode().copy(
                            letterSpacing = (-0.55).sp,
                        ),
                        color = if (isSelected) activeTextColor else inactiveTextColor,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true, locale = "vi")
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "vi")
@Composable
private fun SettingsScreenPreview() {
    GlueckTheme {
        SettingsScreen(
            themeMode = AppThemeMode.LIGHT,
            onSelectThemeMode = {},
            languagePreference = AppLanguagePreference.VIETNAMESE,
            onSelectLanguage = {},
            easyMode = false,
            onToggleEasyMode = {},
            onBack = {},
        )
    }
}
