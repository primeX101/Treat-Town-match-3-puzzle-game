package com.adityamathur.treattown.di

import com.adityamathur.treattown.core.data.BundledRemoteConfig
import com.adityamathur.treattown.core.data.RemoteConfig
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * App-level bindings. Remote Config uses the bundled defaults for now; M8 swaps in a
 * Firebase-backed implementation that falls back to them.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class AppModule {
    @Binds
    abstract fun remoteConfig(impl: BundledRemoteConfig): RemoteConfig
}
