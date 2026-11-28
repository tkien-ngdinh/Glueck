package com.glueck.app.features.g2_medication.data

import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FakeG2DataSource @Inject constructor() {
    fun sampleMedicationCount(): Int = 3
}
