"""MobileBot11 remote MCP server with authenticated, branch-only GitHub writes.

Without GitHub credentials the server remains public and read-only.
When write credentials are configured, every MCP request must also carry
the matching X-API-Key header.
"""
from __future__ import annotations

import base64
import hmac
import json
import os
import re
import urllib.error
import urllib.parse
import urllib.request
from typing import Any

from mcp.server.fastmcp import FastMCP

REPOSITORY = "ilya174/mobilebot11"
DOC_BRANCH = "hardening/phase-1-security"
RAW_ROOT = f"https://raw.githubusercontent.com/{REPOSITORY}/{urllib.parse.quote(DOC_BRANCH, safe='/')}"
GITHUB_API = f"https://api.github.com/repos/{REPOSITORY}"
MAX_BYTES = 256 * 1024
MAX_CHANGE_BYTES = 256 * 1024
MAX_TOTAL_CHANGE_BYTES = 1024 * 1024
MAX_FILES_PER_COMMIT = 20
TIMEOUT_SECONDS = 15

DOC_INDEX = {
    "docs": [
        "README.md", "ARCHITECTURE.md", "PROJECT_BLUEPRINT.md",
        "FILE_CATALOG.md", "SECURITY_MODEL.md", "TEST_STRATEGY.md",
        "AGENT_PROTOCOL.md", "DECISIONS.md", "CURRENT_AUDIT.md",
        "ROADMAP.md", "TASK_EXECUTION.md",
    ],
    "ai-workspace": [
        "README.md", "IMPROVEMENTS.md", "FIRST_TASK.md",
        "CLAUDE_ONBOARDING.md",
    ],
}

mcp = FastMCP(
    "MobileBot11 AI Team",
    instructions=(
        "You are connected to the MobileBot11 project. Read project instructions "
        "before acting. You may inspect files, create a branch named claude/<task>, "
        "commit bounded text-file changes to that branch, and open a pull request "
        "to main. Never write to main, never merge a pull request, never modify "
        "the MCP server, deployment workflows, or repository security configuration. "
        "Run and report checks honestly; GitHub Actions provides CI. Ask the owner "
        "before destructive or release actions."
    ),
    host="0.0.0.0",
    port=int(os.getenv("PORT", "8000")),
)


def validate_doc_path(path: str) -> str:
    """Accept only Markdown documents in the explicitly approved public areas."""
    if not isinstance(path, str) or not path or len(path) > 240:
        raise ValueError("Invalid path.")
    if "\\" in path or path.startswith("/") or "\x00" in path:
        raise ValueError("Invalid path.")
    parts = path.split("/")
    if any(part in ("", ".", "..") for part in parts):
        raise ValueError("Invalid path.")
    if not path.endswith(".md"):
        raise ValueError("Only Markdown documentation is available.")
    allowed = (
        path == "README.md"
        or path.startswith("docs/")
        or path.startswith("ai-workspace/")
    )
    if not allowed:
        raise ValueError("This path is outside the public documentation allowlist.")
    return path


def validate_repo_path(path: str) -> str:
    """Reject traversal and protected infrastructure/security paths."""
    if not isinstance(path, str) or not path or len(path) > 240:
        raise ValueError("Invalid repository path.")
    if path.startswith("/") or "\\" in path or "\x00" in path:
        raise ValueError("Invalid repository path.")
    parts = path.split("/")
    if any(part in ("", ".", "..") for part in parts):
        raise ValueError("Invalid repository path.")
    first = parts[0].lower()
    protected = {".github", ".git", "mcp-server"}
    if first in protected or path == ".gagarin.json":
        raise ValueError("This path is protected from Claude write access.")
    if path.endswith((".pem", ".key", ".p12", ".pfx")):
        raise ValueError("Key and certificate files are not allowed.")
    return path


def validate_claude_branch(branch: str) -> str:
    if not isinstance(branch, str) or not branch.startswith("claude/"):
        raise ValueError("Writes are allowed only on branches named claude/<task>.")
    if len(branch) > 100 or not re.fullmatch(r"claude/[a-zA-Z0-9][a-zA-Z0-9._/-]*", branch):
        raise ValueError("Invalid Claude branch name.")
    if ".." in branch or branch.endswith("/") or "//" in branch:
        raise ValueError("Invalid Claude branch name.")
    return branch


def require_write_access() -> tuple[str, str]:
    token = (os.getenv("GITHUB_TOKEN", "").strip()
             or os.getenv("CLAUDE_GITHUB_GITHUB_TOKEN", "").strip())
    api_key = (os.getenv("MCP_API_KEY", "").strip()
               or os.getenv("CLAUDE_GITHUB_MCP_API_KEY", "").strip())
    if not token or not api_key:
        raise PermissionError(
            "Repository write access is not configured. The server is read-only."
        )
    return token, api_key


