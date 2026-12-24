package com.glueck.app.features.g4_care_coordination.data

import com.glueck.app.BuildConfig
import com.glueck.app.core.contracts.ContractError
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Outcome of invoking the Render backend `POST /devices/revoke` endpoint for C22.
 */
sealed interface RemoteDeviceRevokeResult {
    /** Server revoked the device (and associated C02 grant / refresh tokens if applicable). */
    data class Revoked(
        val alreadyRevoked: Boolean,
        val grantRevoked: Boolean,
        val refreshTokensRevoked: Boolean,
    ) : RemoteDeviceRevokeResult

    /** Backend base URL is intentionally empty (e.g. local Emulator without standalone server). */
    data object NotConfigured : RemoteDeviceRevokeResult

    /** Revocation call failed with a mapped [ContractError]. */
    data class Failed(val error: ContractError) : RemoteDeviceRevokeResult
}

/**
 * Client contract for remote C22 device revocation against Glueck's standalone Render server.
 */
interface C22DeviceRevokeClient {
    /**
     * Calls `POST /devices/revoke` with the caller's Firebase Bearer ID token.
     *
     * @param householdId Household document ID owning the device.
     * @param deviceId Paired device document ID to revoke.
     * @param reason Optional localized revocation reason (max 160 chars).
     * @param revokeAuthTokens Whether to revoke Firebase Auth refresh tokens for non-owner accounts.
     * @return Structured [RemoteDeviceRevokeResult].
     */
    suspend fun revokeDevice(
        householdId: String,
        deviceId: String,
        reason: String? = null,
        revokeAuthTokens: Boolean = true,
    ): RemoteDeviceRevokeResult
}

/**
 * No-op implementation used when constructing [FirestoreG4CareRepository] in isolated tests.
 */
internal object NoOpC22DeviceRevokeClient : C22DeviceRevokeClient {
    override suspend fun revokeDevice(
        householdId: String,
        deviceId: String,
        reason: String?,
        revokeAuthTokens: Boolean,
    ): RemoteDeviceRevokeResult = RemoteDeviceRevokeResult.NotConfigured
}

/**
 * Production implementation of [C22DeviceRevokeClient] targeting `${BuildConfig.GLUECK_BACKEND_BASE_URL}/devices/revoke`
 * using `HttpURLConnection` (zero extra networking dependencies) and Firebase Auth Bearer tokens.
 */
@Singleton
class RenderC22DeviceRevokeClient internal constructor(
    private val baseUrlProvider: () -> String,
    private val idTokenProvider: suspend () -> String?,
    private val httpPost: suspend (url: String, bearerToken: String, jsonBody: String) -> Pair<Int, String>,
) : C22DeviceRevokeClient {

    @Inject
    constructor(clients: G4FirebaseClients) : this(
        baseUrlProvider = { BuildConfig.GLUECK_BACKEND_BASE_URL },
        idTokenProvider = {
            FirebaseAuth.getInstance(clients.firestore.app)
                .currentUser
                ?.getIdToken(false)
                ?.await()
                ?.token
        },
        httpPost = { url, token, body -> executePostJson(url, token, body) },
    )

    override suspend fun revokeDevice(
        householdId: String,
        deviceId: String,
        reason: String?,
        revokeAuthTokens: Boolean,
    ): RemoteDeviceRevokeResult {
        val baseUrl = baseUrlProvider().trim().trimEnd('/')
        if (baseUrl.isEmpty()) {
            return RemoteDeviceRevokeResult.NotConfigured
        }

        val token = runCatching { idTokenProvider() }.getOrNull()
        if (token.isNullOrBlank()) {
            return RemoteDeviceRevokeResult.Failed(
                ContractError.Unauthenticated("Sign in required to revoke remote device"),
            )
        }

        val payloadJson = buildRevokePayloadJson(
            householdId = householdId,
            deviceId = deviceId,
            reason = reason?.trim()?.take(160)?.takeIf { it.isNotEmpty() },
            revokeAuthTokens = revokeAuthTokens,
        )

        val (statusCode, responseBody) = try {
            httpPost("$baseUrl/devices/revoke", token, payloadJson)
        } catch (err: IOException) {
            return RemoteDeviceRevokeResult.Failed(
                ContractError.Network(err.message ?: "Failed to reach device revocation server"),
            )
        } catch (err: Exception) {
            return RemoteDeviceRevokeResult.Failed(
                ContractError.Network(err.message ?: "Unexpected device revocation error"),
            )
        }

        return when (statusCode) {
            in 200..299 -> RemoteDeviceRevokeResult.Revoked(
                alreadyRevoked = extractJsonBoolean(responseBody, "alreadyRevoked"),
                grantRevoked = extractJsonBoolean(responseBody, "grantRevoked"),
                refreshTokensRevoked = extractJsonBoolean(responseBody, "refreshTokensRevoked"),
            )
            401 -> RemoteDeviceRevokeResult.Failed(
                ContractError.Unauthenticated("Backend rejected Firebase ID token"),
            )
            403 -> RemoteDeviceRevokeResult.Failed(
                ContractError.Forbidden("Caller is not authorized to revoke this device"),
            )
            404 -> RemoteDeviceRevokeResult.Failed(
                ContractError.NotFound("Paired device not found on backend"),
            )
            else -> RemoteDeviceRevokeResult.Failed(
                ContractError.Network("Remote device revocation returned HTTP $statusCode"),
            )
        }
    }

    internal companion object {
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 15_000

        /**
         * Serializes the allowlisted `POST /devices/revoke` JSON payload without Android `org.json`
         * framework stubs so pure JVM unit tests run reliably.
         */
        fun buildRevokePayloadJson(
            householdId: String,
            deviceId: String,
            reason: String?,
            revokeAuthTokens: Boolean,
        ): String {
            val fields = mutableListOf(
                "\"householdId\":\"${escapeJson(householdId)}\"",
                "\"deviceId\":\"${escapeJson(deviceId)}\"",
                "\"revokeAuthTokens\":$revokeAuthTokens",
            )
            if (!reason.isNullOrBlank()) {
                fields.add("\"reason\":\"${escapeJson(reason)}\"")
            }
            return "{${fields.joinToString(",")}}"
        }

        private fun escapeJson(raw: String): String = buildString(raw.length + 8) {
            for (ch in raw) {
                when (ch) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> if (ch.code < 0x20) append("\\u%04x".format(ch.code)) else append(ch)
                }
            }
        }

        private fun extractJsonBoolean(json: String, key: String): Boolean {
            val regex = Regex("\"$key\"\\s*:\\s*(true|false)")
            return regex.find(json)?.groupValues?.getOrNull(1) == "true"
        }

        private suspend fun executePostJson(
            url: String,
            bearerToken: String,
            jsonBody: String,
        ): Pair<Int, String> = withContext(Dispatchers.IO) {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                setRequestProperty("Authorization", "Bearer $bearerToken")
            }
            try {
                conn.outputStream.use { out ->
                    out.write(jsonBody.toByteArray(Charsets.UTF_8))
                }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                code to body
            } finally {
                conn.disconnect()
            }
        }
    }
}
