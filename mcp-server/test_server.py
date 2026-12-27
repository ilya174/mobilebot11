import pytest
import server

from server import (
    validate_claude_branch,
    validate_doc_path,
    validate_repo_path,
    require_write_access,
    github_request,
)
from unittest.mock import patch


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



@pytest.mark.parametrize("method", ["POST", "PUT", "PATCH", "DELETE"])
@pytest.mark.parametrize(
    "branch",
    [None, "", "main", "feature/work", "claude/../main", "claude//invalid"],
)
def test_github_request_rejects_unsafe_write_targets_before_network(method, branch):
    with patch("server._open_github_request") as urlopen:
        with pytest.raises(ValueError):
            github_request(
                method,
                "git/refs",
                "placeholder-token",
                {},
                target_branch=branch,
            )
        urlopen.assert_not_called()


@pytest.mark.parametrize(
    "operation",
    ["create_work_branch", "commit_file_changes", "open_pull_request"],
)
def test_public_write_tools_are_disabled_without_authentication(monkeypatch, operation):
    monkeypatch.delenv("GITHUB_TOKEN", raising=False)
    monkeypatch.delenv("CLAUDE_GITHUB_GITHUB_TOKEN", raising=False)
    monkeypatch.delenv("MCP_API_KEY", raising=False)
    monkeypatch.delenv("CLAUDE_GITHUB_MCP_API_KEY", raising=False)

    with patch("server.github_request") as request:
        with pytest.raises(PermissionError):
            if operation == "create_work_branch":
                server.create_work_branch("unauthenticated-test")
            elif operation == "commit_file_changes":
                server.commit_file_changes(
                    "claude/unauthenticated-test",
                    "test unauthenticated write",
                    [{"path": "docs/test.md", "content": "no write"}],
                )
            else:
                server.open_pull_request(
                    "claude/unauthenticated-test",
                    "Unauthenticated write test",
                    "Must be rejected",
                )
        request.assert_not_called()


@pytest.mark.parametrize(
    "operation",
    ["create_work_branch", "commit_file_changes", "open_pull_request"],
)
def test_public_write_tools_require_api_key_even_with_github_token(monkeypatch, operation):
    monkeypatch.setenv("GITHUB_TOKEN", "placeholder-token")
    monkeypatch.delenv("MCP_API_KEY", raising=False)
    monkeypatch.delenv("CLAUDE_GITHUB_MCP_API_KEY", raising=False)

    with patch("server.github_request") as request:
        with pytest.raises(PermissionError):
            if operation == "create_work_branch":
                server.create_work_branch("unauthenticated-test")
            elif operation == "commit_file_changes":
                server.commit_file_changes(
                    "claude/unauthenticated-test",
                    "test missing api key",
                    [{"path": "docs/test.md", "content": "no write"}],
                )
            else:
                server.open_pull_request(
                    "claude/unauthenticated-test",
                    "Missing API key test",
                    "Must be rejected",
                )
        request.assert_not_called()


def test_github_request_allows_a_valid_claude_branch():
    class FakeResponse:
        def __enter__(self):
            return self

        def __exit__(self, *_args):
            return False

        def read(self, _limit):
            return b"{}"

    with patch("server._open_github_request", return_value=FakeResponse()) as urlopen:
        assert github_request(
            "POST",
            "git/blobs",
            "placeholder-token",
            {"content": "safe"},
            target_branch="claude/security-fix",
        ) == {}
        urlopen.assert_called_once()



@pytest.mark.parametrize(
    "endpoint,payload,method",
    [
        ("git/refs", {"ref": "refs/heads/main", "sha": "abc"}, "POST"),
        ("git/refs/heads/main", {"sha": "abc"}, "PATCH"),
        ("contents/README.md", {"branch": "main", "content": "x"}, "PUT"),
        ("pulls", {"head": "owner:main", "base": "main"}, "POST"),
    ],
)
def test_github_request_rejects_endpoint_or_payload_branch_mismatch(endpoint, payload, method):
    with patch("server._open_github_request") as urlopen:
        with pytest.raises(ValueError):
            github_request(
                method, endpoint, "placeholder-token", payload,
                target_branch="claude/feature",
            )
        urlopen.assert_not_called()


@pytest.mark.parametrize(
    "endpoint,payload,method",
    [
        ("git/refs", {"ref": "refs/heads/claude/feature", "sha": "abc"}, "POST"),
        ("git/refs/heads/claude/feature", {"sha": "abc"}, "PATCH"),
        ("contents/README.md", {"branch": "claude/feature"}, "PUT"),
        ("pulls", {"head": "ilya174:claude/feature", "base": "main"}, "POST"),
    ],
)
def test_github_request_accepts_matching_branch_targets(endpoint, payload, method):
    class FakeResponse:
        def __enter__(self):
            return self
        def __exit__(self, *_args):
            return False
        def read(self, _limit):
            return b"{}"

    with patch("server._open_github_request", return_value=FakeResponse()) as urlopen:
        assert github_request(
            method, endpoint, "placeholder-token", payload,
            target_branch="claude/feature",
        ) == {}
        urlopen.assert_called_once()



def test_github_request_rejects_method_endpoint_mismatch():
    with patch("server._open_github_request") as urlopen:
        with pytest.raises(ValueError):
            github_request(
                "POST",
                "git/refs/heads/claude/feature",
                "placeholder-token",
                {"sha": "abc"},
                target_branch="claude/feature",
            )
        urlopen.assert_not_called()



def test_github_request_rejects_pull_request_base_mismatch():
    with patch("server._open_github_request") as urlopen:
        with pytest.raises(ValueError):
            github_request(
                "POST",
                "pulls",
                "placeholder-token",
                {"head": "ilya174:claude/feature", "base": "develop"},
                target_branch="claude/feature",
            )
        urlopen.assert_not_called()



def test_github_request_rejects_pull_request_from_other_owner():
    with patch("server._open_github_request") as urlopen:
        with pytest.raises(ValueError):
            github_request(
                "POST",
                "pulls",
                "placeholder-token",
                {"head": "attacker:claude/feature", "base": "main"},
                target_branch="claude/feature",
            )
        urlopen.assert_not_called()



@pytest.mark.parametrize("endpoint", [
    "contents/../git/refs",
    "contents/%2e%2e/git/refs",
    "contents//README.md",
    "contents/%5c..%5csecret",
    "contents/%252e%252e/git/refs",
])
def test_github_request_rejects_unsafe_write_endpoint_paths(endpoint):
    with patch("server._open_github_request") as urlopen:
        with pytest.raises(ValueError):
            github_request(
                "PUT", endpoint, "placeholder-token",
                {"branch": "claude/feature"},
                target_branch="claude/feature",
            )
        urlopen.assert_not_called()



def test_github_requests_do_not_follow_redirects():
    handler = server._NoRedirectHandler()
    request = server.urllib.request.Request("https://api.github.com/repos/ilya174/mobilebot11")
    assert handler.redirect_request(
        request, None, 302, "Found", {}, "https://attacker.example/collect"
    ) is None
