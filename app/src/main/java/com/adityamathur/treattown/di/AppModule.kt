package com.adityamathur.treattown.di

import com.adityamathur.treattown.core.data.Ads
import com.adityamathur.treattown.core.data.Analytics
import com.adityamathur.treattown.core.data.RemoteConfig
import com.adityamathur.treattown.core.data.ReviewPrompter
import com.adityamathur.treattown.core.data.Store
import com.adityamathur.treattown.platform.AdsManager
import com.adityamathur.treattown.platform.BillingManager
import com.adityamathur.treattown.platform.FirebaseAnalyticsLogger
import com.adityamathur.treattown.platform.LiveRemoteConfig
import com.adityamathur.treattown.platform.PlayReview
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * The platform services behind the interfaces in :core:data. Each one works without
 * Firebase or Google Play (offline, emulators, sideloaded builds) and simply does less.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class AppModule {
    @Binds
    abstract fun remoteConfig(impl: LiveRemoteConfig): RemoteConfig

    @Binds
    abstract fun analytics(impl: FirebaseAnalyticsLogger): Analytics

    @Binds
    abstract fun ads(impl: AdsManager): Ads

    @Binds
    abstract fun store(impl: BillingManager): Store

    @Binds
    abstract fun review(impl: PlayReview): ReviewPrompter
}
