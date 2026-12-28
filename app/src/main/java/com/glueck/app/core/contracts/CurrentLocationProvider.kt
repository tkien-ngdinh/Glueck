package com.glueck.app.core.contracts

/**
 * One reading of where the device is now. Shared so that a package which attaches a C24 card does
 * not depend on another package's location code. Implemented in core/location, owned by G1.
 */
fun interface CurrentLocationProvider {
    /** Null when the permission is missing, location is off or no fix arrives in time. */
    suspend fun currentPoint(): LocationPoint?
}
