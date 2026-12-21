package com.glueck.app.features.g4_care_coordination.data

import android.util.Log
import com.glueck.app.BuildConfig
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.PushEventPayload
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.core.notification.PushPayloadSanitizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Resolves the Glueck standalone backend base URL (Render Free Tier in [DataSourceMode.FIREBASE]
 * with automatic local/Emulator fallback in [DataSourceMode.EMULATOR]).
 */
object GlueckBackendConfig {
    const val DEFAULT_RENDER_BACKEND_URL = "https://glueck.onrender.com"
    const val DEFAULT_LOCAL_STANDALONE_PORT = 8081

    /**
     * Resolves and validates the backend base URL for [mode].
     *
     * - [DataSourceMode.FIREBASE]: uses [configuredBaseUrl] (defaulting to [DEFAULT_RENDER_BACKEND_URL])
     *   and strictly enforces HTTPS.
     * - [DataSourceMode.EMULATOR]: falls back to `http://<emulatorHost>:8081` when [configuredBaseUrl]
     *   is blank or still points to [DEFAULT_RENDER_BACKEND_URL], preventing emulator tokens from
     *   being sent to the production Render server.
     * - [DataSourceMode.FAKE]: returns null (no outbound HTTP in FAKE mode).
     *
     * @param mode Active [DataSourceMode].
     * @param configuredBaseUrl Value from `BuildConfig.GLUECK_BACKEND_BASE_URL`.
     * @param emulatorHost Value from `BuildConfig.FIREBASE_EMULATOR_HOST`.
     * @return Normalized base URL without trailing slash, or null in FAKE mode.
     * @throws ContractError.Forbidden if [mode] is FIREBASE and URL is not HTTPS.
     */
    fun resolveBaseUrl(
        mode: DataSourceMode,
        configuredBaseUrl: String = BuildConfig.GLUECK_BACKEND_BASE_URL,
        emulatorHost: String = BuildConfig.FIREBASE_EMULATOR_HOST,
    ): String? {
        val trimmed = configuredBaseUrl.trim().trimEnd('/')
        return when (mode) {
            DataSourceMode.FAKE -> null
            DataSourceMode.EMULATOR -> {
                if (trimmed.isNotEmpty() && !trimmed.equals(DEFAULT_RENDER_BACKEND_URL, ignoreCase = true)) {
                    trimmed
                } else {
                    val host = emulatorHost.trim().ifBlank { "10.0.2.2" }
                    "http://$host:$DEFAULT_LOCAL_STANDALONE_PORT"
                }
            }
            DataSourceMode.FIREBASE -> {
                val resolved = trimmed.ifEmpty { DEFAULT_RENDER_BACKEND_URL }
                if (!resolved.startsWith("https://", ignoreCase = true)) {
                    throw ContractError.Forbidden(
                        "GLUECK_BACKEND_BASE_URL must use HTTPS in FIREBASE mode",
                    )
                }
                resolved
            }
        }
    }
}

/**
 * Provides the signed-in user's Firebase Auth ID token for authenticating against Glueck's Render backend.
 */
fun interface BackendIdTokenProvider {
    /**
     * Fetches the current Firebase Auth Bearer ID token, or returns null when signed out.
     *
     * @return Raw Firebase ID token string, or null if unavailable.
     */
    suspend fun getIdToken(): String?
}

@Singleton
class FirebaseBackendIdTokenProvider @Inject constructor(
    private val clients: G4FirebaseClients,
) : BackendIdTokenProvider {
    override suspend fun getIdToken(): String? = try {
        clients.firebaseAuth.currentUser?.getIdToken(false)?.await()?.token?.takeIf { it.isNotBlank() }
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        null
    }
}

/**
 * Raw HTTP response model returned by [BackendHttpTransport].
 */
data class BackendHttpResponse(
    val statusCode: Int,
    val body: String,
)

/**
 * Minimal HTTP transport abstraction for Glueck standalone backend calls so tests run offline.
 */
