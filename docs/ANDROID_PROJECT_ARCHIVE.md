# Android project archive

`AndroidProjectArchiveBuilder` packages the validated fixed-template Android project into a UTF-8 ZIP archive.

The archive builder enforces path, entry-count, per-file, total archive and expanded-size limits. It rejects absolute paths, traversal segments, backslashes, control characters, duplicate entries and empty files. ZIP entries use stable timestamps to keep archive output reproducible.

`inspect` reads archive entries without extracting them to disk and enforces the same path and expanded-size boundary. This is intended as a prerequisite for the later GitHub upload and controlled CI build pipeline; it does not execute Gradle or extract untrusted archives.
