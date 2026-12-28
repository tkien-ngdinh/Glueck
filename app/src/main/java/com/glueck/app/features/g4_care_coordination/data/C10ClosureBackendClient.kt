package com.glueck.app.features.g4_care_coordination.data

import com.glueck.app.BuildConfig
import com.glueck.app.core.data.DataSourceMode
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Result of notifying the Render backend to terminate active C11 calls linked to a closed/canceled engagement.
 */
data class EngagementCallRevokeSummary(
    val contacted: Boolean = false,
    val revokedCallIds: List<String> = emptyList(),
)

/**
 * C10-T06 RTC disconnect hook calling `POST /calls/revoke-engagement` on the zero-Blaze Render backend (#129).
 */
interface C10ClosureBackendClient {
    suspend fun revokeEngagementCalls(
        profileId: String,
        engagementId: String,
    ): EngagementCallRevokeSummary
}

@Singleton
class RenderC10ClosureBackendClient @Inject constructor(
    private val mode: DataSourceMode,
    private val idTokenProvider: BackendIdTokenProvider,
    private val transport: BackendHttpTransport,
) : C10ClosureBackendClient {

    override suspend fun revokeEngagementCalls(
        profileId: String,
        engagementId: String,
    ): EngagementCallRevokeSummary {
        val baseUrl = GlueckBackendConfig.resolveBaseUrl(
            mode = mode,
            configuredBaseUrl = BuildConfig.GLUECK_BACKEND_BASE_URL,
            emulatorHost = BuildConfig.FIREBASE_EMULATOR_HOST,
        ) ?: return EngagementCallRevokeSummary(contacted = false)

        val token = idTokenProvider.getIdToken()?.takeIf { it.isNotBlank() }
            ?: return EngagementCallRevokeSummary(contacted = false)

        val payload = JSONObject()
            .put("profileId", profileId.trim())
            .put("engagementId", engagementId.trim())
            .toString()

        return runCatching {
            val response = transport.postJson(
                url = "$baseUrl/calls/revoke-engagement",
                jsonBody = payload,
                headers = mapOf("Authorization" to "Bearer $token"),
            )
            if (response.statusCode !in 200..299) {
                return@runCatching EngagementCallRevokeSummary(contacted = false)
            }
            val json = JSONObject(response.body)
            val idsArray = json.optJSONArray("revokedCallIds")
            val revoked = buildList {
                if (idsArray != null) {
                    for (i in 0 until idsArray.length()) {
                        val id = idsArray.optString(i)
                        if (id.isNotBlank()) add(id)
                    }
                }
            }
            EngagementCallRevokeSummary(contacted = true, revokedCallIds = revoked)
        }.getOrElse {
            EngagementCallRevokeSummary(contacted = false)
        }
    }
}

object NoOpC10ClosureBackendClient : C10ClosureBackendClient {
    override suspend fun revokeEngagementCalls(
        profileId: String,
        engagementId: String,
    ): EngagementCallRevokeSummary = EngagementCallRevokeSummary(contacted = false)
}
