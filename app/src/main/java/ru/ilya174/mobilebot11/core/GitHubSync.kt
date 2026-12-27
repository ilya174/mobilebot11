package ru.ilya174.mobilebot11.core

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

data class GitHubSourceFile(
    val name: String,
    val path: String,
    val size: Long
)

data class AndroidBuildStatus(
    val state: String,
    val conclusion: String?,
    val runId: Long?,
    val artifactId: Long?
)

data class GitHubArtifact(
    val name: String,
    val path: String,
    val size: Long,
    val htmlUrl: String
)

/** HTTPS GitHub Contents API access for the configured project repository. */
class GitHubSync(private val context: Context) {
    fun listArtifacts(token: String): List<GitHubArtifact> {
        require(token.isNotBlank()) { "Сначала сохрани токен GitHub" }
        val connection = openConnection("$API/repos/$REPOSITORY/contents/artifacts?ref=$BRANCH", token, "GET")
        try {
            val code = connection.responseCode
            if (code == 404) return emptyList()
            val response = readResponse(connection, code)
            if (code !in 200..299) throw githubError(code, response)
            val array = JSONArray(response)
            return buildList {
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    if (item.optString("type") != "file") continue
                    val path = item.optString("path")
                    val name = item.optString("name")
                    if (path.isBlank() || name.isBlank()) continue
                    add(GitHubArtifact(
                        name = name,
                        path = path,
                        size = item.optLong("size", 0L),
                        htmlUrl = item.optString("html_url")
                    ))
                }
            }.sortedByDescending { it.name }
        } finally {
            connection.disconnect()
        }
    }

    /** Lists source and project files from the repository tree (read-only). */
    fun listProjectFiles(token: String): List<GitHubSourceFile> {
        require(token.isNotBlank()) { "Сначала сохрани токен GitHub" }
        val connection = openConnection("$API/repos/$REPOSITORY/git/trees/$BRANCH?recursive=1", token, "GET")
        try {
            val code = connection.responseCode
            val response = readResponse(connection, code)
            if (code !in 200..299) throw githubError(code, response)
            val tree = JSONObject(response).optJSONArray("tree") ?: JSONArray()
            val allowed = setOf("kt", "java", "xml", "gradle", "kts", "md", "json", "html", "css", "js", "yml", "yaml", "properties", "txt")
            return buildList {
                for (i in 0 until tree.length()) {
                    val item = tree.optJSONObject(i) ?: continue
                    if (item.optString("type") != "blob") continue
                    val path = item.optString("path")
                    val ext = path.substringAfterLast(".", "").lowercase()
                    if (ext !in allowed || path.startsWith(".github/")) continue
                    add(GitHubSourceFile(
                        name = path.substringAfterLast("/"),
                        path = path,
                        size = item.optLong("size", 0L)
                    ))
                }
            }.sortedBy { it.path }.take(MAX_LISTED_SOURCE_FILES)
        } finally {
            connection.disconnect()
        }
    }

    /** Downloads a repository file and saves it to Downloads/MobileBot11. */
    fun downloadArtifact(path: String, token: String): Uri {
        require(token.isNotBlank()) { "Сначала сохрани токен GitHub" }
        require(isSafeRepositoryPath(path)) { "Недопустимый путь файла" }
        check(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) { "Требуется Android 10 или новее" }

        val encodedPath = Uri.encode(path, "/")
        val connection = openConnection("$API/repos/$REPOSITORY/contents/$encodedPath?ref=$BRANCH", token, "GET")
        val bytes: ByteArray
        try {
            val code = connection.responseCode
            val response = readResponse(connection, code, MAX_DOWNLOAD_RESPONSE_BYTES)
            if (code !in 200..299) throw githubError(code, response)
            val json = JSONObject(response)
            require(json.optString("type") == "file") { "По этому пути находится не файл" }
            val encoded = json.optString("content").replace("\n", "").trim()
            require(encoded.isNotBlank()) {
                "GitHub не вернул содержимое. Возможно, файл больше 1 МБ."
            }
            bytes = Base64.decode(encoded, Base64.DEFAULT)
            require(bytes.size <= MAX_DOWNLOAD_BYTES) { "Файл превышает лимит загрузки 1 МБ" }
        } finally {
            connection.disconnect()
        }

        val rawName = path.substringAfterLast("/")
        val safeName = rawName.replace(Regex("[^A-Za-z0-9._-]"), "_").take(100).ifBlank { "github_file.txt" }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, safeName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType(safeName))
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/MobileBot11")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Не удалось создать файл в Downloads/MobileBot11")
        try {
            context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                ?: throw IllegalStateException("Не удалось записать скачанный файл")
            context.contentResolver.update(uri, ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }, null, null)
            return uri
        } catch (error: Exception) {
            context.contentResolver.delete(uri, null, null)
            throw error
        }
    }

    /**
     * Publishes an artifact only to a fresh agent branch and opens a PR.
     * This method never writes to main and never merges the PR.
     */
    /**
     * Starts a cloud build from validated metadata only. A fresh branch is
     * created from main and receives one JSON request; no project source,
     * Gradle script, shell command or arbitrary file is uploaded.
     */
    /** Returns the newest run and downloadable artifact for a request branch. */
    fun getAndroidBuildStatus(branch: String, token: String): AndroidBuildStatus {
        require(token.isNotBlank()) { "Сначала сохрани токен GitHub" }
        require(branch.startsWith("agent/build-request-") && branch.length <= 180) {
            "Недопустимая ветка облачной сборки"
        }
        val runsConnection = openConnection(
            "$API/repos/$REPOSITORY/actions/runs?branch=${Uri.encode(branch)}&per_page=10",
            token,
            "GET"
        )
        val run = try {
            val code = runsConnection.responseCode
            val response = readResponse(runsConnection, code)
            if (code !in 200..299) throw githubError(code, response)
            val runs = JSONObject(response).optJSONArray("workflow_runs") ?: JSONArray()
            (0 until runs.length()).mapNotNull { runs.optJSONObject(it) }
                .firstOrNull { it.optString("path").endsWith("build-android-project.yml") }
                ?: return AndroidBuildStatus("waiting", null, null, null)
        } finally {
            runsConnection.disconnect()
        }
        val runId = run.optLong("id", -1L).takeIf { it > 0 }
            ?: return AndroidBuildStatus("waiting", null, null, null)
        val state = run.optString("status", "unknown")
        val conclusion = run.optString("conclusion").takeIf { it.isNotBlank() && it != "null" }
        if (state != "completed" || conclusion != "success") {
            return AndroidBuildStatus(state, conclusion, runId, null)
        }

        val artifactsConnection = openConnection(
            "$API/repos/$REPOSITORY/actions/runs/$runId/artifacts",
            token,
            "GET"
        )
        val artifactId = try {
            val code = artifactsConnection.responseCode
            val response = readResponse(artifactsConnection, code)
            if (code !in 200..299) throw githubError(code, response)
            val artifacts = JSONObject(response).optJSONArray("artifacts") ?: JSONArray()
            (0 until artifacts.length()).mapNotNull { artifacts.optJSONObject(it) }
                .firstOrNull {
                    it.optString("name").startsWith("mobilebot11-generated-apk-") &&
                        !it.optBoolean("expired", true)
                }?.optLong("id", -1L)?.takeIf { it > 0 }
        } finally {
            artifactsConnection.disconnect()
        }
        return AndroidBuildStatus(state, conclusion, runId, artifactId)
    }

    /** Downloads the Actions ZIP, extracts only app-debug.apk and saves it to Downloads. */
    fun downloadAndroidBuildApk(artifactId: Long, runId: Long, token: String): Uri {
        require(token.isNotBlank()) { "Сначала сохрани токен GitHub" }
        require(artifactId > 0 && runId > 0) { "Некорректный идентификатор артефакта" }
        check(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) { "Требуется Android 10 или новее" }

        val apiConnection = openConnection(
            "$API/repos/$REPOSITORY/actions/artifacts/$artifactId/zip",
            token,
            "GET"
        )
        val redirect = try {
            val code = apiConnection.responseCode
            if (code !in setOf(301, 302, 303, 307, 308)) {
                val response = readResponse(apiConnection, code)
                throw githubError(code, response)
            }
            apiConnection.getHeaderField("Location")
                ?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("GitHub не вернул ссылку на архив APK")
        } finally {
            apiConnection.disconnect()
        }

        val archiveBytes = downloadSignedArtifact(redirect)
        val apkBytes = AndroidApkArtifactExtractor.extract(archiveBytes)
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "MobileBot11-$runId.apk")
            put(MediaStore.MediaColumns.MIME_TYPE, "application/vnd.android.package-archive")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/MobileBot11")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Не удалось создать APK в Downloads/MobileBot11")
        try {
            context.contentResolver.openOutputStream(uri)?.use { it.write(apkBytes) }
                ?: throw IllegalStateException("Не удалось записать APK")
            context.contentResolver.update(uri, ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }, null, null)
            return uri
        } catch (error: Exception) {
            context.contentResolver.delete(uri, null, null)
            throw error
        }
    }

    private fun downloadSignedArtifact(initialUrl: String): ByteArray {
        var current = initialUrl
        repeat(3) { attempt ->
            val parsed = URL(current)
            val host = parsed.host.lowercase()
            val trustedHost = host.endsWith(".blob.core.windows.net") ||
                host.endsWith(".amazonaws.com") ||
                host.endsWith(".actions.githubusercontent.com")
            require(parsed.protocol == "https" && trustedHost && parsed.userInfo == null) {
                "GitHub вернул недопустимый адрес загрузки артефакта"
            }
            val connection = (parsed.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15000
                readTimeout = 60000
                instanceFollowRedirects = false
                useCaches = false
            }
            try {
                val code = connection.responseCode
                if (code in 200..299) {
                    return connection.inputStream.use { readLimited(it, AndroidApkArtifactExtractor.MAX_ARCHIVE_BYTES) }
                }
                if (code in setOf(301, 302, 303, 307, 308) && attempt < 2) {
                    current = connection.getHeaderField("Location")
                        ?.takeIf { it.isNotBlank() }
                        ?: throw IllegalStateException("Пустое перенаправление при загрузке APK")
                } else {
                    throw IllegalStateException("Не удалось скачать артефакт GitHub (HTTP $code)")
                }
            } finally {
                connection.disconnect()
            }
        }
        throw IllegalStateException("Слишком много перенаправлений при загрузке APK")
    }

    fun submitAndroidBuildRequest(taskId: String, description: String, token: String): String {
        require(token.isNotBlank()) { "Сначала сохрани токен GitHub в настройках приложения" }
        val spec = AndroidProjectRequestParser.createSpec(description)
        val safeId = taskId.replace(Regex("[^A-Za-z0-9_-]"), "_").take(60)
            .ifBlank { throw IllegalArgumentException("Некорректный идентификатор задачи") }
        val suffix = System.currentTimeMillis()
        val branch = "agent/build-request-$safeId-$suffix"
        val path = "build-requests/$safeId-$suffix.json"

        val mainRefConnection = openConnection("$API/repos/$REPOSITORY/git/ref/heads/$BRANCH", token, "GET")
        val mainSha = try {
            val code = mainRefConnection.responseCode
            val response = readResponse(mainRefConnection, code)
            if (code !in 200..299) throw githubError(code, response)
            JSONObject(response).optJSONObject("object")?.optString("sha")
                ?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("GitHub не вернул SHA основной ветки")
        } finally {
            mainRefConnection.disconnect()
        }

        postJson("$API/repos/$REPOSITORY/git/refs", token, JSONObject().apply {
            put("ref", "refs/heads/$branch")
            put("sha", mainSha)
        })

        val request = JSONObject().apply {
            put("project_name", spec.projectName)
            put("package_name", spec.packageName)
            put("app_label", spec.appLabel)
            put("description", spec.description)
            put("template_id", spec.templateId)
        }.toString(2)
        putJson("$API/repos/$REPOSITORY/contents/$path", token, JSONObject().apply {
            put("message", "Request fixed-template Android APK build")
            put("branch", branch)
            put("content", Base64.encodeToString(request.toByteArray(Charsets.UTF_8), Base64.NO_WRAP))
        })
        return branch
    }

    fun uploadArtifact(uri: Uri, taskId: String, token: String, extension: String = "html"): String {
        val safeId = taskId.replace(Regex("[^A-Za-z0-9_-]"), "_").take(80)
            .ifBlank { throw IllegalArgumentException("Некорректный идентификатор задачи") }
        val targetBranch = "agent/artifact-$safeId-${System.currentTimeMillis()}"
        return uploadArtifact(uri, taskId, token, extension, targetBranch, null)
    }

    /**
     * Publishes one verified artifact to the exact Agent Core-approved branch,
     * then opens a PR against main. This method never writes to main or merges.
     */
    fun uploadArtifact(
        uri: Uri,
        taskId: String,
        token: String,
        extension: String,
        targetBranch: String,
        expectedFingerprint: String?
    ): String {
        require(token.isNotBlank()) { "Сначала сохрани токен GitHub в настройках приложения" }
        require(extension in setOf("html", "zip", "docx", "pdf", "xlsx")) {
            "Недопустимый тип публикуемого артефакта"
        }
        val bytes = context.contentResolver.openInputStream(uri)?.use {
            readLimited(it, MAX_UPLOAD_BYTES)
        } ?: throw IllegalStateException("Не удалось прочитать файл результата")
        val fingerprint = java.security.MessageDigest.getInstance("SHA-256")
            .digest(bytes).joinToString("") { "%02x".format(it) }
        if (expectedFingerprint != null) {
            require(fingerprint == expectedFingerprint) {
                "Файл изменился после подтверждения публикации"
            }
        }

        val safeId = taskId.replace(Regex("[^A-Za-z0-9_-]"), "_").take(80)
            .ifBlank { throw IllegalArgumentException("Некорректный идентификатор задачи") }
        val path = "artifacts/$safeId.$extension"
        require(targetBranch.startsWith("agent/artifact-$safeId-") &&
            GitHubWriteTargetPolicy.isAllowedTargetBranch(targetBranch)
        ) { "Разрешена только отдельная ветка публикации этой задачи" }

        val mainRefConnection = openConnection("$API/repos/$REPOSITORY/git/ref/heads/$BRANCH", token, "GET")
        val mainSha = try {
            val code = mainRefConnection.responseCode
            val response = readResponse(mainRefConnection, code)
            if (code !in 200..299) throw githubError(code, response)
            JSONObject(response).optJSONObject("object")?.optString("sha")
                ?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("GitHub не вернул SHA основной ветки")
        } finally {
            mainRefConnection.disconnect()
        }

        postJson("$API/repos/$REPOSITORY/git/refs", token, JSONObject().apply {
            put("ref", "refs/heads/$targetBranch")
            put("sha", mainSha)
        })

        val uploadPayload = JSONObject().apply {
            put("message", "Add MobileBot11 generated artifact")
            put("branch", targetBranch)
            put("content", Base64.encodeToString(bytes, Base64.NO_WRAP))
        }
        putJson("$API/repos/$REPOSITORY/contents/$path", token, uploadPayload)

        val pullPayload = JSONObject().apply {
            put("title", "Review generated artifact: $safeId")
            put("head", targetBranch)
            put("base", BRANCH)
            put("body", "## Generated artifact review\\n\\n- File: $path\\n- Branch: $targetBranch\\n- Source: MobileBot11 Android app\\n\\nThis pull request is for review only. It is not merged automatically.")
        }
        val pullResponse = postJson("$API/repos/$REPOSITORY/pulls", token, pullPayload)
        val pullUrl = JSONObject(pullResponse).optString("html_url")
        return pullUrl.takeIf { it.startsWith("https://github.com/") }
            ?: throw IllegalStateException("Файл загружен в ветку $targetBranch, но GitHub не вернул ссылку на Pull Request")
    }

    private fun findExistingSha(path: String, token: String, ref: String): String? {
        val connection = openConnection("$API/repos/$REPOSITORY/contents/$path?ref=$ref", token, "GET")
        try {
            val code = connection.responseCode
            if (code == 404) return null
            val response = readResponse(connection, code)
            if (code !in 200..299) throw githubError(code, response)
            return JSONObject(response).optString("sha").takeIf { it.isNotBlank() }
        } finally {
            connection.disconnect()
        }
    }

    private fun postJson(url: String, token: String, payload: JSONObject): String =
        sendJson(url, token, "POST", payload)

    private fun putJson(url: String, token: String, payload: JSONObject): String =
        sendJson(url, token, "PUT", payload)

    private fun sendJson(url: String, token: String, method: String, payload: JSONObject): String {
        GitHubWriteTargetPolicy.requireAllowed(method, url, payload, BRANCH)
        val connection = openConnection(url, token, method).apply {
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
        }
        try {
            connection.outputStream.use {
                it.write(payload.toString().toByteArray(Charsets.UTF_8))
            }
            val code = connection.responseCode
            val response = readResponse(connection, code)
            if (code !in 200..299) throw githubError(code, response)
            return response
        } finally {
            connection.disconnect()
        }
    }

    private fun openConnection(url: String, token: String, method: String): HttpURLConnection {
        val parsed = URL(url)
        require(
            parsed.protocol == "https" &&
                parsed.host.equals(API_HOST, ignoreCase = true) &&
                parsed.port in setOf(-1, 443) &&
                parsed.userInfo == null &&
                parsed.ref == null
        ) {
            "Разрешены только канонические HTTPS-запросы к GitHub API"
        }
        return (parsed.openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10000
            readTimeout = 30000
            instanceFollowRedirects = false
            useCaches = false
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("Authorization", "Bearer $token")
        }
    }

    private fun readResponse(
        connection: HttpURLConnection,
        code: Int,
        maxBytes: Int = MAX_API_RESPONSE_BYTES
    ): String {
        val stream = if (code in 200..299) connection.inputStream else connection.errorStream
        return stream?.use { readLimited(it, maxBytes).toString(Charsets.UTF_8) }.orEmpty()
    }

    private fun readLimited(input: InputStream, maxBytes: Int): ByteArray {
        val output = ByteArrayOutputStream(minOf(maxBytes, 8192))
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            require(total <= maxBytes) { "Ответ или файл превышает допустимый размер" }
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private fun isSafeRepositoryPath(path: String): Boolean {
        if (path.isBlank() || path.length > MAX_REPOSITORY_PATH_LENGTH) return false
        if (path.startsWith("/") || path.contains('\\') || path.contains('\u0000')) return false
        return path.split("/").all { it.isNotBlank() && it != "." && it != ".." }
    }

    private fun githubError(code: Int, response: String): IllegalStateException {
        val message = runCatching { JSONObject(response).optString("message") }.getOrNull().orEmpty()
        return IllegalStateException(when (code) {
            301, 302, 303, 307, 308 -> "GitHub API перенаправил запрос; перенаправления с токеном запрещены (HTTP $code)"
            401, 403 -> "GitHub отклонил токен или ему не хватает прав (HTTP $code)"
            404 -> "Файл или репозиторий не найден, либо токен не имеет доступа (HTTP 404)"
            else -> "GitHub вернул HTTP $code: $message".trim()
        })
    }

    private fun mimeType(name: String): String = when (name.substringAfterLast(".", "").lowercase()) {
        "html", "htm" -> "text/html"
        "zip" -> "application/zip"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "txt", "md", "kt", "java", "json", "xml", "css", "js" -> "text/plain"
        "pdf" -> "application/pdf"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        else -> "application/octet-stream"
    }

    private companion object {
        const val REPOSITORY = "ilya174/mobilebot11"
        const val BRANCH = "main"
        const val API = "https://api.github.com"
        const val API_HOST = "api.github.com"
        const val MAX_UPLOAD_BYTES = 5 * 1024 * 1024
        const val MAX_DOWNLOAD_BYTES = 1024 * 1024
        const val MAX_DOWNLOAD_RESPONSE_BYTES = 2 * 1024 * 1024
        const val MAX_API_RESPONSE_BYTES = 4 * 1024 * 1024
        const val MAX_REPOSITORY_PATH_LENGTH = 1024
        const val MAX_LISTED_SOURCE_FILES = 100
    }
}
