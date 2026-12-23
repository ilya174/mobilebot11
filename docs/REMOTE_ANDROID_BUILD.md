# Remote Android starter APK builds

A request is one JSON file under build-requests/ on a fresh branch named
agent/build-request-<id>. It must contain exactly four string fields:
project_name, package_name, app_label, and description.

The workflow accepts no source files, Gradle scripts, shell commands, dependency
coordinates, or arbitrary build options. It validates metadata and generates
the project from the checked-in fixed template before invoking Gradle. The
workflow has read-only repository permissions and does not publish commits.

On success, GitHub Actions uploads app-debug.apk as an artifact named
mobilebot11-generated-apk-<run number>, retained for 14 days.

This is a debug APK from the fixed starter template, not an app with custom
features. Retrieving the artifact into the Android app is a separate step.

## In-app flow

For a completed Android starter task, choose **Собрать APK в облаке**. The app
creates a fresh request branch from main and uploads only the validated JSON
metadata. GitHub Actions then builds the fixed starter project.

After a short wait, choose **Проверить сборку / скачать APK** on that task. The
app checks the exact request branch, finds the successful Actions artifact,
extracts only app-debug.apk, and saves it to Downloads/MobileBot11. The GitHub
token needs repository Contents write access to submit a request and Actions
read access to inspect and download the workflow artifact. The signed artifact
download URL is fetched without forwarding the GitHub token.

The Android task currently produces a starter app that displays its bounded
description. It does not yet implement arbitrary features requested in natural
language.
