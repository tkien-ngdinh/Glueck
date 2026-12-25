package com.glueck.app.features.g3_tracking_chat.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.glueck.app.R
import com.glueck.app.core.contracts.Profile
import com.glueck.app.core.contracts.ProfileRepository
import com.glueck.app.core.ui.GlueckButton
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g3_tracking_chat.data.DAY_MILLIS
import com.glueck.app.features.g3_tracking_chat.data.G3Target
import com.glueck.app.features.g3_tracking_chat.data.LiveMaternalLinks
import com.glueck.app.features.g3_tracking_chat.data.ProfileLink
import com.glueck.app.features.g3_tracking_chat.data.previewDueDate
import dagger.hilt.android.lifecycle.HiltViewModel
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.launch

@HiltViewModel
internal class MaternalProfileViewModel @Inject constructor(
    val repository: LiveMaternalLinks,
    val profiles: ProfileRepository,
) : ViewModel()

@Composable
internal fun MaternalProfileActions(target: G3Target, vm: MaternalProfileViewModel = hiltViewModel()) {
    var linkRefresh by remember(target) { mutableIntStateOf(0) }
    val dueDate by remember(target) { vm.repository.dueDate(target) }
        .collectAsStateWithLifecycle(initialValue = UiState.Loading)
    val links by remember(target, linkRefresh) { vm.repository.links(target) }
        .collectAsStateWithLifecycle(initialValue = UiState.Loading)
    var profiles by remember(target) { mutableStateOf<List<Profile>>(emptyList()) }
    var ownedIds by remember(target) { mutableStateOf<Set<String>>(emptySet()) }
    var canEditDueDate by remember(target) { mutableStateOf(false) }
    var linkedProfiles by remember(target) { mutableStateOf<Map<String, Profile>>(emptyMap()) }
    var resolvingLinks by remember(target) { mutableStateOf(false) }
    val linked = (links as? UiState.Success)?.data.orEmpty()
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(target, dueDate) {
        canEditDueDate = vm.repository.canEditDueDate(target)
    }
    LaunchedEffect(target, linked, dialog) {
        ownedIds = vm.repository.ownedProfileIds(target)
        profiles = vm.profiles.visibleProfiles().getOrDefault(emptyList())
    }
    LaunchedEffect(target, linked) {
        if (linked.isEmpty()) {
            linkedProfiles = emptyMap()
            resolvingLinks = false
            return@LaunchedEffect
        }
        resolvingLinks = true
        try {
            linkedProfiles = linked.mapNotNull { link ->
                vm.profiles.profile(link.childProfileId).getOrNull()?.let { link.childProfileId to it }
            }.toMap()
        } finally {
            resolvingLinks = false
        }
    }
    val original = (dueDate as? UiState.Success)?.data
    fun launchSave(onConflict: () -> Unit = {}, action: suspend () -> Result<Unit>) {
        saving = true
        failed = false
        scope.launch {
            try {
                action().onSuccess {
                    if (dialog == "child") linkRefresh++
                    dialog = null
                }.onFailure { err ->
                    if (err is com.glueck.app.core.contracts.ContractError.Conflict) onConflict()
                    failed = true
                }
            } finally { saving = false }
        }
    }
    JournalCard(padding = 16) {
        JournalText(stringResource(R.string.g3_due_date))
        if (original != null) G3Note(G3DateNumeric(original * DAY_MILLIS, utc = true))
        if (canEditDueDate && (dueDate is UiState.Success || dueDate is UiState.Empty)) {
            TextButton(onClick = { failed = false; dialog = "due" }) { Text(stringResource(R.string.g3_due_preview)) }
        }
        if (linked.isNotEmpty()) {
            JournalText(stringResource(R.string.g3_linked_children))
            val resolved = linked.mapNotNull { linkedProfiles[it.childProfileId] }
            if (resolved.isEmpty() && resolvingLinks) {
                G3Note(stringResource(R.string.g3_loading))
            } else {
                for (profile in resolved) {
                    G3Note(profile.displayName)
                }
            }
        }
        if (links is UiState.Success) {
            G3Note(stringResource(R.string.g3_link_child_explanation))
            TextButton(onClick = { failed = false; dialog = "child" }) { Text(stringResource(R.string.g3_link_child)) }
        }
    }
    if (dialog == "due") {
        var date by rememberSaveable { mutableStateOf(original?.let { isoDate().format(Date(it * DAY_MILLIS)) }.orEmpty()) }
        val day = parseJournalDate(date, "yyyy-MM-dd", TimeZone.getTimeZone("UTC"))?.div(DAY_MILLIS)
        val preview = day?.let { previewDueDate(original, it) }
        AlertDialog(
            onDismissRequest = { if (!saving) dialog = null },
            title = { Text(stringResource(R.string.g3_due_preview)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    JournalField(stringResource(R.string.g3_date_format), date, {
                        date = it
                        if (failed) failed = false
                    }, enabled = !saving)
                    if (preview != null) {
                        G3Note(stringResource(R.string.g3_due_date))
                        G3Note(dateChange(preview.original, preview.proposed))
                        G3Note(stringResource(R.string.g3_due_reference))
                        G3Note(dateChange(preview.originalPregnancyStart, preview.proposedPregnancyStart))
                    }
                    if (failed) G3Note(stringResource(R.string.g3_save_failed))
                }
            },
            confirmButton = {
                GlueckButton(stringResource(R.string.g3_save), {
                    preview?.let { launchSave { vm.repository.confirmDueDate(target, it) } }
                }, enabled = preview != null && preview.original != preview.proposed && !saving)
            },
            dismissButton = { TextButton(onClick = { dialog = null }, enabled = !saving) { Text(stringResource(R.string.action_close)) } },
        )
    }
    if (dialog == "child") {
        var date by rememberSaveable { mutableStateOf("") }
        var name by rememberSaveable { mutableStateOf("") }
        var selected by rememberSaveable { mutableStateOf<String?>(null) }
        var operationId by rememberSaveable { mutableStateOf(UUID.randomUUID().toString()) }
        var attemptedPayload by rememberSaveable { mutableStateOf<String?>(null) }
        fun resetOperationAfterError() {
            if (failed) {
                failed = false
                operationId = UUID.randomUUID().toString()
                attemptedPayload = null
            }
        }
        val birth = parseJournalDate(date, "yyyy-MM-dd", TimeZone.getTimeZone("UTC"))?.div(DAY_MILLIS)
        val choices = profiles.filter { profile ->
            profile.profileId != target.profileId &&
                profile.profileId in ownedIds &&
                linked.none { it.childProfileId == profile.profileId }
        }
        AlertDialog(
            onDismissRequest = { if (!saving) dialog = null },
            title = { Text(stringResource(R.string.g3_link_child)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    G3Note(stringResource(R.string.g3_link_child_explanation))
                    if (choices.isNotEmpty()) {
                        G3Choices(choices, { it.profileId == selected }, { it.displayName }) {
                            if (!saving) {
                                selected = it.profileId
                                resetOperationAfterError()
                            }
                        }
                        TextButton(onClick = {
                            selected = null
                            resetOperationAfterError()
                        }, enabled = !saving) { Text(stringResource(R.string.g3_create_child_profile)) }
                    }
                    if (selected == null) JournalField(stringResource(R.string.g3_child_display_name), name, {
                        if (it.length <= 80) {
                            name = it
                            resetOperationAfterError()
                        }
                    }, enabled = !saving)
                    JournalField(stringResource(R.string.g3_birth_date), date, {
                        date = it
                        resetOperationAfterError()
                    }, enabled = !saving)
                    if (failed) G3Note(stringResource(R.string.g3_save_failed))
                }
            },
            confirmButton = {
                GlueckButton(stringResource(R.string.g3_save), {
                    if (birth != null) {
                        val id = selected
                        val payloadKey = "${id.orEmpty()}|${name.trim()}|$birth"
                        val resolvedId = resolveAttemptOperationId(operationId, attemptedPayload, payloadKey)
                        operationId = resolvedId
                        attemptedPayload = payloadKey
                        val requestId = UUID.fromString(resolvedId)
                        launchSave(onConflict = {
                            operationId = UUID.randomUUID().toString()
                            attemptedPayload = null
                        }) {
                            if (id == null) vm.repository.createAndLink(target, requestId, name, birth)
                            else vm.repository.linkExisting(target, ProfileLink(id, birth))
                        }
                    }
                }, enabled = birth != null && (selected != null || name.isNotBlank()) && !saving)
            },
            dismissButton = { TextButton(onClick = { dialog = null }, enabled = !saving) { Text(stringResource(R.string.action_close)) } },
        )
    }
}

@Composable
private fun dateChange(before: Long?, after: Long): String {
    val next = G3DateNumeric(after * DAY_MILLIS, utc = true)
    return if (before == null) next else G3DateNumeric(before * DAY_MILLIS, utc = true) + " → " + next
}

internal fun parseJournalDate(input: String, pattern: String, zone: TimeZone): Long? {
    val normalized = input.trim()
    val parser = SimpleDateFormat(pattern, Locale.ROOT).apply { isLenient = false; timeZone = zone }
    val position = ParsePosition(0)
    val timestamp = parser.parse(normalized, position)
    return timestamp?.time?.takeIf { position.index == normalized.length && parser.format(timestamp) == normalized }
}

private fun isoDate() = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply { timeZone = TimeZone.getTimeZone("UTC") }
