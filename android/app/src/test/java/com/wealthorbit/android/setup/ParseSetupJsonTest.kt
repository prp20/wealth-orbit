package com.wealthorbit.android.setup

import org.junit.Assert.assertEquals
import org.junit.Test

class ParseSetupJsonTest {
    @Test
    fun parsesCanonicalKeys() {
        val cfg = parseSetupJson(
            """
            {
              "pooler_url": "postgresql://android@host/db",
              "encryption_secret": "sec",
              "vault_user_id": "11111111-1111-1111-1111-111111111111",
              "groq_api_key": "gsk"
            }
            """.trimIndent(),
        )
        assertEquals("postgresql://android@host/db", cfg.poolerUrl)
        assertEquals("sec", cfg.encryptionSecret)
        assertEquals("gsk", cfg.groqApiKey)
    }

    @Test
    fun acceptsEnvStyleKeys() {
        val cfg = parseSetupJson(
            """
            {
              "ANDROID_DATABASE_URL": "jdbc:postgresql://x",
              "PORTFOLIO_ENCRYPTION_SECRET": "s",
              "VAULT_USER_ID": "u",
              "GROQ_API_KEY": ""
            }
            """.trimIndent(),
        )
        assertEquals("jdbc:postgresql://x", cfg.poolerUrl)
        assertEquals("u", cfg.vaultUserId)
    }
}
