package com.glueck.app.features.g5_experience_location.data

import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.SyncAdapter
import com.glueck.app.core.contracts.SyncOperation
import com.glueck.app.core.contracts.SyncResult
import com.glueck.app.features.g4_care_coordination.data.G4FirebaseClients
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Remote gateway abstraction for T03 Firestore operations so [FirestoreEmergencyCardSyncAdapter]
 * and [FirestoreReceiptFallbackSyncAdapter] can be unit-tested on the JVM without Play Services.
 */
interface SyncRemoteGateway {
    suspend fun pushEmergencyCard(
        uid: String,
        profileId: String,
        operation: SyncOperation,
    ): SyncResult

    suspend fun recordSyncReceipt(
        uid: String,
        operation: SyncOperation,
    ): SyncResult
}

@Singleton
class FirestoreSyncRemoteGateway @Inject constructor(
    private val clients: G4FirebaseClients,
) : SyncRemoteGateway {

    override suspend fun pushEmergencyCard(
        uid: String,
        profileId: String,
        operation: SyncOperation,
    ): SyncResult {
        val currentUid = clients.firebaseAuth.currentUser?.uid
        if (currentUid.isNullOrBlank() || currentUid != uid) {
            return SyncResult.Retryable(
                reason = "Phiên đăng nhập chưa khớp hoặc đã hết hạn",
                error = ContractError.Unauthenticated("Expected uid=$uid, actual=$currentUid"),
            )
        }

        return runFirestoreSync {
            val db = clients.firestore
            val receiptRef = db.collection(COLLECTION_USERS)
                .document(uid)
                .collection(COLLECTION_SYNC_RECEIPTS)
                .document(operation.operationId)
            val cardRef = db.collection(COLLECTION_PROFILES)
                .document(profileId)
                .collection(COLLECTION_EMERGENCY_CARD)
                .document(operation.entityId)

            db.runTransaction { tx ->
                val receiptSnap = tx.get(receiptRef)
                if (receiptSnap.exists()) {
                    val appliedRevision = receiptSnap.getLong(FIELD_APPLIED_REVISION)
                        ?: (operation.baseRevision + 1L)
                    return@runTransaction SyncResult.Accepted(
                        newRevision = appliedRevision,
                        syncedAtEpochMs = System.currentTimeMillis(),
                    )
                }

                val cardSnap = tx.get(cardRef)
                val serverRevision = if (cardSnap.exists()) {
                    cardSnap.getLong(FIELD_REVISION) ?: 0L
                } else {
                    0L
                }
                val serverPayload = if (cardSnap.exists()) {
                    cardSnap.getString(FIELD_PAYLOAD_JSON).orEmpty()
                } else {
                    ""
                }

                if (cardSnap.exists() && serverRevision != operation.baseRevision) {
                    return@runTransaction SyncResult.Conflict(
                        base = cardSnap.getString(FIELD_BASE_PAYLOAD_JSON),
                        local = operation.payloadJson,
                        server = serverPayload,
                        serverRevision = serverRevision,
                    )
                }

                val newRevision = serverRevision + 1L
                tx.set(
                    cardRef,
                    mapOf(
                        FIELD_PAYLOAD_JSON to operation.payloadJson,
                        FIELD_BASE_PAYLOAD_JSON to serverPayload.ifBlank { null },
                        FIELD_REVISION to newRevision,
                        FIELD_UPDATED_BY to uid,
                        FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
                    ),
                )
                tx.set(
                    receiptRef,
                    mapOf(
                        FIELD_ACCOUNT_ID to uid,
                        FIELD_PROFILE_ID to profileId,
                        FIELD_ENTITY_TYPE to operation.entityType,
                        FIELD_ENTITY_ID to operation.entityId,
                        FIELD_APPLIED_REVISION to newRevision,
                        FIELD_CREATED_AT to FieldValue.serverTimestamp(),
                    ),
                )
                SyncResult.Accepted(
                    newRevision = newRevision,
                    syncedAtEpochMs = System.currentTimeMillis(),
                )
            }.await()
        }
    }

    override suspend fun recordSyncReceipt(
        uid: String,
        operation: SyncOperation,
    ): SyncResult {
        val currentUid = clients.firebaseAuth.currentUser?.uid
        if (currentUid.isNullOrBlank() || currentUid != uid) {
            return SyncResult.Retryable(
                reason = "Phiên đăng nhập chưa khớp hoặc đã hết hạn",
                error = ContractError.Unauthenticated("Expected uid=$uid, actual=$currentUid"),
            )
        }

        return runFirestoreSync {
            val db = clients.firestore
            val receiptRef = db.collection(COLLECTION_USERS)
                .document(uid)
                .collection(COLLECTION_SYNC_RECEIPTS)
                .document(operation.operationId)

            db.runTransaction { tx ->
                val receiptSnap = tx.get(receiptRef)
                if (receiptSnap.exists()) {
                    val appliedRevision = receiptSnap.getLong(FIELD_APPLIED_REVISION)
                        ?: (operation.baseRevision + 1L)
                    return@runTransaction SyncResult.Accepted(
                        newRevision = appliedRevision,
                        syncedAtEpochMs = System.currentTimeMillis(),
                    )
                }

                val newRevision = operation.baseRevision + 1L
                tx.set(
                    receiptRef,
                    mapOf(
                        FIELD_ACCOUNT_ID to uid,
                        FIELD_PROFILE_ID to operation.profileId,
                        FIELD_ENTITY_TYPE to operation.entityType,
                        FIELD_ENTITY_ID to operation.entityId,
                        FIELD_APPLIED_REVISION to newRevision,
                        FIELD_CREATED_AT to FieldValue.serverTimestamp(),
                    ),
                )
                SyncResult.Accepted(
                    newRevision = newRevision,
                    syncedAtEpochMs = System.currentTimeMillis(),
                )
            }.await()
        }
    }

    private suspend fun runFirestoreSync(block: suspend () -> SyncResult): SyncResult =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            e.toSyncResult()
        } catch (e: Throwable) {
            SyncResult.Retryable(
                reason = e.message ?: "Lỗi đồng bộ Firestore",
                error = (e as? ContractError) ?: ContractError.Retryable(e.message.orEmpty()),
            )
        }

    private fun FirebaseFirestoreException.toSyncResult(): SyncResult = when (code) {
        FirebaseFirestoreException.Code.PERMISSION_DENIED ->
            SyncResult.Forbidden(
                reason = message ?: "Không có quyền ghi dữ liệu",
                error = ContractError.Forbidden(message.orEmpty()),
            )

        FirebaseFirestoreException.Code.UNAUTHENTICATED ->
            SyncResult.Retryable(
                reason = message ?: "Phiên đăng nhập chưa hợp lệ",
                error = ContractError.Unauthenticated(message.orEmpty()),
            )

        FirebaseFirestoreException.Code.UNAVAILABLE,
        FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
        FirebaseFirestoreException.Code.ABORTED,
        FirebaseFirestoreException.Code.RESOURCE_EXHAUSTED,
        -> SyncResult.Retryable(
            reason = message ?: "Mất kết nối hoặc quá thời gian chờ",
            error = ContractError.Network(message.orEmpty()),
        )

        else -> SyncResult.Retryable(
            reason = message ?: "Lỗi Firestore (${code.name})",
            error = ContractError.Retryable(message.orEmpty()),
        )
    }

    private companion object {
        const val COLLECTION_USERS = "users"
        const val COLLECTION_SYNC_RECEIPTS = "sync_receipts"
        const val COLLECTION_PROFILES = "profiles"
        const val COLLECTION_EMERGENCY_CARD = "emergency_card"

        const val FIELD_ACCOUNT_ID = "accountId"
        const val FIELD_PROFILE_ID = "profileId"
        const val FIELD_ENTITY_TYPE = "entityType"
        const val FIELD_ENTITY_ID = "entityId"
        const val FIELD_APPLIED_REVISION = "appliedRevision"
        const val FIELD_CREATED_AT = "createdAt"

        const val FIELD_PAYLOAD_JSON = "payloadJson"
        const val FIELD_BASE_PAYLOAD_JSON = "basePayloadJson"
        const val FIELD_REVISION = "revision"
        const val FIELD_UPDATED_BY = "updatedBy"
        const val FIELD_UPDATED_AT = "updatedAt"
    }
}

