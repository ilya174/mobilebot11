package ru.ilya174.mobilebot11.core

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

    @Test fun rejectsUnknownWriteEndpoints() {
        assertFalse(GitHubWriteTargetPolicy.isAllowedWriteTarget(
            "DELETE", "git/refs/heads/agent/artifact-task-1", "agent/artifact-task-1"
        ))
        assertFalse(GitHubWriteTargetPolicy.isAllowedWriteTarget(
            "POST", "issues", "agent/artifact-task-1"
        ))
    }
}
