package com.glueck.app.features.g1_profile_comms.ui.help

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.navigation.GlueckScreen
import com.glueck.app.core.ui.GlueckBadgeTone
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.GlueckButtonVariant
import com.glueck.app.core.ui.GlueckStatusBadge
import com.glueck.app.core.ui.GlueckTextField
import com.glueck.app.features.g1_profile_comms.model.HelpReason
import com.glueck.app.features.g1_profile_comms.model.HelpRequest
import com.glueck.app.features.g1_profile_comms.model.HelpStatus
import com.glueck.app.features.g1_profile_comms.ui.common.ActionRow
import com.glueck.app.features.g1_profile_comms.ui.common.BodyText
import com.glueck.app.features.g1_profile_comms.ui.common.CardColumn
import com.glueck.app.features.g1_profile_comms.ui.common.ChoiceChip
import com.glueck.app.features.g1_profile_comms.ui.common.G1Screen
import com.glueck.app.features.g1_profile_comms.ui.common.G1StateHost
import com.glueck.app.features.g1_profile_comms.ui.common.Notice
import com.glueck.app.features.g1_profile_comms.ui.common.SectionTitle
import com.glueck.app.features.g1_profile_comms.ui.common.accountName
import com.glueck.app.features.g1_profile_comms.ui.common.demoText
import com.glueck.app.features.g1_profile_comms.ui.common.formatTime
import kotlinx.coroutines.delay

@Composable
fun HelpRoute(
    onBack: () -> Unit,
    onOpenCall: (String) -> Unit,
    viewModel: HelpViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val form by viewModel.form.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val openCall by viewModel.openCall.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(openCall) {
        openCall?.let {
            viewModel.onCallOpened()
            onOpenCall(it)
        }
    }

    G1Screen(titleRes = GlueckScreen.S18HelpRequest.titleRes, onBack = onBack) {
        BodyText(stringResource(R.string.g1_s18_urgent_note), muted = true)
        GlueckButton(
            text = stringResource(R.string.g1_s18_dial),
            onClick = {
                try {
                    context.startActivity(Intent(Intent.ACTION_DIAL))
                } catch (_: ActivityNotFoundException) {
                    // Devices without a dialer have nothing to open.
                }
            },
            variant = GlueckButtonVariant.Secondary,
        )
        Notice(message)
        G1StateHost(state, viewModel::retry, R.string.g1_s18_empty) { content ->
            if (content.requests.isNotEmpty()) SectionTitle(R.string.g1_s18_requests)
            content.requests.forEach { request ->
                RequestCard(request, content.accountId, request.requestId in busy, viewModel)
            }

            if (content.contacts.isEmpty()) {
                BodyText(stringResource(R.string.g1_s18_no_contacts), muted = true)
            } else {
                CardColumn {
                    SectionTitle(R.string.g1_s18_new)
                    ActionRow {
                        HelpReason.entries.forEach {
                            ChoiceChip(stringResource(reasonRes(it)), form.reason == it) {
                                viewModel.editForm(reason = it)
                            }
                        }
                    }
                    GlueckTextField(
                        value = form.note,
                        onValueChange = { viewModel.editForm(note = it) },
                        label = stringResource(R.string.g1_s18_note_label),
                        singleLine = false,
                        enabled = !form.sending,
                    )
                    BodyText(stringResource(R.string.g1_s18_recipients))
                    ActionRow {
                        content.contacts.forEach {
                            ChoiceChip(accountName(it.accountId), it.accountId in form.recipients) {
                                viewModel.toggleRecipient(it.accountId)
                            }
                        }
                    }
                    BodyText(stringResource(R.string.g1_s18_preview), muted = true)
                    GlueckButton(
                        text = stringResource(R.string.g1_s18_send),
                        onClick = viewModel::send,
                        loading = form.sending,
                    )
                }
            }
        }
    }
}

@Composable
private fun RequestCard(request: HelpRequest, accountId: String, busy: Boolean, viewModel: HelpViewModel) {
    val mine = request.requesterAccountId == accountId
    val claimedByMe = request.claim?.accountId == accountId
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(30_000)
            value = System.currentTimeMillis()
        }
    }
    val overdue = request.status == HelpStatus.WAITING && now > request.respondByEpochMillis

    CardColumn {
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
        }
        if (request.note.isNotBlank()) BodyText(demoText(request.requestId, request.note))
        BodyText(
            stringResource(
                R.string.g1_by_at,
                accountName(request.requesterAccountId),
                formatTime(request.createdAtEpochMillis),
            ),
            muted = true,
        )
        val recipients = request.recipientAccountIds.map { accountName(it) }.joinToString()
        BodyText(stringResource(R.string.g1_s18_sent_to, recipients), muted = true)
        request.claim?.let {
            BodyText(
                stringResource(
                    R.string.g1_s18_helper,
                    accountName(it.accountId),
                    formatTime(it.claimedAtEpochMillis),
                ),
            )
        }
        if (overdue) {
            BodyText(stringResource(R.string.g1_s18_overdue))
        } else if (request.status == HelpStatus.WAITING) {
            BodyText(stringResource(R.string.g1_s18_respond_by, formatTime(request.respondByEpochMillis)), muted = true)
        }

        if (request.status.isFinished) return@CardColumn
        ActionRow {
            if (!mine && request.status == HelpStatus.WAITING) {
                GlueckButton(
                    text = stringResource(R.string.g1_s18_claim),
                    onClick = { viewModel.claim(request) },
                    loading = busy,
                )
            }
            if ((mine && request.claim != null) || claimedByMe) {
                GlueckButton(
                    text = stringResource(R.string.g1_s18_call),
                    onClick = { viewModel.call(request) },
                    variant = GlueckButtonVariant.Secondary,
                )
            }
            if (mine || claimedByMe) {
                GlueckButton(
                    text = stringResource(R.string.g1_s18_complete),
                    onClick = { viewModel.complete(request) },
                    variant = GlueckButtonVariant.Secondary,
                )
            }
            if (mine) {
                GlueckButton(
                    text = stringResource(R.string.g1_s18_cancel_request),
                    onClick = { viewModel.cancel(request) },
                    variant = GlueckButtonVariant.Danger,
                )
            }
            if (mine && request.status == HelpStatus.WAITING && viewModel.canSimulate) {
                GlueckButton(
                    text = stringResource(R.string.g1_s18_sim_claim),
                    onClick = { viewModel.simulateRecipientClaim(request) },
                    variant = GlueckButtonVariant.Secondary,
                )
            }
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
