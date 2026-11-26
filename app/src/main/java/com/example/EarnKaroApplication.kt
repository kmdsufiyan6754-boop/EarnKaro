package com.example

import android.app.Application
import androidx.lifecycle.ProcessLifecycleOwner
import com.example.ads.AppOpenAdManager
import com.example.ads.ConsentAndMobileAdsManager
import com.example.ads.InterstitialAdManager
import com.example.ads.RewardedAdManager

class EarnKaroApplication : Application() {

    lateinit var consentManager: ConsentAndMobileAdsManager
        private set

    lateinit var interstitialAdManager: InterstitialAdManager
        private set

    lateinit var rewardedAdManager: RewardedAdManager
        private set

    lateinit var appOpenAdManager: AppOpenAdManager
        private set

    override fun onCreate() {
        super.onCreate()
        consentManager = ConsentAndMobileAdsManager(this)
        interstitialAdManager = InterstitialAdManager(this, consentManager)
        rewardedAdManager = RewardedAdManager(this, consentManager)
        appOpenAdManager = AppOpenAdManager(
            application = this,
            consentManager = consentManager,
            isOtherFullScreenAdShowing = {
                interstitialAdManager.isShowing || rewardedAdManager.isShowing
            }
        )

        registerActivityLifecycleCallbacks(appOpenAdManager)
        ProcessLifecycleOwner.get().lifecycle.addObserver(appOpenAdManager)
    }
}
