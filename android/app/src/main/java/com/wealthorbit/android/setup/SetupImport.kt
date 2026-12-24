package com.wealthorbit.android.setup

import com.wealthorbit.android.db.AppConfig
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private val json = Json { ignoreUnknownKeys = true }

private fun JsonObject.string(vararg keys: String): String {
    for (key in keys) {
        val value = this[key] ?: continue
        val text = (value as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
        if (text.isNotBlank()) return text
    }
    return ""
}

fun parseSetupJson(text: String): AppConfig {
    val root = json.parseToJsonElement(text).jsonObject
    val pooler = root.string("pooler_url", "ANDROID_DATABASE_URL")
    val secret = root.string("encryption_secret", "PORTFOLIO_ENCRYPTION_SECRET")
    val userId = root.string("vault_user_id", "VAULT_USER_ID")
    val groq = root.string("groq_api_key", "GROQ_API_KEY")
    val mfPooler = root.string("mf_pooler_url", "ANDROID_MF_DATABASE_URL")
    require(pooler.isNotBlank()) { "pooler_url missing in setup file" }
    require(secret.isNotBlank()) { "encryption_secret missing in setup file" }
    require(userId.isNotBlank()) { "vault_user_id missing in setup file" }
    return AppConfig(
        poolerUrl = pooler,
        encryptionSecret = secret,
        vaultUserId = userId,
        groqApiKey = groq,
        mfPoolerUrl = mfPooler,
    )
}
