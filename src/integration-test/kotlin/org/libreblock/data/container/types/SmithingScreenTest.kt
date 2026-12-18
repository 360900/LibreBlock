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
import org.testng.Assert.assertNull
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

    fun `only the empty template slot shows an icon, switching between the two template icons every 30 ticks`() {
        val s = createSession()
        val (menu, _) = screen(s)
        fun plan(ticks: Int) = SmithingScreen.backgroundPlan(menu, ticks, 100, 50)
        val armorTrim = listOf(Draw.Sprite("container/slot/smithing_template_armor_trim", 108, 98, 16, 16))
        val netheriteUpgrade = listOf(Draw.Sprite("container/slot/smithing_template_netherite_upgrade", 108, 98, 16, 16))

        // Plain switch: the whole period shows one icon, with nothing blended in before the change.
        for (tick in 0 until 30) assertEquals(plan(tick), armorTrim, "tick $tick")
        for (tick in 30 until 60) assertEquals(plan(tick), netheriteUpgrade, "tick $tick")
        assertEquals(plan(60), armorTrim)
        assertEquals(plan(90), netheriteUpgrade)

        // Base and addition slots never show icons, whether or not a template is present.
        menu.setItem(1, s.item("diamond_chestplate"))
        assertEquals(plan(0), armorTrim)
        menu.setItem(1, null)
        menu.setItem(0, s.item("sentry_armor_trim_smithing_template"))
        for (tick in listOf(0, 29, 30, 59, 120)) assertEquals(plan(tick), emptyList<Draw.Sprite>(), "tick $tick")
        menu.setItem(0, s.item("netherite_upgrade_smithing_template"))
        for (tick in listOf(0, 29, 30, 59, 120)) assertEquals(plan(tick), emptyList<Draw.Sprite>(), "tick $tick")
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
