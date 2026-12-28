package com.glueck.app.features.g1_profile_comms.ui.help

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.ExperimentalFoundationApi
import com.glueck.app.features.g1_profile_comms.ui.common.PillField
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.clickable
import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import com.glueck.app.features.g1_profile_comms.ui.common.ToggleRow
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.contracts.LocationPoint
import com.glueck.app.core.designsystem.GlueckTheme
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g1_profile_comms.model.Contact
import com.glueck.app.features.g1_profile_comms.model.HelpReason
import com.glueck.app.features.g1_profile_comms.model.HelpRequest
import com.glueck.app.features.g1_profile_comms.model.HelpStatus
import com.glueck.app.features.g1_profile_comms.ui.common.ActionRow
import com.glueck.app.features.g1_profile_comms.ui.common.BackButton
import com.glueck.app.features.g1_profile_comms.ui.common.BodyText
import com.glueck.app.features.g1_profile_comms.ui.common.FigmaCard
import com.glueck.app.features.g1_profile_comms.ui.common.FigmaPage
import com.glueck.app.features.g1_profile_comms.ui.common.G1StateHost
import com.glueck.app.features.g1_profile_comms.ui.common.Gap
import com.glueck.app.features.g1_profile_comms.ui.common.Notice
import com.glueck.app.features.g1_profile_comms.ui.common.PillButton
import com.glueck.app.features.g1_profile_comms.ui.common.PillStyle
import com.glueck.app.features.g1_profile_comms.ui.common.RingBadge
import com.glueck.app.features.g1_profile_comms.ui.common.SparkleCard
import com.glueck.app.features.g1_profile_comms.ui.common.accountName
import com.glueck.app.features.g1_profile_comms.ui.common.demoText
import com.glueck.app.features.g1_profile_comms.ui.common.figmaText
import com.glueck.app.features.g1_profile_comms.ui.common.formatTime
import com.glueck.app.features.g1_profile_comms.ui.common.isDarkTheme
import com.glueck.app.features.g1_profile_comms.ui.common.warmMesh
import kotlinx.coroutines.delay

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HelpRoute(
    onBack: () -> Unit,
    onOpenCall: (String) -> Unit,
    onOpenChat: () -> Unit,
    viewModel: HelpViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val form by viewModel.form.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val openCall by viewModel.openCall.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val openMap by viewModel.openMap.collectAsStateWithLifecycle()
    LaunchedEffect(openMap) {
        openMap?.let {
            viewModel.onMapOpened()
            openMapAt(context, it)
        }
    }

    LaunchedEffect(openCall) {
        openCall?.let {
            viewModel.onCallOpened()
            onOpenCall(it)
        }
    }

    val content = (state as? UiState.Success)?.data

    var noteOpen by rememberSaveable { mutableStateOf(false) }
    var showRequests by rememberSaveable { mutableStateOf(false) }
    val offline = rememberIsOffline()
    val now = rememberNow()
    val overdue = content?.requests.orEmpty()
        .filter { it.requesterAccountId == content?.accountId && it.needsFollowUp(now) }
    // Ticking the box is the consent; Android's permission is asked right after it.
    val locationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { granted ->
        if (granted.values.any { it }) viewModel.setAttachLocation(true) else viewModel.onLocationDenied()
    }
    val setAttachLocation: (Boolean) -> Unit = { attach ->
        if (attach) {
            locationPermission.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
            )
        } else {
            viewModel.setAttachLocation(false)
        }
    }

    FigmaPage(
        bottom = 37.dp,
        footer = {
            Gap(8)
            // The app is no emergency service: the dialer stays one tap away.
            Text(
                stringResource(R.string.g1f_s18_urgent),
                style = figmaText(13, FontWeight.Medium, -0.4f),
                color = GlueckTheme.colors.danger,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { openDialer(context) }
                    .padding(vertical = 14.dp),
            )
            Row(horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.g1f_s18_coordinate),
                    style = figmaText(14, FontWeight.Normal, -0.38f),
                    color = GlueckTheme.colors.textMuted,
                )
                Spacer(Modifier.width(14.dp))
                Text(
                    stringResource(R.string.g1f_s18_open_chat),
                    style = figmaText(14, FontWeight.SemiBold, -0.44f),
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.clickable(role = Role.Button, onClick = onOpenChat),
                )
            }
        },
    ) {
        Box(Modifier.fillMaxWidth()) {
            BackButton(onBack)
            Box(Modifier.align(Alignment.TopCenter).padding(top = 70.dp)) {
                RingBadge(R.drawable.ic_g1_alert, { warmMesh() }, size = 72.dp, iconSize = 30.dp, cornerRadius = 22.dp)
            }
        }
        Gap(17)
        Text(
            text = stringResource(GlueckScreen.S18HelpRequest.titleRes),
            style = figmaText(28, FontWeight.Bold, -0.83f),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().semantics { heading() },
        )
        Gap(7)
        Text(
            text = stringResource(R.string.g1f_s18_subtitle),
            style = figmaText(15, FontWeight.Normal, -0.14f),
            color = GlueckTheme.colors.textMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Gap(18)
        Notice(message)
        if (message != null) Gap(12)
        // Outside the state host: calling must stay possible when nothing else loads.
        if (overdue.isNotEmpty()) {
            DialCard(R.string.g1_s18_follow_up, R.string.g1_s18_overdue)
            Gap(12)
        } else if (offline || message == R.string.g1_error_network) {
            DialCard(R.string.g1_s18_offline_title, R.string.g1_s18_offline_body)
            Gap(12)
        }
        G1StateHost(state, viewModel::retry, R.string.g1_s18_empty) { data ->
            if (data.contacts.isEmpty()) {
                BodyText(stringResource(R.string.g1_s18_no_contacts), muted = true)
            } else {
                NewRequestCard(data.contacts, form, viewModel)
            }
        }
        if (content != null && content.contacts.isNotEmpty()) {
            Gap(16)
            val noteLabel = stringResource(R.string.g1_s18_note_label)
            SparkleCard(
                title = stringResource(R.string.g1f_s18_send_title),
                body = stringResource(R.string.g1f_s18_send_body),
                // The frame has no note field, so it opens from here when wanted.
                trailing = {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button) { noteOpen = !noteOpen }
                            .semantics { contentDescription = noteLabel },
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_g1_message),
                            contentDescription = null,
                            tint = GlueckTheme.colors.textSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                },
                below = {
                    // Focus moves before the keyboard has finished opening, so ask again as it grows:
                    // the note and both buttons then end up above it.
                    val intoView = remember { BringIntoViewRequester() }
                    var typing by remember { mutableStateOf(false) }
                    val keyboard = WindowInsets.ime.getBottom(LocalDensity.current)
                    LaunchedEffect(typing, keyboard) {
                        if (typing && keyboard > 0) intoView.bringIntoView()
                    }
                    Column(Modifier.bringIntoViewRequester(intoView).onFocusChanged { typing = it.hasFocus }) {
                        Gap(8)
                        ToggleRow(
                            label = stringResource(R.string.g1_s18_attach_location),
                            checked = form.attachLocation,
                            onCheckedChange = setAttachLocation,
                        )
                        if (form.attachLocation) {
                            Text(
                                stringResource(R.string.g1_s18_location_consent),
                                style = figmaText(12, FontWeight.Normal, -0.4f),
                                color = GlueckTheme.colors.textMuted,
                            )
                        }
                        if (noteOpen || form.note.isNotBlank()) {
                            Gap(12)
                            PillField(
                                label = noteLabel,
                                value = form.note,
                                onValueChange = { viewModel.editForm(note = it) },
                                enabled = !form.sending,
                            )
                            Gap(6)
                            Text(
                                stringResource(R.string.g1_s18_preview),
                                style = figmaText(12, FontWeight.Normal, -0.4f),
                                color = GlueckTheme.colors.textMuted,
                            )
                        }
                        Gap(13)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PillButton(
                                stringResource(R.string.g1_cancel),
                                onBack,
                                style = PillStyle.Outline,
                                height = 44.dp,
                                textSize = 14,
                                modifier = Modifier.weight(1f),
                            )
                            PillButton(
                                stringResource(R.string.g1_s18_send),
                                viewModel::send,
                                style = PillStyle.Inverse,
                                height = 44.dp,
                                textSize = 14,
                                loading = form.sending,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                },
            )
        }
        if (content != null && content.requests.isNotEmpty()) {
            // Collapsed so earlier requests do not push the footer off the frame.
            Gap(12)
            Text(
                "${stringResource(R.string.g1_s18_requests)} (${content.requests.size}) ${if (showRequests) "▴" else "▾"}",
                style = figmaText(13, FontWeight.SemiBold, -0.42f),
                color = GlueckTheme.colors.textMuted,
                modifier = Modifier
                    .clickable(role = Role.Button) { showRequests = !showRequests }
                    .padding(horizontal = 4.dp, vertical = 8.dp)
                    .semantics { heading() },
            )
            if (showRequests) {
                content.requests.forEach { request ->
                    Gap(12)
                    RequestCard(request, content.accountId, content.names, request.requestId in busy, viewModel)
                }
            }
        }
    }
}

