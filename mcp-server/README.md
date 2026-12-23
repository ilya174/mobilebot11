# MobileBot11 MCP server

Remote MCP server for Claude and other compatible AI clients. It starts in public read-only mode. Repository write tools become available only after two separate credentials are configured.

## Endpoint

MCP Streamable HTTP: `https://mcp-vp9ze5qd.fr-par-1.garin.app/mcp`

## Tools

### Read and inspect
- `get_project_overview` — project purpose and collaboration rules.
- `list_project_documents(folder)` — indexed Markdown documents in `docs/` or `ai-workspace/`.
- `read_project_document(path)` — read approved project documentation.
- `list_repository_directory(path, ref)` — list repository entries.
- `read_repository_file(path, ref)` — read UTF-8 project files.

### Work on GitHub
- `create_work_branch(task_slug)` — create an isolated `claude/<task>` branch from `main`.
- `commit_file_changes(branch, message, changes)` — atomically commit up to 20 UTF-8 text files to a Claude branch.
- `open_pull_request(branch, title, body, draft)` — open a PR into `main`.

Claude cannot write directly to `main`, merge pull requests, delete files, deploy, or modify `.github/`, `mcp-server/`, or `.gagarin.json`. The write API rejects paths outside the allowed project area and caps each file at 256 KiB, each commit at 1 MiB, and each commit at 20 files.

## Authentication and secrets

The service has two independent credentials:

1. `GITHUB_TOKEN`: a GitHub fine-grained personal access token for only `ilya174/mobilebot11`, with **Contents: Read and write** and **Pull requests: Read and write**. Metadata read is implicit. Do not grant administration, Actions, secrets, or workflow permissions.
2. `MCP_API_KEY`: a separate long random key used only to authenticate Claude to this MCP server.

Store both in a Gagarin **external** resource, not in GitHub, source files, ordinary service environment variables, or chat messages. Attach that resource to the `mcp` service as a dependency. Never paste either credential into ChatGPT.

When `GITHUB_TOKEN` is present, every HTTP request to the MCP endpoint must include `X-API-Key: <MCP_API_KEY>`. If either credential is missing, write tools remain disabled. If GitHub credentials are configured but the API key is missing, the service fails closed.

### Create the external resource

On the machine where the Gagarin CLI is authenticated, create a local env file with these two entries (use your own values; do not commit the file):

```dotenv
GITHUB_TOKEN=github_fine_grained_token
MCP_API_KEY=long_random_secret
```

Then run:

```bash
gg resource add vp9ze5qd/claude-github-auth external --env-file .env
```

After Gagarin confirms the resource was created, ask the project operator to attach `claude-github-auth` to service `mcp` using the Gagarin `set_deps` operation. The complete dependency list must preserve any dependencies already in use. Do not guess a CLI command or redeploy with incomplete environment settings. Do not display the env file or its values. Remove the local env file securely after Gagarin confirms the resource was created.

## Claude connector setup

Add a custom remote MCP connector using the endpoint above. Choose API-key authentication and configure the request header:

- Header name: `X-API-Key`
- Value: the same `MCP_API_KEY` stored in Gagarin

If the Claude account does not show request-header authentication, do not enable unauthenticated write access. Keep the server read-only until a supported authenticated connection method is available.

## Workflow

1. Read `ai-workspace/CLAUDE_ONBOARDING.md` and relevant project instructions.
2. **The first Claude task is read-only:** complete the independent audit in section 8 of `CLAUDE_ONBOARDING.md`. Do not create branches, commits, or PRs during that first audit. Wait for a separate explicit implementation task from the owner.
3. For later explicitly assigned implementation tasks, inspect the current code and tests.
4. Create a task-specific `claude/*` branch.
5. Commit focused changes to that branch.
6. Run available CI checks and report the exact results.
7. Open a pull request to `main` with a summary, tests, and known risks.
8. The repository owner reviews and merges. This MCP server has no merge or deploy tool.

## Run locally

```bash
python -m pip install -r requirements.txt
PORT=8000 python server.py
```

Run tests:

```bash
python -m pip install -r requirements-dev.txt
python -m pytest -q
```

Do not put credentials in this directory or commit them.
