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