/** Reason chips, then one checkbox row per person who can receive the request. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NewRequestCard(contacts: List<Contact>, form: HelpForm, viewModel: HelpViewModel) {
    val dark = isDarkTheme
    FigmaCard(padding = androidx.compose.foundation.layout.PaddingValues(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 5.dp)) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // The frame's order and chip widths.
            listOf(
                HelpReason.TRANSPORT to 107.dp,
                HelpReason.PICK_UP_ITEMS to 101.dp,
                HelpReason.KEEP_COMPANY to 71.dp,
                HelpReason.OTHER to 56.dp,
            ).forEach { (reason, width) ->
                ReasonPill(stringResource(reasonRes(reason)), form.reason == reason, width) {
                    viewModel.editForm(reason = reason)
                }
            }
        }
        Gap(12)
        HorizontalDivider(color = if (dark) androidx.compose.ui.graphics.Color(0xFF28282B) else androidx.compose.ui.graphics.Color(0xFFF2F4F7))
        Gap(1)
        contacts.forEach { contact ->
            val checked = contact.accountId in form.recipients
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = GlueckTheme.spacing.minTouchTarget)
                    .toggleable(checked, role = Role.Checkbox) { viewModel.toggleRecipient(contact.accountId) }
                    .padding(start = 2.dp),
            ) {
                CheckMark(checked)
                Spacer(Modifier.width(12.dp))
                Text(
                    accountName(contact.accountId, contact.displayName),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = figmaText(15, FontWeight.SemiBold, -0.36f),
                    modifier = Modifier.weight(1f),
                )
                Text(
                    stringResource(if (contact.allowsVideo) R.string.g1_s11_video else R.string.g1_s11_audio),
                    style = figmaText(13, FontWeight.Normal, -0.38f),
                    color = GlueckTheme.colors.textMuted,
                )
            }
        }
    }
}

@Composable
private fun ReasonPill(label: String, selected: Boolean, width: Dp, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val extended = GlueckTheme.colors
    Surface(
        shape = CircleShape,
        color = if (selected) extended.inverseCta else scheme.surface,
        border = BorderStroke(1.dp, if (selected) extended.inverseCta else extended.cardBorder),
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(CircleShape)
            .selectable(selected, role = Role.RadioButton, onClick = onClick),
    ) {
        Box(Modifier.heightIn(min = 40.dp).widthIn(min = width).padding(horizontal = 15.dp), Alignment.Center) {
            Text(
                label,
                style = figmaText(13, FontWeight.SemiBold, -0.6f),
                color = if (selected) extended.onInverseCta else extended.textSecondary,
            )
        }
    }
}

@Composable
private fun CheckMark(checked: Boolean) {
    val extended = GlueckTheme.colors
    val line = if (isDarkTheme) Color(0xFF3C3C41) else Color(0xFFD0D5DD)
    // A 22dp slot: the ticked box fills it, the empty one is drawn at 20dp.
    Box(Modifier.size(22.dp), Alignment.Center) {
        if (checked) {
            Box(Modifier.size(22.dp).background(extended.inverseCta, RoundedCornerShape(7.dp)), Alignment.Center) {
                Icon(
                    painterResource(R.drawable.ic_g1_check_small),
                    contentDescription = null,
                    tint = extended.onInverseCta,
                    modifier = Modifier.size(12.dp),
                )
            }
        } else {
            Box(Modifier.size(20.dp).border(2.dp, line, RoundedCornerShape(6.dp)))
        }
    }
}

@Composable
private fun RequestCard(
    request: HelpRequest,
    accountId: String,
    names: Map<String, String>,
    busy: Boolean,
    viewModel: HelpViewModel,
) {
    val mine = request.requesterAccountId == accountId
    val claimedByMe = request.claim?.accountId == accountId
    val overdue = request.needsFollowUp(rememberNow())

    FigmaCard {
        ActionRow {
            GlueckStatusBadge(
                text = stringResource(statusRes(request.status)),
                tone = when (request.status) {
                    HelpStatus.WAITING -> GlueckBadgeTone.Warning
                    HelpStatus.CLAIMED -> GlueckBadgeTone.Success
                    HelpStatus.COMPLETED -> GlueckBadgeTone.Info
                    HelpStatus.CANCELLED -> GlueckBadgeTone.Neutral
                },
            )
            GlueckStatusBadge(stringResource(reasonRes(request.reason)), tone = GlueckBadgeTone.Neutral)
            if (overdue) GlueckStatusBadge(stringResource(R.string.g1_s18_follow_up), tone = GlueckBadgeTone.Warning)
        }
        Gap(8)
        if (request.note.isNotBlank()) BodyText(demoText(request.requestId, request.note))
        BodyText(
            stringResource(
                R.string.g1_by_at,
                accountName(request.requesterAccountId, names[request.requesterAccountId]),
                formatTime(request.createdAtEpochMillis),
            ),
            muted = true,
        )
        val recipients = request.recipientAccountIds.map { accountName(it, names[it]) }.joinToString()
        BodyText(stringResource(R.string.g1_s18_sent_to, recipients), muted = true)
        request.claim?.let {
            BodyText(
                stringResource(
                    R.string.g1_s18_helper,
                    accountName(it.accountId, names[it.accountId]),
                    formatTime(it.claimedAtEpochMillis),
                ),
            )
        }
        if (overdue) {
            BodyText(stringResource(R.string.g1_s18_overdue))
        } else if (request.status == HelpStatus.WAITING) {
            BodyText(stringResource(R.string.g1_s18_respond_by, formatTime(request.respondByEpochMillis)), muted = true)
        }

        if (request.status.isFinished) return@FigmaCard
        request.locationShare?.let { card ->
            if (rememberNow() < card.expiresAtEpochMillis) {
                BodyText(stringResource(R.string.g1_s18_location_line, formatTime(card.expiresAtEpochMillis)), muted = true)
                Gap(8)
                PillButton(
                    stringResource(R.string.g1_s18_open_location),
                    { viewModel.openLocation(request) },
                    style = PillStyle.Outline,
                    height = 44.dp,
                    textSize = 14,
                    loading = busy,
                )
            } else {
                BodyText(stringResource(R.string.g1_s18_location_gone), muted = true)
            }
        }
        Gap(10)
        ActionRow {
            @Composable
            fun action(label: Int, style: PillStyle = PillStyle.Outline, loading: Boolean = false, onClick: () -> Unit) =
                PillButton(stringResource(label), onClick, style = style, height = 44.dp, textSize = 14, loading = loading)

            if (!mine && request.status == HelpStatus.WAITING) {
                action(R.string.g1_s18_claim, PillStyle.Inverse, busy) { viewModel.claim(request) }
            }
            if ((mine && request.claim != null) || claimedByMe) {
                action(R.string.g1_s18_call) { viewModel.call(request) }
            }
            if (mine || claimedByMe) {
                action(R.string.g1_s18_complete) { viewModel.complete(request) }
            }
            if (mine) {
                action(R.string.g1_s18_cancel_request) { viewModel.cancel(request) }
            }
            if (mine && request.status == HelpStatus.WAITING && viewModel.canSimulate) {
                action(R.string.g1_s18_sim_claim) { viewModel.simulateRecipientClaim(request) }
            }
        }
    }
}

/** The device clock, refreshed often enough to notice a response window running out. */
@Composable
private fun rememberNow(): Long {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(30_000)
            value = System.currentTimeMillis()
        }
    }
    return now
}

