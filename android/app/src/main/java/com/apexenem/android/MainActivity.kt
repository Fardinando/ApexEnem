package com.apexenem.android

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.apexenem.android.ui.nav.AppNavHost
import com.apexenem.android.ui.theme.ApexEnemTheme
import com.google.android.gms.ads.MobileAds

// AppCompatActivity (= FragmentActivity): exigido pelo HCaptcha.getClient().
class MainActivity : AppCompatActivity() {
    override fun onStart() { super.onStart(); com.apexenem.android.data.Notify.appVisible = true }

    override fun onStop() {
        super.onStop()
        com.apexenem.android.data.Notify.appVisible = false
        // Troca o icone so ao sair: trocar com o app na frente pode fechar a tela em alguns celulares
        if (!isChangingConfigurations) com.apexenem.android.data.IconSwitcher.apply(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // AdMob init (async, nao bloqueia).
        com.apexenem.android.ui.theme.ThemePrefs.init(this)
        com.apexenem.android.data.Backend.init(this)
        runCatching { MobileAds.initialize(this) {} }
        com.apexenem.android.data.Notify.init(this)
        setContent {
            ApexEnemTheme {
                AppNavHost()
            }
        }
    }
}
