package com.glueck.app.features.g1_profile_comms.data

import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.MedicalDocument
import com.glueck.app.features.g4_care_coordination.data.GrantTargetType
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.io.encoding.Base64

/**
 * [ProfileDocumentRemote] for FIREBASE (#130): metadata stays in Firestore ([metadata]), the bytes go
 * through `POST /storage/upload` and `/storage/download` on Render to a private Supabase bucket. The
 * server checks C02 again with the caller's ID token; the app never holds a Supabase key or URL.
 *
 * One revision is one server object, `c01.{documentId}@{revision}`. The server never lets an ID be
 * used again after a failed upload, so a retry moves on to `.r1`, `.r2`. All of them carry the
 * checksum fixed in the metadata, so a reader takes the first one that exists.
 */
@Singleton
class RenderSupabaseDocumentRemote internal constructor(
    private val metadata: ProfileDocumentRemote,
    private val api: CallBackendApi,
) : ProfileDocumentRemote by metadata {

    @Inject
    constructor(metadata: FirebaseProfileDocumentRemote, api: CallBackendApi) : this(metadata as ProfileDocumentRemote, api)

    override fun acceptsMime(mimeType: String): Boolean = mimeType in SUPPORTED_MIME

    override suspend fun putContent(document: MedicalDocument, bytes: ByteArray) {
        val checksum = sha256(bytes)
        if (checksum != document.checksumSha256) throw ContractError.Conflict(message = "Bytes differ from the recorded checksum")
        val body = mapOf(
            "targetType" to targetType(document.scope),
            "targetId" to document.targetId,
            "scope" to document.scope.name,
            "engagementId" to document.engagementId,
            "mimeType" to document.mimeType,
            "contentBase64" to Base64.encode(bytes),
            "expectedSha256" to checksum,
        )
        for (objectId in objectIds(document)) {
            val reply = api.exchange("/storage/upload", body + ("objectId" to objectId), finalErrors = SPENT_ID_CODES)
            val stored = reply.data
            if (stored != null) {
                if (stored["sha256"] != checksum) throw ContractError.Retryable("The server stored different bytes")
                return
            }
            if (reply.errorCode !in SPENT_ID_CODES) throw failure(reply)
        }
        throw ContractError.Retryable("Every upload slot of this revision is spent; add a new revision")
    }

    override suspend fun readContent(document: MedicalDocument): ByteArray {
        for (objectId in objectIds(document)) {
            val reply = api.exchange("/storage/download", mapOf("objectId" to objectId, "mode" to "proxy"))
            val data = reply.data
            if (data != null) return decode(data)
            val error = failure(reply)
            if (error !is ContractError.NotFound) throw error
        }
        throw ContractError.NotFound()
    }

    private fun decode(data: Map<String, Any?>): ByteArray {
        val bytes = try {
            Base64.decode(data["contentBase64"] as? String ?: throw ContractError.Retryable("Malformed download reply"))
        } catch (_: IllegalArgumentException) {
            throw ContractError.Retryable("Malformed download reply")
        }
        if (sha256(bytes) != data["sha256"]) throw ContractError.Retryable("Content failed its integrity check")
        return bytes
    }

    /** A payload the server refuses is the request's fault: sending it again cannot help. */
    private fun failure(reply: CallBackendApi.Reply): ContractError = when {
        reply.errorCode == "SHA256_MISMATCH" -> ContractError.Retryable("Bytes were damaged on the way")
        reply.status == 400 || reply.status == 413 ->
            ContractError.Conflict(message = reply.message ?: "The server refused this file")
        else -> api.failure(reply)
    }

    private fun objectIds(document: MedicalDocument): List<String> {
        val base = "c01.${document.documentId}@${document.revision}"
        return listOf(base) + (1 until MAX_SLOTS).map { "$base.r$it" }
    }

    private fun targetType(scope: CareScope): String =
        if (scope == CareScope.CARE_CHAT) "CHANNEL" else GrantTargetType.forScope(scope).name

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private companion object {
        const val MAX_SLOTS = 3

        /** The ID was used by an upload that failed, just now or earlier, or that never finished. */
        val SPENT_ID_CODES = setOf("STORAGE_UPSTREAM_ERROR", "OBJECT_ID_CONFLICT", "UPLOAD_IN_PROGRESS")

        /** `ALLOWED_STORAGE_MIME_TYPES` of the server (video/audio restricted to CARE_CHAT). */
        val SUPPORTED_MIME = setOf(
            "image/jpeg", "image/png", "image/webp", "image/heic", "application/pdf", "text/plain",
            "video/mp4", "audio/mp4", "audio/m4a", "audio/aac",
        )
    }
}
