package com.glueck.app.core.di

import com.glueck.app.BuildConfig
import com.glueck.app.core.auth.AuthGateway
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.auth.FirebaseAuthGateway
import com.glueck.app.core.auth.FirebaseAuthRepository
import com.glueck.app.core.auth.FirestoreUserDirectory
import com.glueck.app.core.auth.NoUserDirectory
import com.glueck.app.core.auth.UserDirectory
import com.glueck.app.core.data.DataSourceMode
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Provider
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class CoreBindingsModule {

    @Binds
    @Singleton
    abstract fun bindAuthGateway(impl: FirebaseAuthGateway): AuthGateway

    companion object {
        /** T01: the real session only in EMULATOR / FIREBASE, so FAKE never touches Firebase. */
        @Provides
        @Singleton
        fun provideAuthRepository(
            mode: DataSourceMode,
            fake: Provider<FakeAuthRepository>,
            firebase: Provider<FirebaseAuthRepository>,
        ): AuthRepository = when (mode) {
            DataSourceMode.FAKE -> fake.get()
            DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> firebase.get()
        }

        @Provides
        @Singleton
        fun provideUserDirectory(
            mode: DataSourceMode,
            firestore: Provider<FirestoreUserDirectory>,
        ): UserDirectory = when (mode) {
            DataSourceMode.FAKE -> NoUserDirectory
            DataSourceMode.EMULATOR, DataSourceMode.FIREBASE -> firestore.get()
        }

        @Provides
        @Singleton
        fun provideDataSourceMode(): DataSourceMode =
            when {
                BuildConfig.USE_FIREBASE_EMULATOR -> DataSourceMode.EMULATOR
                BuildConfig.USE_FIREBASE_CLOUD -> DataSourceMode.FIREBASE
                else -> DataSourceMode.FAKE
            }
    }
}
