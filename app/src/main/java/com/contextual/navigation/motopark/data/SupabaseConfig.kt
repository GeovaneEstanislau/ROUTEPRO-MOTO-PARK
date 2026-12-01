package com.contextual.navigation.motopark.data

import com.contextual.navigation.BuildConfig
import io.ktor.http.HttpHeaders

data class SupabaseCredentials(
    val url: String,
    val anonKey: String
)

object SupabaseConfig {

    fun requireCredentials(
        url: String = BuildConfig.SUPABASE_URL,
        anonKey: String = BuildConfig.SUPABASE_ANON_KEY
    ): SupabaseCredentials {
        val normalizedUrl = url.trim().trimEnd('/')
        val normalizedKey = anonKey.trim()
        check(normalizedUrl.isNotEmpty()) { "Configure SUPABASE_URL no local.properties ou no ambiente de build." }
        check(normalizedUrl.startsWith("https://", ignoreCase = true)) {
            "SUPABASE_URL precisa usar HTTPS."
        }
        check(normalizedKey.isNotEmpty()) {
            "Configure SUPABASE_ANON_KEY no local.properties ou no ambiente de build."
        }
        return SupabaseCredentials(normalizedUrl, normalizedKey)
    }

    fun defaultHeaders(credentials: SupabaseCredentials = requireCredentials()): Map<String, String> =
        mapOf(
            "apikey" to credentials.anonKey,
            HttpHeaders.Authorization to "Bearer ${credentials.anonKey}",
            HttpHeaders.ContentType to "application/json",
            HttpHeaders.Prefer to "return=representation"
        )
}
