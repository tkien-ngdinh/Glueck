package com.glueck.app.features.g4_care_coordination.ui.common

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalResources
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.glueck.app.R
import com.glueck.app.core.designsystem.GlueckTextStyles
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.designsystem.scaledForEasyMode
import com.glueck.app.core.ui.GlueckCard
import com.glueck.app.core.ui.GlueckSwitch
import com.glueck.app.core.ui.GlueckTealIconBox
import com.glueck.app.core.ui.glueckPageBackground

/**
 * Snapshot of the 4 system permission toggles displayed on `APP-PERMISSIONS`.
 */
data class AppPermissionsUiState(
    val locationGranted: Boolean = true,
    val notificationsGranted: Boolean = true,
    val microphoneGranted: Boolean = true,
    val cameraGranted: Boolean = false,
    val statusBannerText: String? = null,
    val showOpenSettingsAction: Boolean = false,
)

/**
 * Stateful route entry point for `APP-PERMISSIONS` · Quyền và thông báo (Figma 2074:1716 / 2074:1834).
 *
 * Strictly opens Android runtime permission dialogs only in response to an explicit user toggle action,
 * and refreshes live grant state whenever the user returns from system Settings.
 *
 * @param onSkip Invoked when user taps "Để sau".
 * @param onEnterApp Invoked when user taps "Vào Glueck".
 * @param modifier Optional root modifier.
 */
@Composable
fun AppPermissionsScreen(
    onSkip: () -> Unit,
    onEnterApp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val locationLabel = stringResource(R.string.app_permissions_location_title)
    val notificationsLabel = stringResource(R.string.app_permissions_notifications_title)
    val micLabel = stringResource(R.string.app_permissions_mic_title)
    val cameraLabel = stringResource(R.string.app_permissions_camera_title)
    val settingsHint = stringResource(R.string.app_permissions_open_settings_hint)

    var uiState by remember { mutableStateOf(readSystemPermissions(context)) }

    fun refreshFromSystem(banner: String? = null, showSettings: Boolean = false) {
        uiState = readSystemPermissions(context).copy(
            statusBannerText = banner,
            showOpenSettingsAction = showSettings,
        )
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshFromSystem()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val locationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        val granted = results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            results[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        val msg = resources.getString(
            if (granted) R.string.app_permissions_granted_msg else R.string.app_permissions_denied_msg,
            locationLabel,
        )
        refreshFromSystem(banner = msg, showSettings = !granted)
    }

    val notificationsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val msg = resources.getString(
            if (granted) R.string.app_permissions_granted_msg else R.string.app_permissions_denied_msg,
            notificationsLabel,
        )
        refreshFromSystem(banner = msg, showSettings = !granted)
    }

    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val msg = resources.getString(
            if (granted) R.string.app_permissions_granted_msg else R.string.app_permissions_denied_msg,
            micLabel,
        )
        refreshFromSystem(banner = msg, showSettings = !granted)
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        val msg = resources.getString(
            if (granted) R.string.app_permissions_granted_msg else R.string.app_permissions_denied_msg,
            cameraLabel,
        )
        refreshFromSystem(banner = msg, showSettings = !granted)
    }

    AppPermissionsContent(
        state = uiState,
        onToggleLocation = { wantEnabled ->
            if (wantEnabled && !uiState.locationGranted) {
                locationLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION,
                    ),
                )
            } else {
                refreshFromSystem(banner = settingsHint, showSettings = true)
            }
        },
        onToggleNotifications = { wantEnabled ->
            if (wantEnabled && !uiState.notificationsGranted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notificationsLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                refreshFromSystem(banner = settingsHint, showSettings = true)
            }
        },
        onToggleMicrophone = { wantEnabled ->
            if (wantEnabled && !uiState.microphoneGranted) {
                micLauncher.launch(Manifest.permission.RECORD_AUDIO)
            } else {
                refreshFromSystem(banner = settingsHint, showSettings = true)
            }
        },
        onToggleCamera = { wantEnabled ->
            if (wantEnabled && !uiState.cameraGranted) {
                cameraLauncher.launch(Manifest.permission.CAMERA)
            } else {
                refreshFromSystem(banner = settingsHint, showSettings = true)
            }
        },
        onOpenAppSettings = { openAppPermissionSettings(context) },
        onSkip = onSkip,
        onEnterApp = onEnterApp,
        modifier = modifier,
    )
}

