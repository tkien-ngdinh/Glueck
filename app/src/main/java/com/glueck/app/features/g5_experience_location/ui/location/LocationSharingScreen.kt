package com.glueck.app.features.g5_experience_location.ui.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.res.Configuration
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Directions
import androidx.compose.material.icons.outlined.LocationOff
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.glueck.app.R
import com.glueck.app.core.contracts.LocationPoint
import com.glueck.app.core.contracts.LocationShareMode
import com.glueck.app.core.contracts.LocationShareSession
import com.glueck.app.core.contracts.LocationShareStatus
import com.glueck.app.core.contracts.LocationShareTtl
import com.glueck.app.core.designsystem.GlueckTextStyles
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.designsystem.scaledForEasyMode
import com.glueck.app.core.ui.GlueckAvatar
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g5_experience_location.location.LocationForegroundService
import com.glueck.app.features.g5_experience_location.location.LocationHelpers
import com.glueck.app.features.g5_experience_location.ui.common.G5ChoiceChip
import com.glueck.app.features.g5_experience_location.ui.common.G5Notice
import com.glueck.app.features.g5_experience_location.ui.common.G5StateHost
import com.glueck.app.features.g5_experience_location.ui.common.g5FormatTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@SuppressLint("HardwareIds")
@Composable
fun LocationSharingRoute(
    onBack: () -> Unit,
    viewModel: LocationSharingViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val navLabel = stringResource(R.string.g5_s24_ha_name)

    val state by viewModel.state.collectAsStateWithLifecycle()
    val mode by viewModel.selectedMode.collectAsStateWithLifecycle()
    val ttl by viewModel.selectedTtl.collectAsStateWithLifecycle()
    val isEmergencySos by viewModel.isEmergencySos.collectAsStateWithLifecycle()
    val hasLocationPermission by viewModel.hasLocationPermission.collectAsStateWithLifecycle()
    val isGpsEnabled by viewModel.isGpsEnabled.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val isError by viewModel.isErrorMessage.collectAsStateWithLifecycle()
    var resolvingInitialFix by rememberSaveable { mutableStateOf(false) }

    val deviceId = remember(context) {
        Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
            ?.takeIf { it.isNotBlank() }
            ?: "android-device"
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { _ ->
        viewModel.updateLocationPermission(LocationHelpers.hasLocationPermission(context))
        viewModel.updateGpsEnabled(LocationHelpers.isGpsEnabled(context))
    }

    val requestLocationPermissions = {
        val perms = buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
        permissionLauncher.launch(perms)
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.updateLocationPermission(LocationHelpers.hasLocationPermission(context))
                viewModel.updateGpsEnabled(LocationHelpers.isGpsEnabled(context))
                viewModel.refreshSilently()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                delay(6_000L)
                viewModel.refreshSilently()
            }
        }
    }

    LocationSharingScreen(
        state = state,
        selectedMode = mode,
        selectedTtl = ttl,
        isEmergencySos = isEmergencySos,
        hasLocationPermission = hasLocationPermission,
        isGpsEnabled = isGpsEnabled,
        busy = busy || resolvingInitialFix,
        messageRes = message,
        isErrorMessage = isError,
        onBack = onBack,
        onRetry = viewModel::retry,
        onSelectMode = viewModel::selectMode,
        onSelectTtl = viewModel::selectTtl,
        onToggleSos = viewModel::setEmergencySos,
        onRequestPermission = requestLocationPermissions,
        onOpenAppSettings = { LocationHelpers.openAppSettings(context) },
        onOpenLocationSettings = { LocationHelpers.openLocationSettings(context) },
        onStartSharing = {
            if (busy || resolvingInitialFix) return@LocationSharingScreen
            if (!LocationHelpers.hasLocationPermission(context)) {
                requestLocationPermissions()
                return@LocationSharingScreen
            }
            if (!LocationHelpers.isGpsEnabled(context)) {
                viewModel.updateGpsEnabled(false)
                return@LocationSharingScreen
            }
            resolvingInitialFix = true
            scope.launch {
                val initial = try {
                    LocationHelpers.getCurrentPointOrNull(
                        context = context,
                        sequence = 1L,
                        highAccuracy = isEmergencySos,
                    )
                } finally {
                    resolvingInitialFix = false
                }
                viewModel.startSharing(
                    deviceId = deviceId,
                    initialPoint = initial,
                    onStarted = { session ->
                        if (session.mode == LocationShareMode.LIVE) {
                            LocationForegroundService.start(
                                context = context,
                                shareId = session.shareId,
                                actorId = session.ownerAccountId,
                                profileId = session.profileId,
                                expiresAtEpochMillis = session.expiresAtEpochMillis,
                                initialSequence = session.lastSequence,
                                isEmergencySos = session.isEmergencySos,
                            )
                        }
                    },
                )
            }
        },
        onUpdatePoint = viewModel::simulatePointUpdate,
        onStopSharing = { shareId ->
            viewModel.stopSharing(
                shareId = shareId,
                onStopped = { actorId ->
                    LocationForegroundService.stop(
                        context = context,
                        shareId = shareId,
                        actorId = actorId,
                        notifyRemoteStop = false,
                    )
                },
            )
        },
        onOpenNavigation = { point ->
            if (point == null) {
                viewModel.showNavigationUnavailable()
                return@LocationSharingScreen
            }
            val opened = LocationHelpers.openExternalNavigation(
                context = context,
                latitude = point.latitude,
                longitude = point.longitude,
                label = navLabel,
            )
            if (!opened) {
                viewModel.showNavigationUnavailable()
            }
        },
        onShareExternalLink = { point ->
            if (point == null) {
                viewModel.showNavigationUnavailable()
                return@LocationSharingScreen
            }
            val shared = LocationHelpers.shareExternalLocationLink(
                context = context,
                latitude = point.latitude,
                longitude = point.longitude,
                label = navLabel,
            )
            if (!shared) {
                viewModel.showNavigationUnavailable()
            }
        },
    )
}

