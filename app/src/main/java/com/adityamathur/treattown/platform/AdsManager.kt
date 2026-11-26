package com.adityamathur.treattown.platform

import android.app.Activity
import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.adityamathur.treattown.BuildConfig
import com.adityamathur.treattown.core.data.AdPlacement
import com.adityamathur.treattown.core.data.Ads
import com.adityamathur.treattown.core.data.Analytics
import com.adityamathur.treattown.core.data.InterstitialRules
import com.adityamathur.treattown.core.data.PlayerRepository
import com.adityamathur.treattown.core.data.RemoteConfig
import com.adityamathur.treattown.core.data.RemoteKeys
import com.adityamathur.treattown.core.data.Track
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.RequestConfiguration
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.ump.ConsentDebugSettings
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * AdMob behind Google's consent (UMP): nothing is requested before UMP says ads may be
 * requested. Rewarded ads for the four placements; interstitials only after a won level,
 * within the Remote Config limits, and never for remove_ads buyers. No banners.
 */
@Singleton
class AdsManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val activities: CurrentActivity,
    private val player: PlayerRepository,
    private val remote: RemoteConfig,
    private val analytics: Analytics,
) : Ads {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val started = AtomicBoolean(false)
    private val consentGathering = AtomicBoolean(false)
    private var consent: ConsentInformation? = null

    private var rewarded: RewardedAd? = null
    private var rewardedLoading = false
    private var rewardedRetryMs = 5_000L
    private var interstitial: InterstitialAd? = null
    private var interstitialLoading = false
    private var lastInterstitialMs = 0L

    private val _rewardedReady = MutableStateFlow(false)
    override val rewardedReady: StateFlow<Boolean> = _rewardedReady.asStateFlow()

    private val _privacyOptionsRequired = MutableStateFlow(false)
    override val privacyOptionsRequired: StateFlow<Boolean> = _privacyOptionsRequired.asStateFlow()

    /**
     * Every app start, from the activity: refresh consent (showing Google's form where the
     * law requires it), then start the Mobile Ads SDK if ads may be requested.
     */
    fun gatherConsent(activity: Activity) {
        if (!consentGathering.compareAndSet(false, true)) return
        val info = UserMessagingPlatform.getConsentInformation(activity).also { consent = it }
        val params = ConsentRequestParameters.Builder().apply {
            if (BuildConfig.DEBUG && DEBUG_EEA) {
                setConsentDebugSettings(
                    ConsentDebugSettings.Builder(activity).setDebugGeography(ConsentDebugSettings.DebugGeography.DEBUG_GEOGRAPHY_EEA).build(),
                )
            }
        }.build()
        info.requestConsentInfoUpdate(
            activity,
            params,
            {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { error ->
                    if (error != null) Log.w(TAG, "Consent form: ${error.message}")
                    afterConsent(info)
                }
            },
            { error ->
                Log.w(TAG, "Consent info: ${error.message}")
                afterConsent(info)
            },
        )
        // Consent from an earlier session may already allow ads: start without waiting.
        if (info.canRequestAds()) startAds()
    }

    private fun afterConsent(info: ConsentInformation) {
        consentGathering.set(false)
        _privacyOptionsRequired.value =
            info.privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
        if (info.canRequestAds()) startAds()
    }

    private fun startAds() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            withContext(Dispatchers.IO) {
                // 13+ audience: teen-rated ads at most.
                MobileAds.setRequestConfiguration(
                    RequestConfiguration.Builder().setMaxAdContentRating(RequestConfiguration.MAX_AD_CONTENT_RATING_T).build(),
                )
                MobileAds.initialize(context) {}
            }
            loadRewarded()
            loadInterstitial()
        }
    }

    private fun loadRewarded() {
        if (rewarded != null || rewardedLoading || !started.get()) return
        rewardedLoading = true
        RewardedAd.load(
            context, BuildConfig.AD_REWARDED_ID, AdRequest.Builder().build(),
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    rewardedLoading = false
                    rewarded = ad
                    rewardedRetryMs = 5_000L
                    _rewardedReady.value = true
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    rewardedLoading = false
                    rewarded = null
                    _rewardedReady.value = false
                    Log.w(TAG, "Rewarded failed to load: ${error.message}")
                    // Back off (offline play is normal): 5 s, 10 s, … up to 5 min.
                    scope.launch {
                        delay(rewardedRetryMs)
                        rewardedRetryMs = (rewardedRetryMs * 2).coerceAtMost(300_000L)
                        loadRewarded()
                    }
                }
            },
        )
    }

    private fun loadInterstitial() {
        if (interstitial != null || interstitialLoading || !started.get()) return
        scope.launch {
            if (player.current().removeAds) return@launch
            interstitialLoading = true
            InterstitialAd.load(
                context, BuildConfig.AD_INTERSTITIAL_ID, AdRequest.Builder().build(),
                object : InterstitialAdLoadCallback() {
                    override fun onAdLoaded(ad: InterstitialAd) {
                        interstitialLoading = false
                        interstitial = ad
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        interstitialLoading = false
                        interstitial = null
                    }
                },
            )
        }
    }

    override fun showRewarded(placement: AdPlacement, onReward: () -> Unit) {
        val activity = activities.activity ?: return
        val ad = rewarded ?: return
        rewarded = null
        _rewardedReady.value = false
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() = loadRewarded()
            override fun onAdFailedToShowFullScreenContent(error: AdError) = loadRewarded()
        }
        ad.show(activity) {
            Track.adReward(analytics, placement)
            onReward()
        }
    }

    override fun maybeShowInterstitial(levelId: Int) {
        scope.launch {
            val p = player.current()
            val now = SystemClock.elapsedRealtime()
            val allowed = InterstitialRules.allowed(
                enabled = remote.bool(RemoteKeys.INTERSTITIALS_ENABLED, true),
                levelId = levelId,
                minLevel = remote.long(RemoteKeys.INTERSTITIAL_MIN_LEVEL, 15).toInt(),
                removeAds = p.removeAds,
                nowMs = now,
                lastShownMs = lastInterstitialMs,
                minIntervalMs = remote.long(RemoteKeys.INTERSTITIAL_INTERVAL_S, 180) * 1000,
            )
            val ad = interstitial
            if (!allowed || ad == null) {
                loadInterstitial()
                return@launch
            }
            val activity = activities.activity ?: return@launch
            interstitial = null
            lastInterstitialMs = now
            ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                override fun onAdDismissedFullScreenContent() = loadInterstitial()
                override fun onAdFailedToShowFullScreenContent(error: AdError) = loadInterstitial()
            }
            ad.show(activity)
            Track.adInterstitialShown(analytics)
        }
    }

    override fun showPrivacyOptions() {
        val activity = activities.activity ?: return
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { error ->
            if (error != null) Log.w(TAG, "Privacy options: ${error.message}")
            consent?.let { afterConsent(it) }
        }
    }

    private companion object {
        const val TAG = "Ads"

        /** Debug builds pretend to be in the EEA so the consent form can be tested (emulators are test devices). */
        const val DEBUG_EEA = true
    }
}
