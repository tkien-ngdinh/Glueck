package com.glueck.app.features.g4_care_coordination.data

import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FakeG4DataSource @Inject constructor() {
    fun sampleTaskCount(): Int = 3
}
