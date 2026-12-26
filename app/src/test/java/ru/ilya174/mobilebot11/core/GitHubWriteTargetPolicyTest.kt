package ru.ilya174.mobilebot11.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test
import org.json.JSONObject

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

    @Test fun acceptsMatchingCreateRefTarget() {
        assertTrue(GitHubWriteTargetPolicy.isAllowedWriteTarget(
            "POST", "git/refs", "agent/artifact-task-1"
        ))
    }

    @Test fun rejectsCreateRefMethodMismatch() {
        assertFalse(GitHubWriteTargetPolicy.isAllowedWriteTarget(
            "PATCH", "git/refs", "agent/artifact-task-1"
        ))
    }

    @Test fun acceptsMatchingPatchRefEndpoint() {
        assertTrue(GitHubWriteTargetPolicy.isAllowedWriteTarget(
            "PATCH", "git/refs/heads/agent/artifact-task-1", "agent/artifact-task-1"
        ))
    }

    @Test fun rejectsPatchRefEndpointTargetingMain() {
        assertFalse(GitHubWriteTargetPolicy.isAllowedWriteTarget(
            "PATCH", "git/refs/heads/main", "agent/artifact-task-1"
        ))
    }

    @Test fun rejectsPatchRefEndpointBranchMismatch() {
        assertFalse(GitHubWriteTargetPolicy.isAllowedWriteTarget(
            "PATCH", "git/refs/heads/main", "main"
        ))
    }

    @Test fun acceptsContentsWriteOnlyOnAgentBranch() {
        assertTrue(GitHubWriteTargetPolicy.isAllowedWriteTarget(
            "PUT", "contents/artifacts/task.html", "agent/artifact-task-1"
        ))
    }

    @Test fun rejectsContentsWriteToMain() {
        assertFalse(GitHubWriteTargetPolicy.isAllowedWriteTarget(
            "PUT", "contents/artifacts/task.html", "main"
        ))
    }

    @Test fun rejectsContentsMethodMismatch() {
        assertFalse(GitHubWriteTargetPolicy.isAllowedWriteTarget(
            "POST", "contents/artifacts/task.html", "agent/artifact-task-1"
        ))
    }

    @Test fun acceptsOnlyPullRequestHeadsFromRepositoryOwner() {
        assertTrue(GitHubWriteTargetPolicy.pullRequestHeadBranch("agent/task") == "agent/task")
        assertTrue(GitHubWriteTargetPolicy.pullRequestHeadBranch("ilya174:agent/task") == "agent/task")
        assertFalse(GitHubWriteTargetPolicy.pullRequestHeadBranch("attacker:agent/task") != null)
    }

    @Test fun acceptsPullRequestFromAgentIntoMain() {
        assertTrue(GitHubWriteTargetPolicy.isAllowedWriteTarget(
            "POST", "pulls", "agent/artifact-task-1", "main"
        ))
    }

    @Test fun rejectsPullRequestHeadMismatch() {
        assertFalse(GitHubWriteTargetPolicy.isAllowedWriteTarget(
            "POST", "pulls", "main", "main"
        ))
    }

    @Test fun rejectsPullRequestBaseOtherThanMain() {
        assertFalse(GitHubWriteTargetPolicy.isAllowedWriteTarget(
            "POST", "pulls", "agent/artifact-task-1", "develop"
        ))
    }

    @Test fun validatesTheActualGitHubApiUrlAndPayload() {
        GitHubWriteTargetPolicy.requireAllowed(
            "POST",
            "https://api.github.com/repos/ilya174/mobilebot11/git/refs",
            JSONObject().put("ref", "refs/heads/agent/task"),
            "main"
        )
    }

    @Test fun rejectsWritesToMainAndMismatchedRepositoryUrls() {
        assertThrows(IllegalArgumentException::class.java) {
            GitHubWriteTargetPolicy.requireAllowed(
                "POST",
                "https://api.github.com/repos/ilya174/mobilebot11/git/refs",
                JSONObject().put("ref", "refs/heads/main"),
                "main"
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            GitHubWriteTargetPolicy.requireAllowed(
                "PUT",
                "https://api.github.com/repos/attacker/repo/contents/file.txt",
                JSONObject().put("branch", "agent/task"),
                "main"
            )
        }
    }

    @Test fun rejectsNonCanonicalOrTraversalUrls() {
        val payload = JSONObject().put("branch", "agent/task")
        listOf(
            "https://api.github.com.attacker.example/repos/ilya174/mobilebot11/contents/file",
            "https://api.github.com:444/repos/ilya174/mobilebot11/contents/file",
            "https://user@api.github.com/repos/ilya174/mobilebot11/contents/file",
            "https://api.github.com/repos/ilya174/mobilebot11/contents/%2e%2e/git/refs"
        ).forEach { url ->
            assertThrows(IllegalArgumentException::class.java) {
                GitHubWriteTargetPolicy.requireAllowed("PUT", url, payload, "main")
            }
        }
    }

    @Test fun rejectsPullRequestsFromForeignOwnersAndWrongBase() {
        assertThrows(IllegalArgumentException::class.java) {
            GitHubWriteTargetPolicy.requireAllowed(
                "POST",
                "https://api.github.com/repos/ilya174/mobilebot11/pulls",
                JSONObject().put("head", "attacker:agent/task").put("base", "main"),
                "main"
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            GitHubWriteTargetPolicy.requireAllowed(
                "POST",
                "https://api.github.com/repos/ilya174/mobilebot11/pulls",
                JSONObject().put("head", "agent/task").put("base", "develop"),
                "main"
            )
        }
    }

    @Test fun rejectsUnknownWriteEndpoints() {
        assertFalse(GitHubWriteTargetPolicy.isAllowedWriteTarget(
            "DELETE", "git/refs/heads/agent/artifact-task-1", "agent/artifact-task-1"
        ))
        assertFalse(GitHubWriteTargetPolicy.isAllowedWriteTarget(
            "POST", "issues", "agent/artifact-task-1"
        ))
    }
}
