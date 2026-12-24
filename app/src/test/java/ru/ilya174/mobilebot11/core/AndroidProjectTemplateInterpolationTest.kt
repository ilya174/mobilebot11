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
        val expected = "text = \"\${'$'}{item.name}\\nКоличество: \${'$'}{item.quantity}\""

        assertTrue("Generated source must retain the item name and quantity expressions", activity.contains(expected))
    }
}
