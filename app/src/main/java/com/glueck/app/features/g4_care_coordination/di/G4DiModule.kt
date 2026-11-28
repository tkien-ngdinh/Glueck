package com.glueck.app.features.g4_care_coordination.di

import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Hilt DI module owned exclusively by G4 (Quỳnh).
 * Bind G4 contracts (AccessChecker, T02b PushRouter, CareTask, Shifts, Assets, etc.) here.
 */
@Module
@InstallIn(SingletonComponent::class)
object G4DiModule
