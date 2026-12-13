package com.glueck.app.features.g2_medication.data

import javax.inject.Qualifier

/** Process-lifetime scope supplied by G2 DI; tests can cancel/inject their own scope. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
internal annotation class G2SessionScope
