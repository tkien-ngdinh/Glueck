package com.glueck.app.features.g3_tracking_chat.data

import com.glueck.app.BuildConfig
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.features.g4_care_coordination.data.BackendHttpTransport
import com.glueck.app.features.g4_care_coordination.data.BackendIdTokenProvider
import com.glueck.app.features.g4_care_coordination.data.GlueckBackendConfig
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * HTTP client for C25 server-authoritative chat routes (`/chat/channels/...`, `/chat/messages/publish`).
 * Mirrors G1 `CallBackendApi` using shared `GlueckBackendConfig`, `BackendHttpTransport`, and Bearer ID token.
 */
@Singleton
internal class ChatBackendApi @Inject constructor(
    private val mode: DataSourceMode,
    private val tokens: BackendIdTokenProvider,
    private val transport: BackendHttpTransport,
) {
    suspend fun post(path: String, body: Map<String, Any?>): JSONObject {
        val baseUrl = GlueckBackendConfig.resolveBaseUrl(
            mode = mode,
            configuredBaseUrl = BuildConfig.GLUECK_BACKEND_BASE_URL,
            emulatorHost = BuildConfig.FIREBASE_EMULATOR_HOST,
        ) ?: throw ContractError.NotFound("No chat backend in FAKE mode")
        val idToken = tokens.getIdToken() ?: throw ContractError.Unauthenticated("Sign in before using chat")
        val response = try {
            transport.postJson(
                url = "$baseUrl$path",
                jsonBody = toJson(body).toString(),
                headers = mapOf("Authorization" to "Bearer $idToken"),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: ContractError) {
            throw e
        } catch (e: IOException) {
            throw ContractError.Network(e.message ?: "Chat request failed")
        }
        val json = try {
            JSONObject(response.body)
        } catch (_: JSONException) {
            null
        }
        if (response.statusCode in 200..299 && json?.optBoolean("ok", false) == true) {
            return json
        }
        val errorCode = json?.optString("error").orEmpty()
        val contractError = json?.optString("contractError").orEmpty()
        val message = json?.optString("message").orEmpty().ifBlank { "Chat request failed (${response.statusCode})" }
        throw when {
            errorCode == "RECIPIENT_MISSING_SCOPE" -> ChatRecipientMissingScopeException(message)
            response.statusCode == 401 || contractError == "Unauthenticated" -> ContractError.Unauthenticated(message)
            response.statusCode == 403 || contractError == "Forbidden" -> ContractError.Forbidden(message)
            contractError == "Expired" -> ContractError.Expired(message)
            response.statusCode == 404 || contractError == "NotFound" -> ContractError.NotFound(message)
            response.statusCode == 409 || contractError == "Conflict" -> ContractError.Conflict(message = message)
            response.statusCode in 500..599 || contractError == "Retryable" -> ContractError.Retryable(message)
            else -> ContractError.Conflict(message = message)
        }
    }

    private fun toJson(value: Any?): Any = when (value) {
        null -> JSONObject.NULL
        is Map<*, *> -> JSONObject().apply {
            value.forEach { (k, v) -> if (k is String) put(k, toJson(v)) }
        }
        is Iterable<*> -> JSONArray().apply { value.forEach { put(toJson(it)) } }
        is Boolean, is Number, is String -> value
        else -> value.toString()
    }
}

internal class ChatRecipientMissingScopeException(message: String) : Exception(message)
