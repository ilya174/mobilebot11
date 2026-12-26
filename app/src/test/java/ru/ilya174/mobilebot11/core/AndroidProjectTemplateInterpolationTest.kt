package ru.ilya174.mobilebot11.core

import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidProjectTemplateInterpolationTest {
    @Test
    fun inventoryTemplatePreservesGeneratedItemStringInterpolation() {
        val project = AndroidProjectTemplateGenerator.generate(
            AndroidProjectSpec(
                projectName = "Inventory Test",
                packageName = "ru.example.inventory",
                appLabel = "Склад",
                description = "Учёт товаров",
                templateId = "inventory"
            )
        )
        val activity = project.files.single { it.path.endsWith("/MainActivity.kt") }.content

        assertTrue(
            "Generated source must retain the item name expression",
            activity.contains("text = \"${'$'}{item.name}")
        )
        assertTrue(
            "Generated source must retain the item quantity expression",
            activity.contains("Количество: ${'$'}{item.quantity}\"")
        )
    }
}
