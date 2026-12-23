"""Read-only MCP server exposing selected public MobileBot11 documentation."""
from __future__ import annotations

import base64
import json
import os
import re
import urllib.error
import urllib.parse
import urllib.request
from typing import Any

from mcp.server.fastmcp import FastMCP

REPOSITORY = "ilya174/mobilebot11"
BRANCH = "hardening/phase-1-security"
API_ROOT = f"https://api.github.com/repos/{REPOSITORY}/contents"
MAX_BYTES = 256 * 1024
TIMEOUT_SECONDS = 12

mcp = FastMCP(
    "MobileBot11 AI Team",
    instructions=(
        "Read-only documentation connector for the MobileBot11 project. "
        "Use it to inspect project documentation and AI collaboration rules. "
        "It cannot edit files, create commits, merge pull requests, access secrets, "
        "or trigger builds and deployments."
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

def github_get(path: str) -> bytes:
    encoded = urllib.parse.quote(path, safe="/")
    url = f"{API_ROOT}/{encoded}?ref={urllib.parse.quote(BRANCH, safe='')}"
    request = urllib.request.Request(
        url,
        headers={
            "Accept": "application/vnd.github+json",
            "User-Agent": "MobileBot11-MCP/0.1",
            "X-GitHub-Api-Version": "2022-11-28",
        },
        method="GET",
    )
    with urllib.request.urlopen(request, timeout=TIMEOUT_SECONDS) as response:
        data = response.read(MAX_BYTES + 1)
    if len(data) > MAX_BYTES:
        raise ValueError("Document exceeds the 256 KiB response limit.")
    return data

@mcp.tool()
def get_project_overview() -> str:
    """Return the purpose, current phase, and non-negotiable project constraints."""
    return (
        "# MobileBot11\n"
        "Android-first hybrid autonomous agent. Android is the primary execution "
        "environment; GitHub stores source, project knowledge, and generated artifacts.\n\n"
        "Current priority: complete architecture, security, implementation, and "
        "testing before any APK build. The project is not release-ready merely "
        "because documentation or module placeholders exist.\n\n"
        "Roles: ChatGPT coordinates architecture and independent review; GitHub "
        "Copilot implements scoped engineering tasks; Claude provides independent "
        "analysis and review; the human owner approves consequential decisions.\n\n"
        "Rules: never modify main directly; use feature branches and pull requests; "
        "do not merge without owner approval; do not expose secrets; report "
        "unverified tests honestly; do not build an APK until the release gate is "
        "passed and the owner explicitly authorizes it.\n\n"
        f"Documentation source branch: {BRANCH}."
    )

@mcp.tool()
def list_project_documents(folder: str = "ai-workspace") -> str:
    """List Markdown files in docs/ or ai-workspace/ (read-only)."""
    if folder not in ("docs", "ai-workspace"):
        raise ValueError("Allowed folders: docs, ai-workspace.")
    raw = github_get(folder)
    entries: Any = json.loads(raw.decode("utf-8"))
    if not isinstance(entries, list):
        raise ValueError("GitHub returned an unexpected directory response.")
    names = sorted(
        item.get("name", "")
        for item in entries
        if item.get("type") == "file" and item.get("name", "").endswith(".md")
    )
    return "\n".join(names) if names else "No Markdown documents found."

@mcp.tool()
def read_project_document(path: str) -> str:
    """Read one approved Markdown document from README.md, docs/, or ai-workspace/."""
    safe_path = validate_doc_path(path)
    raw = github_get(safe_path)
    # GitHub contents endpoint returns a JSON object with base64-encoded content.
    payload = json.loads(raw.decode("utf-8"))
    if payload.get("type") != "file" or payload.get("encoding") != "base64":
        raise ValueError("The requested path is not a readable file.")
    encoded = "".join(payload.get("content", "").split())
    content = base64.b64decode(encoded, validate=True).decode("utf-8")
    if len(content.encode("utf-8")) > MAX_BYTES:
        raise ValueError("Document exceeds the 256 KiB response limit.")
    return content

if __name__ == "__main__":
    mcp.run(transport="streamable-http")
