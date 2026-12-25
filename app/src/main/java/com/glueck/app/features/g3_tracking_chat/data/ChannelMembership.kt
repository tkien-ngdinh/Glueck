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
    if (membership.joinedAtEpochMillis !in 1..nowEpochMillis ||
        membership.removedAtEpochMillis != null
    ) return false
    return when (action) {
        CareAction.READ -> when {
            item == null -> true
            sentAtEpochMillis == null -> item.createdByAccountId == membership.accountId
            else -> sentAtEpochMillis in membership.joinedAtEpochMillis..nowEpochMillis
        }
        CareAction.WRITE -> membership.role != ChannelMembershipRole.READER &&
            (item == null || item.createdByAccountId == membership.accountId || membership.role == ChannelMembershipRole.ADMIN)
        else -> false
    }
}
