package com.glueck.app.features.g5_experience_location.ui.location

import android.content.res.Configuration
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
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g5_experience_location.ui.common.G5ChoiceChip
import com.glueck.app.features.g5_experience_location.ui.common.G5Notice
import com.glueck.app.features.g5_experience_location.ui.common.G5StateHost
import com.glueck.app.features.g5_experience_location.ui.common.g5FormatTime

@Composable
fun LocationSharingRoute(
    onBack: () -> Unit,
    viewModel: LocationSharingViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val mode by viewModel.selectedMode.collectAsStateWithLifecycle()
    val ttl by viewModel.selectedTtl.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val isError by viewModel.isErrorMessage.collectAsStateWithLifecycle()

    LocationSharingScreen(
        state = state,
        selectedMode = mode,
        selectedTtl = ttl,
        busy = busy,
        messageRes = message,
        isErrorMessage = isError,
        onBack = onBack,
        onRetry = viewModel::retry,
        onSelectMode = viewModel::selectMode,
        onSelectTtl = viewModel::selectTtl,
        onStartSharing = viewModel::startSharing,
        onUpdatePoint = viewModel::simulatePointUpdate,
        onStopSharing = viewModel::stopSharing,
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
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.2f
    val isEasy = GlueckTheme.isEasyMode
    val mapBg = if (isDark) Color(0xFF1A1F2B) else Color(0xFFEDF1F6)
    val sheetBg = if (isDark) Color(0xFF1C1C1E) else Color.White
    val onSheetBg = if (isDark) Color(0xFFF5F5F7) else Color(0xFF101828)
    val streetLabelColor = if (isDark) Color(0xFF5B6577) else Color(0xFF98A2B3)

    val sessions = (state as? UiState.Success)?.data.orEmpty()
    val activeSession = sessions.firstOrNull { it.status == LocationShareStatus.ACTIVE }

    var actionFeedbackRes by rememberSaveable { mutableStateOf<Int?>(null) }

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
            S24FigmaMapCanvas(
                isDark = isDark,
                modifier = Modifier.fillMaxSize(),
            )

            // Street labels at exact Figma S24 coordinates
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

            // Floating Map Pill: "Vị trí trên bản đồ" at (70.dp, 238.dp)
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = sheetBg,
                shadowElevation = if (isDark) 2.dp else 4.dp,
                modifier = Modifier
                    .offset(x = 70.dp, y = 238.dp)
                    .heightIn(min = 32.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                ) {
                    Text(
                        text = stringResource(R.string.g5_s24_map_pill),
                        style = GlueckTextStyles.badge11SemiBold.scaledForEasyMode().copy(
                            fontSize = 12.sp,
                            letterSpacing = (-0.44).sp,
                        ),
                        color = onSheetBg,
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
                        .clickable {
                            if (activeSession != null) {
                                onStopSharing(activeSession.shareId)
                            }
                        },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_shield_outline),
                            contentDescription = stringResource(R.string.g5_s24_btn_stop),
                            tint = if (isDark) Color(0xFFFDA29B) else Color(0xFFD92D20),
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
                    .padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 6.dp),
            ) {
                G5StateHost(state = state, onRetry = onRetry, emptyRes = R.string.g5_s24_empty) {
                    if (activeSession != null) {
                        ActiveLocationSheetContent(
                            session = activeSession,
                            busy = busy,
                            isDark = isDark,
                            isEasy = isEasy,
                            onSheetBg = onSheetBg,
                            feedbackRes = actionFeedbackRes,
                            onUpdatePoint = {
                                actionFeedbackRes = R.string.g5_s24_started_ok
                                onUpdatePoint(activeSession.shareId)
                            },
                            onStopSharing = {
                                actionFeedbackRes = null
                                onStopSharing(activeSession.shareId)
                            },
                        )
                    } else {
                        InactiveLocationSheetContent(
                            selectedMode = selectedMode,
                            selectedTtl = selectedTtl,
                            busy = busy,
                            isDark = isDark,
                            isEasy = isEasy,
                            onSheetBg = onSheetBg,
                            messageRes = messageRes,
                            isErrorMessage = isErrorMessage,
                            onSelectMode = onSelectMode,
                            onSelectTtl = onSelectTtl,
                            onStartSharing = onStartSharing,
                        )
                    }
                }
            }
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

        // Wavy river along top
        val riverPath = Path().apply {
            moveTo(0f, 0f)
            lineTo(size.width, 0f)
            lineTo(size.width, 116f * sy)
            cubicTo(
                300f * sx,
                110f * sy,
                220f * sx,
                130f * sy,
                120f * sx,
                122f * sy,
            )
            cubicTo(
                65f * sx,
                118f * sy,
                30f * sx,
                106f * sy,
                0f,
                112f * sy,
            )
            close()
        }
        drawPath(path = riverPath, color = riverColor)
        val riverStroke = Path().apply {
            moveTo(0f, 112f * sy)
            cubicTo(
                30f * sx,
                106f * sy,
                65f * sx,
                118f * sy,
                120f * sx,
                122f * sy,
            )
            cubicTo(
                220f * sx,
                130f * sy,
                300f * sx,
                110f * sy,
                size.width,
                116f * sy,
            )
        }
        drawPath(
            path = riverStroke,
            color = riverBorderColor,
            style = Stroke(width = 2.dp.toPx()),
        )

        // Vertical and horizontal white roads aligned with Figma S24 & dashed route
        val roadXs = listOf(98f * sx, 196f * sx, 277f * sx)
        val roadYs = listOf(196f * sy, 297f * sy, 392f * sy)
        roadYs.forEach { ry ->
            drawLine(
                color = roadColor,
                start = Offset(0f, ry),
                end = Offset(size.width, ry),
                strokeWidth = 10.dp.toPx(),
            )
        }
        roadXs.forEach { rx ->
            drawLine(
                color = roadColor,
                start = Offset(rx, 114f * sy),
                end = Offset(rx, size.height),
                strokeWidth = 10.dp.toPx(),
            )
        }

        // Map blocks (rounded rectangles framing the white roads)
        val colBounds = listOf(
            18f * sx to 88f * sx,
            108f * sx to 186f * sx,
            206f * sx to 267f * sx,
            287f * sx to 392f * sx,
        )
        val rowBounds = listOf(
            124f * sy to 186f * sy,
            206f * sy to 287f * sy,
            307f * sy to 382f * sy,
            402f * sy to 472f * sy,
        )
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

        // Park circles inside Park 1 (y=206..287) & Park 2 (y=307..382)
        drawCircle(color = parkDotColor, radius = 9.dp.toPx(), center = Offset(132f * sx, 240f * sy))
        drawCircle(color = parkDotColor, radius = 6.dp.toPx(), center = Offset(164f * sx, 238f * sy))
        drawCircle(color = parkDotColor, radius = 8.dp.toPx(), center = Offset(316f * sx, 338f * sy))
        drawCircle(color = parkDotColor, radius = 10.dp.toPx(), center = Offset(348f * sx, 358f * sy))
        drawCircle(color = parkDotColor, radius = 5.dp.toPx(), center = Offset(372f * sx, 334f * sy))

        // Dashed L-route along the white roads matching S24_light.png
        val startPt = Offset(98f * sx, 297f * sy)
        val elbowPt = Offset(277f * sx, 297f * sy)
        val endPt = Offset(277f * sx, 196f * sy)
        val dash = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 6.dp.toPx()), 0f)
        drawLine(color = routeColor, start = startPt, end = elbowPt, strokeWidth = 3.5.dp.toPx(), pathEffect = dash)
        drawLine(color = routeColor, start = elbowPt, end = endPt, strokeWidth = 3.5.dp.toPx(), pathEffect = dash)

        // Origin circle marker
        drawCircle(color = routeColor.copy(alpha = 0.14f), radius = 18.dp.toPx(), center = startPt)
        drawCircle(color = routeColor, radius = 12.dp.toPx(), center = startPt)
        drawCircle(color = innerMarkerColor, radius = 7.dp.toPx(), center = startPt)

        // Destination rounded square beacon marker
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
    busy: Boolean,
    isDark: Boolean,
    isEasy: Boolean,
    onSheetBg: Color,
    feedbackRes: Int?,
    onUpdatePoint: () -> Unit,
    onStopSharing: () -> Unit,
) {
    val extended = GlueckTheme.colors
    val cardBorderColor = if (isDark) Color(0xFF2C2C2E) else Color(0xFFE4E7EC)
    val recipientCardBg = if (isDark) Color(0xFF242426) else Color(0xFFF9FAFB)
    val mins = session.ttl.durationMinutes

    Column(modifier = Modifier.fillMaxWidth()) {
        // Title + Big duration row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.g5_s24_active_title),
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontSize = if (isEasy) 26.sp else 24.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.36).sp,
                    ),
                    color = onSheetBg,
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

        // Driver / Caregiver Card (heightIn = 76.dp, r = 22.dp)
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
                            tint = Color(0xFFF59E0B),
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
                                text = stringResource(R.string.g5_s24_one_person),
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

        // Countdown Box (heightIn = 66.dp, r = 20.dp, 4 digit boxes 32x40.dp)
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = Color.Transparent,
            border = BorderStroke(1.dp, cardBorderColor),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 66.dp)
                .clip(RoundedCornerShape(20.dp))
                .clickable(enabled = !busy, onClick = onUpdatePoint),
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
                val minsStr = mins.toString().padStart(2, '0')
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    CountdownDigitBox(minsStr[0].toString(), isDark = isDark)
                    CountdownDigitBox(minsStr[1].toString(), isDark = isDark)
                    Text(
                        text = ":",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isDark) Color(0xFF8BE2E3) else Color(0xFF005556),
                    )
                    CountdownDigitBox("0", isDark = isDark)
                    CountdownDigitBox("0", isDark = isDark)
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // 4 Quick Action Buttons (Gọi / Nhắn tin / Chia sẻ / Dừng)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 21.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            S24QuickAction(
                icon = Icons.Outlined.Call,
                label = stringResource(R.string.g5_s24_btn_call),
                circleBg = if (isDark) Color(0xFF29292C) else Color(0xFFF1F3F7),
                tint = onSheetBg,
                labelColor = if (isDark) Color(0xFFE4E4E7) else Color(0xFF344054),
                onClick = onUpdatePoint,
            )
            S24QuickAction(
                icon = Icons.Outlined.ChatBubbleOutline,
                label = stringResource(R.string.g5_s24_btn_message),
                circleBg = if (isDark) Color(0xFF29292C) else Color(0xFFF1F3F7),
                tint = onSheetBg,
                labelColor = if (isDark) Color(0xFFE4E4E7) else Color(0xFF344054),
                onClick = onUpdatePoint,
            )
            S24QuickAction(
                icon = Icons.Outlined.Share,
                label = stringResource(R.string.g5_s24_btn_share),
                circleBg = if (isDark) Color(0xFF29292C) else Color(0xFFF1F3F7),
                tint = onSheetBg,
                labelColor = if (isDark) Color(0xFFE4E4E7) else Color(0xFF344054),
                onClick = onUpdatePoint,
            )
            S24QuickAction(
                icon = Icons.Rounded.Close,
                label = stringResource(R.string.g5_s24_btn_stop),
                circleBg = if (isDark) Color(0xFF3C2222) else Color(0xFFFEF2F1),
                tint = if (isDark) Color(0xFFFDA29B) else Color(0xFFD92D20),
                labelColor = if (isDark) Color(0xFFE4E4E7) else Color(0xFF344054),
                onClick = onStopSharing,
            )
        }

        Spacer(modifier = Modifier.height(19.dp))

        // Bottom CTA (h=54.dp, r=27.dp)
        Surface(
            shape = RoundedCornerShape(27.dp),
            color = if (isDark) Color(0xFF006B6D) else Color(0xFF101828),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp)
                .clip(RoundedCornerShape(27.dp))
                .clickable(enabled = !busy, onClick = onStopSharing),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.g5_s24_stop_cta),
                    style = GlueckTextStyles.title16Medium.scaledForEasyMode().copy(
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = Color.White,
                )
            }
        }
    }
}

