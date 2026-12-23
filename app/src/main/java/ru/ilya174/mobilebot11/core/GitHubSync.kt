package ru.ilya174.mobilebot11.core

import android.content.Context
import android.net.Uri
import android.util.Base64
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Uploads a locally generated artifact to the configured GitHub repository.
 * The token is used only for this HTTPS request and is never logged.
 */
class GitHubSync(private val context: Context) {
    fun uploadArtifact(uri: Uri, taskId: String, token: String): String {
        require(token.isNotBlank()) { "Сначала сохрани токен GitHub в настройках приложения" }
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Не удалось прочитать HTML-файл")
        require(bytes.size <= MAX_FILE_BYTES) { "Файл слишком большой для текущей загрузки" }

        val safeId = taskId.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val path = "artifacts/$safeId.html"
        val existingSha = findExistingSha(path, token)
        val payload = JSONObject().apply {
            put("message", if (existingSha == null) {
                "Add MobileBot11 generated HTML artifact"
            } else {
                "Update MobileBot11 generated HTML artifact"
            })
            put("branch", BRANCH)
            put("content", Base64.encodeToString(bytes, Base64.NO_WRAP))
            if (existingSha != null) put("sha", existingSha)
        }

        val connection = (URL("$API/repos/$REPOSITORY/contents/$path").openConnection() as HttpURLConnection).apply {
            requestMethod = "PUT"
            connectTimeout = 10000
            readTimeout = 30000
            doOutput = true
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }

        try {
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val message = runCatching { JSONObject(response).optString("message") }.getOrNull()
                throw IllegalStateException(
                    when (code) {
                        401, 403 -> "GitHub отклонил токен или ему не хватает прав (HTTP $code)"
                        404 -> "Репозиторий не найден или токен не имеет к нему доступа (HTTP 404)"
                        else -> "GitHub вернул HTTP $code: ${message.orEmpty()}".trim()
                    }
                )
            }
            val content = JSONObject(response).optJSONObject("content")
            return content?.optString("html_url")?.takeIf { it.isNotBlank() }
                ?: "https://github.com/$REPOSITORY/blob/$BRANCH/$path"
        } finally {
            connection.disconnect()
        }
    }

    private fun findExistingSha(path: String, token: String): String? {
        val connection = (URL("$API/repos/$REPOSITORY/contents/$path?ref=$BRANCH")
            .openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10000
            readTimeout = 20000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("Authorization", "Bearer $token")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
        }
        try {
            val code = connection.responseCode
            if (code == 404) return null
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException("Не удалось проверить файл в GitHub (HTTP $code)")
            }
            return JSONObject(response).optString("sha").takeIf { it.isNotBlank() }
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val REPOSITORY = "ilya174/mobilebot11"
        const val BRANCH = "main"
        const val API = "https://api.github.com"
        const val MAX_FILE_BYTES = 5 * 1024 * 1024
    }
}
