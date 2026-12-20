package com.glueck.app.features.g2_medication.ui

import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import com.glueck.app.features.g2_medication.data.FakeG2MedicationReadApi

/** Debug-only access to the production graph for repeatable synthetic route captures. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface G2CaptureDependencies {
    fun auth(): com.glueck.app.core.auth.AuthRepository
    fun medications(): FakeG2MedicationReadApi
    fun fakeAccess(): com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
}
