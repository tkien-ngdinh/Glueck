package com.glueck.app.features.g1_profile_comms

import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.LocationShareCardRef
import com.glueck.app.core.contracts.LocationShareMode
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.features.g1_profile_comms.data.CallBackendApi
import com.glueck.app.features.g1_profile_comms.data.FirestoreHelpRequestRepository
import com.glueck.app.features.g1_profile_comms.data.HelpBackend
import com.glueck.app.features.g1_profile_comms.data.HelpRequestStore
import com.glueck.app.features.g1_profile_comms.data.RenderHelpBackend
import com.glueck.app.features.g1_profile_comms.data.parseHelpRequest
import com.glueck.app.features.g1_profile_comms.model.HelpDraft
import com.glueck.app.features.g1_profile_comms.model.HelpReason
import com.glueck.app.features.g1_profile_comms.model.HelpRequest
import com.glueck.app.features.g1_profile_comms.model.HelpStatus
import com.glueck.app.features.g4_care_coordination.data.BackendHttpResponse
import com.glueck.app.features.g4_care_coordination.data.BackendHttpTransport
import com.glueck.app.features.g4_care_coordination.data.BackendIdTokenProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** C18 on the app side: the server holds the rules (functions/src/g1_help), the app reads and asks. */
class FirestoreHelpRequestRepositoryTest {

    private fun request(id: String, createdAt: Long = 10) = HelpRequest(
        id, "a", HelpReason.TRANSPORT, "", setOf("b"), HelpStatus.WAITING, null, createdAt, 20, 1, profileId = "p",
    )

    private class Backend(private val reply: HelpRequest) : HelpBackend {
        val posted = mutableListOf<Pair<String, Map<String, Any?>>>()
        var failure: Exception? = null
        override suspend fun post(path: String, body: Map<String, Any?>): HelpRequest {
            posted += path to body
            failure?.let { throw it }
            return reply
        }
    }

    private val cleanup = SessionCleanupRegistry()
    private val auth = FakeAuthRepository(cleanup)
    private val backend = Backend(request("help-1"))
    private val store = object : HelpRequestStore {
        override fun observe(accountId: String): Flow<List<HelpRequest>> =
            flowOf(listOf(request("old", createdAt = 1), request("new", createdAt = 9)))
    }
    private val repo = FirestoreHelpRequestRepository(auth, cleanup, store, backend)
    private val draft = HelpDraft("help-1", HelpReason.TRANSPORT, "Cần đi khám", setOf("c", "b"))

    @Test
    fun signedOutNeverReachesTheServer() = runTest {
        assertTrue(repo.create(draft).exceptionOrNull() is ContractError.Unauthenticated)
        assertTrue(runCatching { repo.observeRequests().first() }.exceptionOrNull() is ContractError.Unauthenticated)
        assertTrue(backend.posted.isEmpty())
    }

    @Test
    fun everyChangeIsAServerRoute() = runTest {
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        repo.create(draft).getOrThrow()
        repo.claim("help-1", 3).getOrThrow()
        repo.cancel("help-1").getOrThrow()
        repo.complete("help-1").getOrThrow()
        assertEquals(listOf("/help/create", "/help/claim", "/help/cancel", "/help/complete"), backend.posted.map { it.first })
        assertEquals(listOf("b", "c"), backend.posted[0].second["recipientAccountIds"])
        assertEquals(auth.currentSession.value.activeProfileId, backend.posted[0].second["profileId"])
        assertEquals(3L, backend.posted[1].second["baseRevision"])
    }

    @Test
    fun serverRefusalsAndTransportFailuresBecomeResults() = runTest {
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        backend.failure = ContractError.Conflict(message = "taken")
        assertTrue(repo.claim("help-1", 1).exceptionOrNull() is ContractError.Conflict)
        backend.failure = IllegalStateException("socket closed")
        assertTrue(repo.cancel("help-1").exceptionOrNull() is ContractError.Network)
    }

    @Test
    fun observeListsNewestFirst() = runTest {
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        assertEquals(listOf("new", "old"), repo.observeRequests().first().map { it.requestId })
    }

    @Test
    fun theHttpBackendSendsAJsonArrayAndReadsTheSavedRequest() = runTest {
        var body = ""
        val transport = object : BackendHttpTransport {
            override suspend fun get(url: String, headers: Map<String, String>) = error("unused")
            override suspend fun postJson(url: String, jsonBody: String, headers: Map<String, String>): BackendHttpResponse {
                body = jsonBody
                return BackendHttpResponse(
                    200,
                    """{"ok":true,"request":{"requestId":"help-1","requesterAccountId":"a","recipientAccountIds":["b","c"],
                        "profileId":"p","reason":"TRANSPORT","note":"","status":"CLAIMED",
                        "claim":{"accountId":"b","claimedAtEpochMillis":15},"createdAtEpochMillis":10,
                        "respondByEpochMillis":20,"revision":2}}""",
                )
            }
        }
        val api = CallBackendApi(
            DataSourceMode.FIREBASE, BackendIdTokenProvider { "t" }, transport,
            configuredBaseUrl = { "https://glueck.example.invalid" }, emulatorHost = { "" }, retryDelayMs = 0,
        )
        val saved = RenderHelpBackend(api).post("/help/claim", mapOf("recipientAccountIds" to listOf("b", "c")))
        assertEquals(2, JSONObject(body).getJSONArray("recipientAccountIds").length())
        assertEquals(setOf("b", "c"), saved.recipientAccountIds)
        assertEquals("b", saved.claim?.accountId)
        assertEquals(2L, saved.revision)
    }

    @Test
    fun malformedDocumentsAreSkipped() {
        val doc = mapOf(
            "requesterAccountId" to "a", "recipientAccountIds" to listOf("b"), "reason" to "OTHER", "note" to "",
            "status" to "WAITING", "createdAtEpochMillis" to 1L, "respondByEpochMillis" to 2L, "revision" to 1L,
        )
        assertEquals("x", parseHelpRequest("x", doc)?.requestId)
        assertNull(parseHelpRequest("x", doc + ("status" to "NOPE")))
        assertNull(parseHelpRequest("x", doc - "note"))
        assertNull(parseHelpRequest("x", doc + ("claim" to mapOf("accountId" to "a"))))
    }

    @Test
    fun theLocationCardTravelsAsAReferenceOnly() = runTest {
        auth.signInDemo(CareRole.OWNER).getOrThrow()
        val card = LocationShareCardRef("loc-1", "p", LocationShareMode.SNAPSHOT, 10, 20)
        repo.create(draft.copy(profileId = "p", locationShare = card)).getOrThrow()
        val body = backend.posted.single().second
        assertEquals("p", body["profileId"])
        assertEquals(
            mapOf("shareId" to "loc-1", "mode" to "SNAPSHOT", "createdAtEpochMillis" to 10L, "expiresAtEpochMillis" to 20L),
            body["locationShare"],
        )

        val saved = mapOf(
            "requesterAccountId" to "a", "reason" to "OTHER", "note" to "", "recipientAccountIds" to listOf("b"),
            "status" to "WAITING", "createdAtEpochMillis" to 1L, "respondByEpochMillis" to 2L, "revision" to 1L,
            "profileId" to "p", "locationShare" to body["locationShare"],
        )
        assertEquals(card, parseHelpRequest("help-1", saved)?.locationShare)
    }

}
