package com.example.ads

/**
 * AdMob configuration for EarnKaro.
 * Uses EarnKaro's official production AdMob App ID and Ad Unit IDs.
 */
object AdMobConfig {
    const val APP_ID = "ca-app-pub-8675283226763543~8899880805"

    private const val PROD_BANNER = "ca-app-pub-8675283226763543/6912398758"
    private const val PROD_INTERSTITIAL = "ca-app-pub-8675283226763543/6262109176"
    private const val PROD_REWARDED = "ca-app-pub-8675283226763543/3635945839"
    private const val PROD_APP_OPEN = "ca-app-pub-8675283226763543/3300069762"

    const val isTestMode: Boolean = false

    val bannerUnitId: String = PROD_BANNER
    val interstitialUnitId: String = PROD_INTERSTITIAL
    val rewardedUnitId: String = PROD_REWARDED
    val appOpenUnitId: String = PROD_APP_OPEN
}
