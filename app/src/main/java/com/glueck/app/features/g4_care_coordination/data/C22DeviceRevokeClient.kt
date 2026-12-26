package com.glueck.app.features.g4_care_coordination.data

import com.glueck.app.BuildConfig
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.data.DataSourceMode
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
 * Outcome of invoking the Render/Emulator backend `POST /devices/revoke` endpoint for C22.
 */
sealed interface RemoteDeviceRevokeResult {
    /** Server atomically revoked the device and its paired household C02 grant. */
    data class Revoked(
        val alreadyRevoked: Boolean,
        val grantRevoked: Boolean,
        val refreshTokensRevoked: Boolean,
    ) : RemoteDeviceRevokeResult

    /** Backend base URL is not configured (e.g. FAKE mode or isolated unit tests). */
    data object NotConfigured : RemoteDeviceRevokeResult

    /** Revocation call failed with a mapped [ContractError]. */
    data class Failed(val error: ContractError) : RemoteDeviceRevokeResult
}

/**
 * Outcome of invoking `POST /devices/pair` on the backend (used for manual code lookup
 * by brand-new accounts that do not yet hold any household grant).
 */
sealed interface RemoteDevicePairResult {
    /** Server consumed the pairing token, created the device, and granted `SHARED_ASSETS`. */
    data class Paired(
        val deviceId: String,
        val householdId: String,
        val ownerAccountId: String,
        val deviceName: String,
        val pairedAccountId: String,
        val pairedDisplayName: String,
        val pairTokenId: String,
        val grantGranted: Boolean,
    ) : RemoteDevicePairResult

    /** Backend base URL is not configured. */
    data object NotConfigured : RemoteDevicePairResult

    /** Pairing call failed with a mapped [ContractError]. */
    data class Failed(val error: ContractError) : RemoteDevicePairResult
}

/**
 * Client contract for C22 device pairing (`POST /devices/pair`) and remote revocation
 * (`POST /devices/revoke`) against Glueck's standalone Render / local Emulator backend.
 */
interface C22DeviceRevokeClient {
    /**
     * Calls `POST /devices/revoke` with the caller's Firebase Bearer ID token.
     *
     * @param householdId Household document ID owning the device.
     * @param deviceId Paired device document ID to revoke.
     * @param reason Optional localized revocation reason (max 160 chars).
     * @param revokeAuthTokens Opt-in account-wide refresh token revocation (default `false` so
     * revoking one device never signs out other devices of the same account).
     * @return Structured [RemoteDeviceRevokeResult].
     */
    suspend fun revokeDevice(
        householdId: String,
        deviceId: String,
        reason: String? = null,
        revokeAuthTokens: Boolean = false,
    ): RemoteDeviceRevokeResult

    /**
     * Calls `POST /devices/pair` with the caller's Firebase Bearer ID token so a brand-new account
     * (0 grants) can pair using a short manual code (`GLK-PAIR-XXXX`) without listing tokens.
     *
     * @param householdId Target household document ID.
     * @param tokenId Optional token document ID (null for manual code lookup).
     * @param pairCode Short human-readable verification code (`GLK-PAIR-XXXX`).
     * @param deviceName Friendly Android device model name.
     * @param pairedDisplayName Display name of the joining user.
     * @return Structured [RemoteDevicePairResult].
     */
    suspend fun pairDevice(
        householdId: String,
        tokenId: String?,
        pairCode: String,
        deviceName: String,
        pairedDisplayName: String,
    ): RemoteDevicePairResult = RemoteDevicePairResult.NotConfigured
}

/**
 * No-op implementation used when constructing [FirestoreG4CareRepository] in isolated unit tests.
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
 * Production implementation of [C22DeviceRevokeClient] resolving its base URL via
 * [GlueckBackendConfig.resolveBaseUrl] (Render Free Tier in FIREBASE mode and automatic
 * `http://<emulatorHost>:8081` in EMULATOR mode, matching [GlueckBackendPushDispatcher]).
 */
