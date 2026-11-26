package com.example.ads

import com.example.BuildConfig

/**
 * AdMob configuration for EarnKaro.
 * Uses Google's official test ad unit IDs in debug builds and
 * EarnKaro's production ad unit IDs in release builds.
 */
object AdMobConfig {
    const val APP_ID = "ca-app-pub-8675283226763543~8899880805"

    private const val PROD_BANNER = "ca-app-pub-8675283226763543/6912398758"
    private const val PROD_INTERSTITIAL = "ca-app-pub-8675283226763543/6262109176"
    private const val PROD_REWARDED = "ca-app-pub-8675283226763543/3635945839"
    private const val PROD_APP_OPEN = "ca-app-pub-8675283226763543/3300069762"

    private const val TEST_BANNER = "ca-app-pub-3940256099942544/9214589741"
    private const val TEST_INTERSTITIAL = "ca-app-pub-3940256099942544/1033173712"
    private const val TEST_REWARDED = "ca-app-pub-3940256099942544/5224354917"
    private const val TEST_APP_OPEN = "ca-app-pub-3940256099942544/9257395921"

    val isTestMode: Boolean
        get() = BuildConfig.DEBUG

    val bannerUnitId: String
        get() = if (isTestMode) TEST_BANNER else PROD_BANNER

    val interstitialUnitId: String
        get() = if (isTestMode) TEST_INTERSTITIAL else PROD_INTERSTITIAL

    val rewardedUnitId: String
        get() = if (isTestMode) TEST_REWARDED else PROD_REWARDED

    val appOpenUnitId: String
        get() = if (isTestMode) TEST_APP_OPEN else PROD_APP_OPEN
}
