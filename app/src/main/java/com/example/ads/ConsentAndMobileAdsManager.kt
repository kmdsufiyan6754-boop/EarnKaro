package com.example.ads

import android.app.Activity
import android.content.Context
import android.util.Log
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.RequestConfiguration
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

sealed interface AdLoadState {
    data object Idle : AdLoadState
    data object Loading : AdLoadState
    data object Ready : AdLoadState
    data object Showing : AdLoadState
    data class Error(val message: String) : AdLoadState
}

class ConsentAndMobileAdsManager(private val appContext: Context) {

    private val consentInfo: ConsentInformation =
        UserMessagingPlatform.getConsentInformation(appContext)

    private val isMobileAdsInitialized = AtomicBoolean(false)

    private val _canRequestAds = MutableStateFlow(consentInfo.canRequestAds())
    val canRequestAds: StateFlow<Boolean> = _canRequestAds.asStateFlow()

    private val _isPrivacyOptionsRequired = MutableStateFlow(
        consentInfo.privacyOptionsRequirementStatus ==
            ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
    )
    val isPrivacyOptionsRequired: StateFlow<Boolean> = _isPrivacyOptionsRequired.asStateFlow()

    private val _isSdkInitialized = MutableStateFlow(false)
    val isSdkInitialized: StateFlow<Boolean> = _isSdkInitialized.asStateFlow()

    fun gatherConsent(activity: Activity, onConsentReady: () -> Unit = {}) {
        val params = ConsentRequestParameters.Builder()
            .setTagForUnderAgeOfConsent(false)
            .build()

        consentInfo.requestConsentInfoUpdate(
            activity,
            params,
            {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { loadAndShowError ->
                    if (loadAndShowError != null) {
                        Log.w(TAG, "UMP consent form notice: ${loadAndShowError.message}")
                    }
                    refreshConsentFlags(onConsentReady)
                }
            },
            { requestError ->
                Log.w(TAG, "UMP consent info update failed: ${requestError.message}")
                refreshConsentFlags(onConsentReady)
            }
        )

        if (consentInfo.canRequestAds()) {
            initializeMobileAdsIfAllowed()
        }
    }

    fun showPrivacyOptionsForm(activity: Activity, onDismissed: (String?) -> Unit = {}) {
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { formError ->
            refreshConsentFlags()
            onDismissed(formError?.message)
        }
    }

    private fun refreshConsentFlags(onConsentReady: () -> Unit = {}) {
        _canRequestAds.value = consentInfo.canRequestAds()
        _isPrivacyOptionsRequired.value =
            consentInfo.privacyOptionsRequirementStatus ==
                ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED

        if (_canRequestAds.value) {
            initializeMobileAdsIfAllowed()
            onConsentReady()
        }
    }

    fun initializeMobileAdsIfAllowed() {
        if (!_canRequestAds.value) return
        if (isMobileAdsInitialized.getAndSet(true)) return

        if (AdMobConfig.isTestMode) {
            MobileAds.setRequestConfiguration(
                RequestConfiguration.Builder().build()
            )
        }
        MobileAds.initialize(appContext) {
            Log.d(TAG, "Google Mobile Ads SDK initialized (testMode=${AdMobConfig.isTestMode})")
            _isSdkInitialized.value = true
        }
    }

    private companion object {
        const val TAG = "EarnKaroConsentAds"
    }
}
