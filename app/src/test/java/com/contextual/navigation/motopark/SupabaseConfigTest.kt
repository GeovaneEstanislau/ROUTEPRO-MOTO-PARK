package com.contextual.navigation.motopark

import com.contextual.navigation.motopark.data.SupabaseConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class SupabaseConfigTest {

    @Test
    fun providesStandardPostgrestHeaders() {
        val credentials = SupabaseConfig.requireCredentials(
            url = "https://example.supabase.co/",
            anonKey = "publishable-test-key"
        )

        assertEquals("https://example.supabase.co", credentials.url)
        assertEquals(
            mapOf(
                "apikey" to "publishable-test-key",
                "Authorization" to "Bearer publishable-test-key",
                "Content-Type" to "application/json",
                "Prefer" to "return=representation"
            ),
            SupabaseConfig.defaultHeaders(credentials)
        )
    }

    @Test
    fun rejectsMissingCredentialsWithoutIncludingValuesInTheError() {
        val exception = assertThrows(IllegalStateException::class.java) {
            SupabaseConfig.requireCredentials(url = "", anonKey = "")
        }

        assertEquals(
            "Configure SUPABASE_URL no local.properties ou no ambiente de build.",
            exception.message
        )
    }
}
