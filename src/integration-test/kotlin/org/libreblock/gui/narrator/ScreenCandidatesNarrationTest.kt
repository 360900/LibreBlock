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
import org.libreblock.gui.rendering.gui.gui.GUIManager
import org.libreblock.gui.rendering.gui.gui.screen.advancements.AdvancementsScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.OutOfMemoryScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.ConfirmCommandDialog
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.DebugOptionsScreen
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntryOptions
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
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
        fun point(row: Int, y: Float) = Vec2f(origin.x + 10, origin.y + list.entryTop(row) + y)
        fun entry() = screen.narratables().single { it.element === list }
        fun pointedRow(pointer: Vec2f) = list.items.indexOf(list.getAt(pointer - origin)!!.first)

        move(point(2, 10.0f))
        assertTrue(entry().hovered)
        val parts = narrate(entry(), NarrationTriggers.MOUSE)
        val name = DebugOptionsScreen.visibleEntries(context.debug.restricted, "")[2].path
        assertTrue(parts.any { it.startsWith("TITLE options.generic_value(debug.entry.currently.") && "($name)" in it }, parts.toString())
        assertTrue(parts.any { it.startsWith("USAGE narration.cycle_button.usage.hovered(") }, parts.toString())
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
