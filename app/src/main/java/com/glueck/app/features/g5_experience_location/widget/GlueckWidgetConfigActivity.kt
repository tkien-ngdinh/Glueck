package com.glueck.app.features.g5_experience_location.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.data.AppThemeMode
import com.glueck.app.core.data.EasyModeManager
import com.glueck.app.core.data.ThemeModeManager
import com.glueck.app.core.designsystem.GlueckTextStyles
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.designsystem.scaledForEasyMode
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckCard
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.core.ui.GlueckSwitch
import com.glueck.app.core.ui.GlueckSegmentedTabs
import com.glueck.app.core.ui.glueckPageBackground
import com.glueck.app.core.ui.glueckProfileHeroMesh
import com.glueck.app.features.g5_experience_location.model.HomeProfileOption
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.launch

/**
 * Per-instance configuration screen for the C13 Glance AppWidget (Figma V2: C13-WIDGET-CONFIG).
 * Also opens from S13 when [AppWidgetManager.EXTRA_APPWIDGET_ID] is absent so users can preview
 * and pin a new widget to their home screen.
 *
 * Security invariant: lists ONLY profiles directly owned by the signed-in account.
 */
private const val PIN_SUCCESS_REQUEST_CODE = 13301

@AndroidEntryPoint
class GlueckWidgetConfigActivity : ComponentActivity() {

    @Inject lateinit var authRepository: AuthRepository
    @Inject lateinit var easyModeManager: EasyModeManager
    @Inject lateinit var themeModeManager: ThemeModeManager
    @Inject lateinit var configStore: WidgetConfigStore
    @Inject lateinit var snapshotBuilder: WidgetSnapshotBuilder
    @Inject lateinit var widgetCoordinator: GlueckWidgetCoordinator
    @Inject lateinit var refreshScheduler: WidgetRefreshScheduler

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val appWidgetId = intent?.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        setResult(RESULT_CANCELED)

        setContent {
            val easyMode by easyModeManager.easyMode.collectAsStateWithLifecycle()
            val themeMode by themeModeManager.themeMode.collectAsStateWithLifecycle()
            val darkTheme = when (themeMode) {
                AppThemeMode.LIGHT -> false
                AppThemeMode.DARK -> true
                AppThemeMode.SYSTEM -> isSystemInDarkTheme()
            }
            val session by authRepository.currentSession.collectAsStateWithLifecycle()
            val scope = rememberCoroutineScope()
            val context = LocalContext.current

            var loading by remember { mutableStateOf(true) }
            var saving by remember { mutableStateOf(false) }
            var ownedProfiles by remember { mutableStateOf<List<HomeProfileOption>>(emptyList()) }
            var selectedProfileId by remember { mutableStateOf<String?>(null) }
            var layoutStyle by remember { mutableStateOf(WidgetLayoutStyle.WIDE) }
            var hideSensitive by remember { mutableStateOf(true) }
            var showEmergency by remember { mutableStateOf(true) }
            var feedbackRes by remember { mutableStateOf<Int?>(null) }

            LaunchedEffect(session.isSignedIn, session.uid, appWidgetId) {
                loading = true
                if (!session.isSignedIn || session.uid.isBlank()) {
                    ownedProfiles = emptyList()
                    selectedProfileId = null
                    loading = false
                    return@LaunchedEffect
                }
                val existing = if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                    configStore.getConfiguration(appWidgetId)
                } else {
                    null
                }
                if (existing != null && existing.accountId == session.uid) {
                    layoutStyle = existing.layoutStyle
                    hideSensitive = existing.hideSensitiveDetails
                    showEmergency = existing.showEmergencyContactButton
                }
                val profiles = snapshotBuilder.listEligibleOwnedProfiles(session.uid).getOrDefault(emptyList())
                ownedProfiles = profiles
                selectedProfileId = when {
                    existing != null && profiles.any { it.profileId == existing.profileId } -> existing.profileId
                    session.activeProfileId != null && profiles.any { it.profileId == session.activeProfileId } -> session.activeProfileId
                    else -> profiles.firstOrNull()?.profileId
                }
                loading = false
            }

