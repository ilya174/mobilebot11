"""Read-only MCP server exposing selected public MobileBot11 documentation."""
from __future__ import annotations

import os
import urllib.parse
import urllib.request

from mcp.server.fastmcp import FastMCP

REPOSITORY = "ilya174/mobilebot11"
BRANCH = "hardening/phase-1-security"
RAW_ROOT = f"https://raw.githubusercontent.com/{REPOSITORY}/{urllib.parse.quote(BRANCH, safe='/')}"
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
    url = f"{RAW_ROOT}/{encoded}"
    request = urllib.request.Request(
        url,
        headers={"User-Agent": "MobileBot11-MCP/0.1"},
        method="GET",
    )
    with urllib.request.urlopen(request, timeout=TIMEOUT_SECONDS) as response:
        data = response.read(MAX_BYTES + 1)
    if len(data) > MAX_BYTES:
        raise ValueError("Document exceeds the 256 KiB response limit.")
    return data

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
    """List indexed Markdown documents in docs/ or ai-workspace/ (read-only)."""
    if folder not in DOC_INDEX:
        raise ValueError("Allowed folders: docs, ai-workspace.")
    return "\n".join(sorted(DOC_INDEX[folder]))

@mcp.tool()
def read_project_document(path: str) -> str:
    """Read one approved Markdown document from README.md, docs/, or ai-workspace/."""
    safe_path = validate_doc_path(path)
    raw = github_get(safe_path)
    return raw.decode("utf-8")

if __name__ == "__main__":
    mcp.run(transport="streamable-http")
