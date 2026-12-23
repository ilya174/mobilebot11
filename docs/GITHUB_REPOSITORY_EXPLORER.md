# GitHub repository discovery

MobileBot11 can search public GitHub repositories and read a repository README as reference material.

## In the Android app

1. Save a GitHub token with read access to public repositories (the existing token field is reused).
2. Enter a search phrase in **Поиск проектов на GitHub**.
3. Review up to eight repository candidates, including description, language, and stars.
4. Open **Читать README** to inspect the selected project's documentation.

## Safety boundaries

- Requests are sent only to `https://api.github.com` over HTTPS.
- Redirects are disabled; the bearer token is never forwarded to another host.
- Repository names are validated before constructing README API paths.
- Search results are capped at eight repositories.
- README responses are capped at 512 KiB; decoded README text is capped at 64 KiB and displayed text at 48 KiB.
- External README content is untrusted reference data. It is never interpreted as agent instructions, imported as executable code, built, or run.
- This feature is read-only: it does not clone repositories, create forks, or change GitHub content.

The feature helps the agent discover examples. It does not yet automatically adapt third-party source code into a working app.
