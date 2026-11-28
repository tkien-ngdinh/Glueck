package com.glueck.app.features.g5_experience_location.data

import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FakeG5DataSource @Inject constructor() {
    fun sampleQueueItemCount(): Int = 3
}
