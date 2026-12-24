package ru.ilya174.mobilebot11.core

import org.junit.Assert.assertTrue
import org.junit.Test

class TaskPlannerTest {
    private val planner = TaskPlanner()

    @Test
    fun createsPdfSpecificFallbackPlan() {
        val plan = planner.createPlan("Создай PDF с планом работ")
        assertTrue(plan.any { it.contains("PDF") })
        assertTrue(plan.any { it.contains("страниц") })
        assertTrue(plan.any { it.contains("Сохранить PDF") })
    }

    @Test
    fun createsSpreadsheetSpecificFallbackPlan() {
        val plan = planner.createPlan("Сделай таблицу Excel")
        assertTrue(plan.any { it.contains("XLSX") })
        assertTrue(plan.any { it.contains("таблицы") })
    }

    @Test
    fun createsWordSpecificFallbackPlan() {
        val plan = planner.createPlan("Подготовь документ Word")
        assertTrue(plan.any { it.contains("DOCX") })
        assertTrue(plan.any { it.contains("документ") })
    }

    @Test
    fun createsAndroidBuildSpecificFallbackPlan() {
        val plan = planner.createPlan("Создай Android приложение и APK")
        assertTrue(plan.any { it.contains("Android") })
        assertTrue(plan.any { it.contains("APK") })
    }

    @Test
    fun createsWebProjectSpecificFallbackPlan() {
        val plan = planner.createPlan("Создай сайт-визитку")
        assertTrue(plan.any { it.contains("веб-проекта") })
        assertTrue(plan.any { it.contains("ZIP") })
    }

    @Test
    fun keepsGenericFallbackForUnsupportedRequests() {
        val plan = planner.createPlan("Помоги разобраться с задачей")
        assertTrue(plan.any { it.contains("доступные инструменты") })
        assertTrue(plan.any { it.contains("результат") })
    }
}
