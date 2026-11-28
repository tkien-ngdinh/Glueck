package com.glueck.app.features.g1_profile_comms.di

import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Hilt DI module owned exclusively by G1 (Uyên).
 * Bind G1 contracts (CallLauncher, ProfileApi, DocumentApi, etc.) here.
 */
@Module
@InstallIn(SingletonComponent::class)
object G1DiModule