@Composable
private fun InactiveLocationSheetContent(
    selectedMode: LocationShareMode,
    selectedTtl: LocationShareTtl,
    busy: Boolean,
    isDark: Boolean,
    isEasy: Boolean,
    onSheetBg: Color,
    messageRes: Int?,
    isErrorMessage: Boolean,
    onSelectMode: (LocationShareMode) -> Unit,
    onSelectTtl: (LocationShareTtl) -> Unit,
    onStartSharing: () -> Unit,
) {
    val extended = GlueckTheme.colors
    val recipientCardBg = if (isDark) Color(0xFF242426) else Color(0xFFF9FAFB)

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

        Spacer(modifier = Modifier.height(4.dp))

        Surface(
            shape = RoundedCornerShape(27.dp),
            color = if (isDark) Color(0xFF006B6D) else Color(0xFF101828),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp)
                .clip(RoundedCornerShape(27.dp))
                .clickable(enabled = !busy, onClick = onStartSharing),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = stringResource(R.string.g5_s24_start_cta),
                    style = GlueckTextStyles.title16Medium.scaledForEasyMode().copy(
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = Color.White,
                )
            }
        }
    }
}

@Composable
private fun CountdownDigitBox(
    digit: String,
    isDark: Boolean,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (isDark) Color(0xFF172C2F) else Color(0xFFEAF8F5),
        modifier = Modifier.size(width = 32.dp, height = 40.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = digit,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = if (isDark) Color(0xFF8BE2E3) else Color(0xFF005556),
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
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Surface(
            shape = CircleShape,
            color = circleBg,
            modifier = Modifier.size(52.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = tint,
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
                        createdAtEpochMillis = 1_760_000_000_000L,
                        expiresAtEpochMillis = 1_760_000_900_000L,
                        latestPoint = LocationPoint(
                            latitude = 10.7626,
                            longitude = 106.6602,
                            accuracyMeters = 12f,
                            capturedAtEpochMillis = 1_760_000_000_000L,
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
