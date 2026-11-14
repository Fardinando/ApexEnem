package com.apexenem.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.apexenem.android.ui.nav.AppNavHost
import com.apexenem.android.ui.theme.ApexEnemTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ApexEnemTheme {
                AppNavHost()
            }
        }
    }
}
