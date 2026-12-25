package com.glueck.app.features.g3_tracking_chat.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.glueck.app.R
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g3_tracking_chat.data.SymptomEvent
import java.util.UUID
import kotlinx.coroutines.launch

@Composable
internal fun JournalSymptoms(
    state: UiState<List<SymptomEvent>>,
    back: () -> Unit,
    save: suspend (SymptomEvent) -> Result<Unit>,
    nowEpochMillis: suspend () -> Long = { System.currentTimeMillis() },
) {
    var text by rememberSaveable { mutableStateOf("") }
    var draftId by rememberSaveable { mutableStateOf(UUID.randomUUID().toString()) }
    var at by rememberSaveable { mutableLongStateOf(0L) }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val exit = { if (!working) back() }
    val title = stringResource(R.string.g3_symptoms)
    BackHandler(onBack = exit)
    JournalPage(
        header = { JournalBack(exit, title, enabled = !working) },
        footer = {
            JournalAction(stringResource(if (working) R.string.g3_saving else R.string.g3_save), {
                working = true
                error = false
                scope.launch {
                    try {
                        if (at == 0L) at = nowEpochMillis()
                        val draft = SymptomEvent(draftId, text.trim(), at)
                        save(draft).onSuccess {
                            text = ""
                            at = 0L
                            draftId = UUID.randomUUID().toString()
                        }.onFailure { error = true }
                    } finally { working = false }
                }
            }, enabled = state is UiState.Success && !working && text.trim().isNotEmpty())
        },
    ) {
        JournalHeading(title)
        JournalCard(padding = 16) {
            JournalField(
                label = stringResource(R.string.g3_symptom_description),
                value = text,
                change = { if (it.length <= 500) {
                    text = it
                    if (error) {
                        draftId = UUID.randomUUID().toString()
                        at = 0L
                    }
                    error = false
                } },
                enabled = !working && state is UiState.Success,
                isError = error,
                hint = if (error) stringResource(R.string.g3_save_failed) else null,
            )
        }
        when (state) {
            is UiState.Success -> if (state.data.isEmpty()) G3Note(stringResource(R.string.g3_no_symptoms))
            else for (entry in state.data.asReversed()) {
                JournalCard(padding = 16) {
                    JournalText(entry.description)
                    G3Note(G3DateNumeric(entry.occurredAt))
                }
            }
            is UiState.Error -> G3Note(stringResource(state.messageResId ?: R.string.g3_permission))
            else -> G3Note(stringResource(R.string.g3_loading))
        }
    }
}
