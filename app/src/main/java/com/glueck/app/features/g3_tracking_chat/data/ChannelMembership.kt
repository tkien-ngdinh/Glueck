package com.glueck.app.features.g3_tracking_chat.data

import com.glueck.app.core.contracts.CareAction
import com.glueck.app.core.contracts.ChannelItemRef

internal enum class ChannelType { FAMILY, DIRECT_1ON1, CARE_ENGAGEMENT }

internal enum class ChannelMembershipRole { READER, MEMBER, ADMIN }

internal data class ChannelMembership(
    val accountId: String,
    val role: ChannelMembershipRole,
    val joinedAtEpochMillis: Long,
    val removedAtEpochMillis: Long?,
)

internal fun channelItemAllowed(
    membership: ChannelMembership,
    action: CareAction,
    item: ChannelItemRef?,
    sentAtEpochMillis: Long?,
    @Suppress("UNUSED_PARAMETER") nowEpochMillis: Long,
): Boolean {
    // `joinedAtEpochMillis` and `sentAtEpochMillis` are server-written only (`allow write: if false`
    // in Firestore rules). Do not compare them against the client's local wall clock: phones/emulators
    // that lag behind NTP UTC (e.g. >2 min drift observed on Pixel_8 vs Render) would falsely fail
    // Forbidden on channels they just created or joined.
    if (membership.joinedAtEpochMillis <= 0L || membership.removedAtEpochMillis != null) return false
    return when (action) {
        CareAction.READ -> when {
            item == null -> true
            sentAtEpochMillis == null -> item.createdByAccountId == membership.accountId
            else -> sentAtEpochMillis >= membership.joinedAtEpochMillis
        }
        CareAction.WRITE -> membership.role != ChannelMembershipRole.READER &&
            (item == null || item.createdByAccountId == membership.accountId || membership.role == ChannelMembershipRole.ADMIN)
        else -> false
    }
}