/** True until Android has verified that the default network reaches the internet. */
@Composable
private fun rememberIsOffline(): Boolean {
    val context = LocalContext.current
    var offline by remember { mutableStateOf(false) }
    DisposableEffect(context) {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        // Wi-Fi without internet or behind a captive portal has INTERNET but not VALIDATED.
        fun validated(capabilities: NetworkCapabilities?) =
            capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        offline = !validated(manager.getNetworkCapabilities(manager.activeNetwork))
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                offline = !validated(networkCapabilities)
            }

            override fun onLost(network: Network) {
                offline = true
            }
        }
        manager.registerDefaultNetworkCallback(callback)
        onDispose { manager.unregisterNetworkCallback(callback) }
    }
    return offline
}

/** The fallback when the app cannot, or did not, reach anyone: the phone itself. */
@Composable
private fun DialCard(title: Int, body: Int) {
    val context = LocalContext.current
    FigmaCard {
        Text(stringResource(title), style = figmaText(15, FontWeight.SemiBold, -0.36f), color = GlueckTheme.colors.danger)
        Gap(4)
        BodyText(stringResource(body))
        Gap(10)
        PillButton(
            stringResource(R.string.g1_s18_dial),
            { openDialer(context) },
            height = 44.dp,
            textSize = 14,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun openDialer(context: Context) {
    try {
        context.startActivity(Intent(Intent.ACTION_DIAL))
    } catch (_: ActivityNotFoundException) {
        // Devices without a dialer have nothing to open.
    }
}

private fun openMapAt(context: Context, point: LocationPoint) {
    val at = "${point.latitude},${point.longitude}"
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$at?q=$at")))
    } catch (_: ActivityNotFoundException) {
        try {
            val web = Uri.parse("https://www.google.com/maps/search/?api=1&query=$at")
            context.startActivity(Intent(Intent.ACTION_VIEW, web))
        } catch (_: ActivityNotFoundException) {
            // Nothing on the device can show a map.
        }
    }
}

private fun reasonRes(reason: HelpReason) = when (reason) {
    HelpReason.PICK_UP_ITEMS -> R.string.g1_s18_reason_items
    HelpReason.TRANSPORT -> R.string.g1_s18_reason_transport
    HelpReason.KEEP_COMPANY -> R.string.g1_s18_reason_company
    HelpReason.OTHER -> R.string.g1_s18_reason_other
}

private fun statusRes(status: HelpStatus) = when (status) {
    HelpStatus.WAITING -> R.string.g1_s18_status_waiting
    HelpStatus.CLAIMED -> R.string.g1_s18_status_claimed
    HelpStatus.COMPLETED -> R.string.g1_s18_status_completed
    HelpStatus.CANCELLED -> R.string.g1_s18_status_cancelled
}
