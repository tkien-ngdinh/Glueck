package com.glueck.app.features.g2_medication.di

import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Hilt DI module owned exclusively by G2 (Tân).
 * Bind G2 contracts (T02a LocalScheduler, Medication, Inventory, Vaccination, etc.) here.
 */
@Module
@InstallIn(SingletonComponent::class)
object G2DiModule
