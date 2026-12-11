/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */


package org.libreblock.data.dialog

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.libreblock.data.text.ChatComponent
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DialogInputTest {

    private fun range(start: Float, end: Float, initial: Float? = null, step: Float? = null) = DialogInput.NumberRange("n", ChatComponent.EMPTY, 200, "options.generic_value", start, end, initial, step)

    private fun assertValue(input: DialogInput.NumberRange, slider: Float, tag: Float, template: String) {
        val value = input.value(slider)
        assertEquals(tag, value.tag)
        assertEquals(template, value.template)
    }

    private fun text(multiline: DialogInput.Text.Multiline? = null) = DialogInput.Text("t", ChatComponent.EMPTY, 200, true, "", 32, multiline)

    private fun toggle(key: String) = DialogInput.Toggle(key, ChatComponent.EMPTY, 200, false, "true", "false")

    @Test
    fun `number range without step`() {
        val input = range(0.0f, 10.0f)
        assertEquals(0.5f, input.initialSlider)
        assertValue(input, 0.25f, 2.5f, "2.5")
        assertValue(input, 0.5f, 5.0f, "5")
    }

    @Test
    fun `number range step pulls back inside the range`() {
        val input = range(0.0f, 5.0f, initial = 2.0f, step = 4.0f)
        assertValue(input, 1.0f, 2.0f, "2")
    }

    @Test
    fun `number range rounds half steps up`() {
        assertValue(range(0.0f, 10.0f, initial = 0.0f, step = 1.0f), 0.25f, 3.0f, "3")
        assertValue(range(-10.0f, 0.0f, initial = 0.0f, step = 1.0f), 0.75f, -2.0f, "-2")
    }

    @Test
    fun `number range with reversed bounds`() {
        val input = range(10.0f, 0.0f, initial = 8.0f, step = 3.0f)
        assertEquals(0.2f, input.initialSlider)
        assertValue(input, 0.5f, 5.0f, "5")
        assertValue(input, 1.0f, 2.0f, "2")
    }

    @Test
    fun `number range with equal bounds`() {
        val input = range(5.0f, 5.0f)
        assertEquals(0.5f, input.initialSlider)
        for (slider in floatArrayOf(0.0f, 0.3f, 1.0f)) assertValue(input, slider, 5.0f, "5")
    }

    @Test
    fun `negative zero formats as zero`() {
        assertEquals("0", DialogInput.NumberRange.format(-0.0f))
        assertEquals("2.5", DialogInput.NumberRange.format(2.5f))
        assertEquals("-3", DialogInput.NumberRange.format(-3.0f))
    }

    @Test
    fun `text values`() {
        val value = text().value("a\"b'c\\d\n\u0001")
        assertEquals("a\"b'c\\d\n\u0001", value.tag)
        assertEquals("a\\\"b\\'c\\\\d\\n\\x01", value.template)
        assertEquals("\\b\\t\\f\\r\\x1F", DialogInput.Text.escape("\b\t\u000C\r\u001F"))
    }

    @Test
    fun `multiline height`() {
        assertEquals(44, DialogInput.Text.Multiline(null, null).computedHeight)
        assertEquals(98, DialogInput.Text.Multiline(10, null).computedHeight)
        assertEquals(512, DialogInput.Text.Multiline(60, null).computedHeight)
        assertEquals(30, DialogInput.Text.Multiline(60, 30).computedHeight)
    }

    @Test
    fun `email warning`() {
        assertTrue(DialogInput.Text.looksLikeEmail("me@example.com"))
        assertTrue(DialogInput.Text.looksLikeEmail("write to x_y@host.test now"))
        assertFalse(DialogInput.Text.looksLikeEmail("a@b"))
        assertFalse(DialogInput.Text.looksLikeEmail("@example.com"))
    }

    @Test
    fun `toggle and option values`() {
        val toggle = DialogInput.Toggle("b", ChatComponent.EMPTY, 200, false, "yes", "no")
        assertEquals(DialogValue(1.toByte(), "yes"), toggle.value(true))
        assertEquals(DialogValue(0.toByte(), "no"), toggle.value(false))
        val options = listOf(DialogInput.SingleOption.Option("a\"", null, false), DialogInput.SingleOption.Option("b", null, true))
        val option = DialogInput.SingleOption("o", ChatComponent.EMPTY, 200, true, options)
        assertEquals(1, option.initialIndex)
        assertEquals(0, option.copy(options = options.map { it.copy(initial = false) }).initialIndex)
        assertEquals(DialogValue("a\"", "a\""), option.value(0))
    }

    @Test
    fun `dynamic custom payload`() {
        val values = listOf("k" to toggle("k").value(true), "b" to toggle("b").value(false), "n" to range(0.0f, 10.0f).value(0.25f))
        val payload = DialogTemplate.payload(linkedMapOf("k" to "old", "keep" to 1), DialogTemplate.tags(values))
        assertEquals(linkedMapOf<Any?, Any?>("k" to 1.toByte(), "keep" to 1, "b" to 0.toByte(), "n" to 2.5f), payload)
        assertEquals(listOf("k", "keep", "b", "n"), payload.keys.toList())
        assertEquals(mapOf<Any?, Any?>("b" to 0.toByte()), DialogTemplate.payload(null, DialogTemplate.tags(listOf("b" to toggle("b").value(false)))))
    }

    @Test
    fun `repeated input keys keep the last control`() {
        val values = listOf("k" to toggle("k").value(true), "k" to toggle("k").value(false))
        assertEquals(mapOf<String, Any>("k" to 0.toByte()), DialogTemplate.tags(values))
        assertEquals(mapOf("k" to "false"), DialogTemplate.templates(values))
    }

    @Test
    fun `dynamic command substitution`() {
        val templates = DialogTemplate.templates(listOf("a" to text().value("hi \"q\"")))
        assertEquals("/say hi \\\"q\\\"  \$x", DialogTemplate.substitute("/say \$(a) \$(missing) \$x", templates))
        assertEquals("say hi \\\"q\\\"  \$x", DialogTemplate.command("/say \$(a) \$(missing) \$x", templates))
        assertEquals("/x", DialogTemplate.command("//x", emptyMap()))
    }

    @Test
    fun `dynamic command length limit`() {
        val half = "a".repeat(1000000)
        assertEquals(2000000, DialogTemplate.substitute("\$(a)\$(a)", mapOf("a" to half)).length)
        assertThrows<IllegalStateException> { DialogTemplate.substitute("\$(a)\$(a)b", mapOf("a" to half)) }
        assertThrows<IllegalStateException> { DialogTemplate.substitute("\$(a)\$(a)\$(a)", mapOf("a" to half)) }
    }
}
