package com.glueck.app.features.g1_profile_comms.data

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import com.glueck.app.R
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.CreateLocationShareRequest
import com.glueck.app.core.contracts.LocationShareContract
import com.glueck.app.core.contracts.LocationShareMode
import com.glueck.app.core.contracts.LocationShareTtl
import com.glueck.app.features.g5_experience_location.location.LocationHelpers
import dagger.hilt.android.qualifiers.ApplicationContext
import java.text.DateFormat
import java.util.Date
import javax.inject.Inject

/** The C24 card of a help request: the share and the line the recipients read. No coordinates. */
data class HelpLocationCard(val shareId: String, val noteLine: String)

/** C18's use of C24. Called only after the sender ticks "attach my location". */
interface HelpLocationSharer {
    suspend fun share(requestId: String, profileId: String, recipients: Set<String>): Result<HelpLocationCard>

    suspend fun stop(shareId: String)
}

/** One 15-minute snapshot, visible to the recipients on S24. The point goes to C24 only. */
class C24HelpLocationSharer @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val auth: AuthRepository,
    private val locations: LocationShareContract,
) : HelpLocationSharer {

    @SuppressLint("HardwareIds") // Same device ID as S24, so C24's one-share-per-device limit holds.
    override suspend fun share(
        requestId: String,
        profileId: String,
        recipients: Set<String>,
    ): Result<HelpLocationCard> {
        val point = LocationHelpers.getCurrentPointOrNull(context, sequence = 1L, highAccuracy = true)
            ?: return Result.failure(ContractError.Retryable("No location"))
        val deviceId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
            ?.takeIf { it.isNotBlank() } ?: "android-device"
        return locations.createSession(
            CreateLocationShareRequest(
                actorId = auth.currentSession.value.uid,
                profileId = profileId,
                deviceId = deviceId,
                mode = LocationShareMode.SNAPSHOT,
                ttl = LocationShareTtl.MINUTES_15,
                viewerAccountIds = recipients,
                initialPoint = point,
                requestId = requestId,
            ),
        ).map {
            val until = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it.expiresAtEpochMillis))
            HelpLocationCard(it.shareId, context.getString(R.string.g1_s18_location_line, until))
        }
    }

    override suspend fun stop(shareId: String) {
        locations.stopSession(shareId, auth.currentSession.value.uid)
    }
}
