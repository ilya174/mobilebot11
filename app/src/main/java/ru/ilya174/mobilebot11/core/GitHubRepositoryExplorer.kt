package ru.ilya174.mobilebot11.core

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class GitHubRepositoryCandidate(
    val fullName: String,
    val description: String,
    val language: String,
    val stars: Int,
    val htmlUrl: String,
    val defaultBranch: String
)

data class GitHubReadme(
    val repository: String,
    val fileName: String,
    val content: String,
    val truncated: Boolean
)

/**
 * Read-only public repository discovery.
 * README text is reference data only: this class never downloads or executes source code.
 */
class GitHubRepositoryExplorer {
    fun searchRepositories(query: String, token: String): List<GitHubRepositoryCandidate> {
        require(token.isNotBlank()) { "Сначала сохрани токен GitHub" }
        val normalized = GitHubRepositoryExplorerRules.normalizeQuery(query)
        val encoded = URLEncoder.encode(normalized, Charsets.UTF_8.name())
        val response = request("$API/search/repositories?q=$encoded&sort=stars&order=desc&per_page=$MAX_RESULTS", token)
        val items = JSONObject(response).optJSONArray("items") ?: JSONArray()
        return buildList {
            for (index in 0 until minOf(items.length(), MAX_RESULTS)) {
                val item = items.optJSONObject(index) ?: continue
                val fullName = item.optString("full_name")
                val htmlUrl = item.optString("html_url")
                if (!GitHubRepositoryExplorerRules.isValidRepositoryName(fullName)) continue
                if (!htmlUrl.startsWith("https://github.com/")) continue
                add(
                    GitHubRepositoryCandidate(
                        fullName = fullName,
                        description = item.optString("description").take(MAX_DESCRIPTION_CHARS),
                        language = item.optString("language").take(80),
                        stars = item.optInt("stargazers_count", 0).coerceAtLeast(0),
                        htmlUrl = htmlUrl,
                        defaultBranch = item.optString("default_branch").take(120)
                    )
                )
            }
        }
    }

    fun readReadme(repository: String, token: String): GitHubReadme {
        require(token.isNotBlank()) { "Сначала сохрани токен GitHub" }
        require(GitHubRepositoryExplorerRules.isValidRepositoryName(repository)) {
            "Недопустимое имя GitHub-репозитория"
        }
        val encodedName = repository.split("/").joinToString("/") {
            URLEncoder.encode(it, Charsets.UTF_8.name()).replace("+", "%20")
        }
        val response = request("$API/repos/$encodedName/readme", token)
        val json = JSONObject(response)
        require(json.optString("type") == "file") { "README не является обычным файлом" }
        val encodedContent = json.optString("content").replace("\n", "").trim()
        require(encodedContent.isNotBlank()) {
            "GitHub не вернул текст README. Возможно, файл слишком большой."
        }
        val bytes = Base64.decode(encodedContent, Base64.DEFAULT)
        require(bytes.size <= MAX_README_BYTES) { "README превышает безопасный лимит 64 КБ" }
        val content = bytes.toString(Charsets.UTF_8)
        return GitHubReadme(
            repository = repository,
            fileName = json.optString("name").take(120).ifBlank { "README" },
            content = content.take(MAX_README_CHARS),
            truncated = content.length > MAX_README_CHARS
        )
    }

    private fun request(url: String, token: String): String {
        val parsed = URL(url)
        require(parsed.protocol == "https" && parsed.host.equals(API_HOST, ignoreCase = true)) {
            "Разрешены только HTTPS-запросы к GitHub API"
        }
        val connection = (parsed.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 20_000
            instanceFollowRedirects = false
            useCaches = false
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("Authorization", "Bearer $token")
        }
        try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.use { readLimited(it, MAX_RESPONSE_BYTES) }.orEmpty()
            if (code !in 200..299) {
                val message = runCatching { JSONObject(body).optString("message") }.getOrNull().orEmpty()
                throw IllegalStateException(
                    when (code) {
                        401, 403 -> "GitHub отклонил токен или ограничил запрос (HTTP $code)"
                        404 -> "Репозиторий или README не найден (HTTP 404)"
                        422 -> "GitHub не принял поисковый запрос (HTTP 422)"
                        else -> "GitHub вернул HTTP $code: $message".trim()
                    }
                )
            }
            return body
        } finally {
            connection.disconnect()
        }
    }

    private fun readLimited(input: InputStream, limit: Int): String {
        val output = ByteArrayOutputStream(minOf(limit, 8192))
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            require(total <= limit) { "Ответ GitHub превышает безопасный лимит" }
            output.write(buffer, 0, count)
        }
        return output.toString(Charsets.UTF_8.name())
    }

    private companion object {
        const val API = "https://api.github.com"
        const val API_HOST = "api.github.com"
        const val MAX_RESULTS = 8
        const val MAX_DESCRIPTION_CHARS = 300
        const val MAX_README_BYTES = 64 * 1024
        const val MAX_README_CHARS = 48 * 1024
        const val MAX_RESPONSE_BYTES = 512 * 1024
    }
}

object GitHubRepositoryExplorerRules {
    fun normalizeQuery(query: String): String {
        val normalized = query.trim().replace(Regex("\\s+"), " ")
        require(normalized.length in 2..120) { "Запрос должен содержать от 2 до 120 символов" }
        require(normalized.none { it.isISOControl() }) { "Запрос содержит недопустимые символы" }
        return normalized
    }

    fun isValidRepositoryName(value: String): Boolean {
        if (value.length !in 3..200 || value.count { it == '/' } != 1) return false
        val parts = value.split("/")
        return parts.all { part ->
            part.isNotBlank() && part != "." && part != ".." &&
                part.matches(Regex("[A-Za-z0-9_.-]{1,100}"))
        }
    }
}
