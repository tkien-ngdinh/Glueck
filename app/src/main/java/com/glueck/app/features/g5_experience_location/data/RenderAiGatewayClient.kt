package com.glueck.app.features.g5_experience_location.data

import com.glueck.app.BuildConfig
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.features.g4_care_coordination.data.BackendHttpResponse
import com.glueck.app.features.g4_care_coordination.data.BackendHttpTransport
import com.glueck.app.features.g4_care_coordination.data.BackendIdTokenProvider
import com.glueck.app.features.g4_care_coordination.data.GlueckBackendConfig
import com.glueck.app.features.g5_experience_location.model.AssistantActionItem
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class AssistantMinimalContext(
    val activeMedicationCount: Int? = null,
    val upcomingDoseWindow: String? = null,
    val lowStockCount: Int? = null,
    val hasEmergencyCard: Boolean? = null,
)

data class AssistantGatewayRequest(
    val profileId: String,
    val query: String,
    val language: String,
    val consentUseProfileContext: Boolean,
    val contextSummary: AssistantMinimalContext = AssistantMinimalContext(),
)

data class AssistantProposalDto(
    val actionId: String,
    val requestId: String,
    val profileId: String,
    val targetId: String,
    val kind: String,
    val title: String,
    val summary: String,
    val detail: String,
    val targetScreen: String,
    val items: List<AssistantActionItem>,
    val requiresConfirmation: Boolean,
    val expiresAtEpochMillis: Long,
)

data class AssistantGatewayResponse(
    val messageId: String,
    val profileId: String,
    val replyText: String,
    val actionProposal: AssistantProposalDto?,
    val safetyFiltered: Boolean,
    val model: String,
    val generatedAtUtc: String,
)

data class SummarizeArticleRequest(
    val articleId: String,
    val title: String,
    val body: String,
    val version: String,
    val language: String,
    val sourceOrganization: String,
)

data class SummarizeArticleResponse(
    val articleId: String,
    val version: String,
    val contentHash: String,
    val summary: String,
    val isAiGenerated: Boolean,
    val cached: Boolean,
    val model: String,
    val generatedAtUtc: String,
)

class InsufficientArticleContentException(message: String) : Exception(message)

interface AiGatewayClient {
    suspend fun requestAssistant(request: AssistantGatewayRequest): Result<AssistantGatewayResponse>
    suspend fun summarizeArticle(request: SummarizeArticleRequest): Result<SummarizeArticleResponse>
}

object NoOpAiGatewayClient : AiGatewayClient {
    override suspend fun requestAssistant(
        request: AssistantGatewayRequest,
    ): Result<AssistantGatewayResponse> =
        Result.failure(ContractError.NotFound("AI gateway is not configured in this mode"))

    override suspend fun summarizeArticle(
        request: SummarizeArticleRequest,
    ): Result<SummarizeArticleResponse> =
        Result.failure(ContractError.NotFound("AI gateway is not configured in this mode"))
}

/**
 * Zero-Blaze HTTP client calling Glueck's Render Gemini AI Gateway (`POST /ai/assistant` &
 * `POST /ai/summarize`). Authenticates exclusively via Firebase ID token; never embeds any
 * Gemini API key in the APK and never logs prompts, article bodies, or bearer tokens.
 */
