package com.kyrox.agent.ai

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class ChatMessage(val role: String, val content: String)
data class ModelReply(val text: String, val model: String, val keySlot: Int)

class OpenRouterClient {
    private val http = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS).readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS).build()
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    fun chat(key: String, model: String, messages: List<ChatMessage>, maxTokens: Int = 4096): String {
        require(key.startsWith("sk-or-")) { "This does not look like an OpenRouter API key." }
        val payload = JSONObject().put("model", model).put("stream", false)
            .put("max_tokens", maxTokens)
            .put("messages", JSONArray().also { arr ->
                messages.forEach { arr.put(JSONObject().put("role", it.role).put("content", it.content)) }
            })
        val request = Request.Builder().url("https://openrouter.ai/api/v1/chat/completions")
            .header("Authorization", "Bearer $key")
            .header("HTTP-Referer", "https://github.com/dikonwashere-lang/KyroX_AGENT")
            .header("X-Title", "KyroX Agent")
            .post(payload.toString().toRequestBody(jsonType)).build()
        http.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val detail = runCatching {
                    val error = JSONObject(body).optJSONObject("error")
                    val metadata = error?.optJSONObject("metadata")
                    val message = error?.optString("message").orEmpty()
                    val provider = metadata?.optString("provider_name").orEmpty()
                    val raw = metadata?.optString("raw").orEmpty()
                    listOf(message, if (provider.isNotBlank()) "provider=$provider" else "", if (raw.isNotBlank()) "provider_detail=$raw" else "").filter { it.isNotBlank() }.joinToString(" | ")
                }.getOrNull().orEmpty()
                throw IllegalStateException("OpenRouter HTTP ${response.code}: ${detail.ifBlank { body.take(1500) }}")
            }
            val root = JSONObject(body)
            return root.getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").optString("content")
                .ifBlank { "The model returned an empty response." }
        }
    }

    fun validate(key: String): String {
        val request = Request.Builder().url("https://openrouter.ai/api/v1/auth/key")
            .header("Authorization", "Bearer $key").get().build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("Key validation failed: HTTP ${response.code}")
            return "Key valid"
        }
    }
}