/**
 * Stateless Figma-aligned UI for `APP-PERMISSIONS` (2074:1716 Light / 2074:1834 Dark).
 */
@Composable
fun AppPermissionsContent(
    state: AppPermissionsUiState,
    onToggleLocation: (Boolean) -> Unit,
    onToggleNotifications: (Boolean) -> Unit,
    onToggleMicrophone: (Boolean) -> Unit,
    onToggleCamera: (Boolean) -> Unit,
    onOpenAppSettings: () -> Unit,
    onSkip: () -> Unit,
    onEnterApp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f

    Column(
        modifier = modifier
            .fillMaxSize()
            .glueckPageBackground(showBottomGlow = true)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(start = spacing.screenPadding, end = spacing.screenPadding, top = 11.dp, bottom = spacing.md),
        ) {
            // Top bar: Step 2/2 pill + Glueck Brand Mark
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppOnboardingStepPill(
                    activeStep = 2,
                    label = stringResource(R.string.app_permissions_step),
                )
                GlueckTealIconBox(
                    iconRes = R.drawable.ic_nav_tracking,
                    sizeDp = 44,
                    iconSizeDp = 24,
                    cornerRadiusDp = 14.dp,
                    useBrandMark = true,
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Headline & subtitle
            Text(
                text = stringResource(R.string.app_permissions_title),
                style = MaterialTheme.typography.displaySmall.copy(letterSpacing = (-0.96).sp),
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.app_permissions_subtitle),
                style = GlueckTextStyles.body15Regular.scaledForEasyMode(),
                color = extended.textMuted,
            )

            Spacer(modifier = Modifier.height(18.dp))

            // 4 System Permission rows card
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surface,
                border = null,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(22.dp),
                ) {
                    PermissionToggleRow(
                        iconRes = R.drawable.ic_map_pin,
                        iconBg = if (isDark) Color(0xFF172C2F) else Color(0xFFEAF8F5),
                        iconTint = if (isDark) Color(0xFF8BE2E3) else Color(0xFF006B6D),
                        title = stringResource(R.string.app_permissions_location_title),
                        subtitle = stringResource(R.string.app_permissions_location_sub),
                        checked = state.locationGranted,
                        onCheckedChange = onToggleLocation,
                        switchTestTag = "perm_switch_location",
                    )
                    PermissionToggleRow(
                        iconRes = R.drawable.ic_bell,
                        iconBg = if (isDark) Color(0xFF3B2C1B) else Color(0xFFFEF3C7),
                        iconTint = if (isDark) Color(0xFFFDB022) else Color(0xFFB45309),
                        title = stringResource(R.string.app_permissions_notifications_title),
                        subtitle = stringResource(R.string.app_permissions_notifications_sub),
                        checked = state.notificationsGranted,
                        onCheckedChange = onToggleNotifications,
                        switchTestTag = "perm_switch_notifications",
                    )
                    PermissionToggleRow(
                        iconRes = R.drawable.ic_mic,
                        iconBg = if (isDark) Color(0xFF172C2F) else Color(0xFFEAF8F5),
                        iconTint = if (isDark) Color(0xFF8BE2E3) else Color(0xFF006B6D),
                        title = stringResource(R.string.app_permissions_mic_title),
                        subtitle = stringResource(R.string.app_permissions_mic_sub),
                        checked = state.microphoneGranted,
                        onCheckedChange = onToggleMicrophone,
                        switchTestTag = "perm_switch_microphone",
                    )
                    PermissionToggleRow(
                        iconRes = R.drawable.ic_camera,
                        iconBg = if (isDark) Color(0xFF172C2F) else Color(0xFFDDF7F3),
                        iconTint = if (isDark) Color(0xFF49C8C3) else Color(0xFF006B6D),
                        title = stringResource(R.string.app_permissions_camera_title),
                        subtitle = stringResource(R.string.app_permissions_camera_sub),
                        checked = state.cameraGranted,
                        onCheckedChange = onToggleCamera,
                        switchTestTag = "perm_switch_camera",
                    )
                }
            }

            if (!state.statusBannerText.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(14.dp))
                GlueckCard(containerColor = MaterialTheme.colorScheme.surface) {
                    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                        Text(
                            text = state.statusBannerText,
                            style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                            color = extended.textSecondary,
                        )
                        if (state.showOpenSettingsAction) {
                            TextButton(onClick = onOpenAppSettings) {
                                Text(
                                    text = stringResource(R.string.app_permissions_open_settings_btn),
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            }
                        }
                    }
                }
            }

            Box(modifier = Modifier.height(1.dp).testTag("scroll_bottom_anchor"))
        }

        // Bottom actions: "Để sau" + "Vào Glueck" pill CTA
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = spacing.screenPadding, end = spacing.screenPadding, top = spacing.sm, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .heightIn(min = spacing.minTouchTarget)
                    .clip(RoundedCornerShape(999.dp))
                    .clickable(onClick = onSkip)
                    .padding(horizontal = 24.dp),
            ) {
                Text(
                    text = stringResource(R.string.app_common_skip),
                    style = GlueckTextStyles.label15Medium.scaledForEasyMode(),
                    color = extended.textSecondary,
                )
            }
            Button(
                onClick = onEnterApp,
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
                    text = stringResource(R.string.app_permissions_enter_cta),
                    style = MaterialTheme.typography.titleMedium,
                    color = extended.onSaveCta,
                )
            }
        }
    }
}

