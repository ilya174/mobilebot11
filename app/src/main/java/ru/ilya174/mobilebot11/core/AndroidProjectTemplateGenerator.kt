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
    val description: String,
    val templateId: String = "starter"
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
    private val supportedTemplates = setOf("starter", "counter", "notes", "todo", "calculator", "inventory")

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
        require(spec.templateId in supportedTemplates) {
            "Неподдерживаемый тип Android-приложения"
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
            AndroidProjectFile(sourcePath, activitySource(spec)),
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

    private fun activitySource(spec: AndroidProjectSpec): String = when (spec.templateId) {
        "counter" -> """
            package ${spec.packageName}

            import android.app.Activity
            import android.os.Bundle
            import android.view.Gravity
            import android.widget.Button
            import android.widget.LinearLayout
            import android.widget.TextView

            class MainActivity : Activity() {
                private var count = 0
                private lateinit var countView: TextView

                override fun onCreate(savedInstanceState: Bundle?) {
                    super.onCreate(savedInstanceState)
                    count = savedInstanceState?.getInt("count") ?: 0
                    val root = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER
                        setPadding(32, 32, 32, 32)
                    }
                    countView = TextView(this).apply {
                        textSize = 48f
                        gravity = Gravity.CENTER
                        text = count.toString()
                    }
                    val add = Button(this).apply {
                        text = "Добавить"
                        setOnClickListener { count++; countView.text = count.toString() }
                    }
                    val reset = Button(this).apply {
                        text = "Сбросить"
                        setOnClickListener { count = 0; countView.text = "0" }
                    }
                    root.addView(countView)
                    root.addView(add)
                    root.addView(reset)
                    setContentView(root)
                }

                override fun onSaveInstanceState(outState: Bundle) {
                    outState.putInt("count", count)
                    super.onSaveInstanceState(outState)
                }
            }
        """.trimIndent() + "\n"
        "notes" -> """
            package ${spec.packageName}

            import android.app.Activity
            import android.os.Bundle
            import android.view.Gravity
            import android.widget.Button
            import android.widget.EditText
            import android.widget.LinearLayout
            import android.widget.Toast

            class MainActivity : Activity() {
                override fun onCreate(savedInstanceState: Bundle?) {
                    super.onCreate(savedInstanceState)
                    val preferences = getSharedPreferences("notes", MODE_PRIVATE)
                    val root = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER
                        setPadding(24, 24, 24, 24)
                    }
                    val note = EditText(this).apply {
                        hint = "Напишите заметку"
                        minLines = 5
                        setText(preferences.getString("note", ""))
                    }
                    val save = Button(this).apply {
                        text = "Сохранить"
                        setOnClickListener {
                            preferences.edit().putString("note", note.text.toString()).apply()
                            Toast.makeText(this@MainActivity, "Заметка сохранена", Toast.LENGTH_SHORT).show()
                        }
                    }
                    root.addView(note, LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
                    ))
                    root.addView(save)
                    setContentView(root)
                }
            }
        """.trimIndent() + "\n"
        "todo" -> """
            package ${spec.packageName}

            import android.app.Activity
            import android.os.Bundle
            import android.view.ViewGroup
            import android.widget.Button
            import android.widget.EditText
            import android.widget.LinearLayout
            import android.widget.ScrollView
            import android.widget.TextView

            class MainActivity : Activity() {
                override fun onCreate(savedInstanceState: Bundle?) {
                    super.onCreate(savedInstanceState)
                    val preferences = getSharedPreferences("tasks", MODE_PRIVATE)
                    val tasks = preferences.getStringSet("items", emptySet())?.toMutableSet()
                        ?: mutableSetOf<String>()
                    val root = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(20, 20, 20, 20)
                    }
                    val input = EditText(this).apply { hint = "Новая задача" }
                    val add = Button(this).apply { text = "Добавить задачу" }
                    val items = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                    fun renderItems() {
                        items.removeAllViews()
                        tasks.toList().forEach { task ->
                            items.addView(TextView(this@MainActivity).apply {
                                text = "• " + task
                                textSize = 18f
                                setPadding(8, 12, 8, 12)
                                setOnClickListener {
                                    tasks.remove(task)
                                    preferences.edit().putStringSet("items", tasks.toSet()).apply()
                                    renderItems()
                                }
                            }, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                        }
                    }
                    add.setOnClickListener {
                        val value = input.text.toString().trim()
                        if (value.isNotEmpty()) {
                            tasks.add(value)
                            preferences.edit().putStringSet("items", tasks.toSet()).apply()
                            input.text.clear()
                            renderItems()
                        }
                    }
                    val scroll = ScrollView(this).apply { addView(items) }
                    root.addView(input)
                    root.addView(add)
                    root.addView(scroll, LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
                    ))
                    renderItems()
                    setContentView(root)
                }
            }
        """.trimIndent() + "\n"
        "inventory" -> """
            package ${spec.packageName}

            import android.app.Activity
            import android.os.Bundle
            import android.text.InputType
            import android.view.Gravity
            import android.view.ViewGroup
            import android.widget.Button
            import android.widget.EditText
            import android.widget.LinearLayout
            import android.widget.ScrollView
            import android.widget.TextView
            import org.json.JSONArray
            import org.json.JSONObject

            class MainActivity : Activity() {
                private data class StockItem(val name: String, val quantity: Int)

                private val stock = mutableListOf<StockItem>()
                private lateinit var preferences: android.content.SharedPreferences
                private lateinit var itemsView: LinearLayout

                override fun onCreate(savedInstanceState: Bundle?) {
                    super.onCreate(savedInstanceState)
                    preferences = getSharedPreferences("inventory", MODE_PRIVATE)
                    loadItems()

                    val root = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(20, 20, 20, 20)
                    }
                    val heading = TextView(this).apply {
                        text = "Складской учёт"
                        textSize = 24f
                        gravity = Gravity.CENTER
                        setPadding(0, 8, 0, 16)
                    }
                    val nameInput = EditText(this).apply {
                        hint = "Название товара"
                        singleLine = true
                    }
                    val quantityInput = EditText(this).apply {
                        hint = "Количество"
                        inputType = InputType.TYPE_CLASS_NUMBER
                        setText("1")
                    }
                    val addButton = Button(this).apply {
                        text = "Добавить товар"
                        setOnClickListener {
                            val name = nameInput.text.toString().trim()
                            val quantity = quantityInput.text.toString().toIntOrNull()
                            if (name.isNotEmpty() && name.length <= 80 && name.none { it.isISOControl() } && quantity != null && quantity in 1..99999) {
                                val existing = stock.indexOfFirst { it.name.equals(name, ignoreCase = true) }
                                if (existing >= 0) {
                                    val old = stock[existing]
                                    stock[existing] = old.copy(quantity = (old.quantity + quantity).coerceAtMost(99999))
                                } else {
                                    stock.add(StockItem(name, quantity))
                                }
                                saveItems()
                                nameInput.text.clear()
                                quantityInput.setText("1")
                                renderItems()
                            } else {
                                nameInput.error = when { name.isEmpty() -> "Введите название"; name.length > 80 -> "Не более 80 символов"; name.any { it.isISOControl() } -> "Недопустимые управляющие символы"; else -> null }
                                quantityInput.error = if (quantity == null || quantity !in 1..99999) "Введите количество от 1 до 99999" else null
                            }
                        }
                    }
                    itemsView = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                    }
                    val scroll = ScrollView(this).apply { addView(itemsView) }

                    root.addView(heading)
                    root.addView(nameInput)
                    root.addView(quantityInput)
                    root.addView(addButton)
                    root.addView(scroll, LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
                    ))
                    setContentView(root)
                    renderItems()
                }

                private fun loadItems() {
                    runCatching {
                        val array = JSONArray(preferences.getString("items", "[]"))
                        for (index in 0 until array.length()) {
                            val item = array.getJSONObject(index)
                            val name = item.optString("name").trim()
                            val quantity = item.optInt("quantity", 0)
                            if (name.isNotEmpty() && name.length <= 80 && quantity in 1..99999) {
                                stock.add(StockItem(name, quantity))
                            }
                        }
                    }.onFailure {
                        stock.clear()
                        preferences.edit().putString("items", "[]").apply()
                    }
                }

                private fun saveItems() {
                    val array = JSONArray()
                    stock.forEach { item ->
                        array.put(JSONObject().put("name", item.name).put("quantity", item.quantity))
                    }
                    preferences.edit().putString("items", array.toString()).apply()
                }

                private fun renderItems() {
                    itemsView.removeAllViews()
                    if (stock.isEmpty()) {
                        itemsView.addView(TextView(this).apply {
                            text = "Список товаров пока пуст"
                            textSize = 16f
                            gravity = Gravity.CENTER
                            setPadding(8, 24, 8, 24)
                        })
                        return
                    }
                    stock.forEachIndexed { index, item ->
                        val row = LinearLayout(this).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.CENTER_VERTICAL
                            setPadding(0, 6, 0, 6)
                        }
                        val label = TextView(this).apply {
                            text = "${'
                            textSize = 16f
                        }
                        row.addView(label, LinearLayout.LayoutParams(
                            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                        ))
                        row.addView(Button(this).apply {
                            text = "−"
                            contentDescription = "Уменьшить количество"
                            setOnClickListener {
                                val current = stock.getOrNull(index) ?: return@setOnClickListener
                                if (current.quantity <= 1) stock.removeAt(index)
                                else stock[index] = current.copy(quantity = current.quantity - 1)
                                saveItems()
                                renderItems()
                            }
                        }, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                        row.addView(Button(this).apply {
                            text = "+"
                            contentDescription = "Увеличить количество"
                            setOnClickListener {
                                val current = stock.getOrNull(index) ?: return@setOnClickListener
                                if (current.quantity < 99999) {
                                    stock[index] = current.copy(quantity = current.quantity + 1)
                                    saveItems()
                                    renderItems()
                                }
                            }
                        }, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                        itemsView.addView(row)
                    }
                }
            }
        """.trimIndent() + "\n"
        "calculator" -> """
            package ${spec.packageName}

            import android.app.Activity
            import android.os.Bundle
            import android.text.InputType
            import android.view.Gravity
            import android.widget.Button
            import android.widget.EditText
            import android.widget.LinearLayout
            import android.widget.TextView

            class MainActivity : Activity() {
                override fun onCreate(savedInstanceState: Bundle?) {
                    super.onCreate(savedInstanceState)
                    val root = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER
                        setPadding(24, 24, 24, 24)
                    }
                    val first = EditText(this).apply {
                        hint = "Первое число"
                        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
                    }
                    val second = EditText(this).apply {
                        hint = "Второе число"
                        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
                    }
                    val result = TextView(this).apply {
                        text = "Результат появится здесь"
                        textSize = 20f
                        gravity = Gravity.CENTER
                    }
                    val operations = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                    listOf("+", "−", "×", "÷").forEach { symbol ->
                        operations.addView(Button(this).apply {
                            text = symbol
                            setOnClickListener {
                                val a = first.text.toString().toDoubleOrNull()
                                val b = second.text.toString().toDoubleOrNull()
                                result.text = if (a == null || b == null) {
                                    "Введите два числа"
                                } else if (symbol == "÷" && b == 0.0) {
                                    "На ноль делить нельзя"
                                } else {
                                    val answer = when (symbol) {
                                        "+" -> a + b
                                        "−" -> a - b
                                        "×" -> a * b
                                        else -> a / b
                                    }
                                    answer.toString()
                                }
                            }
                        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    }
                    root.addView(first)
                    root.addView(second)
                    root.addView(operations)
                    root.addView(result)
                    setContentView(root)
                }
            }
        """.trimIndent() + "\n"
        else -> """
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
        .replace("\u0027", "&apos;")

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
}{item.name}\nКоличество: ${'
                            textSize = 16f
                        }
                        row.addView(label, LinearLayout.LayoutParams(
                            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                        ))
                        row.addView(Button(this).apply {
                            text = "−"
                            contentDescription = "Уменьшить количество"
                            setOnClickListener {
                                val current = stock.getOrNull(index) ?: return@setOnClickListener
                                if (current.quantity <= 1) stock.removeAt(index)
                                else stock[index] = current.copy(quantity = current.quantity - 1)
                                saveItems()
                                renderItems()
                            }
                        }, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                        row.addView(Button(this).apply {
                            text = "+"
                            contentDescription = "Увеличить количество"
                            setOnClickListener {
                                val current = stock.getOrNull(index) ?: return@setOnClickListener
                                if (current.quantity < 99999) {
                                    stock[index] = current.copy(quantity = current.quantity + 1)
                                    saveItems()
                                    renderItems()
                                }
                            }
                        }, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                        itemsView.addView(row)
                    }
                }
            }
        """.trimIndent() + "\n"
        "calculator" -> """
            package ${spec.packageName}

            import android.app.Activity
            import android.os.Bundle
            import android.text.InputType
            import android.view.Gravity
            import android.widget.Button
            import android.widget.EditText
            import android.widget.LinearLayout
            import android.widget.TextView

            class MainActivity : Activity() {
                override fun onCreate(savedInstanceState: Bundle?) {
                    super.onCreate(savedInstanceState)
                    val root = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER
                        setPadding(24, 24, 24, 24)
                    }
                    val first = EditText(this).apply {
                        hint = "Первое число"
                        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
                    }
                    val second = EditText(this).apply {
                        hint = "Второе число"
                        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
                    }
                    val result = TextView(this).apply {
                        text = "Результат появится здесь"
                        textSize = 20f
                        gravity = Gravity.CENTER
                    }
                    val operations = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                    listOf("+", "−", "×", "÷").forEach { symbol ->
                        operations.addView(Button(this).apply {
                            text = symbol
                            setOnClickListener {
                                val a = first.text.toString().toDoubleOrNull()
                                val b = second.text.toString().toDoubleOrNull()
                                result.text = if (a == null || b == null) {
                                    "Введите два числа"
                                } else if (symbol == "÷" && b == 0.0) {
                                    "На ноль делить нельзя"
                                } else {
                                    val answer = when (symbol) {
                                        "+" -> a + b
                                        "−" -> a - b
                                        "×" -> a * b
                                        else -> a / b
                                    }
                                    answer.toString()
                                }
                            }
                        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    }
                    root.addView(first)
                    root.addView(second)
                    root.addView(operations)
                    root.addView(result)
                    setContentView(root)
                }
            }
        """.trimIndent() + "\n"
        else -> """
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
        .replace("\u0027", "&apos;")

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
}{item.quantity}"
                            textSize = 16f
                        }
                        row.addView(label, LinearLayout.LayoutParams(
                            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f
                        ))
                        row.addView(Button(this).apply {
                            text = "−"
                            contentDescription = "Уменьшить количество"
                            setOnClickListener {
                                val current = stock.getOrNull(index) ?: return@setOnClickListener
                                if (current.quantity <= 1) stock.removeAt(index)
                                else stock[index] = current.copy(quantity = current.quantity - 1)
                                saveItems()
                                renderItems()
                            }
                        }, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                        row.addView(Button(this).apply {
                            text = "+"
                            contentDescription = "Увеличить количество"
                            setOnClickListener {
                                val current = stock.getOrNull(index) ?: return@setOnClickListener
                                if (current.quantity < 99999) {
                                    stock[index] = current.copy(quantity = current.quantity + 1)
                                    saveItems()
                                    renderItems()
                                }
                            }
                        }, ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                        itemsView.addView(row)
                    }
                }
            }
        """.trimIndent() + "\n"
        "calculator" -> """
            package ${spec.packageName}

            import android.app.Activity
            import android.os.Bundle
            import android.text.InputType
            import android.view.Gravity
            import android.widget.Button
            import android.widget.EditText
            import android.widget.LinearLayout
            import android.widget.TextView

            class MainActivity : Activity() {
                override fun onCreate(savedInstanceState: Bundle?) {
                    super.onCreate(savedInstanceState)
                    val root = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER
                        setPadding(24, 24, 24, 24)
                    }
                    val first = EditText(this).apply {
                        hint = "Первое число"
                        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
                    }
                    val second = EditText(this).apply {
                        hint = "Второе число"
                        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED
                    }
                    val result = TextView(this).apply {
                        text = "Результат появится здесь"
                        textSize = 20f
                        gravity = Gravity.CENTER
                    }
                    val operations = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                    listOf("+", "−", "×", "÷").forEach { symbol ->
                        operations.addView(Button(this).apply {
                            text = symbol
                            setOnClickListener {
                                val a = first.text.toString().toDoubleOrNull()
                                val b = second.text.toString().toDoubleOrNull()
                                result.text = if (a == null || b == null) {
                                    "Введите два числа"
                                } else if (symbol == "÷" && b == 0.0) {
                                    "На ноль делить нельзя"
                                } else {
                                    val answer = when (symbol) {
                                        "+" -> a + b
                                        "−" -> a - b
                                        "×" -> a * b
                                        else -> a / b
                                    }
                                    answer.toString()
                                }
                            }
                        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    }
                    root.addView(first)
                    root.addView(second)
                    root.addView(operations)
                    root.addView(result)
                    setContentView(root)
                }
            }
        """.trimIndent() + "\n"
        else -> """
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
        .replace("\u0027", "&apos;")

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
