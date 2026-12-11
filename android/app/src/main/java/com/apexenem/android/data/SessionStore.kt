package com.apexenem.android.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "apex_session")

object SessionKeys {
    val ACCESS_TOKEN = stringPreferencesKey("access_token")
    val REFRESH_TOKEN = stringPreferencesKey("refresh_token")
    val USER_EMAIL = stringPreferencesKey("user_email")
    val USER_NAME = stringPreferencesKey("user_name")
}

data class Session(
    val accessToken: String?,
    val refreshToken: String?,
    val email: String?,
    val name: String?,
) {
    val isLoggedIn: Boolean get() = !accessToken.isNullOrBlank()
}

class SessionStore(private val ctx: Context) {
    val flow: Flow<Session> = ctx.dataStore.data.map { prefs ->
        Session(
            prefs[SessionKeys.ACCESS_TOKEN],
            prefs[SessionKeys.REFRESH_TOKEN],
            prefs[SessionKeys.USER_EMAIL],
            prefs[SessionKeys.USER_NAME],
        )
    }

    suspend fun current(): Session = flow.first()

    suspend fun save(session: ApexApi.AuthSession) {
        val email = ApexApi.userEmailFromToken(session.access_token)
        val name = ApexApi.userNameFromToken(session.access_token) ?: email?.substringBefore("@")
        ctx.dataStore.edit {
            it[SessionKeys.ACCESS_TOKEN] = session.access_token
            it[SessionKeys.REFRESH_TOKEN] = session.refresh_token
            if (email != null) it[SessionKeys.USER_EMAIL] = email
            if (name != null) it[SessionKeys.USER_NAME] = name
        }
    }

    suspend fun clear() {
        ctx.dataStore.edit { it.clear() }
    }
}
