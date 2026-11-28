package com.glueck.app.features.g3_tracking_chat.data

import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class FakeG3DataSource @Inject constructor() {
    fun sampleChannelCount(): Int = 2
}
