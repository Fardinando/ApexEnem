package com.apexenem.android.data

import android.app.Activity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.apexenem.android.BuildConfig
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.RequestConfiguration
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Carteira de moedas. O servidor e a fonte da verdade (igual coins.ts): ele cobra cada
 * tarefa de IA e devolve 402 quando falta saldo. Aqui so espelhamos o saldo e
 * abrimos o aviso "moedas insuficientes" (CoinGateModal do web).
 */
object Wallet {
    var coins by mutableStateOf<Int?>(null)
    var plan by mutableStateOf("free")
    /** true => mostra o dialogo de moedas insuficientes. */
    var gateOpen by mutableStateOf(false)

    val adsEnabled get() = plan == "free"

    suspend fun refresh() {
        runCatching {
            val w = (Backend.apiGet("/api/wallet") as kotlinx.serialization.json.JsonObject)["wallet"]
            coins = w.int("coins"); plan = w.str("plan") ?: "free"
        }
    }

    /** POST /api/wallet/reward (+5). Devolve mensagem para o usuario. */
    suspend fun claimReward(): String = try {
        val w = (Backend.apiPost("/api/wallet/reward", kotlinx.serialization.json.JsonObject(emptyMap())) as kotlinx.serialization.json.JsonObject)["wallet"]
        coins = w.int("coins"); "+5 moedas! Saldo: ${coins ?: 0}"
    } catch (e: Backend.ApiException) { e.message ?: "Não foi possível creditar." }

    /** Carrega e exibe um anuncio recompensado; true se o usuario ganhou a recompensa. */
    suspend fun showRewardedAd(activity: Activity): Boolean {
        // Só liga o AdMob aqui, com a idade já conferida. Sempre sem personalização.
        MobileAds.setRequestConfiguration(MobileAds.getRequestConfiguration().toBuilder().setTagForUnderAgeOfConsent(
            if (Account.isAdult) RequestConfiguration.TAG_FOR_UNDER_AGE_OF_CONSENT_FALSE else RequestConfiguration.TAG_FOR_UNDER_AGE_OF_CONSENT_TRUE
        ).build())
        runCatching { MobileAds.initialize(activity) {} }
        val request = AdRequest.Builder()
            .addNetworkExtrasBundle(com.google.ads.mediation.admob.AdMobAdapter::class.java, android.os.Bundle().apply { putString("npa", "1") })
            .build()
        val ad = suspendCancellableCoroutine<RewardedAd?> { cont ->
            RewardedAd.load(activity, BuildConfig.ADMOB_REWARDED_ID, request, object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) { if (cont.isActive) cont.resume(ad) }
                override fun onAdFailedToLoad(e: LoadAdError) { if (cont.isActive) cont.resume(null) }
            })
        } ?: return false
        return suspendCancellableCoroutine { cont ->
            var earned = false
            ad.fullScreenContentCallback = object : com.google.android.gms.ads.FullScreenContentCallback() {
                override fun onAdDismissedFullScreenContent() { if (cont.isActive) cont.resume(earned) }
                override fun onAdFailedToShowFullScreenContent(e: com.google.android.gms.ads.AdError) { if (cont.isActive) cont.resume(false) }
            }
            ad.show(activity) { earned = true }
        }
    }
}
