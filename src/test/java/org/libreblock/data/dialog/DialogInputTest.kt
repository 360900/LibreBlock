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
import org.libreblock.data.dialog.DialogLogic.InputValue
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DialogInputTest {

    private fun range(start: Float, end: Float, initial: Float? = null, step: Float? = null) = DialogInputControl.NumberRange(200, ChatComponent.EMPTY, "options.generic_value", start, end, initial, step)

    private fun DialogInputControl.NumberRange.initialSlider() = DialogLogic.rangePosition(this, DialogLogic.rangeInitial(this))

    private fun DialogInputControl.NumberRange.value(slider: Float) = DialogLogic.numberValue(DialogLogic.rangeValue(this, slider.toDouble()))

    private fun assertValue(input: DialogInputControl.NumberRange, slider: Float, tag: Float, template: String) {
        val value = input.value(slider)
        assertEquals(tag, value.tag)
        assertEquals(template, value.template)
    }

    private fun toggle(onTrue: String = "true", onFalse: String = "false") = DialogInputControl.Toggle(ChatComponent.EMPTY, false, onTrue, onFalse)

    private fun payload(additions: Map<*, *>?, values: List<Pair<String, InputValue>>) = (DialogLogic.resolve(DialogAction.DynamicCustom(minecraft("a"), additions), DialogLogic.values(values)) as DialogAction.Custom).payload

    @Test
    fun `number range without step`() {
        val input = range(0.0f, 10.0f)
        assertEquals(0.5f, input.initialSlider())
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
        assertEquals(0.2f, input.initialSlider())
        assertValue(input, 0.5f, 5.0f, "5")
        assertValue(input, 1.0f, 2.0f, "2")
    }

    @Test
    fun `number range with equal bounds`() {
        val input = range(5.0f, 5.0f)
        assertEquals(0.5f, input.initialSlider())
        for (slider in floatArrayOf(0.0f, 0.3f, 1.0f)) assertValue(input, slider, 5.0f, "5")
    }

    @Test
    fun `negative zero formats as zero`() {
        assertEquals("0", DialogLogic.formatRange(-0.0f))
        assertEquals("2.5", DialogLogic.formatRange(2.5f))
        assertEquals("-3", DialogLogic.formatRange(-3.0f))
    }

    @Test
    fun `text values`() {
        val value = DialogLogic.textValue("a\"b'c\\d\n\u0001")
        assertEquals("a\"b'c\\d\n\u0001", value.tag)
        assertEquals("a\\\"b\\'c\\\\d\\n\\x01", value.template)
        assertEquals("\\b\\t\\f\\r\\x1F", DialogLogic.escape("\b\t\u000C\r\u001F"))
    }

    @Test
    fun `multiline height`() {
        assertEquals(44, DialogLogic.multilineHeight(DialogInputControl.Text.Multiline(null, null)))
        assertEquals(98, DialogLogic.multilineHeight(DialogInputControl.Text.Multiline(10, null)))
        assertEquals(512, DialogLogic.multilineHeight(DialogInputControl.Text.Multiline(60, null)))
        assertEquals(30, DialogLogic.multilineHeight(DialogInputControl.Text.Multiline(60, 30)))
    }

    @Test
    fun `email warning`() {
        assertTrue(DialogLogic.isPii("me@example.com"))
        assertTrue(DialogLogic.isPii("write to x_y@host.test now"))
        assertFalse(DialogLogic.isPii("a@b"))
        assertFalse(DialogLogic.isPii("@example.com"))
    }

    @Test
    fun `toggle and option values`() {
        val toggle = toggle("yes", "no")
        assertEquals(InputValue("yes", 1.toByte()), DialogLogic.toggleValue(toggle, true))
        assertEquals(InputValue("no", 0.toByte()), DialogLogic.toggleValue(toggle, false))
        val options = listOf(DialogOption("a\"", null, false), DialogOption("b", null, true))
        val option = DialogInputControl.SingleOption(200, options, ChatComponent.EMPTY, true)
        assertEquals(1, DialogLogic.initialOption(option))
        assertEquals(0, DialogLogic.initialOption(option.copy(options = options.map { it.copy(initial = false) })))
        assertEquals(InputValue("a\"", "a\""), DialogLogic.optionValue(options[0]))
    }

    @Test
    fun `dynamic custom payload`() {
        val values = listOf("k" to DialogLogic.toggleValue(toggle(), true), "b" to DialogLogic.toggleValue(toggle(), false), "n" to range(0.0f, 10.0f).value(0.25f))
        val payload = payload(linkedMapOf("k" to "old", "keep" to 1), values) as Map<*, *>
        assertEquals(linkedMapOf<Any?, Any?>("k" to 1.toByte(), "keep" to 1, "b" to 0.toByte(), "n" to 2.5f), payload)
        assertEquals(listOf("k", "keep", "b", "n"), payload.keys.toList())
        assertEquals(mapOf<Any?, Any?>("b" to 0.toByte()), payload(null, listOf("b" to DialogLogic.toggleValue(toggle(), false))))
    }

    @Test
    fun `repeated input keys keep the last control`() {
        val values = DialogLogic.values(listOf("k" to DialogLogic.toggleValue(toggle(), true), "k" to DialogLogic.toggleValue(toggle(), false)))
        assertEquals(mapOf<String, Any>("k" to 0.toByte()), values.mapValues { it.value.tag })
        assertEquals(mapOf("k" to "false"), values.mapValues { it.value.template })
    }

    @Test
    fun `dynamic command substitution`() {
        val values = DialogLogic.values(listOf("a" to DialogLogic.textValue("hi \"q\"")))
        val template = DialogTemplate.parse("/say \$(a) \$(missing) \$x")
        assertEquals("/say hi \\\"q\\\"  \$x", template.instantiate(values.mapValues { it.value.template }))
        val command = DialogLogic.resolve(DialogAction.DynamicRunCommand(template), values) as DialogAction.RunCommand
        assertEquals("say hi \\\"q\\\"  \$x", DialogLogic.stripCommand(command.command))
        assertEquals("/x", DialogLogic.stripCommand("//x"))
    }

    @Test
    fun `dynamic command length limit`() {
        val half = mapOf("a" to "a".repeat(1000000))
        assertEquals(2000000, DialogTemplate.parse("\$(a)\$(a)").instantiate(half).length)
        assertThrows<IllegalStateException> { DialogTemplate.parse("\$(a)\$(a)b").instantiate(half) }
        assertThrows<IllegalStateException> { DialogTemplate.parse("\$(a)\$(a)\$(a)").instantiate(half) }
    }
}