def _validate_write_target(method: str, endpoint: str,
                           payload: dict[str, Any] | None, target_branch: str) -> None:
    """Bind the declared branch to the branch actually addressed by the API request."""
    validate_claude_branch(target_branch)
    parsed = urllib.parse.urlsplit(endpoint)
    if parsed.scheme or parsed.netloc or parsed.fragment:
        raise ValueError("GitHub write endpoint must be a relative API path.")
    path = urllib.parse.unquote(parsed.path).lstrip("/")
    if "%" in path or "\\" in path or any(part in ("", ".", "..") for part in path.split("/")):
        raise ValueError("GitHub write endpoint contains an unsafe path.")
    data = payload or {}

    if path == "git/refs":
        if method.upper() != "POST":
            raise ValueError("Git ref creation requires POST.")
        actual = data.get("ref")
        expected = f"refs/heads/{target_branch}"
        if actual != expected:
            raise ValueError("Git ref payload does not match the declared target branch.")
        return

    if path.startswith("git/refs/heads/"):
        if method.upper() != "PATCH":
            raise ValueError("Git ref updates require PATCH.")
        actual = path.removeprefix("git/refs/heads/")
        if actual != target_branch:
            raise ValueError("Git ref endpoint does not match the declared target branch.")
        return

    if path.startswith("contents/"):
        if method.upper() != "PUT":
            raise ValueError("Contents writes require PUT.")
        if data.get("branch") != target_branch:
            raise ValueError("Contents payload does not match the declared target branch.")
        return

    if path == "pulls":
        if method.upper() != "POST":
            raise ValueError("Pull request creation requires POST.")
        head = data.get("head")
        if isinstance(head, str) and ":" in head:
            owner, actual = head.split(":", 1)
            if owner != "ilya174":
                raise ValueError("Pull request head must belong to the configured repository owner.")
        else:
            actual = head if isinstance(head, str) else None
        if actual != target_branch:
            raise ValueError("Pull request head does not match the declared target branch.")
        if data.get("base") != "main":
            raise ValueError("Pull requests must target the protected main branch.")
        return

    # Git blobs, trees, and commits are branch-neutral intermediate objects.
    if path in {"git/blobs", "git/trees", "git/commits"}:
        if method.upper() != "POST":
            raise ValueError("Git object creation requires POST.")
        return

    raise ValueError("GitHub write endpoint is not allowed.")


class _NoRedirectHandler(urllib.request.HTTPRedirectHandler):
    """Do not forward authenticated GitHub requests through redirects."""

    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None


def _open_github_request(request: urllib.request.Request):
    opener = urllib.request.build_opener(_NoRedirectHandler())
    return opener.open(request, timeout=TIMEOUT_SECONDS)


def github_request(method: str, endpoint: str, token: str,
                   payload: dict[str, Any] | None = None, *,
                   target_branch: str | None = None) -> Any:
    """Perform a GitHub request, requiring the actual write target to match."""
    if method.upper() not in {"GET", "HEAD"}:
        if target_branch is None:
            raise ValueError("Every GitHub write must declare an allowed target branch.")
        _validate_write_target(method, endpoint, payload, target_branch)
    url = f"{GITHUB_API}/{endpoint.lstrip('/')}"
    body = None if payload is None else json.dumps(payload).encode("utf-8")
    request = urllib.request.Request(
        url,
        data=body,
        headers={
            "Accept": "application/vnd.github+json",
            "Authorization": f"Bearer {token}",
            "X-GitHub-Api-Version": "2022-11-28",
            "User-Agent": "MobileBot11-MCP/0.2",
            "Content-Type": "application/json",
        },
        method=method,
    )
    try:
        with _open_github_request(request) as response:
            raw = response.read(MAX_TOTAL_CHANGE_BYTES + 1024)
        return json.loads(raw.decode("utf-8")) if raw else {}
    except urllib.error.HTTPError as exc:
        # Never return request headers or credential-bearing diagnostics.
        raise RuntimeError(f"GitHub API returned HTTP {exc.code}.") from None
    except urllib.error.URLError:
        raise RuntimeError("GitHub API is temporarily unreachable.") from None


