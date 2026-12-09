package com.glueck.app.features.g1_profile_comms.data

import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.CareRole
import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.core.contracts.ContractError
import com.glueck.app.features.g1_profile_comms.model.Contact
import com.glueck.app.features.g1_profile_comms.model.ContactDirectory
import javax.inject.Inject
import javax.inject.Singleton

/** The five demo accounts of the fake T01, filtered by who C02 lets the signed-in account call. */
@Singleton
class FakeContactDirectory @Inject constructor(
    private val auth: AuthRepository,
    private val access: AccessChecker,
) : ContactDirectory {
    override suspend fun callableContacts(): Result<List<Contact>> {
        val session = auth.currentSession.value
        if (!session.isSignedIn) return Result.failure(ContractError.Unauthenticated())
        val contacts = CareRole.entries.mapNotNull { role ->
            val accountId = demoAccountId(role)
            if (accountId == session.uid) return@mapNotNull null
            val decision = access.canCall(session.uid, accountId).getOrNull() ?: return@mapNotNull null
            Contact(accountId, role, decision.allowedAudio, decision.allowedVideo)
        }
        return Result.success(contacts)
    }

    companion object {
        /** Mirrors the account IDs of the fake T01. */
        fun demoAccountId(role: CareRole) = "fake-${role.name.lowercase()}-001"
    }
}