@Singleton
class RenderC22DeviceRevokeClient internal constructor(
    private val baseUrlProvider: () -> String?,
    private val idTokenProvider: suspend () -> String?,
    private val httpPost: suspend (url: String, bearerToken: String, jsonBody: String) -> Pair<Int, String>,
) : C22DeviceRevokeClient {

    @Inject
    constructor(
        mode: DataSourceMode,
        clients: G4FirebaseClients,
    ) : this(
        baseUrlProvider = {
            try {
                GlueckBackendConfig.resolveBaseUrl(
                    mode = mode,
                    configuredBaseUrl = BuildConfig.GLUECK_BACKEND_BASE_URL,
                    emulatorHost = BuildConfig.FIREBASE_EMULATOR_HOST,
                )
            } catch (_: Exception) {
                null
            }
        },
        idTokenProvider = {
            FirebaseAuth.getInstance(clients.firestore.app)
                .currentUser
                ?.getIdToken(false)
                ?.await()
                ?.token
        },
        httpPost = { url, token, body -> executeC22PostJson(url, token, body) },
    )

    override suspend fun revokeDevice(
        householdId: String,
        deviceId: String,
        reason: String?,
        revokeAuthTokens: Boolean,
    ): RemoteDeviceRevokeResult {
        val baseUrl = baseUrlProvider()?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }
            ?: return RemoteDeviceRevokeResult.NotConfigured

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
                ContractError.Retryable("Remote device revocation returned HTTP $statusCode"),
            )
        }
    }

    override suspend fun pairDevice(
        householdId: String,
        tokenId: String?,
        pairCode: String,
        deviceName: String,
        pairedDisplayName: String,
    ): RemoteDevicePairResult {
        val baseUrl = baseUrlProvider()?.trim()?.trimEnd('/')?.takeIf { it.isNotEmpty() }
            ?: return RemoteDevicePairResult.NotConfigured

        val token = runCatching { idTokenProvider() }.getOrNull()
        if (token.isNullOrBlank()) {
            return RemoteDevicePairResult.Failed(
                ContractError.Unauthenticated("Sign in required to pair device"),
            )
        }

        val payloadJson = buildPairPayloadJson(
            householdId = householdId,
            tokenId = tokenId,
            pairCode = pairCode,
            deviceName = deviceName,
            pairedDisplayName = pairedDisplayName,
        )

        val (statusCode, responseBody) = try {
            httpPost("$baseUrl/devices/pair", token, payloadJson)
        } catch (err: IOException) {
            return RemoteDevicePairResult.Failed(
                ContractError.Network(err.message ?: "Failed to reach device pairing server"),
            )
        } catch (err: Exception) {
            return RemoteDevicePairResult.Failed(
                ContractError.Network(err.message ?: "Unexpected device pairing error"),
            )
        }

        return when (statusCode) {
            in 200..299 -> RemoteDevicePairResult.Paired(
                deviceId = extractJsonString(responseBody, "deviceId").orEmpty(),
                householdId = extractJsonString(responseBody, "householdId") ?: householdId,
                ownerAccountId = extractJsonString(responseBody, "ownerAccountId").orEmpty(),
                deviceName = extractJsonString(responseBody, "deviceName") ?: deviceName,
                pairedAccountId = extractJsonString(responseBody, "pairedAccountId").orEmpty(),
                pairedDisplayName = extractJsonString(responseBody, "pairedDisplayName") ?: pairedDisplayName,
                pairTokenId = extractJsonString(responseBody, "pairTokenId") ?: tokenId.orEmpty(),
                grantGranted = extractJsonBoolean(responseBody, "grantGranted"),
            )
            401 -> RemoteDevicePairResult.Failed(ContractError.Unauthenticated("Backend rejected Firebase ID token"))
            403 -> RemoteDevicePairResult.Failed(ContractError.Forbidden("Pairing verification code mismatch"))
            404 -> RemoteDevicePairResult.Failed(ContractError.NotFound("Pairing code not found or already used"))
            409 -> RemoteDevicePairResult.Failed(ContractError.Conflict(message = "Pairing token already used"))
            410 -> RemoteDevicePairResult.Failed(ContractError.Expired("Pairing token has expired"))
            else -> RemoteDevicePairResult.Failed(ContractError.Network("Device pairing returned HTTP $statusCode"))
        }
    }

    internal companion object {
        // Sized to tolerate Render Free Tier cold starts cleanly (matching GlueckBackendPushDispatcher).
        private const val CONNECT_TIMEOUT_MS = 20_000
        private const val READ_TIMEOUT_MS = 45_000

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

        /** Serializes the allowlisted `POST /devices/pair` JSON payload. */
        fun buildPairPayloadJson(
            householdId: String,
            tokenId: String?,
            pairCode: String,
            deviceName: String,
            pairedDisplayName: String,
        ): String {
            val fields = mutableListOf(
                "\"householdId\":\"${escapeJson(householdId)}\"",
                "\"pairCode\":\"${escapeJson(pairCode.trim().uppercase())}\"",
                "\"deviceName\":\"${escapeJson(deviceName.trim().take(80))}\"",
                "\"pairedDisplayName\":\"${escapeJson(pairedDisplayName.trim().take(80))}\"",
            )
            if (!tokenId.isNullOrBlank()) {
                fields.add("\"tokenId\":\"${escapeJson(tokenId.trim())}\"")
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

        private fun extractJsonString(json: String, key: String): String? {
            val regex = Regex("\"$key\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")
            return regex.find(json)?.groupValues?.getOrNull(1)?.replace("\\\"", "\"")?.replace("\\\\", "\\")
        }
    }
}

private suspend fun executeC22PostJson(
    url: String,
    bearerToken: String,
    jsonBody: String,
): Pair<Int, String> = withContext(Dispatchers.IO) {
    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        connectTimeout = 20_000
        readTimeout = 45_000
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