            GlueckTheme(darkTheme = darkTheme, easyMode = easyMode) {
                WidgetConfigScreen(
                    isSignedIn = session.isSignedIn,
                    isPinMode = appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID,
                    loading = loading,
                    saving = saving,
                    ownedProfiles = ownedProfiles,
                    selectedProfileId = selectedProfileId,
                    layoutStyle = layoutStyle,
                    hideSensitiveDetails = hideSensitive,
                    showEmergencyShortcut = showEmergency,
                    feedbackRes = feedbackRes,
                    onBack = { finish() },
                    onSelectProfile = { selectedProfileId = it },
                    onSelectLayout = { layoutStyle = it },
                    onToggleHideSensitive = { hideSensitive = it },
                    onToggleShowEmergency = { showEmergency = it },
                    onSave = {
                        val targetProfile = ownedProfiles.firstOrNull { it.profileId == selectedProfileId }
                            ?: return@WidgetConfigScreen
                        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
                            val awm = AppWidgetManager.getInstance(context)
                            val provider = ComponentName(context, GlueckHomeWidgetReceiver::class.java)
                            val pinned = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                                awm.isRequestPinAppWidgetSupported
                            ) {
                                val callbackIntent = GlueckWidgetPinResultReceiver.buildPinCallbackIntent(
                                    context = context,
                                    accountId = session.uid,
                                    profileId = targetProfile.profileId,
                                    profileDisplayName = targetProfile.displayName,
                                    layoutStyle = layoutStyle,
                                    hideSensitiveDetails = hideSensitive,
                                    showEmergencyContactButton = showEmergency,
                                )
                                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                        PendingIntent.FLAG_MUTABLE
                                    } else {
                                        0
                                    }
                                val successCallback = PendingIntent.getBroadcast(
                                    context,
                                    PIN_SUCCESS_REQUEST_CODE,
                                    callbackIntent,
                                    flags,
                                )
                                awm.requestPinAppWidget(provider, null, successCallback)
                            } else {
                                false
                            }
                            feedbackRes = if (pinned) {
                                R.string.g5_widget_pin_sent
                            } else {
                                R.string.g5_widget_pin_unsupported
                            }
                        } else {
                            saving = true
                            scope.launch {
                                val config = WidgetConfiguration(
                                    appWidgetId = appWidgetId,
                                    accountId = session.uid,
                                    profileId = targetProfile.profileId,
                                    profileDisplayName = targetProfile.displayName,
                                    layoutStyle = layoutStyle,
                                    hideSensitiveDetails = hideSensitive,
                                    showEmergencyContactButton = showEmergency,
                                    updatedAtEpochMillis = System.currentTimeMillis(),
                                )
                                configStore.saveConfiguration(config)
                                widgetCoordinator.refreshAllWidgets()
                                refreshScheduler.enqueuePeriodic()
                                setResult(
                                    RESULT_OK,
                                    Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId),
                                )
                                saving = false
                                finish()
                            }
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun WidgetConfigScreen(
    isSignedIn: Boolean,
    isPinMode: Boolean,
    loading: Boolean,
    saving: Boolean,
    ownedProfiles: List<HomeProfileOption>,
    selectedProfileId: String?,
    layoutStyle: WidgetLayoutStyle,
    hideSensitiveDetails: Boolean,
    showEmergencyShortcut: Boolean,
    feedbackRes: Int?,
    onBack: () -> Unit,
    onSelectProfile: (String) -> Unit,
    onSelectLayout: (WidgetLayoutStyle) -> Unit,
    onToggleHideSensitive: (Boolean) -> Unit,
    onToggleShowEmergency: (Boolean) -> Unit,
    onSave: () -> Unit,
) {
    val spacing = GlueckTheme.spacing
    val extended = GlueckTheme.colors
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    val onScreenBg = MaterialTheme.colorScheme.onBackground
    val cardBg = MaterialTheme.colorScheme.surface
    val selectedProfile = ownedProfiles.firstOrNull { it.profileId == selectedProfileId }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (isDark) {
                    Modifier.glueckPageBackground(showBottomGlow = true)
                } else {
                    Modifier.background(MaterialTheme.colorScheme.background)
                },
            )
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = spacing.screenPadding, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(spacing.lg),
        ) {
            // Back button matching Figma S12/S16
            Surface(
                shape = CircleShape,
                color = cardBg,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onBack),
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

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.g5_widget_config_title),
                    style = MaterialTheme.typography.headlineMedium.scaledForEasyMode().copy(
                        fontWeight = FontWeight.Bold,
                    ),
                    color = onScreenBg,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = stringResource(R.string.g5_widget_config_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = extended.textMuted,
                )
            }

            if (loading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            } else if (!isSignedIn) {
                GlueckCard(border = null) {
                    Text(
                        text = stringResource(R.string.g5_widget_signed_out_notice),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            } else if (ownedProfiles.isEmpty()) {
                GlueckCard(border = null) {
                    Text(
                        text = stringResource(R.string.g5_widget_no_owned_profiles),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            } else {
                // Hero Mesh Live Preview Card (Figma V2 C13-WIDGET-CONFIG)
                val layoutLabel = if (layoutStyle == WidgetLayoutStyle.COMPACT) {
                    stringResource(R.string.g5_widget_layout_compact)
                } else {
                    stringResource(R.string.g5_widget_layout_wide)
                }
                val previewSubtitle = if (hideSensitiveDetails) {
                    stringResource(R.string.g5_widget_layout_wide_masked, layoutLabel)
                } else {
                    stringResource(R.string.g5_widget_layout_wide_visible, layoutLabel)
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 84.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .glueckProfileHeroMesh(cornerRadius = 24.dp)
                        .padding(horizontal = 18.dp, vertical = 16.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color.White.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                            modifier = Modifier.size(44.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Outlined.GridView,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = selectedProfile?.displayName.orEmpty(),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White,
                            )
                            Text(
                                text = previewSubtitle,
                                style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
                                color = Color.White.copy(alpha = 0.92f),
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = Color.White,
                        ) {
                            Text(
                                text = stringResource(R.string.g5_widget_preview_badge),
                                style = GlueckTextStyles.badge11SemiBold.scaledForEasyMode(),
                                color = extended.heroBadgeText,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                }

                // Section 1: Owned Profile & Layout
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.g5_widget_section_profile_layout),
                        style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                        color = extended.textSecondary,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    GlueckCard(border = null) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            ownedProfiles.forEachIndexed { idx, profile ->
                                val selected = profile.profileId == selectedProfileId
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable { onSelectProfile(profile.profileId) }
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(extended.brandSoft),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Person,
                                            contentDescription = null,
                                            tint = extended.onBrandSoft,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = profile.displayName,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = stringResource(R.string.g5_widget_owner_role),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = extended.textMuted,
                                        )
                                    }
                                    if (selected) {
                                        GlueckStatusBadge(
                                            text = stringResource(R.string.g5_widget_selected_badge),
                                            tone = GlueckBadgeTone.Success,
                                        )
                                    }
                                }
                                if (idx < ownedProfiles.lastIndex) {
                                    HorizontalDivider(color = extended.cardBorder)
                                }
                            }

                            HorizontalDivider(color = extended.cardBorder)

                            GlueckSegmentedTabs(
                                options = listOf(
                                    stringResource(R.string.g5_widget_layout_compact),
                                    stringResource(R.string.g5_widget_layout_wide),
                                ),
                                selectedIndex = if (layoutStyle == WidgetLayoutStyle.COMPACT) 0 else 1,
                                onSelect = { index ->
                                    onSelectLayout(
                                        if (index == 0) WidgetLayoutStyle.COMPACT else WidgetLayoutStyle.WIDE,
                                    )
                                },
                            )
                        }
                    }
                }

                // Section 2: Privacy toggles
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.g5_widget_section_privacy),
                        style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                        color = extended.textSecondary,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    GlueckCard(border = null) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(extended.brandSoft),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.VisibilityOff,
                                        contentDescription = null,
                                        tint = extended.onBrandSoft,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.g5_widget_hide_sensitive_title),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = stringResource(R.string.g5_widget_hide_sensitive_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = extended.textMuted,
                                    )
                                }
                                GlueckSwitch(
                                    checked = hideSensitiveDetails,
                                    onCheckedChange = onToggleHideSensitive,
                                )
                            }

                            HorizontalDivider(color = extended.cardBorder)

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(extended.shareAccentContainer),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Shield,
                                        contentDescription = null,
                                        tint = extended.onShareAccentContainer,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.g5_widget_show_emergency_title),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = stringResource(R.string.g5_widget_show_emergency_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = extended.textMuted,
                                    )
                                }
                                GlueckSwitch(
                                    checked = showEmergencyShortcut,
                                    onCheckedChange = onToggleShowEmergency,
                                )
                            }
                        }
                    }
                }

                // Owned-only info callout (S16 style)
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = cardBg,
                    border = BorderStroke(1.dp, extended.cardBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .glueckProfileHeroMesh(cornerRadius = 18.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_sparkle),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.g5_widget_owned_only_title),
                                style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(R.string.g5_widget_owned_only_desc),
                                style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                                color = extended.textSecondary,
                            )
                        }
                    }
                }

                if (feedbackRes != null) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = extended.brandSoft,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(feedbackRes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = extended.onBrandSoft,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }

        if (!loading && isSignedIn && ownedProfiles.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = spacing.screenPadding, vertical = 12.dp),
            ) {
                GlueckButton(
                    text = stringResource(
                        if (isPinMode) R.string.g5_widget_pin_action else R.string.g5_widget_save_action,
                    ),
                    onClick = onSave,
                    loading = saving,
                    enabled = !saving && selectedProfileId != null,
                    shape = RoundedCornerShape(27.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 54.dp),
                )
            }
        }
    }
}
