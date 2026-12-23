package ru.ilya174.mobilebot11.core

/**
 * Produces a small, deterministic Android application project.
 *
 * User input is restricted to metadata. Build scripts, manifest structure and
 * application source code are fixed templates; no model-generated commands or
 * Gradle logic are executed.
 */
data class AndroidProjectSpec(
    val projectName: String,
    val packageName: String,
    val appLabel: String,
    val description: String
)

data class AndroidProjectFile(
    val path: String,
    val content: String
)

data class AndroidProjectTemplate(
    val name: String,
    val packageName: String,
    val files: List<AndroidProjectFile>
)

object AndroidProjectSpecValidator {
    private val packagePattern = Regex(
        "^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*){1,7}$"
    )
    private val projectNamePattern = Regex("^[a-zA-Z0-9][a-zA-Z0-9 _-]{1,39}$")

    fun validate(spec: AndroidProjectSpec): AndroidProjectSpec {
        require(spec.projectName == spec.projectName.trim() &&
            projectNamePattern.matches(spec.projectName)) {
            "Название проекта: 2–40 символов, латиница, цифры, пробел, дефис или подчёркивание"
        }
        require(packagePattern.matches(spec.packageName) &&
            spec.packageName.split('.').all { it != "android" && it != "java" }) {
            "Некорректное имя пакета Android"
        }
        require(spec.appLabel.isNotBlank() && spec.appLabel.length <= 30 &&
            spec.appLabel.none { it.isISOControl() }) {
            "Название приложения должно содержать от 1 до 30 печатных символов"
        }
        require(spec.description.isNotBlank() && spec.description.length <= 160 &&
            spec.description.none { it.isISOControl() }) {
            "Описание должно содержать от 1 до 160 печатных символов"
        }
        return spec
    }
}

object AndroidProjectTemplateGenerator {
    fun generate(untrustedSpec: AndroidProjectSpec): AndroidProjectTemplate {
        val spec = AndroidProjectSpecValidator.validate(untrustedSpec)
        val sourcePath = "app/src/main/java/${spec.packageName.replace('.', '/')}/MainActivity.kt"

        val files = listOf(
            AndroidProjectFile(
                "settings.gradle.kts",
                """
                pluginManagement {
                    repositories {
                        google()
                        mavenCentral()
                        gradlePluginPortal()
                    }
                }

                dependencyResolutionManagement {
                    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
                    repositories {
                        google()
                        mavenCentral()
                    }
                }

                rootProject.name = "${kotlinString(spec.projectName)}"
                include(":app")
                """.trimIndent() + "\n"
            ),
            AndroidProjectFile(
                "build.gradle.kts",
                """
                plugins {
                    id("com.android.application") version "8.7.3" apply false
                    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
                }
                """.trimIndent() + "\n"
            ),
            AndroidProjectFile(
                "gradle.properties",
                """
                org.gradle.jvmargs=-Xmx2g -Dfile.encoding=UTF-8
                android.useAndroidX=true
                kotlin.code.style=official
                """.trimIndent() + "\n"
            ),
            AndroidProjectFile(
                "app/build.gradle.kts",
                """
                plugins {
                    id("com.android.application")
                    id("org.jetbrains.kotlin.android")
                }

                android {
                    namespace = "${spec.packageName}"
                    compileSdk = 35

                    defaultConfig {
                        applicationId = "${spec.packageName}"
                        minSdk = 29
                        targetSdk = 35
                        versionCode = 1
                        versionName = "1.0"
                    }

                    compileOptions {
                        sourceCompatibility = JavaVersion.VERSION_17
                        targetCompatibility = JavaVersion.VERSION_17
                    }

                    kotlinOptions {
                        jvmTarget = "17"
                    }
                }
                """.trimIndent() + "\n"
            ),
            AndroidProjectFile(
                "app/src/main/AndroidManifest.xml",
                """
                <?xml version="1.0" encoding="utf-8"?>
                <manifest xmlns:android="http://schemas.android.com/apk/res/android">
                    <application
                        android:allowBackup="false"
                        android:label="@string/app_name"
                        android:supportsRtl="true"
                        android:theme="@android:style/Theme.Material.Light.NoActionBar">
                        <activity
                            android:name=".MainActivity"
                            android:exported="true">
                            <intent-filter>
                                <action android:name="android.intent.action.MAIN" />
                                <category android:name="android.intent.category.LAUNCHER" />
                            </intent-filter>
                        </activity>
                    </application>
                </manifest>
                """.trimIndent() + "\n"
            ),
            AndroidProjectFile(
                "app/src/main/res/values/strings.xml",
                """
                <?xml version="1.0" encoding="utf-8"?>
                <resources>
                    <string name="app_name">${xmlEscape(spec.appLabel)}</string>
                    <string name="app_description">${xmlEscape(spec.description)}</string>
                </resources>
                """.trimIndent() + "\n"
            ),
            AndroidProjectFile(
                sourcePath,
                """
                package ${spec.packageName}

                import android.app.Activity
                import android.os.Bundle
                import android.view.Gravity
                import android.widget.TextView

                class MainActivity : Activity() {
                    override fun onCreate(savedInstanceState: Bundle?) {
                        super.onCreate(savedInstanceState)
                        val content = TextView(this).apply {
                            text = getString(R.string.app_description)
                            textSize = 18f
                            gravity = Gravity.CENTER
                            setPadding(32, 32, 32, 32)
                        }
                        setContentView(content)
                    }
                }
                """.trimIndent() + "\n"
            ),
            AndroidProjectFile(
                "README.md",
                """
                # ${markdownText(spec.projectName)}

                ${markdownText(spec.description)}

                ## Build

                - JDK 17
                - Android SDK Platform 35
                - Android Gradle Plugin 8.7.3
                - Gradle 8.9

                Run `gradle assembleDebug` from the project root in an environment
                with Android SDK configured. The debug APK is created at
                `app/build/outputs/apk/debug/app-debug.apk`.

                This project was generated from MobileBot11's fixed Android template.
                """.trimIndent() + "\n"
            )
        )

        validateGeneratedFiles(files)
        return AndroidProjectTemplate(spec.projectName, spec.packageName, files)
    }

    private fun validateGeneratedFiles(files: List<AndroidProjectFile>) {
        require(files.size == EXPECTED_FILE_COUNT) { "Шаблон содержит неожиданное число файлов" }
        require(files.map { it.path }.distinct().size == files.size) { "В шаблоне есть повторяющиеся пути" }
        files.forEach { file ->
            require(file.path.isNotBlank() && !file.path.startsWith("/") &&
                file.path.split('/').none { it.isBlank() || it == "." || it == ".." }) {
                "Недопустимый путь файла шаблона"
            }
            require(file.content.isNotBlank()) { "Шаблон содержит пустой файл: ${file.path}" }
            require(file.content.toByteArray(Charsets.UTF_8).size <= MAX_FILE_BYTES) {
                "Файл шаблона слишком большой: ${file.path}"
            }
        }
    }

    private fun xmlEscape(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "\\'")

    private fun kotlinString(value: String): String = value
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("$", "\\$")
        .replace("\n", " ")
        .replace("\r", " ")

    private fun markdownText(value: String): String =
        value.replace("<", "&lt;").replace(">", "&gt;")

    private const val EXPECTED_FILE_COUNT = 8
    private const val MAX_FILE_BYTES = 32 * 1024
}
