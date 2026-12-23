/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package org.libreblock.data.container.types

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.container.ContainerTestUtil
import org.libreblock.data.container.menu.MenuSlot
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.narrator.NarrationElements
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.NarrationTriggers
import org.libreblock.gui.rendering.gui.gui.screen.container.Draw
import org.libreblock.gui.rendering.gui.gui.screen.container.SmithingScreen
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["container"])
class SmithingScreenTest {
    private fun PlaySession.item(name: String) = ItemStack(registries.item[minecraft(name)]!!)

    private fun screen(session: PlaySession): Pair<SmithingMenu, SmithingScreen> {
        val gui = GuiRenderTestUtil.create(Vec2f(427, 240))
        gui.context.session = session
        val menu = SmithingMenu(session, ContainerTestUtil.menuType("smithing"), null, 7)
        return Pair(menu, SmithingScreen(gui, menu).apply { onOpen() })
    }

    /** The hint the open screen narrates for [slot], obtained by hovering it and narrating the hovered candidate. */
    private fun hint(screen: SmithingScreen, slot: MenuSlot): String? {
        val position = Vec2f((screen.left + slot.x + 8).toFloat(), (screen.top + slot.y + 8).toFloat())
        screen.onMouseMove(position, position)
        val entry = screen.narratables().single { it.hovered }
        val hints = mutableListOf<String>()
        val output = object : NarrationOutput {
            override val trigger = NarrationTriggers.MOUSE
            override fun tr(key: String, vararg data: Any?) = key
            override fun add(type: NarrationElements, vararg text: String) {
                if (type == NarrationElements.HINT) hints += text.joinToString("")
            }
            override fun nest(): NarrationOutput = this
        }
        entry.narrate(output)
        return hints.singleOrNull()?.takeIf { it.isNotEmpty() }
    }

    private fun SmithingScreen.icons(slot: Int, partial: Float = 0.0f): List<Draw.Sprite> =
        backgroundPlan(partial).filter { it.x == left + container.slots[slot].x }

    private fun SmithingScreen.icon(slot: Int, name: String, alpha: Int = 255): Draw.Sprite {
        val position = container.slots[slot]
        return Draw.Sprite("container/slot/$name", left + position.x, top + position.y, 16, 16, 0xFFFFFF or (alpha shl 24))
    }

    fun `template slot cycles while filled and hides its icons until empty`() {
        val s = createSession()
        val (menu, screen) = screen(s)
        val trim = "smithing_template_armor_trim"
        val upgrade = "smithing_template_netherite_upgrade"
        assertEquals(screen.backgroundPlan(0.0f), listOf(screen.icon(0, trim)))
        menu.setItem(1, s.item("diamond_chestplate"))
        assertEquals(screen.backgroundPlan(0.0f), listOf(screen.icon(0, trim)))
        menu.setItem(1, null)
        menu.setItem(0, s.item("sentry_armor_trim_smithing_template"))
        repeat(30) { screen.tick() }
        assertTrue(screen.icons(0).isEmpty())
        menu.setItem(0, null)
        assertEquals(screen.icons(0), listOf(screen.icon(0, trim), screen.icon(0, upgrade, 0)))
        repeat(4) { screen.tick() }
        assertEquals(screen.backgroundPlan(0.0f), listOf(screen.icon(0, upgrade)))
    }

