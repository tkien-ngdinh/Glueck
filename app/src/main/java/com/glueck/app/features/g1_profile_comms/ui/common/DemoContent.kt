package com.glueck.app.features.g1_profile_comms.ui.common

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.glueck.app.R
import com.glueck.app.features.g1_profile_comms.data.DemoSeed
import com.glueck.app.features.g1_profile_comms.data.FakeHelpRequestRepository.Companion.DEMO_REQUEST_ID
import com.glueck.app.features.g1_profile_comms.data.FakeProfileDocumentStore.Companion.DEMO_DOCUMENT_ID
import com.glueck.app.features.g1_profile_comms.data.FakeProfileDocumentStore.Companion.DEMO_PROFILE_ID
import com.glueck.app.features.g1_profile_comms.data.FakeProfileDocumentStore.Companion.DEMO_VISIT_NOTE_ID

/** Keyed by record and original text: anything typed or changed by a user does not match. */
private val demoStrings: Map<Pair<String, String>, Int> = mapOf(
    (DEMO_PROFILE_ID to DemoSeed.PROFILE_NAME) to R.string.g1_demo_profile_name,
    (DemoSeed.ALLERGY_ID to DemoSeed.ALLERGY_TEXT) to R.string.g1_demo_allergy,
    (DemoSeed.CONDITION_ID to DemoSeed.CONDITION_TEXT) to R.string.g1_demo_condition,
    (DEMO_DOCUMENT_ID to DemoSeed.PRESCRIPTION_TITLE) to R.string.g1_demo_prescription_title,
    (DEMO_DOCUMENT_ID to DemoSeed.PRESCRIPTION_BODY) to R.string.g1_demo_prescription_body,
    (DEMO_DOCUMENT_ID to DemoSeed.PRESCRIPTION_EVENT) to R.string.g1_demo_prescription_event,
    (DEMO_VISIT_NOTE_ID to DemoSeed.VISIT_NOTE_TITLE) to R.string.g1_demo_visit_note_title,
    (DEMO_VISIT_NOTE_ID to DemoSeed.VISIT_NOTE_BODY) to R.string.g1_demo_visit_note_body,
    (DEMO_REQUEST_ID to DemoSeed.HELP_NOTE) to R.string.g1_demo_help_note,
)

@StringRes
internal fun demoStringRes(recordId: String, text: String): Int? = demoStrings[recordId to text]

/** [text] of the record [recordId], in the current language when it is still the seeded demo text. */
@Composable
fun demoText(recordId: String, text: String): String =
    demoStringRes(recordId, text)?.let { stringResource(it) } ?: text
