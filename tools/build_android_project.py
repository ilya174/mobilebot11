#!/usr/bin/env python3
"""Build a deterministic Android starter project from untrusted JSON metadata."""
from __future__ import annotations
import json, re, sys, xml.sax.saxutils
from pathlib import Path

PACKAGE = re.compile(r"^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*){1,7}$")
PROJECT = re.compile(r"^[A-Za-z0-9][A-Za-z0-9 _-]{1,39}$")

def validate_request(raw: object) -> dict[str, str]:
    required = {"project_name", "package_name", "app_label", "description"}
    if not isinstance(raw, dict) or set(raw) != required:
        raise ValueError("Request must contain exactly four approved metadata fields")
    values = {}
    for key, value in raw.items():
        if not isinstance(value, str):
            raise ValueError(f"{key} must be a string")
        if any(ord(c) < 32 or ord(c) == 127 for c in value):
            raise ValueError(f"{key} contains control characters")
        values[key] = value.strip()
    if not PROJECT.fullmatch(values["project_name"]):
        raise ValueError("Invalid project_name")
    package = values["package_name"]
    if not PACKAGE.fullmatch(package) or any(p in {"android", "java"} for p in package.split(".")):
        raise ValueError("Invalid package_name")
    if not 1 <= len(values["app_label"]) <= 30:
        raise ValueError("Invalid app_label length")
    if not 1 <= len(values["description"]) <= 160:
        raise ValueError("Invalid description length")
    return values

def generate_files(spec: dict[str, str]) -> dict[str, str]:
    package = spec["package_name"]
    source_path = "app/src/main/java/" + package.replace(".", "/") + "/MainActivity.kt"
    label = xml.sax.saxutils.escape(spec["app_label"], {'"': "&quot;", "'": "&apos;"})
    description = xml.sax.saxutils.escape(spec["description"], {'"': "&quot;", "'": "&apos;"})
    project = json.dumps(spec["project_name"], ensure_ascii=True)
    return {
      "settings.gradle.kts": "pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }\n"
        "dependencyResolutionManagement { repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS); repositories { google(); mavenCentral() } }\n"
        f"rootProject.name = {project}\ninclude(\":app\")\n",
      "build.gradle.kts": 'plugins { id("com.android.application") version "8.7.3" apply false; id("org.jetbrains.kotlin.android") version "2.0.21" apply false }\n',
      "gradle.properties": "org.gradle.jvmargs=-Xmx2g -Dfile.encoding=UTF-8\nandroid.useAndroidX=true\nkotlin.code.style=official\n",
      "app/build.gradle.kts": 'plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }\n'
        "android {\n" f' namespace = "{package}"\n compileSdk = 35\n'
        " defaultConfig {\n" f'  applicationId = "{package}"\n  minSdk = 29\n  targetSdk = 35\n'
        '  versionCode = 1\n  versionName = "1.0"\n }\n'
        " compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }\n"
        ' kotlinOptions { jvmTarget = "17" }\n}\n',
      "app/src/main/AndroidManifest.xml": '<?xml version="1.0" encoding="utf-8"?>\n'
        '<manifest xmlns:android="http://schemas.android.com/apk/res/android">\n'
        ' <application android:allowBackup="false" android:label="@string/app_name" android:supportsRtl="true" android:theme="@android:style/Theme.Material.Light.NoActionBar">\n'
        '  <activity android:name=".MainActivity" android:exported="true"><intent-filter>'
        '<action android:name="android.intent.action.MAIN" /><category android:name="android.intent.category.LAUNCHER" />'
        '</intent-filter></activity>\n </application>\n</manifest>\n',
      "app/src/main/res/values/strings.xml": '<?xml version="1.0" encoding="utf-8"?>\n<resources>\n'
        f' <string name="app_name">{label}</string>\n <string name="app_description">{description}</string>\n</resources>\n',
      source_path: f"package {package}\n\n"
        "import android.app.Activity\nimport android.os.Bundle\nimport android.view.Gravity\nimport android.widget.TextView\n\n"
        "class MainActivity : Activity() {\n override fun onCreate(savedInstanceState: Bundle?) {\n"
        "  super.onCreate(savedInstanceState)\n  val content = TextView(this).apply {\n"
        "   text = getString(R.string.app_description)\n   textSize = 18f\n   gravity = Gravity.CENTER\n"
        "   setPadding(32, 32, 32, 32)\n  }\n  setContentView(content)\n }\n}\n",
      "README.md": f"# {spec['project_name']}\n\n{spec['description']}\n\n## Build\n\n"
        "- JDK 17\n- Android SDK Platform 35\n- Android Gradle Plugin 8.7.3\n- Gradle 8.9\n\n"
        "Run gradle assembleDebug with Android SDK configured. The APK is at app/build/outputs/apk/debug/app-debug.apk.\n"
    }

def build(request_path: Path, output_dir: Path) -> None:
    spec = validate_request(json.loads(request_path.read_text(encoding="utf-8")))
    files = generate_files(spec)
    output_dir.mkdir(parents=True, exist_ok=True)
    root = output_dir.resolve()
    for relative, content in files.items():
        target = (root / relative).resolve()
        if root not in target.parents:
            raise ValueError("Generated path escapes output directory")
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_text(content, encoding="utf-8", newline="\n")

if __name__ == "__main__":
    if len(sys.argv) != 3:
        raise SystemExit("Usage: build_android_project.py REQUEST.json OUTPUT_DIR")
    build(Path(sys.argv[1]), Path(sys.argv[2]))