    fun `trim base cycles at ticks 30 60 and 120 and crossfades at tick 31`() {
        val s = createSession()
        val (menu, screen) = screen(s)
        menu.setItem(0, s.item("sentry_armor_trim_smithing_template"))
        repeat(29) { screen.tick() }
        assertEquals(screen.icons(1), listOf(screen.icon(1, "helmet")))
        screen.tick()
        assertEquals(screen.icons(1), listOf(screen.icon(1, "helmet"), screen.icon(1, "chestplate", 0)))
        screen.tick()
        val fade = listOf(screen.icon(1, "helmet", 159), screen.icon(1, "chestplate", 95))
        assertEquals(screen.icons(1, 0.5f), fade)

        val left = screen.left
        screen.guiRenderer.scaledSize = Vec2f(507, 260)
        screen.forceSilentApply()
        assertNotEquals(screen.left, left)
        assertEquals(screen.icons(1, 0.5f), fade.map { it.copy(x = it.x + screen.left - left, y = screen.top + menu.slots[1].y) })

        repeat(29) { screen.tick() }
        assertEquals(screen.icons(1).last(), screen.icon(1, "leggings", 0))
        repeat(60) { screen.tick() }
        assertEquals(screen.icons(1).last(), screen.icon(1, "helmet", 0))
    }

    fun `netherite addition stays opaque and changing a list keeps the counter`() {
        val s = createSession()
        val (menu, screen) = screen(s)
        menu.setItem(0, s.item("sentry_armor_trim_smithing_template"))
        menu.setItem(1, s.item("diamond_chestplate"))
        repeat(30) { screen.tick() }
        assertTrue(screen.icons(1).isEmpty())
        menu.setItem(1, null)
        menu.setItem(0, s.item("dune_armor_trim_smithing_template"))
        screen.tick()
        assertEquals(screen.icons(1).last(), screen.icon(1, "chestplate", 63))
        menu.setItem(0, s.item("stone"))
        repeat(30) { screen.tick() }
        assertTrue(screen.backgroundPlan(0.0f).isEmpty())
        menu.setItem(0, s.item("netherite_upgrade_smithing_template"))
        screen.tick()
        assertEquals(screen.icons(1), listOf(screen.icon(1, "spear", 127), screen.icon(1, "helmet", 127)))
        assertEquals(screen.icons(2), listOf(screen.icon(2, "ingot")))

        val (netherite, fresh) = screen(createSession())
        netherite.setItem(0, netherite.session.item("netherite_upgrade_smithing_template"))
        repeat(30) { fresh.tick() }
        assertEquals(fresh.icons(2), listOf(fresh.icon(2, "ingot")))
    }

    fun `empty smithing slots show the template descriptions`() {
        val s = createSession()
        val (menu, screen) = screen(s)
        val key = { name: String -> s.language.forceTranslate(minecraft(name)).message }
        assertEquals(hint(screen, menu.slots[0]), key("container.upgrade.missing_template_tooltip"))
        assertNull(hint(screen, menu.slots[1]))
        assertNull(hint(screen, menu.slots[2]))

        menu.setItem(0, s.item("netherite_upgrade_smithing_template"))
        val netheriteBase = key("item.minecraft.smithing_template.netherite_upgrade.base_slot_description")
        val netheriteAdditions = key("item.minecraft.smithing_template.netherite_upgrade.additions_slot_description")
        assertEquals(hint(screen, menu.slots[1]), netheriteBase)
        assertEquals(hint(screen, menu.slots[2]), netheriteAdditions)
        assertFalse(hint(screen, menu.slots[0]) == key("container.upgrade.missing_template_tooltip"))

        menu.setItem(0, s.item("sentry_armor_trim_smithing_template"))
        assertEquals(hint(screen, menu.slots[1]), key("item.minecraft.smithing_template.armor_trim.base_slot_description"))
        assertEquals(hint(screen, menu.slots[2]), key("item.minecraft.smithing_template.armor_trim.additions_slot_description"))

        menu.setItem(0, s.item("stone"))
        assertNull(hint(screen, menu.slots[1]))
        assertNull(hint(screen, menu.slots[2]))

        menu.setItem(0, s.item("netherite_upgrade_smithing_template"))
        menu.setItem(1, s.item("diamond_chestplate"))
        assertFalse(hint(screen, menu.slots[1])?.contains(netheriteBase) == true)
        assertEquals(hint(screen, menu.slots[2]), netheriteAdditions)
    }
}
