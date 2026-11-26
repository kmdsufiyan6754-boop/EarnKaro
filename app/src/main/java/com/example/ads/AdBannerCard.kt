package com.example.ads

import android.content.res.Resources
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.ui.theme.LiquidGlassCard
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError

@Composable
fun AdBannerCard(
    canRequestAds: Boolean,
    modifier: Modifier = Modifier
) {
    if (!canRequestAds) return

    val context = LocalContext.current
    var loadState by remember { mutableStateOf<AdLoadState>(AdLoadState.Loading) }
    var reloadTrigger by remember { mutableIntStateOf(0) }

    val adWidthDp = remember {
        val metrics = Resources.getSystem().displayMetrics
        ((metrics.widthPixels / metrics.density).toInt() - 64).coerceAtLeast(300)
    }

    val adView = remember(reloadTrigger) {
        AdView(context).apply {
            adUnitId = AdMobConfig.bannerUnitId
            setAdSize(
                AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(context, adWidthDp)
            )
            adListener = object : AdListener() {
                override fun onAdLoaded() {
                    loadState = AdLoadState.Ready
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    loadState = AdLoadState.Error(error.message)
                }
            }
            loadAd(AdRequest.Builder().build())
        }
    }

    DisposableEffect(adView) {
        onDispose { adView.destroy() }
    }

    LiquidGlassCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("admob_banner_card"),
        contentPadding = 12.dp
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (AdMobConfig.isTestMode) "Sponsored • Test Ad" else "Sponsored",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (loadState is AdLoadState.Error) {
                    TextButton(
                        onClick = {
                            loadState = AdLoadState.Loading
                            reloadTrigger++
                        }
                    ) {
                        Text("Retry")
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                AndroidView(
                    factory = { adView },
                    modifier = Modifier.fillMaxWidth()
                )
                if (loadState is AdLoadState.Loading) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    }
                }
            }

            if (loadState is AdLoadState.Error) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Banner unavailable: ${(loadState as AdLoadState.Error).message}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
