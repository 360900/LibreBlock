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

package org.libreblock.gui.narrator

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.profiles.gui.chat.NarratorModes
import org.libreblock.commands.arguments.UnattendedCommandOutcome
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.container.creative.withGui
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.events.input.MouseMoveEvent
import org.libreblock.gui.rendering.events.input.MouseScrollEvent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.elements.layout.ScrollListElement
import org.libreblock.gui.rendering.gui.elements.layout.WidgetRow
import org.libreblock.gui.rendering.gui.gui.GUIManager
import org.libreblock.gui.rendering.gui.gui.screen.advancements.AdvancementsScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.OutOfMemoryScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.ConfirmCommandDialog
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.DebugOptionsScreen
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntries
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntryOptions
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntryStatus
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Screens and widgets that must give narration candidates and titles (ui/narration). */
@Test(groups = ["gui"])
class ScreenCandidatesNarrationTest {

    private fun narrate(entry: NarratableEntry, trigger: NarrationTriggers): List<String> {
        val parts = mutableListOf<String>()
        entry.narrate(object : NarrationOutput {
            override val trigger = trigger
            override fun tr(key: String, vararg data: Any?) = if (data.isEmpty()) key else "$key(${data.joinToString()})"
            override fun add(type: NarrationElements, vararg text: String) {
                parts += "$type ${text.joinToString()}"
            }

            override fun nest(): NarrationOutput = this
        })
        return parts
    }

    private fun GUIRenderer.move(position: Vec2f) {
        val window = context.window.size
        context.events.fire(MouseMoveEvent(context, Vec2f(position.x * window.x / scaledSize.x, position.y * window.y / scaledSize.y), Vec2f.EMPTY))
    }

    private fun GUIRenderer.tap(key: KeyCodes) {
        context.events.fire(KeyInputEvent(context, key, KeyChangeTypes.PRESS))
        context.events.fire(KeyInputEvent(context, key, KeyChangeTypes.RELEASE))
    }

    /** Replaces the screen narrator by one over a backend that records what it says. */
    private fun GUIRenderer.recordSpeech(): MutableList<String> {
        val said = mutableListOf<String>()
        val backend = object : NarratorBackend {
            override val active = true
            override fun say(text: String, interrupt: Boolean, volume: Float) {
                said += text
            }

            override fun clear() = Unit
        }
        GUIManager::class.java.getDeclaredField("narration\$delegate").apply { isAccessible = true }.set(gui, lazyOf(ScreenNarrator(Narrator(backend, { NarratorModes.ALL }))))
        return said
    }

    fun `the debug options screen narrates its title and screen usage while it is built`() = createSession().withGui {
        context::debug.forceSet(DebugEntryOptions())
        val said = recordSpeech()
        DebugOptionsScreen(this)
        assertEquals(said.size, 1, said.toString())
        assertTrue(said[0].startsWith("Debug Options. "), said[0])
    }

    fun `debug option rows narrate from the current pointer, only the list position on a row margin`() = createSession().withGui {
        context::debug.forceSet(DebugEntryOptions())
        val screen = DebugOptionsScreen(this)
        gui.push(screen)
        val list = DebugOptionsScreen::class.java.getDeclaredField("list").apply { isAccessible = true }.get(screen) as ScrollListElement
        val origin = screen.position(list)!! + screen.layoutOffset
        val rows = list.items.size
        fun point(row: Int, y: Float, x: Float = list.size.x - 38.0f) = Vec2f(origin.x + x, origin.y + list.entryTop(row) + y)
        fun entry() = screen.narratables().single { it.element === list }
        fun pointedRow(pointer: Vec2f) = list.items.indexOf(list.getAt(pointer - origin)!!.first)

        move(point(2, 10.0f))
        assertTrue(entry().hovered)
        val parts = narrate(entry(), NarrationTriggers.MOUSE)
        val name = DebugOptionsScreen.visibleEntries(context.debug.restricted, "")[2].path
        assertTrue(parts.any { it.startsWith("TITLE options.generic_value(debug.entry.currently.") && "($name)" in it && it.endsWith(", Always)") }, parts.toString())
        assertEquals("USAGE narration.cycle_button.usage.hovered(Always)", parts.first { it.startsWith("USAGE ") })
        assertTrue("POSITION narrator.position.object_list(3, 3)" in parts, parts.toString())
        assertTrue("POSITION narrator.position.list(3, $rows)" in parts, parts.toString())
        move(point(2, 0.5f))
        assertTrue(entry().hovered)
        assertEquals(narrate(entry(), NarrationTriggers.MOUSE), listOf("POSITION narrator.position.list(3, $rows)"))

        val pointer = point(3, 15.0f)
        move(pointer)
        tap(KeyCodes.KEY_TAB)
        assertFalse(entry().hovered)
        context.events.fire(MouseScrollEvent(context, Vec2f(0.0f, -1.0f)))
        val row = pointedRow(pointer)
        assertTrue(row > 3, "the wheel scrolled the list under the pointer")
        assertTrue(entry().hovered)
        assertTrue("POSITION narrator.position.list(${row + 1}, $rows)" in narrate(entry(), NarrationTriggers.MOUSE))

        val search = DebugOptionsScreen::class.java.getDeclaredField("search").apply { isAccessible = true }.get(screen) as TextBoxElement
        search.value = "o"
        val filtered = list.items.size
        assertTrue(filtered in 2 until rows)
        assertTrue(entry().hovered, "the rebuilt list is hit-tested at the pointer, which did not move")
        assertTrue("POSITION narrator.position.list(${pointedRow(pointer) + 1}, $filtered)" in narrate(entry(), NarrationTriggers.MOUSE))
    }

