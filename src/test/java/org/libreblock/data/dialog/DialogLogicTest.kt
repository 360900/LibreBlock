/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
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
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Test vectors of spec ui/dialogs that need no registries. */
class DialogLogicTest {
    private val label = ChatComponent.of("l")

    private fun range(start: Float, end: Float, initial: Float? = null, step: Float? = null) = DialogInputControl.NumberRange(200, label, "options.generic_value", start, end, initial, step)

    private fun DialogInputControl.NumberRange.at(slider: Double): Pair<String, Float> {
        val value = DialogLogic.rangeValue(this, slider)
        return Pair(DialogLogic.formatRange(value), value)
    }

    @Test
    fun `number range without initial and step`() {
        val range = range(0.0f, 10.0f)
        assertEquals(0.5f, DialogLogic.rangePosition(range, DialogLogic.rangeInitial(range)))
        assertEquals(Pair("5", 5.0f), range.at(0.5))
        assertEquals(Pair("2.5", 2.5f), range.at(0.25))
    }

    @Test
    fun `number range step backs off at the ends`() {
        val range = range(0.0f, 10.0f, 2.0f, 3.0f)
        assertEquals(Pair("8", 8.0f), range.at(1.0))
        assertEquals(Pair("2", 2.0f), range.at(0.0))
    }

    @Test
    fun `number range steps round half toward positive infinity`() {
        assertEquals(Pair("4", 4.0f), range(0.0f, 10.0f, 0.0f, 2.0f).at(0.3))
        assertEquals(Pair("8", 8.0f), range(0.0f, 10.0f, 10.0f, 2.0f).at(0.7))
    }

    @Test
    fun `number range steps round the exact quotient`() {
        assertEquals(Pair("0", 0.0f), range(0.0f, 1.0f, 0.0f, 1.0f).at(0.49999997f.toDouble()))
        assertEquals(Pair("8388609", 8388609.0f), range(0.0f, 16777216.0f, 0.0f, 1.0f).at(8388609.0 / 16777216.0))
    }

    @Test
    fun `reversed number range`() {
        val range = range(10.0f, 0.0f, 8.0f, 3.0f)
        assertEquals(0.2f, DialogLogic.rangePosition(range, DialogLogic.rangeInitial(range)), 1.0E-6f)
        assertEquals(Pair("2", 2.0f), range.at(1.0))
    }

    @Test
    fun `degenerate number range`() {
        val range = range(5.0f, 5.0f)
        assertEquals(0.5f, DialogLogic.rangePosition(range, DialogLogic.rangeInitial(range)))
        for (slider in listOf(0.0, 0.3, 1.0)) assertEquals(Pair("5", 5.0f), range.at(slider))
    }

    @Test
    fun `negative zero formats as 0 and keeps its sign as tag`() {
        val (text, value) = range(-0.0f, -1.0f).at(0.0)
        assertEquals("0", text)
        assertEquals((-0.0f).toRawBits(), value.toRawBits())
        val input = DialogLogic.numberValue(value)
        assertEquals("0", input.template)
        assertEquals((-0.0f).toRawBits(), (input.tag as Float).toRawBits())
    }

    @Test
    fun `number formatting`() {
        assertEquals("1.5", DialogLogic.formatRange(1.5f))
        assertEquals("1.0E-4", DialogLogic.formatRange(1.0E-4f))
        assertEquals("7", DialogLogic.formatRange(7.0f))
    }

    @Test
    fun `slider mouse position and key step`() {
        assertEquals(0.5, DialogLogic.sliderPosition(54.0, 0.0, 108))
        assertEquals(0.0, DialogLogic.sliderPosition(-5.0, 0.0, 108))
        assertEquals(1.0, DialogLogic.sliderPosition(500.0, 0.0, 108))
        assertEquals(0.01, DialogLogic.sliderStep(108))
    }

