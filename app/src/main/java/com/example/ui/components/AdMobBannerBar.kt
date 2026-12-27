package com.example.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ads.AdMobManager
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError

/**
 * Policy-compliant anchored adaptive Google AdMob banner bar for Jetpack Compose.
 *
 * Automatically sizes itself to the container width, waits until the Mobile Ads SDK has finished
 * initializing, forwards Android lifecycle events (`pause` / `resume` / `destroy`) to prevent
 * leaks, and collapses cleanly if an ad fails to load or while in preview/inspection mode.
 */
@Composable
fun AdMobBannerBar(
    modifier: Modifier = Modifier,
    adUnitId: String = AdMobManager.BANNER_AD_UNIT_ID
) {
    if (LocalInspectionMode.current) return

    val isSdkReady by AdMobManager.isSdkInitialized.collectAsStateWithLifecycle()
    if (!isSdkReady) return

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var adLoadedOrLoading by remember { mutableStateOf(true) }

    if (!adLoadedOrLoading) return

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .testTag("admob_banner_container")
    ) {
        val quantizedWidthDp = ((maxWidth.value.toInt().coerceAtLeast(320)) / 24) * 24
        val adView = remember(context, adUnitId, quantizedWidthDp) {
            runCatching {
                val adaptiveSize = runCatching {
                    AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(context, quantizedWidthDp)
                }.getOrDefault(AdSize.BANNER)

                AdView(context).apply {
                    setAdSize(adaptiveSize)
                    this.adUnitId = adUnitId
                    adListener = object : AdListener() {
                        override fun onAdLoaded() {
                            adLoadedOrLoading = true
                        }

                        override fun onAdFailedToLoad(error: LoadAdError) {
                            adLoadedOrLoading = false
                        }
                    }
                    loadAd(AdRequest.Builder().build())
                }
            }.getOrNull()
        }

        if (adView != null) {
            DisposableEffect(lifecycleOwner, adView) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_RESUME -> runCatching { adView.resume() }
                        Lifecycle.Event.ON_PAUSE -> runCatching { adView.pause() }
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                    runCatching { adView.destroy() }
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        AndroidView(
                            factory = { adView },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}
