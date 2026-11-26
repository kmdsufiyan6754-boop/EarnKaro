package com.example.ads

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.util.Log
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.appopen.AppOpenAd
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import java.util.Date

/**
 * Responsible App Open Ad manager:
 * - Respects UMP user consent
 * - Never displays over unauthenticated sign-in UI
 * - Enforces 4-hour cache expiration and 60s minimum cooldown
 * - Skips if another full-screen ad is active
 */
class AppOpenAdManager(
    private val application: Application,
    private val consentManager: ConsentAndMobileAdsManager,
    private val isOtherFullScreenAdShowing: () -> Boolean
) : Application.ActivityLifecycleCallbacks, DefaultLifecycleObserver {

    private var appOpenAd: AppOpenAd? = null
    private var isLoadingAd = false
    private var isShowingAd = false
    private var loadTime: Long = 0L
    private var lastShownTime: Long = 0L
    private var currentActivity: Activity? = null
    private var hasCompletedInitialWarmup = false

    fun loadAd() {
        if (!consentManager.canRequestAds.value) return
        if (isLoadingAd || isAdAvailable()) return

        isLoadingAd = true
        val request = AdRequest.Builder().build()
        AppOpenAd.load(
            application,
            AdMobConfig.appOpenUnitId,
            request,
            object : AppOpenAd.AppOpenAdLoadCallback() {
                override fun onAdLoaded(ad: AppOpenAd) {
                    appOpenAd = ad
                    isLoadingAd = false
                    loadTime = Date().time
                    Log.d(TAG, "App Open ad loaded")
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    isLoadingAd = false
                    Log.w(TAG, "App Open ad failed to load: ${error.message}")
                }
            }
        )
    }

    private fun wasLoadTimeLessThanNHoursAgo(numHours: Long): Boolean {
        val dateDifference = Date().time - loadTime
        val numMillisPerHour = 3_600_000L
        return dateDifference < numMillisPerHour * numHours
    }

    private fun isAdAvailable(): Boolean {
        return appOpenAd != null && wasLoadTimeLessThanNHoursAgo(4L)
    }

    override fun onStart(owner: LifecycleOwner) {
        super.onStart(owner)
        val activity = currentActivity ?: return
        // Skip very first cold-start frame so auth/consent flow is never interrupted
        if (!hasCompletedInitialWarmup) {
            hasCompletedInitialWarmup = true
            loadAd()
            return
        }
        showAdIfAvailable(activity)
    }

    private fun showAdIfAvailable(activity: Activity) {
        if (!consentManager.canRequestAds.value) return
        if (Firebase.auth.currentUser == null) return
        if (isShowingAd || isOtherFullScreenAdShowing()) return

        val now = System.currentTimeMillis()
        if (now - lastShownTime < COOLDOWN_MILLIS) return

        if (!isAdAvailable()) {
            loadAd()
            return
        }

        val ad = appOpenAd ?: return
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                appOpenAd = null
                isShowingAd = false
                lastShownTime = System.currentTimeMillis()
                loadAd()
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                appOpenAd = null
                isShowingAd = false
                Log.w(TAG, "App Open ad failed to show: ${adError.message}")
                loadAd()
            }

            override fun onAdShowedFullScreenContent() {
                isShowingAd = true
            }
        }
        isShowingAd = true
        ad.show(activity)
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
    override fun onActivityStarted(activity: Activity) {
        if (!isShowingAd) currentActivity = activity
    }
    override fun onActivityResumed(activity: Activity) {
        if (!isShowingAd) currentActivity = activity
    }
    override fun onActivityPaused(activity: Activity) {}
    override fun onActivityStopped(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
    override fun onActivityDestroyed(activity: Activity) {
        if (currentActivity == activity) currentActivity = null
    }

    private companion object {
        const val TAG = "EarnKaroAppOpen"
        const val COOLDOWN_MILLIS = 60_000L
    }
}