    @Test
    fun `multiline heights`() {
        assertEquals(44, DialogLogic.multilineHeight(DialogInputControl.Text.Multiline(null, null)))
        assertEquals(512, DialogLogic.multilineHeight(DialogInputControl.Text.Multiline(100, null)))
        assertEquals(60, DialogLogic.multilineHeight(DialogInputControl.Text.Multiline(10, 60)))
        assertEquals(512, DialogLogic.multilineHeight(DialogInputControl.Text.Multiline(Int.MAX_VALUE, null)))
    }

    @Test
    fun `multiline line count adds one for a trailing newline`() {
        val wrapped = { text: String -> text.split('\n').size }
        assertEquals(2, DialogLogic.lineCount("1\n2", wrapped))
        assertEquals(3, DialogLogic.lineCount("1\n2\n", wrapped))
        assertEquals(4, DialogLogic.lineCount("1\n2\n3\n", wrapped))
    }

    @Test
    fun `text escaping in templates and raw tag`() {
        val value = DialogLogic.textValue("a\"b'c\\d\n\t\u0000\u001F")
        assertEquals("a\\\"b\\'c\\\\d\\n\\t\\x00\\x1F", value.template)
        assertEquals("a\"b'c\\d\n\t\u0000\u001F", value.tag)
        assertEquals("\\b\\f\\r", DialogLogic.escape("\b\u000C\r"))
    }

    @Test
    fun `template instantiation`() {
        assertEquals("tp 1  \$lit \$", DialogTemplate.parse("tp \$(x) \$(missing) \$lit \$").instantiate(mapOf("x" to "1")))
        assertEquals("say ok", DialogTemplate.parse("say \$()").instantiate(mapOf("" to "ok")))
    }

    @Test
    fun `invalid templates`() {
        for (template in listOf("say hello", "say \$(a-b)", "say \$(x")) {
            assertFailsWith<IllegalArgumentException>(template) { DialogTemplate.parse(template) }
        }
    }

    @Test
    fun `template output limit fails without crashing`() {
        val template = DialogTemplate.parse("\$(a)\$(a)")
        val long = "x".repeat(1_000_000)
        assertEquals(2_000_000, template.instantiate(mapOf("a" to long)).length)
        assertFailsWith<IllegalStateException> { template.instantiate(mapOf("a" to long + "x")) }
    }

    @Test
    fun `duplicate keys use the last input`() {
        val values = DialogLogic.values(listOf("k" to DialogLogic.textValue("first"), "k" to DialogLogic.textValue("second")))
        assertEquals("second", values["k"]!!.template)
        val action = DialogAction.DynamicRunCommand(DialogTemplate.parse("say \$(k)"))
        assertEquals(DialogAction.RunCommand("say second"), DialogLogic.resolve(action, values))
    }

    @Test
    fun `dynamic custom payload overwrites additions`() {
        val toggle = DialogInputControl.Toggle(label, false, "true", "false")
        val values = DialogLogic.values(listOf("k" to DialogLogic.toggleValue(toggle, true)))
        val resolved = DialogLogic.resolve(DialogAction.DynamicCustom(minecraft("x"), mapOf("a" to 1, "k" to "old")), values) as DialogAction.Custom
        assertEquals(mapOf<String, Any>("a" to 1.toInt(), "k" to 1.toByte()), resolved.payload)
        assertEquals("true", values["k"]!!.template)
        assertEquals(DialogAction.Custom(minecraft("x"), emptyMap<String, Any?>()), DialogLogic.resolve(DialogAction.DynamicCustom(minecraft("x"), null), emptyMap()))
    }

