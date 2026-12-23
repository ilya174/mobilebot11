package ru.ilya174.mobilebot11.core

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Turns a user request into a bounded, multi-file web project using only
 * the local llama.cpp OpenAI-compatible endpoint.
 */
class LocalProjectGenerator(
    private val baseUrl: String = "http://127.0.0.1:8080"
) {
    fun generate(description: String): GeneratedProject {
        require(description.isNotBlank()) { "Опиши, какой проект нужно создать" }
        require(description.length <= 2000) { "Описание задачи слишком длинное (максимум 2000 символов)" }

        val model = resolveModel()
        val payload = JSONObject().apply {
            put("model", model)
            put("temperature", 0.2)
            put("max_tokens", 1600)
            put("messages", JSONArray().put(
                JSONObject()
                    .put("role", "system")
                    .put("content", SYSTEM_PROMPT)
            ).put(
                JSONObject()
                    .put("role", "user")
                    .put("content", "Создай готовый небольшой веб-проект по заданию пользователя. Задание: " + description)
            ))
        }

        val response = JSONObject(request("/v1/chat/completions", "POST", payload.toString()))
        val raw = response.getJSONArray("choices")
            .getJSONObject(0)
            .getJSONObject("message")
            .optString("content")
            .trim()

        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        require(start >= 0 && end > start) {
            "Локальная модель не вернула JSON проекта. Попробуй сократить или уточнить задание."
        }

        val json = JSONObject(raw.substring(start, end + 1))
        val fileArray = json.optJSONArray("files") ?: JSONArray()
        val files = buildList {
            for (index in 0 until fileArray.length()) {
                val item = fileArray.optJSONObject(index) ?: continue
                val path = item.optString("path").trim()
                val content = item.optString("content")
                if (path.isNotBlank() && content.isNotBlank()) add(ProjectFile(path, content))
            }
        }

        return ProjectValidator.validate(
            GeneratedProject(
                name = json.optString("name").ifBlank { "MobileBot11 project" },
                summary = json.optString("summary").ifBlank { "Generated local web project" },
                files = files
            )
        )
    }

    private fun resolveModel(): String {
        val json = JSONObject(request("/v1/models", "GET"))
        return json.getJSONArray("data").getJSONObject(0).getString("id")
    }

    private fun request(path: String, method: String, body: String? = null): String {
        val connection = (URL(baseUrl.trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 3000
            readTimeout = 180000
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
                throw IllegalStateException("Локальная модель ответила HTTP $code")
            }
            return text
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val SYSTEM_PROMPT = """Ты опытный разработчик небольших веб-проектов. Верни только один корректный JSON-объект без Markdown и пояснений.
Формат: {"name":"имя проекта","summary":"краткое описание","files":[{"path":"index.html","content":"полный код файла"},{"path":"styles.css","content":"полный код файла"},{"path":"app.js","content":"полный код файла"}]}.
Создай 3-5 законченных файлов. index.html обязателен. Используй обычные HTML, CSS и JavaScript без сборщиков, внешних CDN, библиотек и сетевых зависимостей. Интерфейс должен быть адаптивным, аккуратным и доступным с телефона. Все кнопки должны выполнять понятное действие. Не используй серверные команды, секреты, токены, абсолютные пути, ../, скрытые файлы или бинарные данные. Пиши содержимое файлов как корректные JSON-строки с экранированием кавычек и переносов строк. Не сокращай код многоточиями. Весь пользовательский текст — на русском, если пользователь не попросил другой язык."""
    }
}
