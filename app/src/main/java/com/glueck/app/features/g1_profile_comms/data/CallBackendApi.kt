package com.glueck.app.features.g1_profile_comms.data

import com.glueck.app.BuildConfig
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.features.g4_care_coordination.data.BackendHttpResponse
import com.glueck.app.features.g4_care_coordination.data.BackendHttpTransport
import com.glueck.app.features.g4_care_coordination.data.BackendIdTokenProvider
import com.glueck.app.features.g4_care_coordination.data.GlueckBackendConfig
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * C11, C18 and C01 bytes over HTTP (#112, #130): `POST /calls/...`, `/help/...` and `/storage/...` on the Render server, authenticated with the
 * signed-in user's Firebase ID token. In EMULATOR mode [GlueckBackendConfig] points at the local
 * standalone server instead of Render, so an emulator token never reaches production.
 *
 * Replies are `{ ok: true, ... }` or `{ ok: false, contractError, message }`; the latter is turned
 * back into the [ContractError] the server meant, exactly as the callable version did.
 */
@Singleton
class CallBackendApi internal constructor(
    private val mode: DataSourceMode,
    private val tokens: BackendIdTokenProvider,
    private val transport: BackendHttpTransport,
    private val configuredBaseUrl: () -> String,
    private val emulatorHost: () -> String,
    private val retryDelayMs: Long,
) {
    @Inject
    constructor(mode: DataSourceMode, tokens: BackendIdTokenProvider, transport: BackendHttpTransport) : this(
        mode, tokens, transport,
        configuredBaseUrl = { BuildConfig.GLUECK_BACKEND_BASE_URL },
        emulatorHost = { BuildConfig.FIREBASE_EMULATOR_HOST },
        retryDelayMs = RETRY_DELAY_MS,
    )

    /** Sends [body] to [path] (e.g. `/calls/start`) and returns the reply object of a successful call. */
    suspend fun post(path: String, body: Map<String, Any?>): Map<String, Any?> {
        val reply = exchange(path, body)
        return reply.data ?: throw failure(reply)
    }

    /**
     * Like [post], but a refusal is returned with its server error code instead of thrown. A 502/503/504
     * that carries one of [finalErrors] comes from the route itself, not from a sleeping server, and is
     * not sent again.
     */
    internal suspend fun exchange(path: String, body: Map<String, Any?>, finalErrors: Set<String> = emptySet()): Reply {
        val baseUrl = GlueckBackendConfig.resolveBaseUrl(mode, configuredBaseUrl(), emulatorHost())
            ?: throw ContractError.NotFound("No backend in FAKE mode")
        val idToken = tokens.getIdToken() ?: throw ContractError.Unauthenticated("Sign in before calling the server")
        val payload = toJson(body).toString()
        val response = try {
            withColdStartRetry(finalErrors) {
                transport.postJson("$baseUrl$path", payload, mapOf("Authorization" to "Bearer $idToken"))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ContractError) {
            throw e
        } catch (e: IOException) {
            throw ContractError.Network(e.message ?: "Server request failed")
        }
        val json = parse(response.body)
        val ok = response.statusCode in 200..299 && json?.optBoolean("ok", false) == true
        return Reply(response.statusCode, json?.let(::toMap).orEmpty(), ok)
    }

    /** One answer of the server. [data] is the reply object of a successful call, null for a refusal. */
    internal class Reply(val status: Int, private val fields: Map<String, Any?>, ok: Boolean) {
        val data: Map<String, Any?>? = fields.takeIf { ok }

        /** The route's own code, e.g. `OBJECT_ID_CONFLICT`. */
        val errorCode: String? get() = fields["error"] as? String
        val contractError: String? get() = fields["contractError"] as? String
        val message: String? get() = fields["message"] as? String
    }

    /** Render Free Tier sleeps; its first answers after a wake-up are 502/503/504. */
    private suspend fun withColdStartRetry(
        finalErrors: Set<String>,
        request: suspend () -> BackendHttpResponse,
    ): BackendHttpResponse {
        var attempt = 0
        while (true) {
            val response = try {
                request()
            } catch (e: IOException) {
                if (attempt >= MAX_RETRIES) throw e
                attempt++
                if (retryDelayMs > 0) delay(retryDelayMs)
                continue
            }
            if (response.statusCode !in TRANSIENT_CODES || attempt >= MAX_RETRIES) return response
            if (finalErrors.isNotEmpty() && parse(response.body)?.optString("error") in finalErrors) return response
            attempt++
            if (retryDelayMs > 0) delay(retryDelayMs)
        }
    }

    internal fun failure(reply: Reply): ContractError {
        val status = reply.status
        val message = reply.message.orEmpty().ifBlank { "Server request failed (HTTP $status)" }
        return when (reply.contractError) {
            "Unauthenticated" -> ContractError.Unauthenticated(message)
            "Forbidden" -> ContractError.Forbidden(message)
            "Expired" -> ContractError.Expired(message)
            "Conflict" -> ContractError.Conflict(message = message)
            "Busy" -> ContractError.Busy(message)
            "NotFound" -> ContractError.NotFound(message)
            "Retryable" -> ContractError.Retryable(message)
            else -> when (status) {
                401 -> ContractError.Unauthenticated(message)
                403 -> ContractError.Forbidden(message)
                404 -> ContractError.NotFound(message)
                409 -> ContractError.Conflict(message = message)
                412 -> ContractError.Expired(message)
                429 -> ContractError.Busy(message)
                in TRANSIENT_CODES -> ContractError.Network(message)
                else -> ContractError.Retryable(message)
            }
        }
    }

    private fun parse(text: String): JSONObject? = try {
        JSONObject(text)
    } catch (_: JSONException) {
        null
    }

    private fun toJson(map: Map<String, Any?>): JSONObject = JSONObject().also { json ->
        map.forEach { (key, value) ->
            when (value) {
                null -> Unit
                // Android's JSONObject would write a collection as its toString().
                is Collection<*> -> json.put(key, JSONArray(value.toList()))
                is Map<*, *> -> json.put(key, toJson(value.entries.associate { it.key.toString() to it.value }))
                else -> json.put(key, value)
            }
        }
    }

    private fun toMap(json: JSONObject): Map<String, Any?> =
        json.keys().asSequence().associateWith { fromJson(json.get(it)) }

    private fun fromJson(value: Any?): Any? = when (value) {
        is JSONObject -> toMap(value)
        is JSONArray -> List(value.length()) { fromJson(value.get(it)) }
        JSONObject.NULL -> null
        else -> value
    }

    internal companion object {
        const val MAX_RETRIES = 2
        const val RETRY_DELAY_MS = 3_000L
        val TRANSIENT_CODES = setOf(502, 503, 504)
    }
}
