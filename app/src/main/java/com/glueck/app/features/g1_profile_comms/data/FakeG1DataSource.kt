package com.glueck.app.features.g1_profile_comms.data

import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FakeG1DataSource @Inject constructor() {
    fun sampleProfileCount(): Int = 2
}
