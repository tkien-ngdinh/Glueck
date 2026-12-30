package com.glueck.app.features.g5_experience_location.data

import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.AiDataCleanupRegistry
import com.glueck.app.features.g5_experience_location.model.AssistantMessage
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** A proposal belongs to the profile it was made for, so profiles never share a chat. */
data class AssistantChatKey(val accountId: String, val profileId: String)

/**
 * The C14 chats of the signed-in session. They outlive the S14 screen, so S16 has something to
 * erase, and end with the session. Kept in memory only; a saved history is #133.
 */
@Singleton
class AssistantSessionStore @Inject constructor(
    private val cleanup: SessionCleanupRegistry,
    aiData: AiDataCleanupRegistry,
) {
    private val lock = Any()
    private val chats = MutableStateFlow<Map<AssistantChatKey, List<AssistantMessage>>>(emptyMap())
    private val confirming = mutableSetOf<String>()

    private val _erasures = MutableStateFlow(0)

    /** Changes with every erase. Work started before one must not write its result after it. */
    val erasures: StateFlow<Int> = _erasures.asStateFlow()

    init {
        aiData.register("c14-session-chat") { accountId -> erase { it.accountId == accountId } }
        cleanup.register("g5-c14-session-chat") { erase { true } }
    }

    fun observe(key: AssistantChatKey): Flow<List<AssistantMessage>> =
        chats.map { it[key].orEmpty() }.distinctUntilChanged()

    fun messages(key: AssistantChatKey): List<AssistantMessage> = chats.value[key].orEmpty()

    /** Clears only the conversation identified by [key] and invalidates in-flight responses. */
    fun clear(key: AssistantChatKey): Int = erase { it == key }

    /** False, and nothing written, when the chat was erased after [since] or the session is closing. */
    fun update(
        key: AssistantChatKey,
        since: Int,
        change: (List<AssistantMessage>) -> List<AssistantMessage>,
    ): Boolean = synchronized(lock) {
        if (since != _erasures.value || cleanup.isTransitioning) return false
        chats.value += key to change(messages(key))
        true
    }

    /** False when this proposal is already being confirmed, also from an earlier S14 screen. */
    fun beginConfirm(messageId: String): Boolean = synchronized(lock) { confirming.add(messageId) }

    fun endConfirm(messageId: String) {
        synchronized(lock) { confirming.remove(messageId) }
    }

    private fun erase(which: (AssistantChatKey) -> Boolean): Int = synchronized(lock) {
        val (gone, kept) = chats.value.entries.partition { which(it.key) }
        if (gone.isNotEmpty()) {
            _erasures.value++
            chats.value = kept.associate { it.key to it.value }
        }
        gone.sumOf { it.value.size }
    }
}
