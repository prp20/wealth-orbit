package com.wealthorbit.android.agent

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

@Serializable
data class ChatMessage(
    val role: String,
    val content: String,
)

@Serializable
data class ChatRequest(
    val model: String,
    val messages: List<ChatMessage>,
    val temperature: Double = 0.2,
    @kotlinx.serialization.SerialName("max_completion_tokens")
    val maxCompletionTokens: Int = 2048,
)

@Serializable
data class ChatChoice(
    val message: ChatMessage,
)

@Serializable
data class ChatResponse(
    val choices: List<ChatChoice> = emptyList(),
)

class GroqClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build(),
    private val json: Json = Json { ignoreUnknownKeys = true },
    private val endpoint: String = "https://api.groq.com/openai/v1/chat/completions",
    // Groq retired llama-3.3-70b-versatile on 16 Aug 2026.
    // Recommended replacement, also the glossary default on the PC.
    private val model: String = "openai/gpt-oss-120b",
) {
    fun chat(apiKey: String, messages: List<ChatMessage>): String {
        require(apiKey.isNotBlank()) { "Groq API key is required" }
        val body = json.encodeToString(
            ChatRequest(model = model, messages = messages),
        )
        val request = Request.Builder()
            .url(endpoint)
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
        var lastError = "Groq request failed"
        repeat(MAX_ATTEMPTS) { attempt ->
            http.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (response.isSuccessful) {
                    val parsed = json.decodeFromString(ChatResponse.serializer(), raw)
                    val content = parsed.choices.firstOrNull()?.message?.content
                    if (!content.isNullOrBlank()) return content
                    lastError = "Groq returned no answer"
                } else {
                    lastError = "Groq HTTP ${response.code}: ${raw.take(300)}"
                    val retryable = raw.contains("tool_use_failed")
                    if (!retryable || attempt == MAX_ATTEMPTS - 1) {
                        throw IllegalStateException(lastError)
                    }
                }
            }
        }
        throw IllegalStateException(lastError)
    }

    private companion object {
        // gpt-oss can occasionally emit a tool call even though this app sends no tools.
        // Groq rejects that generation with tool_use_failed; a retry usually succeeds.
        const val MAX_ATTEMPTS = 3
    }

    /** Test helper: build the exact JSON body without calling the network. */
    fun requestJson(messages: List<ChatMessage>): String =
        json.encodeToString(ChatRequest(model = model, messages = messages))
}
