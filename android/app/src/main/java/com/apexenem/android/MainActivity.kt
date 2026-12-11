package com.apexenem.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.apexenem.android.ui.nav.AppNavHost
import com.apexenem.android.ui.theme.ApexEnemTheme
import com.google.android.gms.ads.MobileAds

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // AdMob init (async, nao bloqueia).
        runCatching { MobileAds.initialize(this) {} }
        setContent {
            ApexEnemTheme {
                AppNavHost()
            }
        }
    }
}
