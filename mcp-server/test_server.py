import pytest

from server import (
    validate_claude_branch,
    validate_doc_path,
    validate_repo_path,
    require_write_access,
)


@pytest.mark.parametrize(
    "path",
    [
        "README.md",
        "docs/ARCHITECTURE.md",
        "ai-workspace/CLAUDE_ONBOARDING.md",
    ],
)
def test_allowed_document_paths(path):
    assert validate_doc_path(path) == path


@pytest.mark.parametrize(
    "path",
    [
        "../README.md",
        "docs/../../secret.md",
        "/etc/passwd.md",
        r"docs\\..\\secret.md",
        "docs/private.txt",
        ".github/workflows/deploy.md",
        "mcp-server/README.md",
        "",
    ],
)
def test_rejects_unsafe_or_unapproved_document_paths(path):
    with pytest.raises(ValueError):
        validate_doc_path(path)


@pytest.mark.parametrize(
    "path",
    [
        "README.md",
        "src/agent.py",
        "docs/ARCHITECTURE.md",
    ],
)
def test_allowed_repository_paths(path):
    assert validate_repo_path(path) == path


@pytest.mark.parametrize(
    "path",
    [
        "../secret.txt",
        "/etc/passwd",
        ".github/workflows/deploy.yml",
        "mcp-server/server.py",
        ".gagarin.json",
        "keys/private.pem",
    ],
)
def test_rejects_protected_repository_paths(path):
    with pytest.raises(ValueError):
        validate_repo_path(path)


@pytest.mark.parametrize("branch", ["claude/bug-fix", "claude/add-agent-ui"])
def test_accepts_claude_branches(branch):
    assert validate_claude_branch(branch) == branch


@pytest.mark.parametrize(
    "branch",
    ["main", "feature/anything", "claude/../main", "claude//bad", "claude/"],
)
def test_rejects_non_claude_or_unsafe_branches(branch):
    with pytest.raises(ValueError):
        validate_claude_branch(branch)


def test_write_access_is_disabled_without_both_credentials(monkeypatch):
    monkeypatch.delenv("GITHUB_TOKEN", raising=False)
    monkeypatch.delenv("MCP_API_KEY", raising=False)
    with pytest.raises(PermissionError):
        require_write_access()


def test_write_access_requires_api_key(monkeypatch):
    monkeypatch.setenv("GITHUB_TOKEN", "placeholder-token")
    monkeypatch.delenv("MCP_API_KEY", raising=False)
    with pytest.raises(PermissionError):
        require_write_access()
