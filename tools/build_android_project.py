#!/usr/bin/env python3
"""Build a deterministic Android app from bounded metadata and an allowlisted template."""
from __future__ import annotations
import json, re, sys, xml.sax.saxutils
from pathlib import Path

PACKAGE = re.compile(r"^[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*){1,7}$")
PROJECT = re.compile(r"^[A-Za-z0-9][A-Za-z0-9 _-]{1,39}$")
TEMPLATES = {"starter", "counter", "notes", "todo", "calculator"}

def validate_request(raw: object) -> dict[str, str]:
    required = {"project_name", "package_name", "app_label", "description", "template_id"}
    if not isinstance(raw, dict) or set(raw) != required:
        raise ValueError("Request must contain exactly five approved metadata fields")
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
    if values["template_id"] not in TEMPLATES:
        raise ValueError("Unsupported template_id")
    return values

def activity_source(spec: dict[str, str]) -> str:
    package = spec["package_name"]
    if spec["template_id"] == "counter":
        return f'''package {package}

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {{
    private var count = 0
    private lateinit var countView: TextView

    override fun onCreate(savedInstanceState: Bundle?) {{
        super.onCreate(savedInstanceState)
        count = savedInstanceState?.getInt("count") ?: 0
        val root = LinearLayout(this).apply {{
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(32, 32, 32, 32)
        }}
        countView = TextView(this).apply {{
            textSize = 48f
            gravity = Gravity.CENTER
            text = count.toString()
        }}
        val add = Button(this).apply {{
            text = "Добавить"
            setOnClickListener {{ count++; countView.text = count.toString() }}
        }}
        val reset = Button(this).apply {{
            text = "Сбросить"
            setOnClickListener {{ count = 0; countView.text = "0" }}
        }}
        root.addView(countView)
        root.addView(add)
        root.addView(reset)
        setContentView(root)
    }}

    override fun onSaveInstanceState(outState: Bundle) {{
        outState.putInt("count", count)
        super.onSaveInstanceState(outState)
    }}
}}
'''
    if spec["template_id"] == "notes":
        return f'''package {package}

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast

class MainActivity : Activity() {{
    override fun onCreate(savedInstanceState: Bundle?) {{
        super.onCreate(savedInstanceState)
        val preferences = getSharedPreferences("notes", MODE_PRIVATE)
        val root = LinearLayout(this).apply {{
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(24, 24, 24, 24)
        }}
        val note = EditText(this).apply {{
            hint = "Напишите заметку"
            minLines = 5
            setText(preferences.getString("note", ""))
        }}
        val save = Button(this).apply {{
            text = "Сохранить"
            setOnClickListener {{
                preferences.edit().putString("note", note.text.toString()).apply()
                Toast.makeText(this@MainActivity, "Заметка сохранена", Toast.LENGTH_SHORT).show()
            }}
        }}
        root.addView(note, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        root.addView(save)
        setContentView(root)
    }}
}}
'''
    if spec["template_id"] == "todo":
        return f'''package {package}

import android.app.Activity
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {{
    override fun onCreate(savedInstanceState: Bundle?) {{
        super.onCreate(savedInstanceState)
        val preferences = getSharedPreferences("tasks", MODE_PRIVATE)
        val tasks = preferences.getStringSet("items", emptySet())?.toMutableSet() ?: mutableSetOf<String>()
        val root = LinearLayout(this).apply {{
            orientation = LinearLayout.VERTICAL
            setPadding(20, 20, 20, 20)
        }}
        val input = EditText(this).apply {{ hint = "Новая задача" }}
        val add = Button(this).apply {{ text = "Добавить задачу" }}
        val items = LinearLayout(this).apply {{ orientation = LinearLayout.VERTICAL }}
        fun renderItems() {{
            items.removeAllViews()
            tasks.toList().forEach {{ task ->
                items.addView(TextView(this@MainActivity).apply {{
                    text = "• " + task
                    textSize = 18f
                    setPadding(8, 12, 8, 12)
                    setOnClickListener {{
                        tasks.remove(task)
                        preferences.edit().putStringSet("items", tasks.toSet()).apply()
                        renderItems()
                    }}
                }}, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }}
        }}
        add.setOnClickListener {{
            val value = input.text.toString().trim()
            if (value.isNotEmpty()) {{
                tasks.add(value)
                preferences.edit().putStringSet("items", tasks.toSet()).apply()
                input.text.clear()
                renderItems()
            }}
        }}
        val scroll = ScrollView(this).apply {{ addView(items) }}
        root.addView(input)
        root.addView(add)
        root.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        renderItems()
        setContentView(root)
    }}
}}
'''
    if spec["template_id"] == "calculator":
        return f'''package {package}

import android.app.Activity
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {{
    override fun onCreate(savedInstanceState: Bundle?) {{
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {{
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(24, 24, 24, 24)
        }}
        val first = EditText(this).apply {{
            hint = "Первое число"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
        }}
        val second = EditText(this).apply {{
            hint = "Второе число"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
        }}
        val result = TextView(this).apply {{
            text = "Результат появится здесь"
            textSize = 20f
            gravity = Gravity.CENTER
        }}
        val operations = LinearLayout(this).apply {{ orientation = LinearLayout.HORIZONTAL }}
        listOf("+", "−", "×", "÷").forEach {{ symbol ->
            operations.addView(Button(this).apply {{
                text = symbol
                setOnClickListener {{
                    val a = first.text.toString().toDoubleOrNull()
                    val b = second.text.toString().toDoubleOrNull()
                    result.text = if (a == null || b == null) {{
                        "Введите два числа"
                    }} else if (symbol == "÷" && b == 0.0) {{
                        "На ноль делить нельзя"
                    }} else {{
                        val answer = when (symbol) {{
                            "+" -> a + b
                            "−" -> a - b
                            "×" -> a * b
                            else -> a / b
                        }}
                        answer.toString()
                    }}
                }}
            }}, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }}
        root.addView(first)
        root.addView(second)
        root.addView(operations)
        root.addView(result)
        setContentView(root)
    }}
}}
'''
    return f'''package {package}

import android.app.Activity
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {{
    override fun onCreate(savedInstanceState: Bundle?) {{
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {{
            orientation = LinearLayout.VERTICAL
            setPadding(20, 20, 20, 20)
        }}
        val input = EditText(this).apply {{ hint = "Новая задача" }}
        val add = Button(this).apply {{ text = "Добавить задачу" }}
        val items = LinearLayout(this).apply {{ orientation = LinearLayout.VERTICAL }}
        add.setOnClickListener {{
            val value = input.text.toString().trim()
            if (value.isNotEmpty()) {{
                items.addView(TextView(this@MainActivity).apply {{
                    text = "• " + value
                    textSize = 18f
                    setPadding(8, 12, 8, 12)
                }}, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                input.text.clear()
            }}
        }}
        val scroll = ScrollView(this).apply {{ addView(items) }}
        root.addView(input)
        root.addView(add)
        root.addView(scroll, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        setContentView(root)
    }}
}}
'''
    return f'''package {package}

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.TextView

class MainActivity : Activity() {{
    override fun onCreate(savedInstanceState: Bundle?) {{
        super.onCreate(savedInstanceState)
        val content = TextView(this).apply {{
            text = getString(R.string.app_description)
            textSize = 18f
            gravity = Gravity.CENTER
            setPadding(32, 32, 32, 32)
        }}
        setContentView(content)
    }}
}}
'''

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
      source_path: activity_source(spec),
      "README.md": f"# {spec['project_name']}\n\n{spec['description']}\n\nTemplate: {spec['template_id']}\n\n## Build\n\n"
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