    fun `pressing the debug option scroll bar keeps the list scrolled without picking a row`() = createSession().withGui {
        context::debug.forceSet(DebugEntryOptions())
        val screen = DebugOptionsScreen(this)
        gui.push(screen)
        val list = DebugOptionsScreen::class.java.getDeclaredField("list").apply { isAccessible = true }.get(screen) as ScrollListElement
        val origin = screen.position(list)!!
        list.onScroll(Vec2f(20.0f, 10.0f), Vec2f(0.0f, -3.0f))
        val top = list.entryTop(0)
        assertTrue(top < ScrollListElement.PADDING, "the wheel scrolled the list down")
        val bar = Vec2f(origin.x + list.size.x - 2.0f, origin.y + 3.0f)
        assertTrue(screen.onMouseAction(bar, MouseButtons.LEFT, MouseActions.PRESS, 1))
        assertTrue(list.focused)
        assertEquals(list.entryTop(0), top)
        assertNull(list.focusedWidget)
        screen.onMouseAction(bar, MouseButtons.LEFT, MouseActions.RELEASE, 1)
    }

    fun `a debug action rebuild keeps the focused debug option and column without scrolling`() = createSession().withGui {
        context::debug.forceSet(DebugEntryOptions())
        val entries = DebugOptionsScreen.visibleEntries(context.debug.restricted, "")
        context.debug[entries[0]] = DebugEntryStatus.NEVER
        val screen = DebugOptionsScreen(this)
        gui.push(screen)
        val list = DebugOptionsScreen::class.java.getDeclaredField("list").apply { isAccessible = true }.get(screen) as ScrollListElement
        repeat(8) { if (!list.focused) tap(KeyCodes.KEY_TAB) }
        assertTrue(list.focused, "Tab reached the list")
        repeat(8) { tap(KeyCodes.KEY_DOWN) }
        val rowBefore = list.items.indexOfFirst { it is WidgetRow && list.focusedWidget in it.widgets }
        val columnBefore = (list.items[rowBefore] as WidgetRow).widgets.indexOf(list.focusedWidget)
        val top = list.entryTop(0)
        assertTrue(top < ScrollListElement.PADDING, "the focused row is scrolled into view")
        val path = entries[rowBefore].path
        val before = narrate(screen.narratables().single { it.element === list }, NarrationTriggers.KEYBOARD)
        assertTrue(before.any { it.startsWith("TITLE options.generic_value(debug.entry.currently.never($path), In Overlay)") }, before.toString())
        DebugOptionsScreen::class.java.getDeclaredMethod("rebuild").apply { isAccessible = true }.invoke(screen)
        val rowAfter = list.items.indexOfFirst { it is WidgetRow && list.focusedWidget in it.widgets }
        val columnAfter = (list.items[rowAfter] as WidgetRow).widgets.indexOf(list.focusedWidget)
        assertEquals(rowAfter, rowBefore)
        assertEquals(columnAfter, columnBefore)
        assertEquals(list.entryTop(0), top)
        assertEquals(narrate(screen.narratables().single { it.element === list }, NarrationTriggers.KEYBOARD), before)
    }

    fun `a debug option value button switches the entry with the mouse`() = createSession().withGui {
        context::debug.forceSet(DebugEntryOptions())
        val entries = DebugOptionsScreen.visibleEntries(context.debug.restricted, "")
        context.debug[entries[0]] = DebugEntryStatus.NEVER
        val screen = DebugOptionsScreen(this)
        gui.push(screen)
        val list = DebugOptionsScreen::class.java.getDeclaredField("list").apply { isAccessible = true }.get(screen) as ScrollListElement
        val origin = screen.position(list)!!
        val row = list.items[0]
        val point = Vec2f(origin.x + row.size.x - 28.0f, origin.y + list.entryTop(0) + 10.0f)
        move(point)
        assertTrue(screen.onMouseAction(point, MouseButtons.LEFT, MouseActions.PRESS, 1))
        screen.onMouseAction(point, MouseButtons.LEFT, MouseActions.RELEASE, 1)
        assertEquals(context.debug[entries[0]], DebugEntryStatus.ALWAYS_ON)
        assertTrue(list.focused)
        assertEquals(list.focusedWidget, (row as WidgetRow).widgets[2])
        val name = entries[0].path
        val parts = narrate(screen.narratables().single { it.element === list }, NarrationTriggers.MOUSE)
        assertTrue("TITLE options.generic_value(debug.entry.currently.alwaysOn($name), Always)" in parts, parts.toString())
        assertTrue(parts.none { it.startsWith("USAGE ") }, parts.toString())
    }

