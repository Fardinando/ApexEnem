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
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // AdMob init (async, nao bloqueia).
        com.apexenem.android.ui.theme.ThemePrefs.init(this)
        com.apexenem.android.data.Backend.init(this)
        runCatching { MobileAds.initialize(this) {} }
        setContent {
            ApexEnemTheme {
                AppNavHost()
            }
        }
    }
}
