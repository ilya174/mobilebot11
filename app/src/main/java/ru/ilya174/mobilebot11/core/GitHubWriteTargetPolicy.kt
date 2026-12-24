package ru.ilya174.mobilebot11.core

import org.json.JSONObject
import java.net.URL

/**
 * Fail-closed policy for every GitHub write performed by GitHubSync.
 * Only isolated branches under the agent namespace may be written; main is review-only.
 */
internal object GitHubWriteTargetPolicy {
    private const val DEFAULT_BRANCH = "main"
    private val allowedBranch = Regex("agent/[A-Za-z0-9][A-Za-z0-9._/-]*")

    fun requireAllowed(
        method: String,
        url: String,
        payload: JSONObject,
        defaultBranch: String = DEFAULT_BRANCH
    ) {
        if (method.uppercase() in setOf("GET", "HEAD")) return

        val parsed = URL(url)
        require(parsed.protocol == "https" && parsed.host.equals("api.github.com", ignoreCase = true)) {
            "GitHub write rejected: only the GitHub API host is allowed."
        }
        val path = parsed.path.removePrefix("/repos/ilya174/mobilebot11/")
        val targetBranch = when {
            path == "git/refs" -> payload.optString("ref")
                .takeIf { it.startsWith("refs/heads/") }
                ?.removePrefix("refs/heads/")
            path.startsWith("git/refs/heads/") ->
                path.removePrefix("git/refs/heads/")
            path.startsWith("contents/") -> payload.optString("branch")
            path == "pulls" -> payload.optString("head")
                .substringAfter(":", payload.optString("head"))
            path == "git/blobs" || path == "git/trees" || path == "git/commits" ->
                payload.optString("_validatedTargetBranch").takeIf { it.isNotBlank() }
            else -> null
        }

        require(isAllowedTargetBranch(targetBranch, defaultBranch)) {
            "GitHub write rejected: an explicit non-default agent branch is required."
        }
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
