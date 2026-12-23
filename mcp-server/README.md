# MobileBot11 MCP server

A small, read-only MCP endpoint for the public MobileBot11 documentation.

## Endpoint

The server uses MCP Streamable HTTP on port `8000`, path `/mcp`.

## Tools

- `get_project_overview` — project purpose, current constraints, and team roles.
- `list_project_documents(folder)` — list indexed Markdown documents in `docs/` or `ai-workspace/`.
- `read_project_document(path)` — read an approved Markdown document.

## Security boundary

This first version has no write tools, no secret access, no arbitrary URL fetch, and no repository mutation. Authentication is intentionally not required because the server exposes only already-public Markdown documentation. Document paths are restricted to `README.md`, `docs/*.md`, and `ai-workspace/*.md`; responses are capped at 256 KiB and outbound requests time out after 12 seconds.

The server does not access private repository content. Do not add write capabilities or private repository access without designing authentication, authorization, audit logging, and explicit human approval first.

## Run locally

```bash
python -m pip install -r requirements.txt
PORT=8000 python server.py
```

Connect an MCP client to `http://localhost:8000/mcp` for local testing.

## Deploy to the Gagarin project

The Gagarin project has already been created:

- Project ID: `vp9ze5qd`
- Project name: `mobilebot11`
- Cluster: `fr-par-1`
- Service name: `mcp`
- Container port: `8000`

Gagarin accepts images from its own registry. Build, push, and deploy with `gg ship` from the `mcp-server/` directory on a machine with Docker running and an approved Gagarin CLI credential.

```bash
go install github.com/gagarin-cloud/gg@latest
export PATH="$(go env GOPATH)/bin:$PATH"
gg whoami
docker info
cd mcp-server
gg ship vp9ze5qd/mcp:8000
```

If `gg whoami` reports no credential, run `gg login`, open the authorization link it prints, approve it, then run `gg login` again. Never paste credentials into chat or commit them.

After `gg ship` succeeds, verify the service with `gg status vp9ze5qd`. The service still needs its generated public address assigned; do not guess the hostname. The project owner/authorized operator should then add the Gagarin-generated address. The MCP path is `/mcp`.

## Validation

Install development dependencies and run:

```bash
python -m pip install -r requirements-dev.txt
python -m pytest -q
```

Do not put credentials in this directory or commit them.
