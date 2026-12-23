package ru.ilya174.mobilebot11

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import ru.ilya174.mobilebot11.core.TaskPlanner
import ru.ilya174.mobilebot11.core.TaskRepository

class MainActivity : Activity() {
    private lateinit var taskInput: EditText
    private lateinit var taskList: LinearLayout
    private lateinit var emptyState: TextView
    private lateinit var repository: TaskRepository
    private val planner = TaskPlanner()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = TaskRepository(this)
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
        root.addView(TextView(this).apply {
            text = "MobileBot11"; textSize = 28f
            setTextColor(Color.rgb(16, 32, 51)); setTypeface(null, Typeface.BOLD)
        })
        root.addView(TextView(this).apply {
            text = "Твой мобильный помощник"; textSize = 15f
            setTextColor(Color.rgb(91, 107, 125)); setPadding(0, dp(4), 0, dp(20))
        })
        root.addView(TextView(this).apply {
            text = "Новая задача"; textSize = 18f
            setTextColor(Color.rgb(16, 32, 51)); setTypeface(null, Typeface.BOLD)
        })
        taskInput = EditText(this).apply {
            hint = "Например: создай HTML-страницу"; textSize = 16f
            minLines = 2; maxLines = 4; gravity = Gravity.TOP
            setPadding(dp(12), dp(12), dp(12), dp(12)); setBackgroundColor(Color.WHITE)
        }
        root.addView(taskInput, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = dp(10) })
        root.addView(Button(this).apply {
            text = "Создать задачу и план"; setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(22, 184, 166)); setOnClickListener { addTask() }
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(52)
        ).apply { topMargin = dp(10) })
        root.addView(TextView(this).apply {
            text = "Мои задачи"; textSize = 18f
            setTextColor(Color.rgb(16, 32, 51)); setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(24), 0, dp(10))
        })
        val scroll = ScrollView(this)
        taskList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        emptyState = TextView(this).apply {
            text = "Пока задач нет. Добавь первую!"; textSize = 14f
            setTextColor(Color.rgb(110, 124, 140)); setPadding(dp(4), dp(12), dp(4), dp(12))
        }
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
        repository.create(description, planner.createPlan(description))
        taskInput.text.clear()
        renderTasks()
    }

    private fun renderTasks() {
        taskList.removeAllViews()
        val tasks = repository.getAll()
        if (tasks.isEmpty()) {
            taskList.addView(emptyState)
            return
        }
        tasks.forEach { task ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(12))
                setBackgroundColor(Color.WHITE)
            }
            card.addView(TextView(this).apply {
                text = task.description; textSize = 16f
                setTextColor(Color.rgb(31, 45, 61)); setTypeface(null, Typeface.BOLD)
            })
            card.addView(TextView(this).apply {
                text = "Статус: ${task.status.title}"; textSize = 12f
                setTextColor(Color.rgb(22, 145, 132)); setPadding(0, dp(6), 0, dp(8))
            })
            val numberedSteps = task.steps.mapIndexed { index, step -> "${index + 1}. $step" }
            card.addView(TextView(this).apply {
                text = "План:\n" + numberedSteps.joinToString("\n")
                textSize = 13f; setTextColor(Color.rgb(75, 89, 105))
            })
            taskList.addView(card, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) })
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
