package com.glueck.app.core.contracts

import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException

/*
 * C16 privacy contract, owned by G1. Spec: docs/contracts/C16_privacy_consent.md
 */

/**
 * Whether the signed-in account lets the assistant use its data. Read it before every use and treat
 * a failure as "no": consent can be withdrawn at any time.
 */
fun interface PrivacyConsentProvider {
    suspend fun aiConsent(): Result<Boolean>
}

/** Removes AI conversation data or session cache that one package holds. Returns how many items went. */
fun interface AiDataCleaner {
    suspend fun clear(): Int
}

data class AiCleanupReport(
    val removedItems: Int,
    /** Names of the cleaners that failed; their data may still be there. */
    val failed: Set<String>,
)

/** Packages that keep AI data register here, so S16 can erase it all and say what happened. */
class AiDataCleanupRegistry {
    private val cleaners = ConcurrentHashMap<String, AiDataCleaner>()

    /** Registering the same [name] again replaces the cleaner. */
    fun register(name: String, cleaner: AiDataCleaner) {
        cleaners[name] = cleaner
    }

    /** One failing cleaner does not stop the others. */
    suspend fun clearAll(): AiCleanupReport {
        var removed = 0
        val failed = mutableSetOf<String>()
        cleaners.toSortedMap().forEach { (name, cleaner) ->
            try {
                removed += cleaner.clear()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed += name
            }
        }
        return AiCleanupReport(removed, failed)
    }
}
