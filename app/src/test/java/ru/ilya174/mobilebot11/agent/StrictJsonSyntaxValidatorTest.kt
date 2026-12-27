package ru.ilya174.mobilebot11.agent

import org.junit.Assert.assertThrows
import org.junit.Test

class StrictJsonSyntaxValidatorTest {
    @Test
    fun acceptsValidJsonDocument() {
        StrictJsonSyntaxValidator.validate("""{"a":[1,true,null,{"b":"text\\n"}]}""")
    }

    @Test
    fun rejectsLenientJsonExtensions() {
        listOf(
            "{'a':1}",
            "{a:1}",
            """{"a":1,}""",
            "[1,]",
            """{"a":/*comment*/1}""",
            """{"a":01}""",
            """{"a":1,"a":2}""",
            """{"a":NaN}""",
            """{"a":1} trailing"""
        ).forEach { input ->
            assertThrows(TaskPlanValidationException::class.java) {
                StrictJsonSyntaxValidator.validate(input)
            }
        }
    }

    @Test
    fun rejectsInvalidEscapesAndUnescapedControlCharacters() {
        listOf(
            """{"a":"\x"}""",
            """{"a":"line
feed"}""",
            """{"a":"\u12xz"}"""
        ).forEach { input ->
            assertThrows(TaskPlanValidationException::class.java) {
                StrictJsonSyntaxValidator.validate(input)
            }
        }
    }
}