/**
 * Domain [SyncAdapter] for G5 C12 Emergency Card (`emergency_card`) against Firestore.
 * Uses `users/{uid}/sync_receipts/{operationId}` for server-side idempotency and
 * checks `revision` against `baseRevision` to surface [SyncResult.Conflict].
 */
@Singleton
class FirestoreEmergencyCardSyncAdapter @Inject constructor(
    private val gateway: SyncRemoteGateway,
) : SyncAdapter {
    override val entityType: String = ENTITY_TYPE

    override suspend fun push(operation: SyncOperation): SyncResult {
        val profileId = operation.profileId?.takeIf { it.isNotBlank() }
            ?: return SyncResult.Forbidden(
                reason = "Thiếu profileId cho emergency_card",
                error = ContractError.Forbidden("Missing profileId"),
            )
        return gateway.pushEmergencyCard(
            uid = operation.accountId,
            profileId = profileId,
            operation = operation,
        )
    }

    companion object {
        const val ENTITY_TYPE = "emergency_card"
    }
}

/**
 * Fallback [SyncAdapter] in EMULATOR/FIREBASE mode when a domain package has not
 * registered its own entity adapter yet: records an idempotent receipt in
 * `users/{uid}/sync_receipts/{operationId}` under Firebase Auth.
 */
@Singleton
class FirestoreReceiptFallbackSyncAdapter @Inject constructor(
    private val gateway: SyncRemoteGateway,
) {
    suspend fun push(operation: SyncOperation): SyncResult =
        gateway.recordSyncReceipt(uid = operation.accountId, operation = operation)
}