@Composable
fun LocationSharingScreen(
    state: UiState<List<LocationShareSession>>,
    selectedMode: LocationShareMode,
    selectedTtl: LocationShareTtl,
    busy: Boolean,
    messageRes: Int?,
    isErrorMessage: Boolean,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onSelectMode: (LocationShareMode) -> Unit,
    onSelectTtl: (LocationShareTtl) -> Unit,
    onStartSharing: () -> Unit,
    onUpdatePoint: (String) -> Unit,
    onStopSharing: (String) -> Unit,
    isEmergencySos: Boolean = false,
    hasLocationPermission: Boolean = true,
    isGpsEnabled: Boolean = true,
    onToggleSos: (Boolean) -> Unit = {},
    onRequestPermission: () -> Unit = {},
    onOpenAppSettings: () -> Unit = {},
    onOpenLocationSettings: () -> Unit = {},
    onOpenNavigation: (LocationPoint?) -> Unit = {},
    onShareExternalLink: (LocationPoint?) -> Unit = {},
) {
    val isPreview = LocalInspectionMode.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    val isEasy = GlueckTheme.isEasyMode
    val colors = GlueckTheme.colors
    val mapBg = MaterialTheme.colorScheme.background
    val sheetBg = MaterialTheme.colorScheme.surface
    val onSheetBg = MaterialTheme.colorScheme.onSurface
    val streetLabelColor = colors.textMuted

    val sessions = (state as? UiState.Success)?.data.orEmpty()
    val activeSession = sessions.firstOrNull { it.status == LocationShareStatus.ACTIVE }

    var actionFeedbackRes by rememberSaveable { mutableStateOf<Int?>(null) }
    var confirmStopSosShareId by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingExternalPoint by remember { mutableStateOf<LocationPoint?>(null) }

    LaunchedEffect(activeSession?.shareId) {
        pendingExternalPoint = null
    }

    val requestStop: () -> Unit = {
        val current = activeSession
        if (current != null) {
            if (current.isEmergencySos) {
                confirmStopSosShareId = current.shareId
            } else {
                actionFeedbackRes = null
                onStopSharing(current.shareId)
            }
        }
    }

    // Real 1-second TTL countdown ticker for active sessions
    var nowMillis by remember(activeSession?.shareId) {
        mutableLongStateOf(System.currentTimeMillis())
    }
    LaunchedEffect(activeSession?.shareId, activeSession?.expiresAtEpochMillis) {
        val expiresAt = activeSession?.expiresAtEpochMillis ?: return@LaunchedEffect
        while (true) {
            val current = System.currentTimeMillis()
            nowMillis = current
            if (current >= expiresAt) {
                onRetry()
                break
            }
            delay(1_000L)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(mapBg),
    ) {
        // Upper Map Area (Figma S24: y=0..495)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(495.dp),
        ) {
            if (isPreview) {
                S24FigmaMapCanvas(
                    isDark = isDark,
                    modifier = Modifier.fillMaxSize(),
                )
                Text(
                    text = stringResource(R.string.g5_s24_river_label),
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = streetLabelColor,
                    modifier = Modifier.offset(x = 126.8.dp, y = 56.dp),
                )
                Text(
                    text = stringResource(R.string.g5_s24_street_center),
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = streetLabelColor,
                    modifier = Modifier
                        .offset(x = 76.dp, y = 186.dp)
                        .rotate(90f),
                )
                Text(
                    text = stringResource(R.string.g5_s24_street_5),
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = streetLabelColor,
                    modifier = Modifier.offset(x = 316.9.dp, y = 183.8.dp),
                )
                Text(
                    text = stringResource(R.string.g5_s24_street_7),
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = streetLabelColor,
                    modifier = Modifier.offset(x = 21.1.dp, y = 380.3.dp),
                )
            } else {
                S24MapLibreView(
                    point = activeSession?.latestPoint,
                    isEmergencySos = activeSession?.isEmergencySos ?: isEmergencySos,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // Floating Map Pill / SOS Badge
            val showSosBadge = activeSession?.isEmergencySos == true
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = if (showSosBadge) colors.danger else sheetBg,
                shadowElevation = if (isDark) 2.dp else 4.dp,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(start = 76.dp, top = 19.dp)
                    .heightIn(min = 32.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                ) {
                    Text(
                        text = stringResource(
                            if (showSosBadge) R.string.g5_s24_sos_badge else R.string.g5_s24_map_pill,
                        ),
                        style = GlueckTextStyles.badge11SemiBold.scaledForEasyMode().copy(
                            fontSize = 12.sp,
                            letterSpacing = (-0.2).sp,
                        ),
                        color = if (showSosBadge) colors.onDanger else onSheetBg,
                    )
                }
            }

            // Top Floating Buttons (y=52..100 -> statusBarsPadding + top=11.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, top = 11.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = CircleShape,
                    color = sheetBg,
                    shadowElevation = if (isDark) 0.dp else 2.dp,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onBack),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_chevron_left),
                            contentDescription = stringResource(R.string.nav_back),
                            tint = onSheetBg,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                Surface(
                    shape = CircleShape,
                    color = sheetBg,
                    shadowElevation = if (isDark) 0.dp else 2.dp,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable { requestStop() },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_shield_outline),
                            contentDescription = stringResource(R.string.g5_s24_btn_stop),
                            tint = colors.danger,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }

        // Bottom Sheet matching Figma S24 (y=471..915, heightIn min 444.dp)
        Surface(
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = sheetBg,
            shadowElevation = if (isDark) 0.dp else 10.dp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .heightIn(min = 444.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 10.dp),
            ) {
                G5StateHost(state = state, onRetry = onRetry, emptyRes = R.string.g5_s24_empty) {
                    if (activeSession != null) {
                        ActiveLocationSheetContent(
                            session = activeSession,
                            nowMillis = nowMillis,
                            busy = busy,
                            isDark = isDark,
                            isEasy = isEasy,
                            onSheetBg = onSheetBg,
                            feedbackRes = actionFeedbackRes,
                            onOpenNavigation = {
                                val point = activeSession.latestPoint
                                if (point != null) {
                                    pendingExternalPoint = point
                                } else {
                                    onOpenNavigation(null)
                                }
                            },
                            onActionNotConnected = {
                                actionFeedbackRes = R.string.g5_s24_action_soon
                            },
                            onStopSharing = { requestStop() },
                        )
                    } else {
                        InactiveLocationSheetContent(
                            selectedMode = selectedMode,
                            selectedTtl = selectedTtl,
                            isEmergencySos = isEmergencySos,
                            hasLocationPermission = hasLocationPermission,
                            isGpsEnabled = isGpsEnabled,
                            busy = busy,
                            isDark = isDark,
                            isEasy = isEasy,
                            onSheetBg = onSheetBg,
                            messageRes = messageRes,
                            isErrorMessage = isErrorMessage,
                            onSelectMode = onSelectMode,
                            onSelectTtl = onSelectTtl,
                            onToggleSos = onToggleSos,
                            onRequestPermission = onRequestPermission,
                            onOpenAppSettings = onOpenAppSettings,
                            onOpenLocationSettings = onOpenLocationSettings,
                            onStartSharing = onStartSharing,
                        )
                    }
                }
            }
        }

        // Irreversible static-point warning before opening Google Maps or sharing link outside Glueck
        val externalTarget = pendingExternalPoint
        if (externalTarget != null) {
            val minTouchHeight = if (isEasy) 56.dp else 48.dp
            AlertDialog(
                onDismissRequest = { pendingExternalPoint = null },
                title = {
                    Text(
                        text = stringResource(R.string.g5_s24_external_share_warning_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = stringResource(R.string.g5_s24_external_share_warning_body),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        GlueckButton(
                            text = stringResource(R.string.g5_s24_external_share_confirm),
                            onClick = {
                                pendingExternalPoint = null
                                onOpenNavigation(externalTarget)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = minTouchHeight),
                        )
                        GlueckButton(
                            text = stringResource(R.string.g5_s24_external_share_send_link),
                            onClick = {
                                pendingExternalPoint = null
                                onShareExternalLink(externalTarget)
                            },
                            variant = GlueckButtonVariant.Secondary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = minTouchHeight),
                        )
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(
                        onClick = { pendingExternalPoint = null },
                        modifier = Modifier.heightIn(min = minTouchHeight),
                    ) {
                        Text(stringResource(R.string.g5_s24_external_share_cancel))
                    }
                },
            )
        }

        // Confirmation dialog shown ONLY when stopping an active emergency SOS session
        val pendingSosStopId = confirmStopSosShareId
        if (pendingSosStopId != null) {
            AlertDialog(
                onDismissRequest = { confirmStopSosShareId = null },
                title = {
                    Text(
                        text = stringResource(R.string.g5_s24_sos_stop_confirm_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                text = {
                    Text(
                        text = stringResource(R.string.g5_s24_sos_stop_confirm_body),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
                dismissButton = {
                    TextButton(onClick = { confirmStopSosShareId = null }) {
                        Text(text = stringResource(R.string.g5_s24_sos_stop_confirm_no))
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            confirmStopSosShareId = null
                            actionFeedbackRes = null
                            onStopSharing(pendingSosStopId)
                        },
                    ) {
                        Text(
                            text = stringResource(R.string.g5_s24_sos_stop_confirm_yes),
                            color = colors.danger,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                },
            )
        }
    }
}

@Composable
private fun S24FigmaMapCanvas(
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    val riverColor = if (isDark) Color(0xFF10294A) else Color(0xFFCFE1F5)
    val riverBorderColor = if (isDark) Color(0xFF1B3B66) else Color(0xFFBDD4EF)
    val blockColor = if (isDark) Color(0xFF0F131B) else Color(0xFFF8FAFC)
    val parkColor = if (isDark) Color(0xFF12291F) else Color(0xFFD8F0E1)
    val parkDotColor = if (isDark) Color(0xFF1C3D2E) else Color(0xFFB7E3C9)
    val roadColor = if (isDark) Color(0xFF232A38) else Color.White
    val routeColor = if (isDark) Color(0xFFF5F5F7) else Color(0xFF101828)
    val innerMarkerColor = if (isDark) Color(0xFF1C1C1E) else Color.White

    Canvas(modifier = modifier) {
        val sx = size.width / 412f
        val sy = size.height / 495f

        val riverPath = Path().apply {
            moveTo(0f, 0f)
            lineTo(size.width, 0f)
            lineTo(size.width, 116f * sy)
            cubicTo(300f * sx, 110f * sy, 220f * sx, 130f * sy, 120f * sx, 122f * sy)
            cubicTo(65f * sx, 118f * sy, 30f * sx, 106f * sy, 0f, 112f * sy)
            close()
        }
        drawPath(path = riverPath, color = riverColor)
        val riverStroke = Path().apply {
            moveTo(0f, 112f * sy)
            cubicTo(30f * sx, 106f * sy, 65f * sx, 118f * sy, 120f * sx, 122f * sy)
            cubicTo(220f * sx, 130f * sy, 300f * sx, 110f * sy, size.width, 116f * sy)
        }
        drawPath(path = riverStroke, color = riverBorderColor, style = Stroke(width = 2.dp.toPx()))

        val roadXs = listOf(98f * sx, 196f * sx, 277f * sx)
        val roadYs = listOf(196f * sy, 297f * sy, 392f * sy)
        roadYs.forEach { ry ->
            drawLine(color = roadColor, start = Offset(0f, ry), end = Offset(size.width, ry), strokeWidth = 10.dp.toPx())
        }
        roadXs.forEach { rx ->
            drawLine(color = roadColor, start = Offset(rx, 114f * sy), end = Offset(rx, size.height), strokeWidth = 10.dp.toPx())
        }

        val colBounds = listOf(18f * sx to 88f * sx, 108f * sx to 186f * sx, 206f * sx to 267f * sx, 287f * sx to 392f * sx)
        val rowBounds = listOf(124f * sy to 186f * sy, 206f * sy to 287f * sy, 307f * sy to 382f * sy, 402f * sy to 472f * sy)
        val r = CornerRadius(14.dp.toPx(), 14.dp.toPx())
        rowBounds.forEachIndexed { rowIdx, (y0, y1) ->
            colBounds.forEachIndexed { colIdx, (x0, x1) ->
                val isPark = (rowIdx == 1 && colIdx == 1) || (rowIdx == 2 && colIdx == 3)
                drawRoundRect(
                    color = if (isPark) parkColor else blockColor,
                    topLeft = Offset(x0, y0),
                    size = Size(x1 - x0, y1 - y0),
                    cornerRadius = r,
                )
            }
        }

        drawCircle(color = parkDotColor, radius = 9.dp.toPx(), center = Offset(132f * sx, 240f * sy))
        drawCircle(color = parkDotColor, radius = 6.dp.toPx(), center = Offset(164f * sx, 238f * sy))
        drawCircle(color = parkDotColor, radius = 8.dp.toPx(), center = Offset(316f * sx, 338f * sy))
        drawCircle(color = parkDotColor, radius = 10.dp.toPx(), center = Offset(348f * sx, 358f * sy))
        drawCircle(color = parkDotColor, radius = 5.dp.toPx(), center = Offset(372f * sx, 334f * sy))

        val startPt = Offset(98f * sx, 297f * sy)
        val elbowPt = Offset(277f * sx, 297f * sy)
        val endPt = Offset(277f * sx, 196f * sy)
        val dash = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 6.dp.toPx()), 0f)
        drawLine(color = routeColor, start = startPt, end = elbowPt, strokeWidth = 3.5.dp.toPx(), pathEffect = dash)
        drawLine(color = routeColor, start = elbowPt, end = endPt, strokeWidth = 3.5.dp.toPx(), pathEffect = dash)

        drawCircle(color = routeColor.copy(alpha = 0.14f), radius = 18.dp.toPx(), center = startPt)
        drawCircle(color = routeColor, radius = 12.dp.toPx(), center = startPt)
        drawCircle(color = innerMarkerColor, radius = 7.dp.toPx(), center = startPt)

        val boxSide = 34.dp.toPx()
        drawRoundRect(
            color = routeColor,
            topLeft = Offset(endPt.x - boxSide / 2f, endPt.y - boxSide / 2f),
            size = Size(boxSide, boxSide),
            cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
        )
        val glyphPath = Path().apply {
            moveTo(endPt.x - 7.dp.toPx(), endPt.y + 4.dp.toPx())
            lineTo(endPt.x + 7.dp.toPx(), endPt.y + 4.dp.toPx())
            lineTo(endPt.x + 4.5.dp.toPx(), endPt.y - 3.dp.toPx())
            lineTo(endPt.x - 4.5.dp.toPx(), endPt.y - 3.dp.toPx())
            close()
        }
        drawPath(path = glyphPath, color = innerMarkerColor)
    }
}

@Composable
private fun ActiveLocationSheetContent(
    session: LocationShareSession,
    nowMillis: Long,
    busy: Boolean,
    isDark: Boolean,
    isEasy: Boolean,
    onSheetBg: Color,
    feedbackRes: Int?,
    onOpenNavigation: () -> Unit,
    onActionNotConnected: () -> Unit,
    onStopSharing: () -> Unit,
) {
    val extended = GlueckTheme.colors
    val cardBorderColor = extended.cardBorder
    val recipientCardBg = extended.raisedSurface
    val mins = session.ttl.durationMinutes
    val remainingSec = ((session.expiresAtEpochMillis - nowMillis) / 1_000L).coerceAtLeast(0L)
    val remMins = (remainingSec / 60L).toInt().coerceAtMost(99)
    val remSecs = (remainingSec % 60L).toInt()
    val remMinsStr = remMins.toString().padStart(2, '0')
    val remSecsStr = remSecs.toString().padStart(2, '0')

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(
                        if (session.isEmergencySos) R.string.g5_s24_notif_title_sos else R.string.g5_s24_active_title,
                    ),
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontSize = if (isEasy) 26.sp else 24.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.36).sp,
                    ),
                    color = if (session.isEmergencySos) extended.danger else onSheetBg,
                    modifier = Modifier.semantics { heading() },
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = stringResource(R.string.g5_s24_started_at, g5FormatTime(session.createdAtEpochMillis)),
                    style = GlueckTextStyles.body13Regular.scaledForEasyMode().copy(
                        fontSize = if (isEasy) 16.sp else 14.sp,
                        letterSpacing = (-0.39).sp,
                    ),
                    color = extended.textMuted,
                )
                val latestPoint = session.latestPoint
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (latestPoint != null) {
                        stringResource(
                            R.string.g5_s24_coords,
                            latestPoint.latitude,
                            latestPoint.longitude,
                            latestPoint.accuracyMeters.toInt(),
                        )
                    } else {
                        stringResource(R.string.g5_s24_no_point_yet)
                    },
                    style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                    color = extended.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.padding(top = 6.dp),
            ) {
                Text(
                    text = "$mins",
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontSize = if (isEasy) 34.sp else 32.sp,
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = onSheetBg,
                )
                Spacer(modifier = Modifier.size(4.dp))
                Text(
                    text = stringResource(R.string.g5_s24_minutes_unit),
                    style = GlueckTextStyles.body13Regular.scaledForEasyMode().copy(
                        fontSize = if (isEasy) 16.sp else 14.sp,
                        letterSpacing = (-0.67).sp,
                    ),
                    color = extended.textMuted,
                    modifier = Modifier.padding(bottom = 5.dp),
                )
            }
        }

        if (feedbackRes != null) {
            Spacer(modifier = Modifier.height(8.dp))
            G5Notice(feedbackRes)
        }

        Spacer(modifier = Modifier.height(14.dp))

        Surface(
            shape = RoundedCornerShape(22.dp),
            color = recipientCardBg,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 76.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlueckAvatar(
                    initials = "TH",
                    avatarRes = R.drawable.avatar_ha,
                    sizeDp = 52.dp,
                )
                Spacer(modifier = Modifier.size(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.g5_s24_ha_name),
                        style = GlueckTextStyles.title15SemiBold.scaledForEasyMode().copy(
                            letterSpacing = (-0.37).sp,
                        ),
                        color = onSheetBg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = null,
                            tint = extended.warning,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = stringResource(R.string.g5_s24_ha_permission),
                            style = GlueckTextStyles.body12Regular.scaledForEasyMode().copy(
                                letterSpacing = (-0.39).sp,
                            ),
                            color = extended.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = stringResource(R.string.g5_s24_family_label),
                        style = GlueckTextStyles.body12Regular.scaledForEasyMode().copy(
                            letterSpacing = (-0.61).sp,
                        ),
                        color = extended.textMuted,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color.Transparent,
                        border = BorderStroke(1.5.dp, onSheetBg),
                        modifier = Modifier.defaultMinSize(minWidth = 77.8.dp, minHeight = 26.dp),
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = if (session.viewerCount > 0) {
                                    stringResource(R.string.g5_s24_viewers_count, session.viewerCount)
                                } else {
                                    stringResource(R.string.g5_s24_one_person)
                                },
                                style = GlueckTextStyles.badge11Bold.scaledForEasyMode().copy(
                                    fontSize = 12.sp,
                                    letterSpacing = 0.35.sp,
                                ),
                                color = onSheetBg,
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Live TTL Countdown Box
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color.Transparent,
            border = BorderStroke(1.dp, cardBorderColor),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 66.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 17.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.g5_s24_remaining_label),
                        style = GlueckTextStyles.label14Bold.scaledForEasyMode().copy(
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.51).sp,
                        ),
                        color = onSheetBg,
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = stringResource(R.string.g5_s24_auto_expire_hint),
                        style = GlueckTextStyles.body12Regular.scaledForEasyMode().copy(
                            letterSpacing = (-0.51).sp,
                        ),
                        color = extended.textMuted,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    CountdownDigitBox(remMinsStr[0].toString(), isDark = isDark)
                    CountdownDigitBox(remMinsStr[1].toString(), isDark = isDark)
                    Text(
                        text = ":",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    CountdownDigitBox(remSecsStr[0].toString(), isDark = isDark)
                    CountdownDigitBox(remSecsStr[1].toString(), isDark = isDark)
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 4 Quick Action Buttons (Gọi / Nhắn tin / Chỉ đường / Dừng)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            S24QuickAction(
                icon = Icons.Outlined.Call,
                label = stringResource(R.string.g5_s24_btn_call),
                circleBg = extended.raisedSurface,
                tint = onSheetBg,
                labelColor = extended.textSecondary,
                onClick = onActionNotConnected,
            )
            S24QuickAction(
                icon = Icons.Outlined.ChatBubbleOutline,
                label = stringResource(R.string.g5_s24_btn_message),
                circleBg = extended.raisedSurface,
                tint = onSheetBg,
                labelColor = extended.textSecondary,
                onClick = onActionNotConnected,
            )
            S24QuickAction(
                icon = Icons.Outlined.Directions,
                label = stringResource(R.string.g5_s24_btn_directions),
                circleBg = extended.brandSoft,
                tint = extended.onBrandSoft,
                labelColor = extended.textSecondary,
                enabled = session.latestPoint != null,
                onClick = onOpenNavigation,
            )
            S24QuickAction(
                icon = Icons.Rounded.Close,
                label = stringResource(R.string.g5_s24_btn_stop),
                circleBg = extended.dangerContainer,
                tint = extended.danger,
                labelColor = extended.textSecondary,
                onClick = onStopSharing,
            )
        }

        Spacer(modifier = Modifier.height(19.dp))

        GlueckButton(
            text = stringResource(R.string.g5_s24_stop_cta),
            onClick = onStopSharing,
            variant = if (session.isEmergencySos) GlueckButtonVariant.Danger else GlueckButtonVariant.Inverse,
            enabled = !busy,
            loading = busy,
            shape = RoundedCornerShape(27.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp),
        )
    }
}

