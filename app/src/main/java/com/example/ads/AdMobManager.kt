package com.example.ads

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.webkit.WebView
import com.google.android.gms.ads.AdError
import java.io.File
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.RequestConfiguration
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Centralized Google AdMob integration manager for Alpha ProjectPro.
 *
 * Uses Google's official AdMob test ad unit IDs by default so live test ads render safely during
 * development without triggering invalid-traffic flags. Replace [BANNER_AD_UNIT_ID] and
 * [INTERSTITIAL_AD_UNIT_ID] (along with the manifest APPLICATION_ID) with your production AdMob
 * unit IDs prior to publishing to Google Play.
 */
object AdMobManager {
    private const val TAG = "AdMobManager"

    // Official Google AdMob test unit IDs (safe for development & emulator previews)
    const val BANNER_AD_UNIT_ID = "ca-app-pub-3940256099942544/9214589741"
    const val INTERSTITIAL_AD_UNIT_ID = "ca-app-pub-3940256099942544/1033173712"

    // Minimum interval between full-screen interstitial ads to keep UX non-intrusive
    private const val INTERSTITIAL_COOLDOWN_MS = 90_000L

    private val initialized = AtomicBoolean(false)
    private val isLoadingInterstitial = AtomicBoolean(false)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _isSdkInitialized = MutableStateFlow(false)
    val isSdkInitialized: StateFlow<Boolean> = _isSdkInitialized.asStateFlow()

    @Volatile
    private var interstitialAd: InterstitialAd? = null

    @Volatile
    private var lastInterstitialShownAtMs: Long = 0L

    fun initialize(context: Context) {
        if (!initialized.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        ioScope.launch {
            runCatching {
                if (!hasAvailableWebView()) {
                    Log.w(TAG, "Skipping AdMob initialization: Android System WebView is unavailable.")
                    return@runCatching
                }
                sanitizeWebViewVariationsCache(appContext)
                val requestConfig = RequestConfiguration.Builder()
                    .setTestDeviceIds(listOf(AdRequest.DEVICE_ID_EMULATOR))
                    .build()
                MobileAds.setRequestConfiguration(requestConfig)
                MobileAds.initialize(appContext) {
                    _isSdkInitialized.value = true
                    preloadInterstitial(appContext)
                }
            }.onFailure { err ->
                Log.w(TAG, "AdMob SDK initialization skipped or failed: ${err.message}")
            }
        }
    }

    @SuppressLint("WebViewApiAvailability")
    private fun hasAvailableWebView(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { WebView.getCurrentWebViewPackage() != null }.getOrDefault(false)
        } else {
            true
        }
    }

    /**
     * Removes zero-byte or truncated Chromium variations seed files left in private app_webview
     * storage so WebView does not repeatedly fail seed signature validation on startup.
     */
    private fun sanitizeWebViewVariationsCache(appContext: Context) {
        runCatching {
            val webViewDir = appContext.getDir("webview", Context.MODE_PRIVATE)
            if (!webViewDir.exists()) return
            listOf("variations_seed", "variations_seed_new").forEach { name ->
                val seedFile = File(webViewDir, name)
                if (seedFile.exists() && seedFile.length() == 0L) {
                    seedFile.delete()
                }
            }
        }
    }

    fun preloadInterstitial(context: Context) {
        if (!_isSdkInitialized.value) return
        if (interstitialAd != null || !isLoadingInterstitial.compareAndSet(false, true)) return
        val appContext = context.applicationContext
        mainScope.launch {
            runCatching {
                val adRequest = AdRequest.Builder().build()
                InterstitialAd.load(
                    appContext,
                    INTERSTITIAL_AD_UNIT_ID,
                    adRequest,
                    object : InterstitialAdLoadCallback() {
                        override fun onAdLoaded(ad: InterstitialAd) {
                            interstitialAd = ad
                            isLoadingInterstitial.set(false)
                        }

                        override fun onAdFailedToLoad(error: LoadAdError) {
                            interstitialAd = null
                            isLoadingInterstitial.set(false)
                            Log.d(TAG, "Interstitial ad failed to load: ${error.message}")
                        }
                    }
                )
            }.onFailure {
                isLoadingInterstitial.set(false)
            }
        }
    }

    /**
     * Shows a preloaded interstitial ad at natural export transitions (subject to cooldown)
     * and always invokes [onProceed] afterwards. If no ad is ready or cooldown has not elapsed,
     * [onProceed] runs immediately so exports are never blocked.
     */
    fun showInterstitialThen(activity: Activity?, onProceed: () -> Unit) {
        val ad = interstitialAd
        val now = SystemClock.elapsedRealtime()
        val withinCooldown = lastInterstitialShownAtMs > 0L && (now - lastInterstitialShownAtMs) < INTERSTITIAL_COOLDOWN_MS

        if (activity == null || activity.isFinishing || ad == null || withinCooldown) {
            if (activity != null && ad == null) {
                preloadInterstitial(activity)
            }
            onProceed()
            return
        }

        interstitialAd = null
        lastInterstitialShownAtMs = now
        val appContext = activity.applicationContext

        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                preloadInterstitial(appContext)
                onProceed()
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                preloadInterstitial(appContext)
                onProceed()
            }
        }

        runCatching {
            ad.show(activity)
        }.onFailure {
            preloadInterstitial(appContext)
            onProceed()
        }
    }
}