    fun `debug option rows focus their value buttons by keyboard and narrate the focused button`() = createSession().withGui {
        context::debug.forceSet(DebugEntryOptions())
        val entries = DebugOptionsScreen.visibleEntries(context.debug.restricted, "")
        context.debug[entries[0]] = DebugEntryStatus.NEVER
        context.debug[entries[1]] = DebugEntryStatus.NEVER
        val screen = DebugOptionsScreen(this)
        gui.push(screen)
        val list = DebugOptionsScreen::class.java.getDeclaredField("list").apply { isAccessible = true }.get(screen) as ScrollListElement
        val rows = list.items.size
        repeat(8) { if (!list.focused) tap(KeyCodes.KEY_TAB) }
        assertTrue(list.focused, "Tab reached the list")
        fun entry() = screen.narratables().single { it.element === list }
        assertTrue(entry().focused)
        val name = entries[0].path
        val first = narrate(entry(), NarrationTriggers.KEYBOARD)
        assertTrue("TITLE options.generic_value(debug.entry.currently.never($name), In Overlay)" in first, first.toString())
        assertTrue("USAGE narration.cycle_button.usage.focused(In Overlay)" in first, first.toString())
        assertTrue("POSITION narrator.position.object_list(2, 3)" in first, first.toString())
        assertTrue("POSITION narrator.position.list(1, $rows)" in first, first.toString())
        tap(KeyCodes.KEY_RIGHT)
        val second = narrate(entry(), NarrationTriggers.KEYBOARD)
        assertTrue("TITLE options.generic_value(debug.entry.currently.never($name), Always)" in second, second.toString())
        assertTrue("USAGE narration.cycle_button.usage.focused(Always)" in second, second.toString())
        assertTrue("POSITION narrator.position.object_list(3, 3)" in second, second.toString())
        tap(KeyCodes.KEY_ENTER)
        assertEquals(context.debug[entries[0]], DebugEntryStatus.ALWAYS_ON)
        val third = narrate(entry(), NarrationTriggers.KEYBOARD)
        assertTrue("TITLE options.generic_value(debug.entry.currently.alwaysOn($name), Always)" in third, third.toString())
        assertTrue(third.none { it.startsWith("USAGE narration.cycle_button") }, third.toString())
        tap(KeyCodes.KEY_DOWN)
        val next = entries[1].path
        val fourth = narrate(entry(), NarrationTriggers.KEYBOARD)
        assertTrue("TITLE options.generic_value(debug.entry.currently.never($next), Always)" in fourth, fourth.toString())
        assertTrue("POSITION narrator.position.object_list(3, 3)" in fourth, fourth.toString())
        assertTrue("POSITION narrator.position.list(2, $rows)" in fourth, fourth.toString())
    }

    fun `advancements screen narrates its title and the Done button that Tab focuses and Enter activates`() = createSession().withGui {
        val screen = AdvancementsScreen(this)
        gui.push(screen)
        val narratable = (screen as Any) as NarratableScreen
        assertEquals(narratable.narrationTitle, context.requireSession().language.forceTranslate(minecraft("gui.advancements")).plain)
        val done = "TITLE gui.narrate.button(${context.requireSession().language.forceTranslate(minecraft("gui.done")).plain})"
        move(Vec2f(2.0f, 2.0f))
        assertFalse(narratable.narratables().single().hovered)
        tap(KeyCodes.KEY_TAB)
        val entry = narratable.narratables().single()
        assertTrue(entry.focused)
        assertEquals(narrate(entry, NarrationTriggers.KEYBOARD), listOf(done, "USAGE narration.button.usage.focused"))
        tap(KeyCodes.KEY_ENTER)
        assertTrue(screen !in gui.screens, "Enter on the focused Done button closed the screen")
    }

    fun `out of memory text panel narrates its text`() {
        IntegratedLanguage.load("en_us")
        val screen = OutOfMemoryScreen(GuiRenderTestUtil.create())
        assertEquals(narrate(screen.narratables().first(), NarrationTriggers.KEYBOARD), listOf("TITLE ${IntegratedLanguage.LANGUAGE.forceTranslate(libreblock(OutOfMemoryScreen.MESSAGE)).message}"))
    }

    fun `command confirmation joins its title and message`() {
        val renderer = GuiRenderTestUtil.create(createSession())
        val outcome = UnattendedCommandOutcome.Confirm(messageKey = UnattendedCommandOutcome.PARSE_ERRORS_KEY, command = "x", primaryButton = UnattendedCommandOutcome.Confirm.PrimaryButton.RunCommand(), cancelButtonKey = UnattendedCommandOutcome.BACK_KEY)
        val language = renderer.context.requireSession().language
        val dialog = ConfirmCommandDialog(renderer, outcome)
        assertEquals(dialog.narrationTitle, "${language.forceTranslate(minecraft(outcome.titleKey)).plain}. ${language.forceTranslate(minecraft(outcome.messageKey), TextComponent("x")).plain}")
    }
}