@Composable
private fun InactiveLocationSheetContent(
    selectedMode: LocationShareMode,
    selectedTtl: LocationShareTtl,
    isEmergencySos: Boolean,
    hasLocationPermission: Boolean,
    isGpsEnabled: Boolean,
    busy: Boolean,
    isDark: Boolean,
    isEasy: Boolean,
    onSheetBg: Color,
    messageRes: Int?,
    isErrorMessage: Boolean,
    onSelectMode: (LocationShareMode) -> Unit,
    onSelectTtl: (LocationShareTtl) -> Unit,
    onToggleSos: (Boolean) -> Unit,
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onStartSharing: () -> Unit,
) {
    val extended = GlueckTheme.colors
    val recipientCardBg = extended.raisedSurface

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = stringResource(R.string.g5_s24_inactive_title),
            style = MaterialTheme.typography.headlineSmall.copy(
                fontSize = if (isEasy) 26.sp else 24.sp,
                fontWeight = FontWeight.Bold,
            ),
            color = onSheetBg,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = stringResource(R.string.g5_s24_privacy_notice),
            style = GlueckTextStyles.body13Regular.scaledForEasyMode(),
            color = extended.textMuted,
        )

        // Compact Permission Missing State
        if (!hasLocationPermission) {
            LocationRequirementCard(
                title = stringResource(R.string.g5_s24_perm_title),
                body = stringResource(R.string.g5_s24_perm_body),
                primaryLabel = stringResource(R.string.g5_s24_perm_grant),
                secondaryLabel = stringResource(R.string.g5_s24_perm_settings),
                onPrimaryClick = onRequestPermission,
                onSecondaryClick = onOpenAppSettings,
            )
        } else if (!isGpsEnabled) {
            // Compact GPS Disabled State
            LocationRequirementCard(
                title = stringResource(R.string.g5_s24_gps_off_title),
                body = stringResource(R.string.g5_s24_gps_off_body),
                primaryLabel = stringResource(R.string.g5_s24_gps_enable),
                secondaryLabel = null,
                onPrimaryClick = onOpenLocationSettings,
                onSecondaryClick = null,
            )
        }

        G5Notice(messageRes, isError = isErrorMessage)

        Surface(
            shape = RoundedCornerShape(22.dp),
            color = recipientCardBg,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GlueckAvatar(
                    initials = "TH",
                    avatarRes = R.drawable.avatar_ha,
                    sizeDp = 44.dp,
                )
                Spacer(modifier = Modifier.size(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.g5_s24_ha_name),
                        style = GlueckTextStyles.title15SemiBold.scaledForEasyMode(),
                        color = onSheetBg,
                    )
                    Text(
                        text = stringResource(R.string.g5_s24_ha_permission),
                        style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                        color = extended.textMuted,
                    )
                }
            }
        }

        Text(
            text = stringResource(R.string.g5_s24_mode_label),
            style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
            color = extended.textMuted,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            G5ChoiceChip(
                label = stringResource(R.string.g5_s24_mode_snapshot),
                selected = selectedMode == LocationShareMode.SNAPSHOT,
                onClick = { onSelectMode(LocationShareMode.SNAPSHOT) },
            )
            G5ChoiceChip(
                label = stringResource(R.string.g5_s24_mode_live),
                selected = selectedMode == LocationShareMode.LIVE,
                onClick = { onSelectMode(LocationShareMode.LIVE) },
            )
        }

        Text(
            text = stringResource(R.string.g5_s24_ttl_label),
            style = GlueckTextStyles.label13SemiBold.scaledForEasyMode(),
            color = extended.textMuted,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            G5ChoiceChip(
                label = stringResource(R.string.g5_s24_ttl_15),
                selected = selectedTtl == LocationShareTtl.MINUTES_15,
                onClick = { onSelectTtl(LocationShareTtl.MINUTES_15) },
            )
            G5ChoiceChip(
                label = stringResource(R.string.g5_s24_ttl_30),
                selected = selectedTtl == LocationShareTtl.MINUTES_30,
                onClick = { onSelectTtl(LocationShareTtl.MINUTES_30) },
            )
            G5ChoiceChip(
                label = stringResource(R.string.g5_s24_ttl_60),
                selected = selectedTtl == LocationShareTtl.MINUTES_60,
                onClick = { onSelectTtl(LocationShareTtl.MINUTES_60) },
            )
        }

        // Emergency SOS Toggle
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = if (isEmergencySos) extended.dangerContainer else recipientCardBg,
            border = if (isEmergencySos) BorderStroke(1.dp, extended.danger.copy(alpha = 0.4f)) else null,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.g5_s24_sos_toggle),
                    style = GlueckTextStyles.label14Bold.scaledForEasyMode().copy(
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = if (isEmergencySos) extended.danger else onSheetBg,
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.size(8.dp))
                Switch(
                    checked = isEmergencySos,
                    onCheckedChange = onToggleSos,
                )
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        GlueckButton(
            text = stringResource(R.string.g5_s24_start_cta),
            onClick = onStartSharing,
            variant = if (isEmergencySos) GlueckButtonVariant.Danger else GlueckButtonVariant.Inverse,
            enabled = !busy,
            loading = busy,
            shape = RoundedCornerShape(27.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp),
        )
    }
}