def github_read_file(path: str, ref: str) -> str:
    safe_path = validate_repo_path(path)
    token, _ = require_write_access()
    encoded_path = urllib.parse.quote(safe_path, safe="/")
    encoded_ref = urllib.parse.quote(ref, safe="")
    result = github_request(
        "GET", f"contents/{encoded_path}?ref={encoded_ref}", token
    )
    if result.get("type") != "file" or result.get("encoding") != "base64":
        raise ValueError("The requested path is not a readable text file.")
    try:
        content = base64.b64decode(result["content"]).decode("utf-8")
    except (KeyError, ValueError, UnicodeDecodeError):
        raise ValueError("The requested file is not valid UTF-8 text.") from None
    if len(content.encode("utf-8")) > MAX_BYTES:
        raise ValueError("File exceeds the 256 KiB read limit.")
    return content


def github_get(path: str) -> bytes:
    encoded = urllib.parse.quote(path, safe="/")
    request = urllib.request.Request(
        f"{RAW_ROOT}/{encoded}",
        headers={"User-Agent": "MobileBot11-MCP/0.1"},
        method="GET",
    )
    with urllib.request.urlopen(request, timeout=TIMEOUT_SECONDS) as response:
        data = response.read(MAX_BYTES + 1)
    if len(data) > MAX_BYTES:
        raise ValueError("Document exceeds the 256 KiB response limit.")
    return data


@mcp.tool()
def get_project_overview() -> str:
    """Return project purpose, current rules, and available collaboration actions."""
    return (
        "# MobileBot11\n"
        "Android-first hybrid autonomous agent. Android is the primary execution "
        "environment; GitHub stores source, project knowledge, and generated artifacts.\n\n"
        "Claude may inspect repository files, create claude/* branches, commit "
        "bounded text-file changes on those branches, and open pull requests to main. "
        "Claude cannot write to main, merge pull requests, change protected "
        "infrastructure/security files, or deploy.\n\n"
        "Never expose secrets. Report tests only when actually run. Do not build "
        "or release an APK until the release gate is passed and the owner explicitly "
        "authorizes it. Read ai-workspace/CLAUDE_ONBOARDING.md before implementation.\n\n"
        f"Documentation source branch: {DOC_BRANCH}."
    )


@mcp.tool()
def list_project_documents(folder: str = "ai-workspace") -> str:
    """List indexed Markdown documents in docs/ or ai-workspace/."""
    if folder not in DOC_INDEX:
        raise ValueError("Allowed folders: docs, ai-workspace.")
    return "\n".join(sorted(DOC_INDEX[folder]))


@mcp.tool()
def read_project_document(path: str) -> str:
    """Read one approved Markdown document from README.md, docs/, or ai-workspace/."""
    safe_path = validate_doc_path(path)
    return github_get(safe_path).decode("utf-8")


@mcp.tool()
def list_repository_directory(path: str = "", ref: str = "main") -> str:
    """List files and folders in a repository directory on main or a Claude branch."""
    token, _ = require_write_access()
    if path:
        safe_path = validate_repo_path(path)
        encoded_path = urllib.parse.quote(safe_path, safe="/")
    else:
        encoded_path = ""
    if ref != "main":
        validate_claude_branch(ref)
    encoded_ref = urllib.parse.quote(ref, safe="")
    result = github_request(
        "GET", f"contents/{encoded_path}?ref={encoded_ref}", token
    )
    if isinstance(result, dict):
        result = [result]
    return "\n".join(
        f"{item.get('type', 'unknown')}  {item.get('path', '')}"
        for item in result
    )


@mcp.tool()
def read_repository_file(path: str, ref: str = "main") -> str:
    """Read a UTF-8 repository file, excluding protected infrastructure paths."""
    if ref != "main":
        validate_claude_branch(ref)
    return github_read_file(path, ref)


@mcp.tool()
def create_work_branch(task_slug: str, base: str = "main") -> str:
    """Create an isolated claude/<task> branch from main; never writes to main."""
    token, _ = require_write_access()
    if base != "main":
        raise ValueError("New Claude work branches must start from main.")
    slug = re.sub(r"[^a-zA-Z0-9._-]+", "-", task_slug.strip()).strip("-").lower()
    if not slug or len(slug) > 70:
        raise ValueError("Provide a short, meaningful task name.")
    branch = validate_claude_branch(f"claude/{slug}")
    base_ref = github_request("GET", "git/ref/heads/main", token)
    github_request(
        "POST", "git/refs", token,
        {"ref": f"refs/heads/{branch}", "sha": base_ref["object"]["sha"]},
        target_branch=branch,
    )
    return f"Created branch {branch} from main."


