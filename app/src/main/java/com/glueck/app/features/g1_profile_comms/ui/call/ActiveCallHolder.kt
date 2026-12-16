package com.glueck.app.features.g1_profile_comms.ui.call

import javax.inject.Inject
import javax.inject.Singleton

/** Remembers the unfinished call so that leaving S11 and coming back returns to it. */
@Singleton
class ActiveCallHolder @Inject constructor() {
    @Volatile
    var callId: String? = null

    /** Switches of one call, so coming back to S11 shows what the media is really doing. */
    @Volatile
    var controls: Pair<String, CallControls>? = null
}