@Composable
private fun PermissionToggleRow(
    @DrawableRes iconRes: Int,
    iconBg: Color,
    iconTint: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    switchTestTag: String,
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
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
            modifier = Modifier.testTag(switchTestTag),
        )
    }
}

private fun readSystemPermissions(context: Context): AppPermissionsUiState {
    fun has(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    val location = has(Manifest.permission.ACCESS_FINE_LOCATION) || has(Manifest.permission.ACCESS_COARSE_LOCATION)
    val notifications = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        has(Manifest.permission.POST_NOTIFICATIONS)
    } else {
        true
    }
    return AppPermissionsUiState(
        locationGranted = location,
        notificationsGranted = notifications,
        microphoneGranted = has(Manifest.permission.RECORD_AUDIO),
        cameraGranted = has(Manifest.permission.CAMERA),
    )
}

private fun openAppPermissionSettings(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

private const val PREVIEW_DEVICE = "spec:width=412dp,height=915dp,dpi=420"

@Preview(name = "APP-PERMISSIONS Light Normal", showBackground = true, device = PREVIEW_DEVICE)
@Composable
private fun PreviewAppPermissionsLight() {
    GlueckTheme(darkTheme = false, easyMode = false) {
        AppPermissionsContent(AppPermissionsUiState(), {}, {}, {}, {}, {}, {}, {})
    }
}

@Preview(name = "APP-PERMISSIONS Dark Normal", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, device = PREVIEW_DEVICE)
@Composable
private fun PreviewAppPermissionsDark() {
    GlueckTheme(darkTheme = true, easyMode = false) {
        AppPermissionsContent(AppPermissionsUiState(), {}, {}, {}, {}, {}, {}, {})
    }
}

@Preview(name = "APP-PERMISSIONS Light EasyMode", showBackground = true, device = PREVIEW_DEVICE)
@Composable
private fun PreviewAppPermissionsEasy() {
    GlueckTheme(darkTheme = false, easyMode = true) {
        AppPermissionsContent(AppPermissionsUiState(), {}, {}, {}, {}, {}, {}, {})
    }
}
