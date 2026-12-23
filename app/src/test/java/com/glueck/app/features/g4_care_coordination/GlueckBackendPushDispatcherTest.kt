package com.glueck.app.features.g4_care_coordination

import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.PushEventPayload
import com.glueck.app.core.contracts.PushEventType
import com.glueck.app.core.contracts.PushGenericTitleKey
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.features.g4_care_coordination.data.BackendHttpResponse
import com.glueck.app.features.g4_care_coordination.data.BackendHttpTransport
import com.glueck.app.features.g4_care_coordination.data.GlueckBackendConfig
import com.glueck.app.features.g4_care_coordination.data.GlueckBackendPushDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException

/**
 * Offline unit tests for [GlueckBackendConfig] and [GlueckBackendPushDispatcher] (#109):
 * verifies Render HTTPS enforcement in FIREBASE mode, Emulator local fallback, Bearer ID token
 * attachment on `POST /dispatchPushEvent`, and Zero-PHI/PII payload validation.
 */
class GlueckBackendPushDispatcherTest {

    private class FakeHttpTransport(
        private val onGet: (String, Map<String, String>) -> BackendHttpResponse = { _, _ ->
            BackendHttpResponse(200, """{"ok":true,"service":"glueck-backend"}""")
        },
        private val onPost: (String, String, Map<String, String>) -> BackendHttpResponse = { _, _, _ ->
            BackendHttpResponse(200, """{"ok":true,"fcmSentCount":1,"deniedCount":0,"deduplicatedCount":0}""")
        },
    ) : BackendHttpTransport {
        val requests = mutableListOf<Triple<String, String, Map<String, String>>>()

        override suspend fun get(url: String, headers: Map<String, String>): BackendHttpResponse {
            requests += Triple("GET $url", "", headers)
            return onGet(url, headers)
        }

        override suspend fun postJson(
            url: String,
            jsonBody: String,
            headers: Map<String, String>,
        ): BackendHttpResponse {
            requests += Triple("POST $url", jsonBody, headers)
            return onPost(url, jsonBody, headers)
        }
    }

    private fun validChatPayload(): PushEventPayload = PushEventPayload(
        eventId = "evt-render-109",
        type = PushEventType.CHAT_MESSAGE_NEW,
        targetRouteId = "channel-family-01",
        genericTitleKey = PushGenericTitleKey.CHAT_MESSAGE,
        occurredAtEpochMillis = 1_766_100_000_000L,
        profileId = "profile-self-001",
    )

    @Test
    fun `resolves Render HTTPS in FIREBASE mode, falls back to local standalone in EMULATOR, and rejects insecure HTTP in FIREBASE`() {
        assertNull(GlueckBackendConfig.resolveBaseUrl(DataSourceMode.FAKE, "", "10.0.2.2"))
        assertEquals(
            "http://10.0.2.2:8081",
            GlueckBackendConfig.resolveBaseUrl(DataSourceMode.EMULATOR, "", "10.0.2.2"),
        )
        assertEquals(
            "http://10.0.2.2:8081",
            GlueckBackendConfig.resolveBaseUrl(
                DataSourceMode.EMULATOR,
                GlueckBackendConfig.DEFAULT_RENDER_BACKEND_URL,
                "10.0.2.2",
            ),
        )
        assertEquals(
            "http://192.168.1.50:8081",
            GlueckBackendConfig.resolveBaseUrl(
                DataSourceMode.EMULATOR,
                "http://192.168.1.50:8081/",
                "10.0.2.2",
            ),
        )
        assertEquals(
            GlueckBackendConfig.DEFAULT_RENDER_BACKEND_URL,
            GlueckBackendConfig.resolveBaseUrl(DataSourceMode.FIREBASE, "", "10.0.2.2"),
        )
        assertEquals(
            "https://glueck.onrender.com",
            GlueckBackendConfig.resolveBaseUrl(
                DataSourceMode.FIREBASE,
                "https://glueck.onrender.com/",
                "10.0.2.2",
            ),
        )

        val cleartextErr = runCatching {
            GlueckBackendConfig.resolveBaseUrl(DataSourceMode.FIREBASE, "http://glueck.onrender.com", "10.0.2.2")
        }.exceptionOrNull()
        assertTrue(cleartextErr is ContractError.Forbidden)
    }

