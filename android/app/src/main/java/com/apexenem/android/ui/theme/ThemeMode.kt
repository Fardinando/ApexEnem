package com.apexenem.android.ui.theme

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class ThemeMode { System, Light, Dark }

/** Preferencia de tema persistida em SharedPreferences (sobrevive ao fechar o app). */
object ThemePrefs {
    private val _mode = mutableStateOf(ThemeMode.System)
    private val _dark = mutableStateOf(false)
    private var prefs: android.content.SharedPreferences? = null

    fun init(ctx: Context) {
        prefs = ctx.getSharedPreferences("apex_prefs", Context.MODE_PRIVATE)
        _mode.value = runCatching { ThemeMode.valueOf(prefs!!.getString("theme", "System")!!) }.getOrDefault(ThemeMode.System)
    }

    var mode: ThemeMode
        get() = _mode.value
        set(value) { _mode.value = value; prefs?.edit()?.putString("theme", value.name)?.apply() }

    /** Tema efetivo (resolvido pelo ApexEnemTheme). */
    var isDark: Boolean
        get() = _dark.value
        set(value) { if (_dark.value != value) _dark.value = value }
}
