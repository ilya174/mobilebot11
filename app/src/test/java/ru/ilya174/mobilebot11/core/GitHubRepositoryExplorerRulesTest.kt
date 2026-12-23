package ru.ilya174.mobilebot11.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubRepositoryExplorerRulesTest {
    @Test fun trimsAndNormalizesSearchQuery() {
        assertEquals("android local agent", GitHubRepositoryExplorerRules.normalizeQuery("  android   local agent  "))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsTooShortQuery() {
        GitHubRepositoryExplorerRules.normalizeQuery("a")
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsControlCharacters() {
        GitHubRepositoryExplorerRules.normalizeQuery("android\nagent")
    }

    @Test fun acceptsOwnerAndRepositoryNames() {
        assertTrue(GitHubRepositoryExplorerRules.isValidRepositoryName("octocat/Hello-World"))
        assertTrue(GitHubRepositoryExplorerRules.isValidRepositoryName("ilya174/mobilebot11"))
    }

    @Test fun rejectsTraversalAndUrlInput() {
        assertFalse(GitHubRepositoryExplorerRules.isValidRepositoryName("../secret/repo"))
        assertFalse(GitHubRepositoryExplorerRules.isValidRepositoryName("https://github.com/octocat/repo"))
        assertFalse(GitHubRepositoryExplorerRules.isValidRepositoryName("owner/../repo"))
        assertFalse(GitHubRepositoryExplorerRules.isValidRepositoryName("owner/"))
    }
}
