package ru.ilya174.mobilebot11

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : Activity() {
    private val preferences by lazy { getSharedPreferences("mobilebot11", MODE_PRIVATE) }
    private lateinit var taskInput: EditText
    private lateinit var taskList: LinearLayout
    private lateinit var emptyState: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(16, 32, 51)
        window.navigationBarColor = Color.rgb(16, 32, 51)
        renderScreen()
        renderTasks()
    }

    private fun renderScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(245, 248, 251))
            setPadding(dp(20), dp(24), dp(20), dp(16))
        }

        val title = TextView(this).apply {
            text = "MobileBot11"
            textSize = 28f
            setTextColor(Color.rgb(16, 32, 51))
            setTypeface(null, Typeface.BOLD)
        }
        root.addView(title)

        val subtitle = TextView(this).apply {
            text = "Твой мобильный помощник"
            textSize = 15f
            setTextColor(Color.rgb(91, 107, 125))
            setPadding(0, dp(4), 0, dp(20))
        }
        root.addView(subtitle)

        val section = TextView(this).apply {
            text = "Новая задача"
            textSize = 18f
            setTextColor(Color.rgb(16, 32, 51))
            setTypeface(null, Typeface.BOLD)
        }
        root.addView(section)

        taskInput = EditText(this).apply {
            hint = "Например: создай HTML-страницу"
            textSize = 16f
            minLines = 2
            maxLines = 4
            gravity = Gravity.TOP
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setBackgroundColor(Color.WHITE)
        }
        root.addView(taskInput, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) })

        val addButton = Button(this).apply {
            text = "Добавить задачу"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(22, 184, 166))
            setOnClickListener { addTask() }
        }
        root.addView(addButton, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(52)
        ).apply { topMargin = dp(10) })

        val tasksHeader = TextView(this).apply {
            text = "Мои задачи"
            textSize = 18f
            setTextColor(Color.rgb(16, 32, 51))
            setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(24), 0, dp(10))
        }
        root.addView(tasksHeader)

        val scroll = ScrollView(this)
        taskList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        emptyState = TextView(this).apply {
            text = "Пока задач нет. Добавь первую!"
            textSize = 14f
            setTextColor(Color.rgb(110, 124, 140))
            setPadding(dp(4), dp(12), dp(4), dp(12))
        }
        taskList.addView(emptyState)
        scroll.addView(taskList)
        root.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))

        setContentView(root)
    }

    private fun addTask() {
        val description = taskInput.text.toString().trim()
        if (description.isEmpty()) {
            taskInput.error = "Напиши, что нужно сделать"
            return
        }

        val tasks = readTasks()
        tasks.put(JSONObject().apply {
            put("id", System.currentTimeMillis().toString())
            put("description", description)
            put("status", "Черновик")
            put("createdAt", System.currentTimeMillis())
        })
        preferences.edit().putString("tasks", tasks.toString()).apply()
        taskInput.text.clear()
        renderTasks()
    }

    private fun readTasks(): JSONArray {
        val raw = preferences.getString("tasks", "[]") ?: "[]"
        return try {
            JSONArray(raw)
        } catch (_: Exception) {
            JSONArray()
        }
    }

    private fun renderTasks() {
        taskList.removeAllViews()
        val tasks = readTasks()
        if (tasks.length() == 0) {
            taskList.addView(emptyState)
            return
        }

        for (index in tasks.length() - 1 downTo 0) {
            val task = tasks.optJSONObject(index) ?: continue
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
                setBackgroundColor(Color.WHITE)
            }
            val description = TextView(this).apply {
                text = task.optString("description")
                textSize = 16f
                setTextColor(Color.rgb(31, 45, 61))
            }
            val status = TextView(this).apply {
                text = "Статус: " + task.optString("status", "Черновик")
                textSize = 12f
                setTextColor(Color.rgb(22, 145, 132))
                setPadding(0, dp(6), 0, 0)
            }
            card.addView(description)
            card.addView(status)
            taskList.addView(card, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) })
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