interface BackendHttpTransport {
    /** Executes an HTTP GET request to [url]. */
    suspend fun get(url: String, headers: Map<String, String> = emptyMap()): BackendHttpResponse

    /** Executes an HTTP POST request with a JSON [jsonBody] to [url]. */
    suspend fun postJson(
        url: String,
        jsonBody: String,
        headers: Map<String, String> = emptyMap(),
    ): BackendHttpResponse
}

@Singleton
class UrlConnectionBackendHttpTransport @Inject constructor() : BackendHttpTransport {

    override suspend fun get(url: String, headers: Map<String, String>): BackendHttpResponse =
        withContext(Dispatchers.IO) {
            execute(method = "GET", url = url, jsonBody = null, headers = headers)
        }

    override suspend fun postJson(
        url: String,
        jsonBody: String,
        headers: Map<String, String>,
    ): BackendHttpResponse = withContext(Dispatchers.IO) {
        execute(method = "POST", url = url, jsonBody = jsonBody, headers = headers)
    }

    private fun execute(
        method: String,
        url: String,
        jsonBody: String?,
        headers: Map<String, String>,
    ): BackendHttpResponse {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            doInput = true
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
            if (jsonBody != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        return try {
            if (jsonBody != null) {
                conn.outputStream.use { out ->
                    out.write(jsonBody.toByteArray(Charsets.UTF_8))
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            BackendHttpResponse(statusCode = code, body = body)
        } finally {
            conn.disconnect()
        }
    }

    internal companion object {
        // Sized to tolerate Render Free Tier cold-start wakeups (14-35s) cleanly.
        const val CONNECT_TIMEOUT_MS = 20_000
        const val READ_TIMEOUT_MS = 45_000
    }
}

/**
 * Parsed outcome of `GET /healthz`.
 */
data class BackendHealthResult(
    val ok: Boolean,
    val statusCode: Int,
    val rawBody: String,
)

/**
 * Parsed outcome of `POST /dispatchPushEvent`.
 */
data class RemotePushDispatchResult(
    val eventId: String,
    val fcmSentCount: Int,
    val deniedCount: Int,
    val deduplicatedCount: Int,
    val rawBody: String,
)

/**
 * Authenticated Android HTTP client calling Glueck's zero-Blaze Render backend (`GET /healthz`
 * and `POST /dispatchPushEvent` with `Authorization: Bearer <Firebase ID Token>`).
 *
 * Includes cold-start tolerant timeouts (20s connect / 45s read) and a bounded retry on transient
 * 502/503/504 or socket timeout errors. Enforces Zero-PHI/PII sanitization via [PushPayloadSanitizer].
 */
@Singleton
class GlueckBackendPushDispatcher internal constructor(
    private val mode: DataSourceMode,
    private val tokenProvider: BackendIdTokenProvider,
    private val httpTransport: BackendHttpTransport,
    private val configuredBaseUrlProvider: () -> String,
    private val emulatorHostProvider: () -> String,
    private val maxRetryAttempts: Int = DEFAULT_MAX_RETRY_ATTEMPTS,
    private val retryDelayMs: Long = DEFAULT_RETRY_DELAY_MS,
) {

    @Inject
    constructor(
        mode: DataSourceMode,
        tokenProvider: BackendIdTokenProvider,
        httpTransport: BackendHttpTransport,
    ) : this(
        mode = mode,
        tokenProvider = tokenProvider,
        httpTransport = httpTransport,
        configuredBaseUrlProvider = { BuildConfig.GLUECK_BACKEND_BASE_URL },
        emulatorHostProvider = { BuildConfig.FIREBASE_EMULATOR_HOST },
    )

    /**
     * Probes `GET /healthz` on the resolved backend URL (Render in FIREBASE mode or local in EMULATOR).
     *
     * @return [Result.success] with [BackendHealthResult] on HTTP 200, or [Result.failure] with [ContractError].
     */
    suspend fun checkHealth(): Result<BackendHealthResult> = runBackendOp {
        val baseUrl = GlueckBackendConfig.resolveBaseUrl(
            mode = mode,
            configuredBaseUrl = configuredBaseUrlProvider(),
            emulatorHost = emulatorHostProvider(),
        ) ?: return@runBackendOp BackendHealthResult(
            ok = true,
            statusCode = 200,
            rawBody = "{\"ok\":true,\"mode\":\"fake\"}",
        )

        val response = executeWithColdStartRetry { httpTransport.get("$baseUrl/healthz") }
        if (response.statusCode != 200) {
            throw mapHttpFailure(response.statusCode, response.body)
        }
        val ok = response.body.contains("\"ok\":true") || response.body.contains("\"ok\": true")
        safeLogInfo("healthz status=${response.statusCode} ok=$ok")
        BackendHealthResult(ok = ok, statusCode = response.statusCode, rawBody = response.body)
    }

    /**
     * Dispatches a strictly sanitized, data-only T02b push event to `POST /dispatchPushEvent`
     * authenticated with the current user's Firebase Auth Bearer ID token.
     *
     * @param recipientAccountIds Target account UIDs (1..20 opaque IDs).
     * @param payload Sanitized [PushEventPayload] validated against Zero-PHI/PII allowlist.
     * @return [Result.success] with [RemotePushDispatchResult], or [Result.failure] with [ContractError].
     */
    suspend fun dispatchPushEvent(
        recipientAccountIds: List<String>,
        payload: PushEventPayload,
    ): Result<RemotePushDispatchResult> = runBackendOp {
        if (recipientAccountIds.isEmpty() || recipientAccountIds.size > 20) {
            throw ContractError.Forbidden("recipientAccountIds must contain between 1 and 20 IDs")
        }
        if (recipientAccountIds.any { !OPAQUE_ID_REGEX.matches(it) || it.contains("..") }) {
            throw ContractError.Forbidden("Invalid recipientAccountId format")
        }
        PushPayloadSanitizer.validatePayload(payload).getOrElse { throw it }

        val baseUrl = GlueckBackendConfig.resolveBaseUrl(
            mode = mode,
            configuredBaseUrl = configuredBaseUrlProvider(),
            emulatorHost = emulatorHostProvider(),
        ) ?: return@runBackendOp RemotePushDispatchResult(
            eventId = payload.eventId,
            fcmSentCount = recipientAccountIds.size,
            deniedCount = 0,
            deduplicatedCount = 0,
            rawBody = "{\"ok\":true,\"mode\":\"fake\"}",
        )

        val idToken = tokenProvider.getIdToken()
            ?: throw ContractError.Unauthenticated("Firebase Auth ID token is required to call Render backend")

        val jsonBody = buildDispatchRequestJson(recipientAccountIds, payload)
        val response = executeWithColdStartRetry {
            httpTransport.postJson(
                url = "$baseUrl/dispatchPushEvent",
                jsonBody = jsonBody,
                headers = mapOf("Authorization" to "Bearer $idToken"),
            )
        }
        if (response.statusCode !in 200..299) {
            safeLogWarn("dispatchPushEvent failed eventType=${payload.type.name} status=${response.statusCode}")
            throw mapHttpFailure(response.statusCode, response.body)
        }
        val sentCount = extractJsonInt(response.body, "fcmSentCount")
        val deniedCount = extractJsonInt(response.body, "deniedCount")
        val dedupCount = extractJsonInt(response.body, "deduplicatedCount")
        safeLogInfo(
            "dispatchPushEvent ok mode=${mode.name} eventType=${payload.type.name} " +
                "eventId=${payload.eventId} status=${response.statusCode} sent=$sentCount denied=$deniedCount",
        )
        RemotePushDispatchResult(
            eventId = payload.eventId,
            fcmSentCount = sentCount,
            deniedCount = deniedCount,
            deduplicatedCount = dedupCount,
            rawBody = response.body,
        )
    }

    private suspend fun executeWithColdStartRetry(
        request: suspend () -> BackendHttpResponse,
    ): BackendHttpResponse {
        var attempt = 0
        while (true) {
            try {
                val res = request()
                if (res.statusCode in TRANSIENT_RETRY_CODES && attempt < maxRetryAttempts) {
                    attempt += 1
                    if (retryDelayMs > 0L) delay(retryDelayMs)
                    continue
                }
                return res
            } catch (timeout: SocketTimeoutException) {
                if (attempt < maxRetryAttempts) {
                    attempt += 1
                    if (retryDelayMs > 0L) delay(retryDelayMs)
                    continue
                }
                throw timeout
            }
        }
    }

    internal fun buildDispatchRequestJson(
        recipientAccountIds: List<String>,
        payload: PushEventPayload,
    ): String {
        val recipientsJson = recipientAccountIds.joinToString(
            prefix = "[",
            postfix = "]",
            separator = ",",
        ) { quoteJson(it) }

        val fields = mutableListOf(
            "\"recipientAccountIds\":$recipientsJson",
            "\"eventId\":${quoteJson(payload.eventId)}",
            "\"eventType\":${quoteJson(payload.type.name)}",
            "\"targetRouteId\":${quoteJson(payload.targetRouteId)}",
            "\"genericTitleKey\":${quoteJson(payload.genericTitleKey.wireValue)}",
            "\"occurredAtEpochMillis\":${payload.occurredAtEpochMillis}",
        )
        payload.profileId?.let { fields += "\"profileId\":${quoteJson(it)}" }
        payload.engagementId?.let { fields += "\"engagementId\":${quoteJson(it)}" }
        payload.senderAccountId?.let { fields += "\"senderAccountId\":${quoteJson(it)}" }
        return fields.joinToString(prefix = "{", postfix = "}", separator = ",")
    }

    private inline fun <T> runBackendOp(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (error: CancellationException) {
        throw error
    } catch (error: ContractError) {
        Result.failure(error)
    } catch (error: IOException) {
        Result.failure(ContractError.Network(error.message ?: "Backend HTTP network error"))
    } catch (error: Exception) {
        Result.failure(ContractError.Network(error.message ?: "Unexpected backend HTTP error"))
    }

    private fun mapHttpFailure(statusCode: Int, body: String): ContractError = when (statusCode) {
        401 -> ContractError.Unauthenticated("Backend rejected Firebase ID token (HTTP 401)")
        403 -> ContractError.Forbidden("Backend C02 policy denied push dispatch (HTTP 403)")
        400, 413 -> ContractError.Forbidden("Backend rejected invalid push payload (HTTP $statusCode)")
        404 -> ContractError.NotFound("Backend endpoint not found (HTTP 404)")
        429, 502, 503, 504 -> ContractError.Retryable("Backend temporarily unavailable (HTTP $statusCode)")
        else -> ContractError.Network("Backend HTTP error $statusCode (${body.take(80)})")
    }

    private fun quoteJson(value: String): String {
        val sb = StringBuilder(value.length + 2)
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) {
                    sb.append(String.format("\\u%04x", ch.code))
                } else {
                    sb.append(ch)
                }
            }
        }
        sb.append('"')
        return sb.toString()
    }

    private fun extractJsonInt(json: String, field: String): Int {
        val match = Regex("\"$field\"\\s*:\\s*(\\d+)").find(json)
        return match?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
    }

    private fun safeLogInfo(msg: String) {
        runCatching { Log.i(LOG_TAG, msg) }
    }

    private fun safeLogWarn(msg: String) {
        runCatching { Log.w(LOG_TAG, msg) }
    }

    private companion object {
        const val LOG_TAG = "GlueckPushClient"
        const val DEFAULT_MAX_RETRY_ATTEMPTS = 1
        const val DEFAULT_RETRY_DELAY_MS = 1_500L
        val TRANSIENT_RETRY_CODES = setOf(502, 503, 504)
        val OPAQUE_ID_REGEX = Regex("^[A-Za-z0-9._:-]{1,128}$")
    }
}
