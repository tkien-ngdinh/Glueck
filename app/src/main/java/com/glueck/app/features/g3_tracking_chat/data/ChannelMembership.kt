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
    nowEpochMillis: Long,
): Boolean {
    // Note: `joinedAtEpochMillis` and `sentAtEpochMillis` are server-written timestamps. Allow a small
    // tolerance for lagging device clocks so newly created/joined channels never falsely fail Forbidden.
    val maxSkewMs = 60_000L
    if (membership.joinedAtEpochMillis <= 0L ||
        membership.joinedAtEpochMillis > nowEpochMillis + maxSkewMs ||
        membership.removedAtEpochMillis != null
    ) return false
    return when (action) {
        CareAction.READ -> when {
            item == null -> true
            sentAtEpochMillis == null -> item.createdByAccountId == membership.accountId
            else -> sentAtEpochMillis >= membership.joinedAtEpochMillis &&
                sentAtEpochMillis <= nowEpochMillis + maxSkewMs
        }
        CareAction.WRITE -> membership.role != ChannelMembershipRole.READER &&
            (item == null || item.createdByAccountId == membership.accountId || membership.role == ChannelMembershipRole.ADMIN)
        else -> false
    }
}
