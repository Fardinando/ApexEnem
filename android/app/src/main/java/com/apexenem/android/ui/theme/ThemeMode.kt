package com.apexenem.android.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class ThemeMode { System, Light, Dark }

// State global simples (sem DataStore pra manter o mockup leve).
// Default: System.
object ThemePrefs {
    private val _mode = mutableStateOf(ThemeMode.System)
    var mode: ThemeMode
        get() = _mode.value
        set(value) { _mode.value = value }
}
