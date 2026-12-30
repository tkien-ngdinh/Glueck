package com.glueck.app.features.g1_profile_comms

import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.DocumentStatus
import com.glueck.app.core.contracts.DocumentType
import com.glueck.app.core.contracts.MedicalDocument
import com.glueck.app.core.data.DataSourceMode
import com.glueck.app.features.g1_profile_comms.data.CallBackendApi
import com.glueck.app.features.g1_profile_comms.data.ProfileDocumentRemote
import com.glueck.app.features.g1_profile_comms.data.RenderSupabaseDocumentRemote
import com.glueck.app.features.g1_profile_comms.di.G1DiModule
import com.glueck.app.features.g4_care_coordination.data.BackendHttpResponse
import com.glueck.app.features.g4_care_coordination.data.BackendHttpTransport
import com.glueck.app.features.g4_care_coordination.data.BackendIdTokenProvider
import java.io.IOException
import java.security.MessageDigest
import java.util.Base64
import javax.inject.Provider
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** The FIREBASE byte store against a stand-in for `functions/src/g4_storage` on Render. */
class RenderSupabaseDocumentRemoteTest {

    private class StoredObject(val status: String, val bytes: ByteArray)

    /** Mirrors the server: an ID whose upload failed is spent, and PENDING answers 409. */
    private class Server : BackendHttpTransport {
        val objects = linkedMapOf<String, StoredObject>()
        val requests = mutableListOf<Pair<String, JSONObject>>()
        val authorization = mutableSetOf<String?>()
        var failUploads = 0
        var offline = false
        var refusal: BackendHttpResponse? = null
        var tamper = false

        override suspend fun get(url: String, headers: Map<String, String>) = error("unused")

        override suspend fun postJson(url: String, jsonBody: String, headers: Map<String, String>): BackendHttpResponse {
            if (offline) throw IOException("offline")
            val body = JSONObject(jsonBody)
            requests += url to body
            authorization += headers["Authorization"]
            refusal?.let { return it }
            val id = body.getString("objectId")
            if (url.endsWith("/storage/download")) {
                val found = objects[id]?.takeIf { it.status == "ACTIVE" } ?: return error(404, "NOT_FOUND", "NotFound")
                val sent = if (tamper) "tampered".toByteArray() else found.bytes
                return ok(JSONObject().put("contentBase64", Base64.getEncoder().encodeToString(sent)).put("sha256", sha(found.bytes)))
            }
            val bytes = Base64.getDecoder().decode(body.getString("contentBase64"))
            when (objects[id]?.status) {
                "DELETED" -> return error(409, "OBJECT_ID_CONFLICT", "InvalidInput")
                "PENDING" -> return error(409, "UPLOAD_IN_PROGRESS", "Retryable")
            }
            if (failUploads > 0) {
                failUploads--
                objects[id] = StoredObject("DELETED", bytes)
                return error(502, "STORAGE_UPSTREAM_ERROR", "Retryable")
            }
            objects[id] = StoredObject("ACTIVE", bytes)
            return ok(JSONObject().put("objectId", id).put("sha256", sha(bytes)))
        }

        fun ok(json: JSONObject) = BackendHttpResponse(200, json.put("ok", true).toString())
        fun error(status: Int, code: String, contract: String) =
            BackendHttpResponse(status, JSONObject().put("ok", false).put("error", code).put("contractError", contract).toString())
    }

    private val server = Server()
    private val metadata = InMemoryProfileDocumentRemote()
    private val remote = RenderSupabaseDocumentRemote(
        metadata,
        CallBackendApi(
            DataSourceMode.FIREBASE, BackendIdTokenProvider { "id-token" }, server,
            configuredBaseUrl = { "https://glueck.example.invalid" }, emulatorHost = { "10.0.2.2" }, retryDelayMs = 0,
        ),
    )

    @Test
    fun bytesGoThroughRenderWithTheIdTokenAndComeBackUnchanged() = runTest {
        for ((mime, content) in listOf("image/jpeg" to byteArrayOf(-1, -40, 0, 7), "application/pdf" to "%PDF-1.4".toByteArray())) {
            val document = document(content, mime = mime, id = "doc-${content.size}")
            remote.putContent(document, content)
            assertArrayEquals(content, remote.readContent(document))
        }
        assertEquals(setOf<String?>("Bearer id-token"), server.authorization)
        assertTrue(server.requests.all { it.first.startsWith("https://glueck.example.invalid/storage/") })
        // Nothing reached the Firebase byte store.
        assertEquals(0, metadata.contentWrites)
    }

