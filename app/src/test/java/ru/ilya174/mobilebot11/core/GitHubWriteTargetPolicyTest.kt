package ru.ilya174.mobilebot11.core

import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubWriteTargetPolicyTest {
    @Test fun allowsOnlyExplicitAgentBranches() {
        assertTrue(GitHubWriteTargetPolicy.isAllowedTargetBranch("agent/artifact-task-123"))
        assertTrue(GitHubWriteTargetPolicy.isAllowedTargetBranch("agent/build-request-task-123"))
    }

    @Test fun rejectsMainDefaultAndUnknownBranches() {
        assertFalse(GitHubWriteTargetPolicy.isAllowedTargetBranch("main"))
        assertFalse(GitHubWriteTargetPolicy.isAllowedTargetBranch("develop"))
        assertFalse(GitHubWriteTargetPolicy.isAllowedTargetBranch(""))
        assertFalse(GitHubWriteTargetPolicy.isAllowedTargetBranch(null))
    }

    @Test fun rejectsMalformedAgentBranches() {
        assertFalse(GitHubWriteTargetPolicy.isAllowedTargetBranch("agent/../main"))
        assertFalse(GitHubWriteTargetPolicy.isAllowedTargetBranch("agent//artifact"))
        assertFalse(GitHubWriteTargetPolicy.isAllowedTargetBranch("agent/"))
        assertFalse(GitHubWriteTargetPolicy.isAllowedTargetBranch("agent/task/"))
    }

    @Test fun validatesBranchFromCreateRefPayload() {
        GitHubWriteTargetPolicy.requireAllowed(
            "POST",
            "https://api.github.com/repos/ilya174/mobilebot11/git/refs",
            JSONObject().put("ref", "refs/heads/agent/artifact-task-1")
        )
    }

    @Test fun validatesBranchFromContentsPayload() {
        GitHubWriteTargetPolicy.requireAllowed(
            "PUT",
            "https://api.github.com/repos/ilya174/mobilebot11/contents/artifacts/task.html",
            JSONObject().put("branch", "agent/artifact-task-1")
        )
    }

    @Test fun validatesPullRequestHeadNotMainBase() {
        GitHubWriteTargetPolicy.requireAllowed(
            "POST",
            "https://api.github.com/repos/ilya174/mobilebot11/pulls",
            JSONObject().put("head", "agent/artifact-task-1").put("base", "main")
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsWriteWithoutExplicitBranch() {
        GitHubWriteTargetPolicy.requireAllowed(
            "PUT",
            "https://api.github.com/repos/ilya174/mobilebot11/contents/artifacts/task.html",
            JSONObject()
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsMainAsWriteTarget() {
        GitHubWriteTargetPolicy.requireAllowed(
            "PUT",
            "https://api.github.com/repos/ilya174/mobilebot11/contents/artifacts/task.html",
            JSONObject().put("branch", "main")
        )
    }

    @Test fun readRequestsDoNotNeedWriteTargets() {
        GitHubWriteTargetPolicy.requireAllowed(
            "GET",
            "https://api.github.com/repos/ilya174/mobilebot11/contents/artifacts",
            JSONObject()
        )
    }
}


    @Test fun validatesBranchFromPatchRefEndpoint() {
        GitHubWriteTargetPolicy.requireAllowed(
            "PATCH",
            "https://api.github.com/repos/ilya174/mobilebot11/git/refs/heads/agent/artifact-task-1",
            JSONObject().put("sha", "abc")
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsPatchRefEndpointTargetingMain() {
        GitHubWriteTargetPolicy.requireAllowed(
            "PATCH",
            "https://api.github.com/repos/ilya174/mobilebot11/git/refs/heads/main",
            JSONObject().put("sha", "abc")
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsRefPayloadBranchMismatch() {
        GitHubWriteTargetPolicy.requireAllowed(
            "POST",
            "https://api.github.com/repos/ilya174/mobilebot11/git/refs",
            JSONObject().put("ref", "refs/heads/main")
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsContentsBranchMismatch() {
        GitHubWriteTargetPolicy.requireAllowed(
            "PUT",
            "https://api.github.com/repos/ilya174/mobilebot11/contents/artifacts/task.html",
            JSONObject().put("branch", "main")
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsPullRequestHeadMismatch() {
        GitHubWriteTargetPolicy.requireAllowed(
            "POST",
            "https://api.github.com/repos/ilya174/mobilebot11/pulls",
            JSONObject().put("head", "main").put("base", "main")
        )
    }
