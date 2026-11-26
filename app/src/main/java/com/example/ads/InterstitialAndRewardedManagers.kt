package com.example.ads

import android.app.Activity
import android.content.Context
import android.util.Log
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.gms.ads.rewarded.ServerSideVerificationOptions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

class InterstitialAdManager(
    private val appContext: Context,
    private val consentManager: ConsentAndMobileAdsManager
) {
    private var interstitialAd: InterstitialAd? = null
    private var lastShownTimeMillis: Long = 0L

    private val _state = MutableStateFlow<AdLoadState>(AdLoadState.Idle)
    val state: StateFlow<AdLoadState> = _state.asStateFlow()

    val isShowing: Boolean
        get() = _state.value is AdLoadState.Showing

    fun loadAd() {
        if (!consentManager.canRequestAds.value) return
        if (_state.value is AdLoadState.Loading || interstitialAd != null) return

        _state.value = AdLoadState.Loading
        InterstitialAd.load(
            appContext,
            AdMobConfig.interstitialUnitId,
            AdRequest.Builder().build(),
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) {
                    interstitialAd = ad
                    _state.value = AdLoadState.Ready
                    Log.d(TAG, "Interstitial ad ready")
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    interstitialAd = null
                    _state.value = AdLoadState.Error(error.message)
                    Log.w(TAG, "Interstitial ad failed to load: ${error.message}")
                }
            }
        )
    }

    /**
     * Shows an interstitial only at natural transition points (e.g. post-quiz or post-task submission)
     * and respects a 90-second cooldown so users are never disrupted.
     */
    fun maybeShowAtNaturalTransition(activity: Activity, onComplete: () -> Unit = {}) {
        val now = System.currentTimeMillis()
        val ad = interstitialAd
        if (!consentManager.canRequestAds.value || ad == null || now - lastShownTimeMillis < COOLDOWN_MILLIS) {
            if (ad == null) loadAd()
            onComplete()
            return
        }

        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                interstitialAd = null
                lastShownTimeMillis = System.currentTimeMillis()
                _state.value = AdLoadState.Idle
                loadAd()
                onComplete()
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                interstitialAd = null
                _state.value = AdLoadState.Error(error.message)
                loadAd()
                onComplete()
            }

            override fun onAdShowedFullScreenContent() {
                _state.value = AdLoadState.Showing
            }
        }
        ad.show(activity)
    }

    private companion object {
        const val TAG = "EarnKaroInterstitial"
        const val COOLDOWN_MILLIS = 90_000L
    }
}

class RewardedAdManager(
    private val appContext: Context,
    private val consentManager: ConsentAndMobileAdsManager
) {
    private var rewardedAd: RewardedAd? = null

    private val _state = MutableStateFlow<AdLoadState>(AdLoadState.Idle)
    val state: StateFlow<AdLoadState> = _state.asStateFlow()

    val isShowing: Boolean
        get() = _state.value is AdLoadState.Showing

    fun loadAd() {
        if (!consentManager.canRequestAds.value) {
            _state.value = AdLoadState.Error("Ad consent required before loading rewarded ads.")
            return
        }
        if (_state.value is AdLoadState.Loading || rewardedAd != null) return

        _state.value = AdLoadState.Loading
        RewardedAd.load(
            appContext,
            AdMobConfig.rewardedUnitId,
            AdRequest.Builder().build(),
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    rewardedAd = ad
                    _state.value = AdLoadState.Ready
                    Log.d(TAG, "Rewarded ad loaded")
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    rewardedAd = null
                    _state.value = AdLoadState.Error(error.message)
                    Log.w(TAG, "Rewarded ad failed to load: ${error.message}")
                }
            }
        )
    }

    /**
     * Shows a rewarded ad ONLY when the user explicitly opts in.
     * Configures AdMob Server-Side Verification (SSV) with userId + unique nonce,
     * and triggers [onRewardEarned] strictly upon verified completion (never on click).
     */
    fun showRewardedAd(
        activity: Activity,
        userId: String,
        onRewardEarned: (adUnitId: String, nonce: String) -> Unit,
        onAdClosedWithoutReward: () -> Unit = {},
        onError: (String) -> Unit
    ) {
        if (userId.isBlank()) {
            onError("Sign in required before watching a rewarded ad.")
            return
        }
        val ad = rewardedAd
        if (ad == null || _state.value is AdLoadState.Showing) {
            if (ad == null) {
                _state.value = AdLoadState.Error("Rewarded ad not ready yet. Retrying...")
                loadAd()
            }
            onError("Rewarded ad is loading. Please try again in a moment.")
            return
        }

        // Consume reference immediately to prevent double-show race on rapid taps
        rewardedAd = null
        _state.value = AdLoadState.Showing

        val nonce = "ssv_" + UUID.randomUUID().toString().replace("-", "").take(24)
        val ssvOptions = ServerSideVerificationOptions.Builder()
            .setUserId(userId)
            .setCustomData(nonce)
            .build()
        ad.setServerSideVerificationOptions(ssvOptions)

        var earnedReward = false

        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdShowedFullScreenContent() {
                _state.value = AdLoadState.Showing
            }

            override fun onAdDismissedFullScreenContent() {
                _state.value = AdLoadState.Idle
                loadAd()
                if (!earnedReward) {
                    onAdClosedWithoutReward()
                }
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                _state.value = AdLoadState.Error(error.message)
                loadAd()
                onError(error.message)
            }
        }

        ad.show(activity) { _ ->
            // Fired strictly on verified video completion — NEVER on ad click
            if (!earnedReward) {
                earnedReward = true
                onRewardEarned(AdMobConfig.rewardedUnitId, nonce)
            }
        }
    }

    private companion object {
        const val TAG = "EarnKaroRewarded"
    }
}