    @Test
    fun theTargetTypeFollowsTheScope() = runTest {
        val content = "x".toByteArray()
        val expected = mapOf(
            CareScope.MEDICATION to "PROFILE",
            CareScope.HOUSEHOLD_INVENTORY to "HOUSEHOLD",
            CareScope.SHARED_ASSETS to "HOUSEHOLD",
            CareScope.CARE_CHAT to "CHANNEL",
        )
        for ((scope, type) in expected) {
            remote.putContent(document(content, id = "doc-$scope", scope = scope), content)
            val body = server.requests.last().second
            assertEquals(type, body.getString("targetType"))
            assertEquals(scope.name, body.getString("scope"))
            assertEquals(sha(content), body.getString("expectedSha256"))
        }
    }

    @Test
    fun anUploadThatFailedUpstreamMovesToAnotherSlotThatReadersFind() = runTest {
        val content = "scan".toByteArray()
        val document = document(content, id = "_doc")
        server.failUploads = 1
        remote.putContent(document, content)

        assertEquals(listOf("DELETED", "ACTIVE"), server.objects.values.map { it.status })
        // The spent ID is not sent again: the body can be 13 MB.
        assertEquals(listOf("c01._doc@1", "c01._doc@1.r1"), server.requests.map { it.second.getString("objectId") })
        assertArrayEquals(content, remote.readContent(document))
        assertTrue(server.objects.keys.all { Regex("[A-Za-z0-9][A-Za-z0-9._@-]{0,127}").matches(it) })
    }

    @Test
    fun aSlotLeftPendingByADeadServerDoesNotBlockTheRevision() = runTest {
        val content = "scan".toByteArray()
        val document = document(content)
        server.objects["c01.doc-1@1"] = StoredObject("PENDING", content)
        remote.putContent(document, content)
        assertArrayEquals(content, remote.readContent(document))
    }

    @Test
    fun errorsKeepTheirContractMeaning() = runTest {
        val content = "x".toByteArray()
        val document = document(content)
        assertFails<ContractError.NotFound> { remote.readContent(document) }

        server.refusal = server.error(403, "FORBIDDEN", "Forbidden")
        assertFails<ContractError.Forbidden> { remote.readContent(document) }
        assertFails<ContractError.Forbidden> { remote.putContent(document, content) }
        server.refusal = server.error(400, "UNSUPPORTED_MEDIA_TYPE", "InvalidInput")
        assertFails<ContractError.Conflict> { remote.putContent(document, content) }
        server.refusal = null
        server.offline = true
        assertFails<ContractError.Network> { remote.readContent(document) }
        server.offline = false

        assertFails<ContractError.Conflict> { remote.putContent(document, "other".toByteArray()) }
        remote.putContent(document, content)
        server.tamper = true
        assertFails<ContractError.Retryable> { remote.readContent(document) }
    }

    @Test
    fun onlyTypesTheServerStoresAreAccepted() {
        assertTrue(listOf("image/jpeg", "image/heic", "application/pdf").all(remote::acceptsMime))
        assertFalse(remote.acceptsMime("image/gif"))
    }

    @Test
    fun firebaseModeUsesRenderAndNeverTheFirebaseByteStore() {
        val unused = Provider<com.glueck.app.features.g1_profile_comms.data.FirebaseProfileDocumentRemote> {
            error("Firebase Storage requested in FIREBASE mode")
        }
        val chosen: ProfileDocumentRemote =
            G1DiModule.provideProfileDocumentRemote(DataSourceMode.FIREBASE, unused, Provider { remote })
        assertSame(remote, chosen)
    }

    private fun document(
        content: ByteArray,
        id: String = "doc-1",
        scope: CareScope = CareScope.MEDICATION,
        mime: String = "image/jpeg",
    ) = MedicalDocument(
        documentId = id, targetId = "target-1", scope = scope, type = DocumentType.PRESCRIPTION, title = "t",
        mimeType = mime, sizeBytes = content.size.toLong(), checksumSha256 = sha(content),
        status = DocumentStatus.UPLOADING, revision = 1, recordedByAccountId = "u", recordedAtEpochMillis = 1,
    )

    private inline fun <reified E : ContractError> assertFails(block: () -> Unit) {
        val error = runCatching { block() }.exceptionOrNull()
        assertTrue("expected ${E::class.simpleName}, got $error", error is E)
    }

    private companion object {
        fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }
}
