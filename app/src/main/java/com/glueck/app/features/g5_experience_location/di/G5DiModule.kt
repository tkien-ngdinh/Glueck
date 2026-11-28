package com.glueck.app.features.g5_experience_location.di

import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Hilt DI module owned exclusively by G5 (Diệp).
 * Bind G5 contracts (T03 SyncCore, LocationShareContract, Assistant, Content, etc.) here.
 */
@Module
@InstallIn(SingletonComponent::class)
object G5DiModule
