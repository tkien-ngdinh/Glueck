package com.glueck.app.features.g1_profile_comms.data

import com.glueck.app.core.contracts.ContractError
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** Deletes the temporary files under [cacheDir] and returns how many there were. */
internal suspend fun clearSessionCache(cacheDir: File, io: CoroutineDispatcher): Int = withContext(io) {
    var removed = 0
    var stuck = 0
    cacheDir.walkBottomUp().filter { it != cacheDir }.forEach {
        val isFile = it.isFile
        if (!it.delete()) stuck++ else if (isFile) removed++
    }
    if (stuck > 0) throw ContractError.Retryable("Could not delete $stuck cached items")
    removed
}
