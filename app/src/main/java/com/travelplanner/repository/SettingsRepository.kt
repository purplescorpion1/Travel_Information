package com.travelplanner.repository

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "travel_planner_settings")

class SettingsRepository(private val context: Context) {

    companion object {
        private val API_USERNAME_KEY = stringPreferencesKey("rtt_api_username")
        private val API_PASSWORD_KEY = stringPreferencesKey("rtt_api_password")
        private val API_CACHED_ACCESS_TOKEN_KEY = stringPreferencesKey("rtt_api_cached_access_token")
        private val API_ACCESS_TOKEN_EXPIRY_KEY = longPreferencesKey("rtt_api_access_token_expiry")
    }

    val apiUsernameFlow: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[API_USERNAME_KEY] ?: ""
    }

    val apiPasswordFlow: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[API_PASSWORD_KEY] ?: ""
    }

    val apiCachedAccessTokenFlow: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[API_CACHED_ACCESS_TOKEN_KEY] ?: ""
    }

    val apiAccessTokenExpiryFlow: Flow<Long> = context.dataStore.data.map { preferences ->
        preferences[API_ACCESS_TOKEN_EXPIRY_KEY] ?: 0L
    }

    suspend fun saveApiCredentials(username: String, token: String) {
        context.dataStore.edit { preferences ->
            preferences[API_USERNAME_KEY] = username
            preferences[API_PASSWORD_KEY] = token
            // Clear cache when new credentials are saved
            preferences.remove(API_CACHED_ACCESS_TOKEN_KEY)
            preferences.remove(API_ACCESS_TOKEN_EXPIRY_KEY)
        }
    }

    suspend fun saveCachedAccessToken(token: String, expiryEpochMs: Long) {
        context.dataStore.edit { preferences ->
            preferences[API_CACHED_ACCESS_TOKEN_KEY] = token
            preferences[API_ACCESS_TOKEN_EXPIRY_KEY] = expiryEpochMs
        }
    }

    suspend fun clearApiCredentials() {
        context.dataStore.edit { preferences ->
            preferences.remove(API_USERNAME_KEY)
            preferences.remove(API_PASSWORD_KEY)
            preferences.remove(API_CACHED_ACCESS_TOKEN_KEY)
            preferences.remove(API_ACCESS_TOKEN_EXPIRY_KEY)
        }
    }
}
