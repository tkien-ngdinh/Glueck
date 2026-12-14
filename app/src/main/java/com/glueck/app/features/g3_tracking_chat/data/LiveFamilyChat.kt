package com.glueck.app.features.g3_tracking_chat.data

import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.CareScope
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.ui.UiState
import com.glueck.app.features.g4_care_coordination.data.G4FirebaseClients
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Source
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import java.security.MessageDigest
import javax.inject.Inject
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

internal const val FAMILY_CHANNEL = "channel-family-01"

internal class LiveFamilyChat @Inject constructor(
    private val firebase: G4FirebaseClients,
    private val access: G3Access,
) {
    fun messages(target: G3Target): Flow<UiState<List<ChatItem.Text>>> =
        access.observe(target, CareScope.CARE_CHAT) { authorizedMessages(target) }

    private fun authorizedMessages(target: G3Target): Flow<UiState<List<ChatItem.Text>>> = flow {
        val channel = channel(target)
        val metadata = channel.get(Source.SERVER).await()
        if (metadata.exists() && metadata.get("visibility") != "PROFILE_MEMBERS") throw ContractError.Forbidden()
        val messages = channel.collection("messages").orderBy("sentAt").limitToLast(100)
        emitAll(messages.serverSnapshots().map { snapshot ->
            if (snapshot == null) UiState.Loading
            else UiState.Success(snapshot.documents.mapNotNull { it.toMessage(target.accountId) })
        })
    }

    private fun DocumentSnapshot.toMessage(accountId: String): ChatItem.Text? {
        val sender = get("senderAccountId") as? String ?: return null
        val text = get("text") as? String ?: return null
        val sentAt = (get("sentAt") as? Timestamp)?.toDate()?.time ?: return null
        return ChatItem.Text(id, sentAt, outgoing = sender == accountId, text = text)
    }

    suspend fun send(target: G3Target, clientMessageId: String, draft: String): Result<Unit> = g3Result {
        val text = draft.trim()
        if (clientMessageId.isBlank() || clientMessageId.length > 128 || text.isEmpty() || text.length > 800) {
            throw ContractError.Conflict(message = "Invalid chat message")
        }
        // A transaction reads the existing message, so sending requires both actions.
        access.require(target, CareScope.CARE_CHAT, CareAction.READ)
        access.require(target, CareScope.CARE_CHAT, CareAction.WRITE)
        val channel = channel(target)
        val message = channel.collection("messages").document(messageDocumentId(target.accountId, clientMessageId))
        firebase.firestore.runTransaction { transaction ->
            access.assertCurrent(target)
            val existing = transaction.get(message)
            val existingChannel = transaction.get(channel)
            if (existingChannel.exists() && existingChannel.get("visibility") != "PROFILE_MEMBERS") {
                throw ContractError.Forbidden()
            }
            if (shouldCreateMessage(
                    existing.exists(), existing.get("senderAccountId"), existing.get("clientMessageId"),
                    existing.get("text"), target.accountId, clientMessageId, text,
                )
            ) {
                if (!existingChannel.exists()) {
                    transaction.set(channel, mapOf("visibility" to "PROFILE_MEMBERS", "createdAt" to FieldValue.serverTimestamp()))
                }
                transaction.set(message, mapOf(
                    "senderAccountId" to target.accountId,
                    "clientMessageId" to clientMessageId,
                    "text" to text,
                    "sentAt" to FieldValue.serverTimestamp(),
                ))
            }
        }.await()
        access.assertCurrent(target)
    }

    // #58 exposes the shared family channel only. Private channel membership needs separate Rules.
    private fun channel(target: G3Target) = firebase.firestore.collection("profiles")
        .document(target.profileId).collection("chat_channels").document(FAMILY_CHANNEL)
}

internal fun messageDocumentId(accountId: String, clientMessageId: String): String {
    val key = "${accountId.length}:$accountId$clientMessageId"
    return MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
        .joinToString("") { "%02x".format(it) }
}

internal fun shouldCreateMessage(
    exists: Boolean,
    storedSender: Any?,
    storedClientId: Any?,
    storedText: Any?,
    sender: String,
    clientId: String,
    text: String,
): Boolean {
    if (!exists) return true
    if (storedSender == sender && storedClientId == clientId && storedText == text) return false
    throw ContractError.Conflict(message = "Message ID is already used by a different submission")
}
