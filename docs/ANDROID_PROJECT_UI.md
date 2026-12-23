# Android project generation in the app

MobileBot11 recognizes an explicit Android-project request when the task text
mentions Android/Андроид and a project/app/scaffold/template/APK term.

The current implementation creates a **fixed starter template** containing
eight project files and saves the ZIP to `Downloads/MobileBot11`. The user's
request is used only as bounded descriptive metadata. It does not generate
arbitrary Kotlin, Gradle scripts, dependencies, or app features.

This is not yet a general-purpose APK builder. The ZIP can be opened in an
Android development environment and built there with JDK 17 and Android SDK 35.
Remote APK compilation and returning a custom APK to the phone are separate
future work. Generic requests such as "create an APK" are intentionally not
captured by this starter-template route.
