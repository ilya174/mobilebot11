# MobileBot11 MCP server

A small, read-only MCP endpoint for the public MobileBot11 documentation.

## Endpoint

The server uses MCP Streamable HTTP on port `8000`, path `/mcp`.

## Tools

- `get_project_overview` — project purpose, current constraints, and team roles.
- `list_project_documents(folder)` — list Markdown documents in `docs/` or `ai-workspace/`.
- `read_project_document(path)` — read an approved Markdown document.

## Security boundary

This first version is intentionally read-only and requires no GitHub token because it reads only the public repository. It has no write, commit, merge, arbitrary URL fetch, shell, file-system, or secret-reading tools. Document paths are restricted to `README.md`, `docs/*.md`, and `ai-workspace/*.md`; responses are capped at 256 KiB and requests time out.

Do not add write capabilities or private repository access without designing authentication, authorization, audit logging, and explicit human approval first.

## Run locally

```bash
python -m pip install -r requirements.txt
PORT=8000 python server.py
```

Connect an MCP client to `http://localhost:8000/mcp` for local testing.

## Deploy

The image must be built and pushed to the Gagarin project registry before the Gagarin service can be deployed. See the repository's deployment notes and Gagarin instructions. Do not put credentials in this directory or commit them.
