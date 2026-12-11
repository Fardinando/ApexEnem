package com.apexenem.android.data

import androidx.fragment.app.FragmentActivity
import com.apexenem.android.BuildConfig
import com.hcaptcha.sdk.HCaptcha
import com.hcaptcha.sdk.HCaptchaConfig
import com.hcaptcha.sdk.HCaptchaSize
import com.hcaptcha.sdk.HCaptchaTheme
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

object HCaptchaHelper {
    val siteKey: String get() = BuildConfig.HCAPTCHA_SITE_KEY
    val isEnabled: Boolean get() = siteKey.isNotBlank()
    var lastError: String? = null

    /** Mostra o desafio hCaptcha e devolve o token (ou null se falhar/cancelar). */
    suspend fun verify(activity: FragmentActivity, darkTheme: Boolean = false): String? {
        if (!isEnabled) return null
        return suspendCancellableCoroutine { cont ->
            val config = HCaptchaConfig.builder()
                .siteKey(siteKey)
                // A site key so aceita os dominios cadastrados no painel hCaptcha; o app se apresenta como o site.
                .host("apexenem.com.br")
                .size(HCaptchaSize.NORMAL)
                .theme(if (darkTheme) HCaptchaTheme.DARK else HCaptchaTheme.LIGHT)
                .loading(true)
                .hideDialog(false)
                .build()
            val client = HCaptcha.getClient(activity).setup(config)
            client.addOnSuccessListener { response ->
                if (cont.isActive) cont.resume(response.tokenResult)
            }
            client.addOnFailureListener { e ->
                lastError = e.message ?: e.hCaptchaError.toString()
                if (cont.isActive) cont.resume(null)
            }
            runCatching { client.verifyWithHCaptcha() }.onFailure { if (cont.isActive) cont.resume(null) }
        }
    }
}
