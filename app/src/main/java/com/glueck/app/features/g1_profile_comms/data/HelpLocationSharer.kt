package com.glueck.app.features.g1_profile_comms.data

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.SessionCleanupRegistry
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.core.contracts.CreateLocationShareRequest
import com.glueck.app.core.contracts.CurrentLocationProvider
import com.glueck.app.core.contracts.LocationPoint
import com.glueck.app.core.contracts.LocationShareCardRef
import com.glueck.app.core.contracts.LocationShareContract
import com.glueck.app.core.contracts.LocationShareMode
import com.glueck.app.core.contracts.LocationShareStatus
import com.glueck.app.core.contracts.LocationShareTtl
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Provider
import javax.inject.Singleton

/** C18's use of C24. A share is made only after the sender ticks "attach my location". */
interface HelpLocationSharer {
    suspend fun share(requestId: String, profileId: String, recipients: Set<String>): Result<LocationShareCardRef>

    /** The request carrying [shareId] was accepted, so the share runs until its own expiry. */
    fun keep(shareId: String)

    /** The request was refused or given up, so nobody should keep seeing the location. */
    suspend fun stop(shareId: String)

    /** Where the sender was. Fails with [ContractError.Expired] once C24 no longer shows the share. */
    suspend fun point(card: LocationShareCardRef): Result<LocationPoint>
}

/** ID of this installation, the same one S24 uses, so C24's one-share-per-device limit holds. */
fun interface HelpDeviceId {
    fun get(): String
}

class AndroidHelpDeviceId @Inject constructor(
    @param:ApplicationContext private val context: Context,
) : HelpDeviceId {
    @SuppressLint("HardwareIds")
    override fun get(): String = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        ?.takeIf { it.isNotBlank() } ?: "android-device"
}

/** One 15-minute snapshot for the recipients. The point goes to C24 only. */
@Singleton
class C24HelpLocationSharer @Inject constructor(
    private val auth: AuthRepository,
    private val locations: LocationShareContract,
    private val position: CurrentLocationProvider,
    private val deviceId: HelpDeviceId,
    cleanup: SessionCleanupRegistry,
) : HelpLocationSharer {

    /** Shares whose request is not confirmed yet, with the account that owns each. */
    private val unconfirmed = ConcurrentHashMap<String, String>()

    init {
        // Runs while the old account is still signed in, so C24 lets it stop its own share.
        cleanup.register("g1-c18-location") {
            unconfirmed.keys.toList().forEach { stop(it) }
        }
    }

    override suspend fun share(
        requestId: String,
        profileId: String,
        recipients: Set<String>,
    ): Result<LocationShareCardRef> {
        val actor = auth.currentSession.value.uid
        val point = position.currentPoint() ?: return Result.failure(ContractError.Retryable("No location"))
        if (auth.currentSession.value.uid != actor) return Result.failure(ContractError.Unauthenticated())
        return locations.createSession(
            CreateLocationShareRequest(
                actorId = actor,
                profileId = profileId,
                deviceId = deviceId.get(),
                mode = LocationShareMode.SNAPSHOT,
                ttl = LocationShareTtl.MINUTES_15,
                viewerAccountIds = recipients,
                initialPoint = point,
                requestId = requestId,
            ),
        ).map {
            unconfirmed[it.shareId] = actor
            it.toCardRef()
        }
    }

    override fun keep(shareId: String) {
        unconfirmed.remove(shareId)
    }

    override suspend fun stop(shareId: String) {
        val owner = unconfirmed.remove(shareId) ?: auth.currentSession.value.uid
        // A share that cannot be stopped now still ends at its expiry.
        locations.stopSession(shareId, owner).onFailure { unconfirmed[shareId] = owner }
    }

    override suspend fun point(card: LocationShareCardRef): Result<LocationPoint> =
        locations.getVisibleSessions(auth.currentSession.value.uid, card.profileId).mapCatching { sessions ->
            sessions.firstOrNull { it.shareId == card.shareId && it.status == LocationShareStatus.ACTIVE }
                ?.latestPoint ?: throw ContractError.Expired()
        }
}
