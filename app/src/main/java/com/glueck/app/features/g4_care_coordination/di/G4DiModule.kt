package com.glueck.app.features.g4_care_coordination.di

import com.glueck.app.core.contracts.AccessChecker
import com.glueck.app.features.g4_care_coordination.data.FakeAccessChecker
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Hilt DI bindings for package G4 (Care Coordination & Access Control).
 *
 * Week 1 binds [AccessChecker] to [FakeAccessChecker] so G1–G5 can develop in parallel.
 * Week 2 will switch/provide the real Firestore-backed implementation behind DataSourceMode.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class G4DiModule {

    /**
     * Binds [AccessChecker] to [FakeAccessChecker] as a singleton across the application.
     *
     * @param impl Fake in-memory implementation of [AccessChecker].
     * @return Bound [AccessChecker] interface.
     */
    @Binds
    @Singleton
    abstract fun bindAccessChecker(impl: FakeAccessChecker): AccessChecker
}