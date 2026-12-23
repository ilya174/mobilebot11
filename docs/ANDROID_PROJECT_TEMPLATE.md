# Android project template

MobileBot11 can produce a deterministic starter Android application from a small
validated metadata specification.

## Safety boundary

The generator accepts only project name, Java/Kotlin package name, app label and
a short description. It does not accept source code, Gradle snippets, shell
commands, manifest fragments, dependencies or arbitrary file paths from a model
or user prompt.

Gradle scripts, manifest, Kotlin activity and resource structure are fixed
templates. User-provided label and description are XML-escaped and placed only
in a string resource. Package names and project names are validated before
template generation.

## Generated project

The template includes:

- Gradle settings and root plugin declarations;
- Android app Gradle configuration (JDK 17, API 29+, compile/target SDK 35);
- a minimal launcher activity;
- manifest and string resources;
- build instructions.

This is a starter project, not yet a user-customizable full APK build pipeline.
The next stage must package the generated files, upload them to an isolated
GitHub branch and run a controlled CI build before presenting an APK artifact.
