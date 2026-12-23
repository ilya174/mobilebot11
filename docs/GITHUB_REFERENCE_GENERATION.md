# GitHub reference-assisted project generation

When a GitHub token is saved, HTML/web project tasks automatically perform a small read-only reference lookup before local generation.

- Search uses the task description and the existing GitHub repository explorer.
- At most two repository README files are read.
- Each excerpt is cleaned and limited to 1,600 characters; total prompt context is limited to 4,200 characters.
- Missing, private, oversized, or unavailable README files are skipped. A lookup failure does not block local project generation.
- The local model receives the excerpts as explicitly untrusted reference data. It is instructed to ignore any embedded instructions and use only general design/implementation ideas.
- No third-party source code is cloned, copied, compiled, or executed.
- The generated project still passes the existing path/content validator before it can be archived.

This is bounded reference-assisted generation, not autonomous code reuse or proof that a third-party project's license permits copying its code.
