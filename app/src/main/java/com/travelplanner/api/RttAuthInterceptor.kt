package com.travelplanner.api

import android.util.Base64
import com.google.gson.JsonParser
import com.travelplanner.repository.SettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import java.time.Instant

class RttAuthInterceptor(private val settingsRepository: SettingsRepository) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val originalRequest = chain.request()
        val requestUrl = originalRequest.url

        // Prevent recursive intercept on the token exchange endpoint itself
        if (requestUrl.encodedPath == "/api/get_access_token") {
            return chain.proceed(originalRequest)
        }

        // Read credentials synchronously on the background OkHttp thread
        val username = runBlocking { settingsRepository.apiUsernameFlow.first() }.trim()
        val password = runBlocking { settingsRepository.apiPasswordFlow.first() }.trim()

        val builder = originalRequest.newBuilder()

        if (username.isNotEmpty() && password.isNotEmpty()) {
            // Use Basic Auth if both username and password are provided
            val credentials = "$username:$password"
            val base64Credentials = Base64.encodeToString(
                credentials.toByteArray(Charsets.UTF_8),
                Base64.NO_WRAP
            )
            builder.header("Authorization", "Basic $base64Credentials")
        } else if (password.isNotEmpty()) {
            // Use Bearer Token (Refresh Token / Access Token Flow)
            val accessToken = getOrFetchAccessToken(chain, password)
            if (accessToken.isNotEmpty()) {
                builder.header("Authorization", "Bearer $accessToken")
            } else {
                builder.header("Authorization", "Bearer $password")
            }
        }

        return chain.proceed(builder.build())
    }

    private fun getOrFetchAccessToken(chain: Interceptor.Chain, refreshToken: String): String {
        synchronized(this) {
            val cachedToken = runBlocking { settingsRepository.apiCachedAccessTokenFlow.first() }.trim()
            val expiry = runBlocking { settingsRepository.apiAccessTokenExpiryFlow.first() }
            val currentTime = System.currentTimeMillis()

            // 1 minute buffer to be safe against timing differences
            if (cachedToken.isNotEmpty() && (currentTime < expiry - 60000L)) {
                return cachedToken
            }

            // Expiry is in the past, or cache is empty - fetch new token
            val tokenRequest = Request.Builder()
                .url("https://data.rtt.io/api/get_access_token")
                .header("Authorization", "Bearer $refreshToken")
                .get()
                .build()

            var response: Response? = null
            try {
                response = chain.proceed(tokenRequest)
                if (response.isSuccessful) {
                    val bodyString = response.body?.string() ?: ""
                    if (bodyString.isNotEmpty()) {
                        val json = JsonParser.parseString(bodyString).asJsonObject
                        val newToken = json.get("token")?.asString ?: ""
                        val validUntilStr = json.get("validUntil")?.asString ?: ""

                        val expiryMs = if (validUntilStr.isNotEmpty()) {
                            Instant.parse(validUntilStr).toEpochMilli()
                        } else {
                            System.currentTimeMillis() + 3600000L
                        }

                        if (newToken.isNotEmpty()) {
                            runBlocking {
                                settingsRepository.saveCachedAccessToken(newToken, expiryMs)
                            }
                            return newToken
                        }
                    }
                }
            } catch (e: Exception) {
                // Network or parsing error, fallback below
            } finally {
                response?.close()
            }

            // Fallback: If exchange failed (could be a long-life access token, or api is down)
            // Cache the original refresh/long-life token as the access token for 1 hour to prevent constant token-exchange spamming
            val fallbackExpiry = System.currentTimeMillis() + 3600000L
            runBlocking {
                settingsRepository.saveCachedAccessToken(refreshToken, fallbackExpiry)
            }
            return refreshToken
        }
    }
}