@Singleton
class RenderAiGatewayClient internal constructor(
    private val mode: DataSourceMode,
    private val tokenProvider: BackendIdTokenProvider,
    private val transport: BackendHttpTransport,
    private val configuredBaseUrl: () -> String,
    private val emulatorHost: () -> String,
    private val retryDelayMs: Long,
) : AiGatewayClient {

    @Inject
    constructor(
        mode: DataSourceMode,
        tokenProvider: BackendIdTokenProvider,
        transport: BackendHttpTransport,
    ) : this(
        mode = mode,
        tokenProvider = tokenProvider,
        transport = transport,
        configuredBaseUrl = { BuildConfig.GLUECK_BACKEND_BASE_URL },
        emulatorHost = { BuildConfig.FIREBASE_EMULATOR_HOST },
        retryDelayMs = DEFAULT_RETRY_DELAY_MS,
    )

    override suspend fun requestAssistant(
        request: AssistantGatewayRequest,
    ): Result<AssistantGatewayResponse> {
        val contextJson = JSONObject().apply {
            request.contextSummary.activeMedicationCount?.let { put("activeMedicationCount", it) }
            request.contextSummary.upcomingDoseWindow?.takeIf { it.isNotBlank() }?.let {
                put("upcomingDoseWindow", it.trim().take(40))
            }
            request.contextSummary.lowStockCount?.let { put("lowStockCount", it) }
            request.contextSummary.hasEmergencyCard?.let { put("hasEmergencyCard", it) }
        }
        val payload = JSONObject().apply {
            put("profileId", request.profileId.trim())
            put("query", request.query.trim())
            put("language", if (request.language == "en") "en" else "vi")
            put("consentUseProfileContext", request.consentUseProfileContext)
            put("contextSummary", contextJson)
        }
        return postJson("/ai/assistant", payload) { json ->
            parseAssistantResponse(json)
        }
    }

    override suspend fun summarizeArticle(
        request: SummarizeArticleRequest,
    ): Result<SummarizeArticleResponse> {
        val payload = JSONObject().apply {
            put("articleId", request.articleId.trim())
            put("title", request.title.trim())
            put("body", request.body.trim())
            put("version", request.version.trim().ifEmpty { "v1" })
            put("language", if (request.language == "en") "en" else "vi")
            put("sourceOrganization", request.sourceOrganization.trim())
        }
        return postJson("/ai/summarize", payload) { json ->
            parseSummarizeResponse(json)
        }
    }

    private suspend fun <T> postJson(
        path: String,
        payload: JSONObject,
        parser: (JSONObject) -> T,
    ): Result<T> {
        val baseUrl = try {
            GlueckBackendConfig.resolveBaseUrl(
                mode = mode,
                configuredBaseUrl = configuredBaseUrl(),
                emulatorHost = emulatorHost(),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: ContractError) {
            return Result.failure(e)
        } ?: return Result.failure(ContractError.NotFound("No backend configured in FAKE mode"))

        val token = tokenProvider.getIdToken()?.takeIf { it.isNotBlank() }
            ?: return Result.failure(ContractError.Unauthenticated("Missing Firebase ID token"))

        val response = try {
            withColdStartRetry {
                transport.postJson(
                    url = "$baseUrl$path",
                    jsonBody = payload.toString(),
                    headers = mapOf("Authorization" to "Bearer $token"),
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            return Result.failure(ContractError.Network(e.message ?: "AI gateway request failed"))
        } catch (e: Throwable) {
            return Result.failure(ContractError.Retryable(e.message ?: "AI gateway error"))
        }

        val json = parseJsonOrNull(response.body)
        if (response.statusCode in 200..299 && json != null && json.optBoolean("ok", true)) {
            return try {
                Result.success(parser(json))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(ContractError.Retryable(e.message ?: "Invalid AI gateway payload"))
            }
        }
        return Result.failure(mapFailure(response.statusCode, json))
    }

    private suspend fun withColdStartRetry(
        request: suspend () -> BackendHttpResponse,
    ): BackendHttpResponse {
        var attempt = 0
        while (true) {
            val response = try {
                request()
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                if (attempt >= MAX_COLD_START_RETRIES) throw e
                attempt++
                if (retryDelayMs > 0L) delay(retryDelayMs)
                continue
            }
            if (response.statusCode !in TRANSIENT_STATUS_CODES || attempt >= MAX_COLD_START_RETRIES) {
                return response
            }
            attempt++
            if (retryDelayMs > 0L) delay(retryDelayMs)
        }
    }

    private fun mapFailure(statusCode: Int, json: JSONObject?): Throwable {
        val errorCode = json?.optNonNullString("error").orEmpty()
        val contractError = json?.optNonNullString("contractError").orEmpty()
        val message = json?.optNonNullString("message").orEmpty()
            .ifBlank { "AI gateway error (HTTP $statusCode)" }

        if (statusCode == 422 && errorCode == "INSUFFICIENT_CONTENT") {
            return InsufficientArticleContentException(message)
        }
        return when (contractError) {
            "Unauthenticated" -> ContractError.Unauthenticated(message)
            "Forbidden" -> ContractError.Forbidden(message)
            "RateLimited" -> ContractError.Busy(message)
            "Timeout" -> ContractError.Network(message)
            "Retryable" -> ContractError.Retryable(message)
            "InvalidInput" -> ContractError.Retryable(message)
            else -> when (statusCode) {
                401 -> ContractError.Unauthenticated(message)
                403 -> ContractError.Forbidden(message)
                404 -> ContractError.NotFound(message)
                429 -> ContractError.Busy(message)
                in TRANSIENT_STATUS_CODES -> ContractError.Network(message)
                else -> ContractError.Retryable(message)
            }
        }
    }

    private fun parseAssistantResponse(json: JSONObject): AssistantGatewayResponse {
        val proposalObj = json.optJSONObject("actionProposal")
        val proposal = proposalObj?.let(::parseProposal)
        return AssistantGatewayResponse(
            messageId = json.optNonNullString("messageId").ifBlank { throw JSONException("Missing messageId") },
            profileId = json.optNonNullString("profileId").ifBlank { throw JSONException("Missing profileId") },
            replyText = json.optNonNullString("replyText").ifBlank { throw JSONException("Missing replyText") },
            actionProposal = proposal,
            safetyFiltered = json.optBoolean("safetyFiltered", false),
            model = json.optNonNullString("model", "gemini"),
            generatedAtUtc = json.optNonNullString("generatedAtUtc", ""),
        )
    }

    private fun parseProposal(obj: JSONObject): AssistantProposalDto {
        val itemsArray: JSONArray? = obj.optJSONArray("items")
        val items = buildList {
            if (itemsArray != null) {
                for (i in 0 until itemsArray.length()) {
                    val itemObj = itemsArray.optJSONObject(i) ?: continue
                    val title = itemObj.optNonNullString("title")
                    if (title.isEmpty()) continue
                    add(
                        AssistantActionItem(
                            title = title,
                            subtitle = itemObj.optNonNullString("subtitle"),
                            trailing = itemObj.optNonNullString("trailing"),
                        ),
                    )
                }
            }
        }
        return AssistantProposalDto(
            actionId = obj.optNonNullString("actionId"),
            requestId = obj.optNonNullString("requestId"),
            profileId = obj.optNonNullString("profileId"),
            targetId = obj.optNonNullString("targetId"),
            kind = obj.optNonNullString("kind"),
            title = obj.optNonNullString("title"),
            summary = obj.optNonNullString("summary"),
            detail = obj.optNonNullString("detail"),
            targetScreen = obj.optNonNullString("targetScreen"),
            items = items,
            requiresConfirmation = obj.optBoolean("requiresConfirmation", false),
            expiresAtEpochMillis = obj.optLong("expiresAtEpochMillis", 0L),
        )
    }

    private fun parseSummarizeResponse(json: JSONObject): SummarizeArticleResponse =
        SummarizeArticleResponse(
            articleId = json.optNonNullString("articleId").ifBlank {
                throw JSONException("Missing articleId")
            },
            version = json.optNonNullString("version").ifBlank { "v1" },
            contentHash = json.optNonNullString("contentHash"),
            summary = json.optNonNullString("summary").ifBlank {
                throw JSONException("Missing summary")
            },
            isAiGenerated = json.optBoolean("isAiGenerated", true),
            cached = json.optBoolean("cached", false),
            model = json.optNonNullString("model", "gemini"),
            generatedAtUtc = json.optNonNullString("generatedAtUtc", ""),
        )

    private fun JSONObject.optNonNullString(key: String, fallback: String = ""): String =
        if (isNull(key)) fallback else optString(key, fallback).trim()

    private fun parseJsonOrNull(body: String): JSONObject? = try {
        JSONObject(body)
    } catch (_: JSONException) {
        null
    }

    private companion object {
        const val MAX_COLD_START_RETRIES = 2
        const val DEFAULT_RETRY_DELAY_MS = 1_200L
        val TRANSIENT_STATUS_CODES = setOf(502, 503, 504)
    }
}