    @Test
    fun `single option cycles`() {
        val control = DialogInputControl.SingleOption(200, listOf(DialogOption("a", null, false), DialogOption("b", ChatComponent.of("Bee"), false)), label, true)
        var index = DialogLogic.initialOption(control)
        assertEquals("a", DialogLogic.optionValue(control.options[index]).template)
        assertEquals("a", DialogLogic.optionDisplay(control.options[index]).message)
        index = DialogLogic.cycle(index, 2, 1)
        assertEquals("b", DialogLogic.optionValue(control.options[index]).tag)
        assertEquals("Bee", DialogLogic.optionDisplay(control.options[index]).message)
        index = DialogLogic.cycle(index, 2, -1)
        assertEquals("a", DialogLogic.optionValue(control.options[index]).template)
        assertEquals(1, DialogLogic.initialOption(control.copy(options = listOf(DialogOption("a", null, false), DialogOption("b", null, true)))))
    }

    @Test
    fun `button grid packing`() {
        val grid = DialogLogic.grid(List(5) { 150 }, 2)
        assertEquals(listOf(listOf(0, 1), listOf(2, 3), listOf(4)), grid.rows)
        assertEquals(302, grid.width)
        assertEquals(64, grid.height)
        assertEquals(listOf(Pair(0, 0), Pair(152, 0), Pair(0, 22), Pair(152, 22), Pair(76, 44)), grid.positions)
        assertEquals(DialogLogic.Grid(0, 0, emptyList(), emptyList()), DialogLogic.grid(emptyList(), 2))
    }

    @Test
    fun `a wide last row widens each column to its share`() {
        fun check(widths: List<Int>, columns: Int, width: Int, vararg x: Int) {
            val grid = DialogLogic.grid(widths, columns)
            assertEquals(width, grid.width, "$widths")
            assertEquals(x.toList(), grid.positions.map { it.first }, "$widths")
        }
        check(listOf(100, 100, 300), 2, 300, 24, 175, 0)
        check(listOf(200, 50, 300), 2, 351, 0, 251, 25)
        check(listOf(100, 100, 100, 200, 200), 3, 402, 16, 150, 285, 0, 202)
        check(listOf(150), 100, 198, 24)
        check(listOf(150), 2, 150, 0)
        check(listOf(150, 100), 3, 252, 0, 152)
        check(listOf(150), 1_000_000_000, 1_999_999_998, 999_999_924)
    }

    @Test
    fun `layout with a short body`() {
        val layout = DialogLogic.layout(240, DialogLogic.FOOTER_HEIGHT, 100)
        assertEquals(DialogLogic.Layout(174, 100, 63, 0), layout)
        assertFalse(layout.scrollable)
    }

    @Test
    fun `layout with a scrolling body`() {
        val layout = DialogLogic.layout(240, DialogLogic.FOOTER_HEIGHT, 300)
        assertEquals(DialogLogic.Layout(174, 174, 33, 126), layout)
        assertEquals(100, DialogLogic.thumbHeight(174, 300))
        assertEquals(33, DialogLogic.thumbY(33, 174, 300, 0.0, 126))
        assertEquals(33 + 74, DialogLogic.thumbY(33, 174, 300, 126.0, 126))
    }

    @Test
    fun `focus scrolls children into view`() {
        assertEquals(30.0, DialogLogic.scrollTo(50.0, 40, 60, 100, 200))
        assertEquals(0.0, DialogLogic.scrollTo(5.0, 0, 20, 100, 200))
        assertEquals(80.0, DialogLogic.scrollTo(50.0, 100, 170, 100, 200))
        assertEquals(50.0, DialogLogic.scrollTo(50.0, 60, 80, 100, 200))
        assertEquals(200.0, DialogLogic.scrollTo(0.0, 280, 300, 100, 200))
    }

    @Test
    fun `warning button leaves the screen`() {
        val (_, x) = DialogLogic.header(320, 350)
        assertEquals(360, x)
        assertEquals(Pair(280, 5), DialogLogic.warningPosition(x, 6, 320, 240))
        assertEquals(Pair(200, 6), DialogLogic.warningPosition(200, 6, 320, 240))
        assertEquals(Pair(0, 5), DialogLogic.warningPosition(-1, 6, 30, 240))
    }

