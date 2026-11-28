package com.glueck.app.core.di

import com.glueck.app.BuildConfig
import com.glueck.app.core.auth.AuthRepository
import com.glueck.app.core.auth.FakeAuthRepository
import com.glueck.app.core.data.DataSourceMode
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class CoreBindingsModule {

    @Binds
    @Singleton
    abstract fun bindAuthRepository(impl: FakeAuthRepository): AuthRepository

    companion object {
        @Provides
        @Singleton
        fun provideDataSourceMode(): DataSourceMode =
            if (BuildConfig.USE_FIREBASE_EMULATOR) {
                DataSourceMode.EMULATOR
            } else {
                DataSourceMode.FAKE
            }
    }
}
