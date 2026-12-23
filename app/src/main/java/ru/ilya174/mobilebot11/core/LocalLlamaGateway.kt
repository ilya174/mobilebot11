package ru.ilya174.mobilebot11.core

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Connects only to the local llama.cpp server on this device.
 * No cloud endpoint or external host is used.
 */
class LocalLlamaGateway(
    private val baseUrl: String = "http://127.0.0.1:8080"
) {
    fun createPlan(description: String): List<String> {
        val model = resolveModel()
        val payload = JSONObject().apply {
            put("model", model)
            put("temperature", 0.2)
            put("max_tokens", 300)
            put("messages", org.json.JSONArray().put(
                JSONObject()
                    .put("role", "system")
                    .put("content", "Ты планировщик задач. Ответь по-русски. Составь от 3 до 6 коротких последовательных шагов. Каждый шаг — отдельная строка, без вступления и нумерации.")
            ).put(
                JSONObject()
                    .put("role", "user")
                    .put("content", "Составь план выполнения задачи: " + description)
            ))
        }

        val response = request("/v1/chat/completions", "POST", payload.toString())
        val content = JSONObject(response)
            .getJSONArray("choices")
            .getJSONObject(0)
            .getJSONObject("message")
            .optString("content")
        val steps = content.lines()
            .map { it.trim().replace(Regex("^[-*•0-9.) ]+"), "").trim() }
            .filter { it.length >= 3 }
            .distinct()
            .take(8)

        if (steps.size < 2) throw IllegalStateException("Локальная модель вернула неполный план")
        return steps
    }

    private fun resolveModel(): String {
        return try {
            val response = JSONObject(request("/v1/models", "GET"))
            response.getJSONArray("data").getJSONObject(0).getString("id")
        } catch (_: Exception) {
            "local-model"
        }
    }

    private fun request(path: String, method: String, body: String? = null): String {
        val connection = (URL(baseUrl + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 2500
            readTimeout = 45000
            setRequestProperty("Accept", "application/json")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        try {
            if (body != null) {
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException("llama.cpp ответил HTTP $code")
            }
            return text
        } finally {
            connection.disconnect()
        }
    }
}
