package com.glueck.app.features.g1_profile_comms.ui

import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.DocumentQuery
import com.glueck.app.features.g1_profile_comms.data.FakeHelpRequestRepository.Companion.DEMO_REQUEST_ID
import com.glueck.app.features.g1_profile_comms.data.FakeProfileDocumentStore.Companion.DEMO_DOCUMENT_ID
import com.glueck.app.features.g1_profile_comms.data.FakeProfileDocumentStore.Companion.DEMO_PROFILE_ID
import com.glueck.app.features.g1_profile_comms.ui.common.demoStringRes
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DemoContentTest : G1ViewModelFixture() {

    @Test
    fun everySeededTextHasATranslation() = runTest(dispatcher) {
        signIn(CareRole.OWNER)

        val profile = store.profile(DEMO_PROFILE_ID).getOrThrow()
        assertNotNull(demoStringRes(profile.profileId, profile.displayName))
        store.healthHistory(DEMO_PROFILE_ID).getOrThrow().forEach {
            assertNotNull(it.draft.text, demoStringRes(it.draft.entryId, it.draft.text))
        }
        store.documents(DocumentQuery(DEMO_PROFILE_ID)).getOrThrow().forEach {
            assertNotNull(it.title, demoStringRes(it.documentId, it.title))
            val body = store.openContent(it.documentId, it.revision).getOrThrow().use { s -> String(s.readBytes()) }
            assertNotNull(body, demoStringRes(it.documentId, body))
        }
        val timeline = store.timeline(com.glueck.app.core.contracts.TimelineQuery(DEMO_PROFILE_ID)).getOrThrow()
        timeline.items.forEach {
            assertNotNull(demoStringRes(it.event.source.sourceId, it.event.summary.orEmpty()))
        }
        val request = help.observeRequests().first().first { it.requestId == DEMO_REQUEST_ID }
        assertNotNull(demoStringRes(request.requestId, request.note))
    }

    @Test
    fun textAUserTypedOrChangedIsLeftAlone() {
        assertNull(demoStringRes("history-typed-by-user", "Penicillin (dữ liệu mẫu)"))
        assertNull(demoStringRes(DEMO_DOCUMENT_ID, "A newer revision of the prescription"))
    }
}