@mcp.tool()
def commit_file_changes(branch: str, message: str,
                        changes: list[dict[str, str]]) -> str:
    """Commit up to 20 new or updated UTF-8 text files atomically on a claude/* branch.

    Each changes item must contain path and content. Deletions and protected paths
    are not supported. This tool never targets main.
    """
    token, _ = require_write_access()
    safe_branch = validate_claude_branch(branch)
    if not isinstance(message, str) or not message.strip() or len(message) > 200:
        raise ValueError("Commit message must contain 1-200 characters.")
    if not isinstance(changes, list) or not changes or len(changes) > MAX_FILES_PER_COMMIT:
        raise ValueError("Provide between 1 and 20 file changes.")
    entries = []
    total = 0
    seen = set()
    for item in changes:
        if not isinstance(item, dict) or set(item) != {"path", "content"}:
            raise ValueError("Each change must contain exactly path and content.")
        path = validate_repo_path(item["path"])
        content = item["content"]
        if not isinstance(content, str):
            raise ValueError("File content must be UTF-8 text.")
        if path in seen:
            raise ValueError("A path may appear only once per commit.")
        seen.add(path)
        encoded = content.encode("utf-8")
        total += len(encoded)
        if len(encoded) > MAX_CHANGE_BYTES:
            raise ValueError(f"{path} exceeds the 256 KiB per-file limit.")
        if total > MAX_TOTAL_CHANGE_BYTES:
            raise ValueError("Combined changes exceed the 1 MiB commit limit.")
        blob = github_request(
            "POST", "git/blobs", token,
            {"content": content, "encoding": "utf-8"},
            target_branch=safe_branch,
        )
        entries.append({
            "path": path, "mode": "100644", "type": "blob",
            "sha": blob["sha"],
        })

    ref = github_request(
        "GET", f"git/ref/heads/{urllib.parse.quote(safe_branch, safe='/')}", token
    )
    parent_sha = ref["object"]["sha"]
    parent = github_request("GET", f"git/commits/{parent_sha}", token)
    tree = github_request(
        "POST", "git/trees", token,
        {"base_tree": parent["tree"]["sha"], "tree": entries},
        target_branch=safe_branch,
    )
    commit = github_request(
        "POST", "git/commits", token,
        {"message": message.strip(), "tree": tree["sha"], "parents": [parent_sha]},
        target_branch=safe_branch,
    )
    github_request(
        "PATCH",
        f"git/refs/heads/{urllib.parse.quote(safe_branch, safe='/')}",
        token,
        {"sha": commit["sha"], "force": False},
        target_branch=safe_branch,
    )
    return (
        f"Committed {len(entries)} file(s) to {safe_branch}. "
        f"Commit: {commit['sha']}"
    )


@mcp.tool()
def open_pull_request(branch: str, title: str, body: str,
                      draft: bool = False) -> str:
    """Open a pull request from claude/* into main; this tool cannot merge it."""
    token, _ = require_write_access()
    safe_branch = validate_claude_branch(branch)
    if not isinstance(title, str) or not title.strip() or len(title) > 200:
        raise ValueError("Pull request title must contain 1-200 characters.")
    if not isinstance(body, str) or len(body) > 10000:
        raise ValueError("Pull request description is too long.")
    result = github_request(
        "POST", "pulls", token,
        {
            "title": title.strip(),
            "head": safe_branch,
            "base": "main",
            "body": body,
            "draft": bool(draft),
            "maintainer_can_modify": True,
        },
        target_branch=safe_branch,
    )
    return f"Pull request #{result['number']}: {result['html_url']}"


class APIKeyMiddleware:
    """Require X-API-Key whenever GitHub write credentials are installed."""

    def __init__(self, app):
        self.app = app

    async def __call__(self, scope, receive, send):
        token = (os.getenv("GITHUB_TOKEN", "").strip()
                 or os.getenv("CLAUDE_GITHUB_GITHUB_TOKEN", "").strip())
        if scope["type"] == "http" and token:
            expected = (os.getenv("MCP_API_KEY", "").strip()
                        or os.getenv("CLAUDE_GITHUB_MCP_API_KEY", "").strip())
            headers = dict(scope.get("headers", []))
            supplied = headers.get(b"x-api-key", b"").decode("utf-8", "ignore")
            if not expected:
                status, message = 503, b"Write mode requires MCP_API_KEY."
            elif not hmac.compare_digest(supplied, expected):
                status, message = 401, b"Unauthorized."
            else:
                await self.app(scope, receive, send)
                return

            response_headers = [
                (b"content-type", b"text/plain; charset=utf-8"),
                (b"content-length", str(len(message)).encode("ascii")),
            ]
            await send({"type": "http.response.start", "status": status,
                        "headers": response_headers})
            await send({"type": "http.response.body", "body": message})
            return
        await self.app(scope, receive, send)


if __name__ == "__main__":
    import uvicorn

    app = APIKeyMiddleware(mcp.streamable_http_app())
    uvicorn.run(app, host="0.0.0.0", port=int(os.getenv("PORT", "8000")))