@Composable
private fun LocationRequirementCard(
    title: String,
    body: String,
    primaryLabel: String,
    secondaryLabel: String?,
    onPrimaryClick: () -> Unit,
    onSecondaryClick: (() -> Unit)?,
) {
    val extended = GlueckTheme.colors
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = extended.warningContainer,
        border = BorderStroke(1.dp, extended.warning.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.LocationOff,
                    contentDescription = null,
                    tint = extended.onWarningContainer,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = title,
                    style = GlueckTextStyles.label14Bold.scaledForEasyMode(),
                    color = extended.onWarningContainer,
                )
            }
            Text(
                text = body,
                style = GlueckTextStyles.body12Regular.scaledForEasyMode(),
                color = extended.onWarningContainer,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlueckButton(
                    text = primaryLabel,
                    onClick = onPrimaryClick,
                    variant = GlueckButtonVariant.Primary,
                    modifier = Modifier.weight(1f),
                )
                if (secondaryLabel != null && onSecondaryClick != null) {
                    GlueckButton(
                        text = secondaryLabel,
                        onClick = onSecondaryClick,
                        variant = GlueckButtonVariant.Secondary,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun CountdownDigitBox(
    digit: String,
    isDark: Boolean,
) {
    val extended = GlueckTheme.colors
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = extended.brandSoft,
        modifier = Modifier.size(width = 32.dp, height = 40.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = digit,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = if (isDark) extended.onBrandSoft else MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun S24QuickAction(
    icon: ImageVector,
    label: String,
    circleBg: Color,
    tint: Color,
    labelColor: Color,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 2.dp),
    ) {
        Surface(
            shape = CircleShape,
            color = circleBg.copy(alpha = if (enabled) 1f else 0.5f),
            modifier = Modifier.size(52.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = tint.copy(alpha = if (enabled) 1f else 0.5f),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Text(
            text = label,
            style = GlueckTextStyles.label12Medium.scaledForEasyMode().copy(
                letterSpacing = (-0.49).sp,
            ),
            color = labelColor,
        )
    }
}

@Preview(showBackground = true, locale = "vi")
@Preview(showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "vi")
@Composable
private fun LocationSharingScreenPreview() {
    GlueckTheme {
        LocationSharingScreen(
            state = UiState.Success(
                listOf(
                    LocationShareSession(
                        shareId = "loc-01",
                        ownerAccountId = "user-01",
                        profileId = "profile-me-01",
                        deviceId = "device-01",
                        mode = LocationShareMode.LIVE,
                        ttl = LocationShareTtl.MINUTES_15,
                        status = LocationShareStatus.ACTIVE,
                        createdAtEpochMillis = System.currentTimeMillis() - 60_000L,
                        expiresAtEpochMillis = System.currentTimeMillis() + 14 * 60_000L,
                        latestPoint = LocationPoint(
                            latitude = 10.7626,
                            longitude = 106.6602,
                            accuracyMeters = 12f,
                            capturedAtEpochMillis = System.currentTimeMillis(),
                            sequence = 1L,
                        ),
                    ),
                ),
            ),
            selectedMode = LocationShareMode.LIVE,
            selectedTtl = LocationShareTtl.MINUTES_15,
            busy = false,
            messageRes = null,
            isErrorMessage = false,
            onBack = {},
            onRetry = {},
            onSelectMode = {},
            onSelectTtl = {},
            onStartSharing = {},
            onUpdatePoint = {},
            onStopSharing = {},
        )
    }
}
