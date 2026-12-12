package com.apexenem.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.test.core.app.ApplicationProvider
import com.apexenem.android.data.Backend
import com.apexenem.android.ui.screens.*
import com.apexenem.android.ui.theme.*
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w390dp-h2400dp-xxhdpi")
class ScreensShot {
    private fun shot(name: String, content: @Composable () -> Unit) {
        Backend.init(ApplicationProvider.getApplicationContext())
        ThemePrefs.init(ApplicationProvider.getApplicationContext()); ThemePrefs.mode = ThemeMode.Dark
        captureRoboImage("build/shots/$name.png") { ApexEnemTheme { Box(Modifier.fillMaxSize().background(ApexColors.Slate50)) { content() } } }
    }
    @Test fun dashboard() = shot("dashboard") { DashboardContent(DashData("Fernando Anderson", 1000, 3, 3, 1250, emptyList(), emptyList(), emptyList()), "Fernando") }
    @Test fun redacao() = shot("redacao") { RedacaoScreen() }
    @Test fun simulado() = shot("simulado") { SimuladoScreen() }
}
