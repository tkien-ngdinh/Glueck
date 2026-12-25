package com.glueck.app.features.g1_profile_comms

import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.features.g1_profile_comms.data.CallBackendApi
import com.glueck.app.features.g4_care_coordination.data.BackendHttpResponse
import com.glueck.app.features.g4_care_coordination.data.BackendHttpTransport
import com.glueck.app.features.g4_care_coordination.data.BackendIdTokenProvider
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class CallBackendApiTest {

    private class Transport(private val replies: ArrayDeque<Any>) : BackendHttpTransport {
        val posted = mutableListOf<Triple<String, String, Map<String, String>>>()
        override suspend fun get(url: String, headers: Map<String, String>) = error("unused")
        override suspend fun postJson(url: String, jsonBody: String, headers: Map<String, String>): BackendHttpResponse {
            posted += Triple(url, jsonBody, headers)
            return when (val next = replies.removeFirst()) {
                is IOException -> throw next
                else -> next as BackendHttpResponse
            }
        }
    }

    private fun reply(status: Int, body: String) = BackendHttpResponse(status, body)

    private fun api(
        transport: Transport,
        mode: DataSourceMode = DataSourceMode.FIREBASE,
        token: String? = "id-token",
        base: String = "https://glueck.example.invalid/",
    ) = CallBackendApi(
        mode = mode,
        tokens = BackendIdTokenProvider { token },
        transport = transport,
        configuredBaseUrl = { base },
        emulatorHost = { "10.0.2.2" },
        retryDelayMs = 0,
    )

    private suspend fun failure(block: suspend () -> Unit): ContractError = try {
        block()
        fail("expected a ContractError")
        error("unreachable")
    } catch (e: ContractError) {
        e
    }

    @Test
    fun postsJsonWithTheBearerTokenAndReturnsTheReply() = runTest {
        val transport = Transport(ArrayDeque(listOf(reply(200, """{"ok":true,"call":{"callId":"c1","revision":2}}"""))))
        val result = api(transport).post(
            "/calls/start",
            mapOf("requestId" to "r1", "context" to mapOf("profileId" to "p1", "channelId" to null)),
        )
        val (url, body, headers) = transport.posted.single()
        assertEquals("https://glueck.example.invalid/calls/start", url)
        assertEquals("Bearer id-token", headers["Authorization"])
        assertTrue(body.contains("\"requestId\":\"r1\""))
        assertTrue("null fields are left out", !body.contains("channelId"))
        assertEquals("c1", (result["call"] as Map<*, *>)["callId"])
    }

    @Test
    fun emulatorModeUsesTheLocalStandaloneServerNotRender() = runTest {
        val transport = Transport(ArrayDeque(listOf(reply(200, """{"ok":true}"""))))
        api(transport, DataSourceMode.EMULATOR, base = "https://glueck.onrender.com").post("/calls/end", emptyMap())
        assertEquals("http://10.0.2.2:8081/calls/end", transport.posted.single().first)
    }

    @Test
    fun rebuildsTheContractErrorTheServerNamed() = runTest {
        val names = mapOf(
            "Unauthenticated" to ContractError.Unauthenticated::class, "Forbidden" to ContractError.Forbidden::class,
            "Expired" to ContractError.Expired::class, "Conflict" to ContractError.Conflict::class,
            "Busy" to ContractError.Busy::class, "NotFound" to ContractError.NotFound::class,
            "Retryable" to ContractError.Retryable::class,
        )
        names.forEach { (name, type) ->
            val transport = Transport(ArrayDeque(listOf(reply(403, """{"ok":false,"contractError":"$name","message":"m-$name"}"""))))
            val error = failure { api(transport).post("/calls/accept", emptyMap()) }
            assertEquals(name, type, error::class)
            assertEquals("m-$name", error.message)
        }
    }

    @Test
    fun fallsBackToTheHttpStatusWhenTheBodyNamesNoError() = runTest {
        val byStatus = mapOf(
            401 to ContractError.Unauthenticated::class, 403 to ContractError.Forbidden::class,
            404 to ContractError.NotFound::class, 409 to ContractError.Conflict::class,
            412 to ContractError.Expired::class, 429 to ContractError.Busy::class, 500 to ContractError.Retryable::class,
        )
        byStatus.forEach { (status, type) ->
            val error = failure { api(Transport(ArrayDeque(listOf(reply(status, "<html>oops</html>")))).also { }).post("/calls/end", emptyMap()) }
            assertEquals("HTTP $status", type, error::class)
        }
    }

    @Test
    fun aSuccessStatusWithoutOkTrueIsNotASuccess() = runTest {
        val error = failure { api(Transport(ArrayDeque(listOf(reply(200, "not json")))).also { }).post("/calls/end", emptyMap()) }
        assertTrue(error is ContractError.Retryable)
    }

    @Test
    fun retriesColdStartGatewayErrorsThenGivesUp() = runTest {
        val recovered = Transport(ArrayDeque(listOf(reply(503, ""), reply(502, ""), reply(200, """{"ok":true}"""))))
        api(recovered).post("/calls/start", emptyMap())
        assertEquals(3, recovered.posted.size)

        val down = Transport(ArrayDeque(listOf(reply(503, ""), reply(503, ""), reply(503, ""))))
        val error = failure { api(down).post("/calls/start", emptyMap()) }
        assertTrue(error is ContractError.Network)
        assertEquals(3, down.posted.size)
    }

    @Test
    fun socketFailuresBecomeNetworkErrors() = runTest {
        val transport = Transport(ArrayDeque(List(3) { IOException("timeout") }))
        val error = failure { api(transport).post("/calls/start", emptyMap()) }
        assertTrue(error is ContractError.Network)
    }

    @Test
    fun refusesToCallOutWithoutASignedInUserOrInFakeMode() = runTest {
        val silent = Transport(ArrayDeque())
        assertTrue(failure { api(silent, token = null).post("/calls/start", emptyMap()) } is ContractError.Unauthenticated)
        assertTrue(failure { api(silent, DataSourceMode.FAKE).post("/calls/start", emptyMap()) } is ContractError.NotFound)
        assertTrue(failure { api(silent, base = "http://insecure.example.invalid").post("/calls/start", emptyMap()) } is ContractError.Forbidden)
        assertNull(silent.posted.firstOrNull())
    }
}