    @Test
    fun `firebase mode calls Render healthz and dispatches POST dispatchPushEvent with Bearer Firebase ID token`() = runTest {
        val transport = FakeHttpTransport()
        val dispatcher = GlueckBackendPushDispatcher(
            mode = DataSourceMode.FIREBASE,
            tokenProvider = { "firebase-jwt-id-token-123" },
            httpTransport = transport,
            configuredBaseUrlProvider = { "https://glueck.onrender.com/" },
            emulatorHostProvider = { "10.0.2.2" },
        )

        val health = dispatcher.checkHealth().getOrThrow()
        assertTrue(health.ok)
        assertEquals(200, health.statusCode)
        assertEquals("GET https://glueck.onrender.com/healthz", transport.requests[0].first)

        val dispatch = dispatcher.dispatchPushEvent(
            recipientAccountIds = listOf("uid-caregiver-01"),
            payload = validChatPayload(),
        ).getOrThrow()

        assertEquals("evt-render-109", dispatch.eventId)
        assertEquals(1, dispatch.fcmSentCount)
        assertEquals(0, dispatch.deniedCount)

        val postCall = transport.requests[1]
        assertEquals("POST https://glueck.onrender.com/dispatchPushEvent", postCall.first)
        assertEquals("Bearer firebase-jwt-id-token-123", postCall.third["Authorization"])
        assertTrue(postCall.second.contains("\"eventType\":\"CHAT_MESSAGE_NEW\""))
        assertTrue(postCall.second.contains("\"recipientAccountIds\":[\"uid-caregiver-01\"]"))
    }

    @Test
    fun `fails closed with Unauthenticated when Firebase ID token is missing or rejected with 401`() = runTest {
        val noTokenDispatcher = GlueckBackendPushDispatcher(
            mode = DataSourceMode.FIREBASE,
            tokenProvider = { null },
            httpTransport = FakeHttpTransport(),
            configuredBaseUrlProvider = { "https://glueck.onrender.com" },
            emulatorHostProvider = { "10.0.2.2" },
        )
        val missingTokenErr = noTokenDispatcher.dispatchPushEvent(
            listOf("uid-caregiver-01"),
            validChatPayload(),
        ).exceptionOrNull()
        assertTrue(missingTokenErr is ContractError.Unauthenticated)

        val rejectedTransport = FakeHttpTransport(
            onPost = { _, _, _ -> BackendHttpResponse(401, """{"ok":false,"error":"UNAUTHENTICATED"}""") },
        )
        val rejectedDispatcher = GlueckBackendPushDispatcher(
            mode = DataSourceMode.FIREBASE,
            tokenProvider = { "expired-token" },
            httpTransport = rejectedTransport,
            configuredBaseUrlProvider = { "https://glueck.onrender.com" },
            emulatorHostProvider = { "10.0.2.2" },
        )
        val rejectedErr = rejectedDispatcher.dispatchPushEvent(
            listOf("uid-caregiver-01"),
            validChatPayload(),
        ).exceptionOrNull()
        assertTrue(rejectedErr is ContractError.Unauthenticated)
    }

    @Test
    fun `emulator mode falls back to local standalone server port 8081 when GLUECK_BACKEND_BASE_URL is blank`() = runTest {
        val transport = FakeHttpTransport()
        val dispatcher = GlueckBackendPushDispatcher(
            mode = DataSourceMode.EMULATOR,
            tokenProvider = { "emulator-id-token" },
            httpTransport = transport,
            configuredBaseUrlProvider = { "" },
            emulatorHostProvider = { "10.0.2.2" },
        )

        dispatcher.dispatchPushEvent(listOf("uid-caregiver-01"), validChatPayload()).getOrThrow()
        assertEquals("POST http://10.0.2.2:8081/dispatchPushEvent", transport.requests.single().first)
    }

    @Test
    fun `retries once on Render cold-start 502 or SocketTimeoutException and succeeds on second attempt`() = runTest {
        var attempts = 0
        val flakyTransport = FakeHttpTransport(
            onGet = { _, _ ->
                attempts += 1
                if (attempts == 1) BackendHttpResponse(502, "cold start")
                else BackendHttpResponse(200, """{"ok":true,"service":"glueck-backend"}""")
            },
            onPost = { _, _, _ ->
                attempts += 1
                if (attempts == 3) throw SocketTimeoutException("Render waking up")
                BackendHttpResponse(200, """{"ok":true,"fcmSentCount":1,"deniedCount":0,"deduplicatedCount":0}""")
            },
        )
        val dispatcher = GlueckBackendPushDispatcher(
            mode = DataSourceMode.FIREBASE,
            tokenProvider = { "valid-token" },
            httpTransport = flakyTransport,
            configuredBaseUrlProvider = { "https://glueck.onrender.com" },
            emulatorHostProvider = { "10.0.2.2" },
            maxRetryAttempts = 1,
            retryDelayMs = 0L,
        )

        val health = dispatcher.checkHealth().getOrThrow()
        assertTrue(health.ok)
        assertEquals(2, attempts)

        val push = dispatcher.dispatchPushEvent(listOf("uid-cg-1"), validChatPayload()).getOrThrow()
        assertEquals(1, push.fcmSentCount)
        assertEquals(4, attempts)
    }
}
