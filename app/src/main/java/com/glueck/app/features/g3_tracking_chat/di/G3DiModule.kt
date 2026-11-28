package com.glueck.app.features.g3_tracking_chat.di

import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Hilt DI module owned exclusively by G3 (Kiên).
 * Bind G3 contracts (Visits/Reports, HealthSummary, ChannelRepository, etc.) here.
 */
@Module
@InstallIn(SingletonComponent::class)
object G3DiModule