    @Test
    fun `header and footer rows centre rounding half up`() {
        assertEquals(7, ScreenSpec.alignY(DialogLogic.HEADER_HEIGHT, DialogLogic.WARNING_SIZE))
        assertEquals(6, ScreenSpec.alignY(DialogLogic.WARNING_SIZE, DialogLogic.LINE_HEIGHT))
        assertEquals(7, ScreenSpec.alignY(33, DialogLogic.BUTTON_HEIGHT))
    }

    @Test
    fun `footer heights`() {
        val button = DialogButton(label, null, null, 150)
        fun dialog(type: DialogType) = Dialog(type, label, null, true, true, DialogAfterAction.CLOSE, emptyList(), emptyList())
        assertEquals(33, DialogLogic.footerHeight(dialog(DialogType.Notice(button))))
        assertEquals(33, DialogLogic.footerHeight(dialog(DialogType.ServerLinks(button, 2, 150))))
        assertEquals(5, DialogLogic.footerHeight(dialog(DialogType.ServerLinks(null, 2, 150))))
        assertEquals(5, DialogLogic.footerHeight(dialog(DialogType.MultiAction(listOf(button), null, 2))))
    }

    @Test
    fun `waiting screen countdown`() {
        assertEquals(DialogLogic.Waiting(false, false, 0), DialogLogic.waiting(0))
        assertEquals(DialogLogic.Waiting(false, false, 0), DialogLogic.waiting(19))
        assertEquals(DialogLogic.Waiting(true, false, 4), DialogLogic.waiting(20))
        assertEquals(DialogLogic.Waiting(true, false, 3), DialogLogic.waiting(40))
        assertEquals(DialogLogic.Waiting(true, false, 1), DialogLogic.waiting(80))
        assertEquals(DialogLogic.Waiting(true, true, 0), DialogLogic.waiting(100))
    }

    @Test
    fun `e-mail warning starts on edits and stays`() {
        val warning = DialogLogic.PiiWarning()
        assertTrue(DialogLogic.isPii("a@b.c"))
        assertFalse(warning.shown)
        assertTrue(warning.update("a@b.cd"))
        assertTrue(warning.update("x"))
        assertFalse(DialogLogic.isPii("a@b"))
        assertFalse(DialogLogic.isPii("é@b.c"))
    }

    @Test
    fun `cancel actions`() {
        val yes = DialogButton(label, DialogAction.CopyToClipboard("yes"), null, 150)
        val no = DialogButton(label, DialogAction.CopyToClipboard("no"), null, 150)
        fun dialog(type: DialogType) = Dialog(type, label, null, true, true, DialogAfterAction.CLOSE, emptyList(), emptyList())
        assertEquals(DialogAction.CopyToClipboard("yes"), dialog(DialogType.Notice(yes)).cancelAction)
        assertEquals(DialogAction.CopyToClipboard("no"), dialog(DialogType.Confirmation(yes, no)).cancelAction)
        assertEquals(DialogAction.CopyToClipboard("no"), dialog(DialogType.MultiAction(listOf(yes), no, 2)).cancelAction)
        assertEquals(null, dialog(DialogType.DialogList(DialogSet.Direct(emptyList()), null, 2, 150)).cancelAction)
    }

    @Test
    fun `commands strip one slash`() {
        assertEquals("say hi", DialogLogic.stripCommand("/say hi"))
        assertEquals("/say hi", DialogLogic.stripCommand("//say hi"))
    }

    @Test
    fun `only non-pausing dialogs close inside a portal`() {
        assertEquals(true, DialogLogic.closesInPortal(pause = false, inPortal = true))
        assertEquals(false, DialogLogic.closesInPortal(pause = true, inPortal = true))
        assertEquals(false, DialogLogic.closesInPortal(pause = false, inPortal = false))
    }
}
