package com.glueck.app.features.g5_experience_location.data

import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.features.g4_care_coordination.data.BackendHttpResponse
import com.glueck.app.features.g4_care_coordination.data.BackendHttpTransport
import com.glueck.app.features.g4_care_coordination.data.BackendIdTokenProvider
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RenderAiGatewayClientTest {

    private class FakeTransport(
        private val responses: ArrayDeque<BackendHttpResponse>,
    ) : BackendHttpTransport {
        val calls = mutableListOf<Triple<String, String, Map<String, String>>>()

        override suspend fun get(url: String, headers: Map<String, String>): BackendHttpResponse =
            error("Unexpected GET $url")

        override suspend fun postJson(
            url: String,
            jsonBody: String,
            headers: Map<String, String>,
        ): BackendHttpResponse {
            calls.add(Triple(url, jsonBody, headers))
            return responses.removeFirst()
        }
    }

    private fun client(
        mode: DataSourceMode = DataSourceMode.FIREBASE,
        token: String? = "id-token-123",
        transport: BackendHttpTransport,
        baseUrl: String = "https://glueck.onrender.com",
    ) = RenderAiGatewayClient(
        mode = mode,
        tokenProvider = BackendIdTokenProvider { token },
        transport = transport,
        configuredBaseUrl = { baseUrl },
        emulatorHost = { "10.0.2.2" },
        retryDelayMs = 0L,
    )

    @Test
    fun requestAssistantSendsBearerTokenAndParsesProposal() = runTest {
        val transport = FakeTransport(
            ArrayDeque(
                listOf(
                    BackendHttpResponse(
                        statusCode = 200,
                        body = """
                            {
                              "ok": true,
                              "messageId": "msg-ai-1",
                              "profileId": "profile-self-001",
                              "replyText": "Bạn có 1 liều thuốc buổi tối.",
                              "safetyFiltered": false,
                              "model": "gemini-2.5-flash",
                              "generatedAtUtc": "2026-12-30T10:00:00Z",
                              "actionProposal": {
                                "actionId": "act-1",
                                "requestId": "req-1",
                                "profileId": "profile-self-001",
                                "targetId": "profile-self-001",
                                "kind": "CREATE_MEDICATION_REMINDER",
                                "title": "Mở lịch thuốc",
                                "summary": "Rà soát lượt thuốc 19:00",
                                "detail": "Xác nhận tại màn S04",
                                "targetScreen": "S04",
                                "items": [{"title": "19:00", "subtitle": "Tối nay", "trailing": "1 việc"}],
                                "requiresConfirmation": true,
                                "expiresAtEpochMillis": 1800000600000
                              }
                            }
                        """.trimIndent(),
                    ),
                ),
            ),
        )
        val res = client(transport = transport).requestAssistant(
            AssistantGatewayRequest(
                profileId = "profile-self-001",
                query = "Hôm nay cần uống thuốc gì?",
                language = "vi",
                consentUseProfileContext = true,
                contextSummary = AssistantMinimalContext(activeMedicationCount = 2, hasEmergencyCard = true),
            ),
        ).getOrThrow()

        assertEquals("https://glueck.onrender.com/ai/assistant", transport.calls.single().first)
        assertEquals("Bearer id-token-123", transport.calls.single().third["Authorization"])
        assertEquals("msg-ai-1", res.messageId)
        assertNotNull(res.actionProposal)
        assertEquals("CREATE_MEDICATION_REMINDER", res.actionProposal?.kind)
        assertEquals(1, res.actionProposal?.items?.size)
    }

    @Test
    fun coldStart503RetriesAndSucceeds() = runTest {
        val transport = FakeTransport(
            ArrayDeque(
                listOf(
                    BackendHttpResponse(503, """{"ok":false,"contractError":"Retryable","message":"waking"}"""),
                    BackendHttpResponse(
                        200,
                        """
                            {
                              "ok": true,
                              "articleId": "art-01",
                              "version": "v1",
                              "contentHash": "abc123",
                              "summary": "Tóm tắt ngắn gọn.",
                              "isAiGenerated": true,
                              "cached": false,
                              "model": "gemini-2.5-flash",
                              "generatedAtUtc": "2026-12-30T10:00:00Z"
                            }
                        """.trimIndent(),
                    ),
                ),
            ),
        )
        val res = client(transport = transport).summarizeArticle(
            SummarizeArticleRequest("art-01", "Tiêu đề", "a".repeat(120), "v1", "vi", "Bộ Y tế"),
        ).getOrThrow()

        assertEquals(2, transport.calls.size)
        assertEquals("art-01", res.articleId)
        assertEquals("Tóm tắt ngắn gọn.", res.summary)
    }

    @Test
    fun mapsInsufficientContentRateLimitUnauthenticatedAndFakeMode() = runTest {
        val req = SummarizeArticleRequest("art-01", "T", "x".repeat(90), "v1", "vi", "BYT")

        val e422 = client(
            transport = FakeTransport(
                ArrayDeque(
                    listOf(
                        BackendHttpResponse(
                            422,
                            """{"ok":false,"error":"INSUFFICIENT_CONTENT","contractError":"InvalidInput","message":"short"}""",
                        ),
                    ),
                ),
            ),
        ).summarizeArticle(req).exceptionOrNull()
        assertTrue(e422 is InsufficientArticleContentException)

        val e429 = client(
            transport = FakeTransport(
                ArrayDeque(
                    listOf(
                        BackendHttpResponse(
                            429,
                            """{"ok":false,"error":"RATE_LIMITED","contractError":"RateLimited","message":"busy"}""",
                        ),
                    ),
                ),
            ),
        ).summarizeArticle(req).exceptionOrNull()
        assertTrue(e429 is ContractError.Busy)

        val e401 = client(
            token = null,
            transport = FakeTransport(ArrayDeque()),
        ).summarizeArticle(req).exceptionOrNull()
        assertTrue(e401 is ContractError.Unauthenticated)

        val fakeMode = client(
            mode = DataSourceMode.FAKE,
            transport = FakeTransport(ArrayDeque()),
        ).summarizeArticle(req).exceptionOrNull()
        assertTrue(fakeMode is ContractError.NotFound)
    }

    @Test
    fun treatsJsonNullStringFieldsAsEmptyInsteadOfLiteralNull() = runTest {
        val summarizeTransport = FakeTransport(
            ArrayDeque(
                listOf(
                    BackendHttpResponse(
                        200,
                        """
                            {
                              "ok": true,
                              "articleId": "art-01",
                              "version": "v1",
                              "contentHash": null,
                              "summary": "Tóm tắt sạch.",
                              "isAiGenerated": true,
                              "cached": false,
                              "model": "gemini-2.5-flash",
                              "generatedAtUtc": null
                            }
                        """.trimIndent(),
                    ),
                ),
            ),
        )
        val sum = client(transport = summarizeTransport).summarizeArticle(
            SummarizeArticleRequest("art-01", "Tiêu đề", "b".repeat(100), "v1", "vi", "Bộ Y tế"),
        ).getOrThrow()
        assertEquals("", sum.contentHash)
        assertEquals("", sum.generatedAtUtc)

        val assistantTransport = FakeTransport(
            ArrayDeque(
                listOf(
                    BackendHttpResponse(
                        200,
                        """
                            {
                              "ok": true,
                              "messageId": "msg-null-1",
                              "profileId": "p1",
                              "replyText": "Gợi ý lịch thuốc.",
                              "safetyFiltered": false,
                              "model": "gemini-2.5-flash",
                              "generatedAtUtc": null,
                              "actionProposal": {
                                "actionId": "act-1",
                                "requestId": "req-1",
                                "profileId": "p1",
                                "targetId": "p1",
                                "kind": "VIEW_TODAY_SCHEDULE",
                                "title": "Xem lịch",
                                "summary": "Hôm nay",
                                "detail": null,
                                "targetScreen": "S13",
                                "items": [{"title": "08:00", "subtitle": null, "trailing": null}],
                                "requiresConfirmation": true,
                                "expiresAtEpochMillis": 1800000600000
                              }
                            }
                        """.trimIndent(),
                    ),
                ),
            ),
        )
        val ask = client(transport = assistantTransport).requestAssistant(
            AssistantGatewayRequest("p1", "Hôm nay có lịch gì?", "vi", true, AssistantMinimalContext()),
        ).getOrThrow()
        assertEquals("", ask.generatedAtUtc)
        assertEquals("", ask.actionProposal?.detail)
        val item = ask.actionProposal?.items?.single()
        assertEquals("", item?.subtitle)
        assertEquals("", item?.trailing)
    }
}
