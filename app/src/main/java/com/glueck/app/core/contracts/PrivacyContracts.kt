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

/**
 * Removes the AI conversation data or AI cache that one package holds for [clear]'s account, and
 * nothing else: not other accounts' data and not files another feature is using. Returns how many
 * items went.
 */
fun interface AiDataCleaner {
    suspend fun clear(accountId: String): Int
}

data class AiCleanupReport(
    /** Items removed, by cleaner name. */
    val removed: Map<String, Int>,
    /** Names of the cleaners that failed; their data may still be there. */
    val failed: Set<String>,
) {
    val removedItems: Int get() = removed.values.sum()
}

/** Packages that keep AI data register here, so S16 can erase it all and say what happened. */
class AiDataCleanupRegistry {
    private val cleaners = ConcurrentHashMap<String, AiDataCleaner>()

    /** Registering the same [name] again replaces the cleaner. */
    fun register(name: String, cleaner: AiDataCleaner) {
        cleaners[name] = cleaner
    }

    /** For data that goes away with its holder, such as a transcript kept only in memory. */
    fun unregister(name: String) {
        cleaners.remove(name)
    }

    /** One failing cleaner does not stop the others. */
    suspend fun clearAll(accountId: String): AiCleanupReport {
        val removed = mutableMapOf<String, Int>()
        val failed = mutableSetOf<String>()
        cleaners.toSortedMap().forEach { (name, cleaner) ->
            try {
                removed[name] = cleaner.clear(accountId)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed += name
            }
        }
        return AiCleanupReport(removed, failed)
    }
}
