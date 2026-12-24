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

        val parsed = URL(url)
        require(
            parsed.protocol == "https" &&
                parsed.host.equals("api.github.com", ignoreCase = true) &&
                parsed.port in setOf(-1, 443) &&
                parsed.userInfo == null &&
                parsed.ref == null
        ) {
            "GitHub write rejected: only the canonical HTTPS GitHub API endpoint is allowed."
        }
        require(url.startsWith(API_PREFIX)) {
            "GitHub write rejected: only the configured GitHub repository is allowed."
        }

        val path = parsed.path.removePrefix("/repos/ilya174/mobilebot11/")
        require(
            !path.contains(Regex("%2[fFeE]|%5[cC]")) &&
                !path.contains(92.toChar()) &&
                path.split("/").none { it.isBlank() || it == "." || it == ".." }
        ) {
            "GitHub write rejected: unsafe repository API path."
        }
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

        require(isAllowedWriteTarget(method, path, targetBranch, baseBranch, defaultBranch)) {
            "GitHub write rejected: method, endpoint, head, and base must match an isolated agent branch."
        }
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
