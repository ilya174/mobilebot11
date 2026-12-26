package ru.ilya174.mobilebot11.core

import org.json.JSONObject
import java.net.URL

/**
 * Fail-closed policy for every GitHub write performed by GitHubSync.
 * Writes are restricted to isolated agent branches; main is review-only.
 */
internal object GitHubWriteTargetPolicy {
    private const val DEFAULT_BRANCH = "main"
    private const val API_PREFIX = "https://api.github.com/repos/ilya174/mobilebot11/"
    private val allowedBranch = Regex("agent/[A-Za-z0-9][A-Za-z0-9._/-]*")

    fun requireAllowed(
        method: String,
        url: String,
        payload: JSONObject,
        defaultBranch: String = DEFAULT_BRANCH
    ) {
        if (method.uppercase() in setOf("GET", "HEAD")) return

        val parsed = runCatching { URL(url) }
            .getOrElse { throw IllegalArgumentException("Invalid GitHub API URL.") }
        val path = parsed.path.removePrefix("/repos/ilya174/mobilebot11/")
        val targetBranch = when {
            path == "git/refs" -> payload.optString("ref")
                .takeIf { it.startsWith("refs/heads/") }
                ?.removePrefix("refs/heads/")
            path.startsWith("git/refs/heads/") ->
                path.removePrefix("git/refs/heads/")
            path.startsWith("contents/") -> payload.optString("branch")
            path == "pulls" -> pullRequestHeadBranch(payload.optString("head"))
            else -> null
        }
        val baseBranch = if (path == "pulls") payload.optString("base") else null

        require(isAllowedRequest(method, url, targetBranch, baseBranch, defaultBranch)) {
            "GitHub write rejected: method, endpoint, and isolated branch must match."
        }
    }

    internal fun isAllowedRequest(
        method: String,
        url: String,
        targetBranch: String?,
        baseBranch: String? = null,
        defaultBranch: String = DEFAULT_BRANCH
    ): Boolean {
        val parsed = runCatching { URL(url) }.getOrNull() ?: return false
        if (
            parsed.protocol != "https" ||
            !parsed.host.equals("api.github.com", ignoreCase = true) ||
            parsed.port !in setOf(-1, 443) ||
            parsed.userInfo != null ||
            parsed.ref != null ||
            !url.startsWith(API_PREFIX)
        ) return false

        val path = parsed.path.removePrefix("/repos/ilya174/mobilebot11/")
        if (
            !path.startsWith("git/refs") &&
            !path.startsWith("contents/") &&
            path != "pulls"
        ) return false
        if (
            path.contains('%') ||
            path.contains(92.toChar()) ||
            path.split("/").any { it.isBlank() || it == "." || it == ".." }
        ) return false

        return isAllowedWriteTarget(method, path, targetBranch, baseBranch, defaultBranch)
    }

    internal fun pullRequestHeadBranch(head: String): String? {
        if (head.isBlank()) return null
        if (!head.contains(":")) return head
        val owner = head.substringBefore(":")
        if (owner != "ilya174") return null
        return head.substringAfter(":").takeIf { it.isNotBlank() }
    }

    internal fun isAllowedWriteTarget(
        method: String,
        path: String,
        targetBranch: String?,
        baseBranch: String? = null,
        defaultBranch: String = DEFAULT_BRANCH
    ): Boolean {
        val expectedMethod = when {
            path == "git/refs" -> "POST"
            path.startsWith("git/refs/heads/") -> "PATCH"
            path.startsWith("contents/") -> "PUT"
            path == "pulls" -> "POST"
            else -> return false
        }
        if (method.uppercase() != expectedMethod) return false
        if (!isAllowedTargetBranch(targetBranch, defaultBranch)) return false
        if (path.startsWith("git/refs/heads/") &&
            path.removePrefix("git/refs/heads/") != targetBranch
        ) return false
        if (path == "pulls" && baseBranch != defaultBranch) return false
        return true
    }

    internal fun isAllowedTargetBranch(
        branch: String?,
        defaultBranch: String = DEFAULT_BRANCH
    ): Boolean {
        if (branch.isNullOrBlank() || branch == defaultBranch) return false
        if (branch.length > 180 || branch.contains("..") || branch.contains("//")) return false
        if (branch.endsWith("/")) return false
        return allowedBranch.matches(branch)
    }
}
