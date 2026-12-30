package com.glueck.app.features.g1_profile_comms.data

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** Takes down the T02b "incoming call" notification once the call no longer rings. */
fun interface IncomingCallNotice {
    fun clear(callId: String)
}

class AndroidIncomingCallNotice @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : IncomingCallNotice {
    /** The tag is the push `eventId` that `/calls/start` sends; T02b posts it with ID 0. */
    override fun clear(callId: String) = NotificationManagerCompat.from(context).cancel("call-incoming-$callId", 0)
}
