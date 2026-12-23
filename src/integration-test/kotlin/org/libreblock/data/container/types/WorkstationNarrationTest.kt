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

package org.libreblock.data.container.types

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.Trade
import org.libreblock.data.container.ContainerTestUtil
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.narrator.NarratableEntry
import org.libreblock.gui.narrator.NarrationElements
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.NarrationTriggers
import org.libreblock.gui.rendering.gui.gui.screen.container.AnvilScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.BeaconScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.CrafterScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerTooltips
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerTooltips.tr
import org.libreblock.gui.rendering.gui.gui.screen.container.EnchantmentScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.LoomScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.MerchantScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.StonecutterScreen
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.s2c.play.recipes.RecipesS2CP
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.play.ItemSlotDisplay
import org.testng.Assert.assertEquals
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.creative.CreativeInventory
import org.libreblock.data.container.creative.CreativeTabs
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.creative.withGui
import org.libreblock.gui.rendering.gui.gui.screen.container.CreativeScreen
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.test.testGamemode
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Container buttons and button groups narrate their own titles, positions and usages. */
@Test(groups = ["container"])
class WorkstationNarrationTest {
    private fun PlaySession.stack(name: String, count: Int = 1) = ItemStack(registries.item[minecraft(name)]!!, count)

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

    private fun ContainerScreen<*>.hover(x: Int, y: Int): List<String> {
        val position = Vec2f(left + x, top + y)
        onMouseMove(position, position)
        return narrate(narratables().single { it.hovered }, NarrationTriggers.MOUSE)
    }

    private fun ContainerScreen<*>.keyboard(target: Any): List<String> {
        onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        tabOrder.focus(target)
        return narrate(narratables().single { it.focused }, NarrationTriggers.KEYBOARD)
    }

    /** Moves the pointer onto ([x], [y]) and presses the right button, keeping the keyboard focus on the group child there. */
    private fun ContainerScreen<*>.mouseOn(x: Int, y: Int): List<String> {
        val position = Vec2f(left + x, top + y)
        onMouseMove(position, position)
        onMouseAction(position, MouseButtons.RIGHT, MouseActions.PRESS, 1)
        return narrate(narratables().single { it.hovered }, NarrationTriggers.MOUSE)
    }

    fun `merchant trades narrate their trade text, list position and trade usage`() {
        val session = createSession()
        val menu = MerchantMenu(session, ContainerTestUtil.menuType("merchant"), null, 6)
        session.player.items.containers[6] = menu
        val offers = listOf("bread", "apple").map { Trade(session.stack("emerald"), session.stack(it), null, true, 0, 12, 1, 0, 0.0f, 0) }
        menu.update(offers, 1, 0, true, false)
        val screen = MerchantScreen(GuiRenderTestUtil.create(session), menu).apply { onOpen() }
        val trade = offers.map { MerchantScreen.focusedTradeNarration(session, it).plain }

        assertEquals(screen.hover(10, 18 + 20 + 5), listOf("TITLE ${trade[1]}", "USAGE narration.button.usage.hovered", "POSITION narrator.position.list(2, 2)"))
        assertEquals(screen.keyboard(MerchantScreen.TradeFocus(0)), listOf(
            "TITLE ${trade[0]}", "USAGE narration.button.usage.focused", "POSITION narrator.position.list(1, 2)",
            "USAGE narration.group_navigation.usage.trade(narration.group_navigation.usage.direction.vertical)",
        ))
        assertEquals(screen.mouseOn(10, 18 + 5), listOf(
            "TITLE ${trade[0]}", "USAGE narration.button.usage.focused", "POSITION narrator.position.list(1, 2)",
            "USAGE narration.group_navigation.usage.trade(narration.group_navigation.usage.direction.vertical)",
        ))
    }

    fun `stonecutter recipes narrate as recipe buttons, selected ones wrapped`() {
        val session = createSession()
        val stone = session.registries.item[minecraft("stone")]!!
        val result = session.registries.item[minecraft("stone_slab")]!!
        session.player.items.recipes.stonecutter = List(4) {
            RecipesS2CP.StonecutterRecipe(Codecs.IdSet(null, intArrayOf(session.registries.item.getId(stone))), ItemSlotDisplay(session.registries.item.getId(result)))
        }
        val menu = StonecutterMenu(session, ContainerTestUtil.menuType("stonecutter"), null, 5)
        session.player.items.containers[5] = menu
        menu.setItem(0, ItemStack(stone))
        menu.data[0] = 1
        val screen = StonecutterScreen(GuiRenderTestUtil.create(session), menu).apply { onOpen() }
        val name = ContainerTooltips.hoverName(session, ItemStack(result)).plain

        assertEquals(screen.hover(52 + 16 + 4, 15 + 4), listOf("TITLE narrator.select(narration.recipe(gui.narrate.button($name)))", "USAGE narration.button.usage.hovered", "POSITION narrator.position.grid(2, 4, 1, 1)"))
        assertEquals(screen.keyboard(StonecutterScreen.RecipeFocus(0)), listOf(
            "TITLE narration.recipe(gui.narrate.button($name))", "USAGE narration.button.usage.focused", "POSITION narrator.position.grid(1, 4, 1, 1)",
            "USAGE narration.group_navigation.usage.recipe(narration.group_navigation.usage.direction.any)",
        ))
        assertEquals(screen.mouseOn(52 + 4, 15 + 4), listOf(
            "TITLE narration.recipe(gui.narrate.button($name))", "USAGE narration.button.usage.focused", "POSITION narrator.position.grid(1, 4, 1, 1)",
            "USAGE narration.group_navigation.usage.recipe(narration.group_navigation.usage.direction.any)",
        ))
    }

    fun `loom patterns narrate in a grid of four with the pattern usage`() {
        val session = createSession()
        val menu = LoomMenu(session, ContainerTestUtil.menuType("loom"), null, 4)
        session.player.items.containers[4] = menu
        menu.setItem(0, session.stack("white_banner"))
        menu.setItem(1, session.stack("red_dye"))
        menu.data[0] = 4
        val screen = LoomScreen(GuiRenderTestUtil.create(session), menu).apply { onOpen() }
        LoomMenu::class.java.getDeclaredField("selectable").apply { isAccessible = true }.set(menu, listOf(1, 2, 3, 4, 5))

        assertEquals(screen.hover(60 + 2, 13 + 14 + 2), listOf("TITLE narrator.select(gui.narrate.button())", "USAGE narration.button.usage.hovered", "POSITION narrator.position.grid(1, 4, 2, 2)"))
        assertEquals(screen.keyboard(LoomScreen.PatternFocus(0)), listOf(
            "TITLE gui.narrate.button()", "USAGE narration.button.usage.focused", "POSITION narrator.position.grid(1, 4, 1, 2)",
            "USAGE narration.group_navigation.usage.pattern(narration.group_navigation.usage.direction.any)",
        ))
        assertEquals(screen.mouseOn(60 + 2, 13 + 2), listOf(
            "TITLE gui.narrate.button()", "USAGE narration.button.usage.focused", "POSITION narrator.position.grid(1, 4, 1, 2)",
            "USAGE narration.group_navigation.usage.pattern(narration.group_navigation.usage.direction.any)",
        ))
    }

    fun `enchanting options without a clue narrate an empty title and hint`() {
        val session = createSession()
        val menu = EnchantmentMenu(session, ContainerTestUtil.menuType("enchantment"), null, 3)
        session.player.items.containers[3] = menu
        session.player.experienceCondition = session.player.experienceCondition.copy(level = 30)
        menu.setItem(1, session.stack("lapis_lazuli", 3))
        menu.data[0] = 1
        val screen = EnchantmentScreen(GuiRenderTestUtil.create(session), menu).apply { onOpen() }

        assertEquals(screen.hover(60 + 4, 14 + 4), listOf("TITLE gui.narrate.button()", "HINT ", "USAGE narration.button.usage.hovered", "POSITION narrator.position.list(1, 3)"))
        assertEquals(screen.hover(60 + 4, 14 + 19 + 4), listOf("TITLE gui.narrate.button()", "HINT ", "POSITION narrator.position.list(2, 3)"))
        assertEquals(screen.keyboard(EnchantmentScreen.OptionFocus(0)), listOf(
            "TITLE gui.narrate.button()", "HINT ", "USAGE narration.button.usage.focused", "POSITION narrator.position.list(1, 3)",
            "USAGE narration.group_navigation.usage.enchantment(narration.group_navigation.usage.direction.vertical)",
        ))
        assertEquals(screen.mouseOn(60 + 4, 14 + 4), listOf(
            "TITLE gui.narrate.button()", "HINT ", "USAGE narration.button.usage.focused", "POSITION narrator.position.list(1, 3)",
            "USAGE narration.group_navigation.usage.enchantment(narration.group_navigation.usage.direction.vertical)",
        ))
    }

    fun `beacon effect buttons are titled by the effect, cancel is a plain button with its hint`() {
        val session = createSession()
        val menu = BeaconMenu(session, ContainerTestUtil.menuType("beacon"), null, 4)
        session.player.items.containers[4] = menu
        menu.data[0] = 4
        val screen = BeaconScreen(GuiRenderTestUtil.create(session), menu).apply { onOpen() }
        val (speed, cancel) = screen.state.buttons().let { buttons -> buttons.first() to buttons.last() }
        val effect = screen.state.tooltip(speed)!!.plain
        val label = screen.state.tooltip(cancel)!!.plain

        assertEquals(screen.hover(speed.x + 4, speed.y + 4), listOf("TITLE $effect", "USAGE narration.button.usage.hovered"))
        assertEquals(screen.hover(cancel.x + 4, cancel.y + 4), listOf("TITLE gui.narrate.button($label)", "HINT $label", "USAGE narration.button.usage.hovered"))
    }

    fun `anvil rename field narrates its name and full text`() {
        val session = createSession()
        val menu = AnvilMenu(session, ContainerTestUtil.menuType("anvil"), null, 2)
        session.player.items.containers[2] = menu
        menu.setItem(0, session.stack("stone"))
        val screen = AnvilScreen(GuiRenderTestUtil.create(session), menu).apply { onOpen() }
        val field = Vec2f(screen.left + 62 + 4.0f, screen.top + 24 + 4.0f)
        screen.onMouseAction(field, MouseButtons.LEFT, MouseActions.PRESS, 1)

        assertEquals(narrate(screen.narratables().single { it.focused }, NarrationTriggers.MOUSE), listOf(
            "TITLE gui.narrate.editBox(container.repair, ${screen.fieldText})",
        ))
    }

    fun `a spectator's crafter slot narrates its title without usage`() {
        val session = createSession()
        val menu = CrafterMenu(session, ContainerTestUtil.menuType("crafter_3x3"), session.language.tr("container.crafter"), 7)
        session.player.items.containers[7] = menu
        session.player.testGamemode(Gamemodes.SPECTATOR)
        menu.setData(4, 1)
        val screen = CrafterScreen(GuiRenderTestUtil.create(session), menu).apply { onOpen() }
        val slot = menu.slots[4]

        assertEquals(screen.hover(slot.x + 4, slot.y + 4), listOf(
            "TITLE narration.slot.title.named.located(narration.crafter_slot.disabled, narration.slot_group.input, narrator.position.grid(2, 3, 2, 3))",
        ))
    }

    fun `creative bar without the current tab and the search box are candidates while hovered`() {
        val session = CreativeTestUtil.session()
        session.player.testGamemode(Gamemodes.CREATIVE)
        session.withGui {
            CreativeInventory.selected = CreativeTabs.SEARCH
            val screen = CreativeScreen(this, session.player.items.inventory).apply { onOpen() }
            val tab = screen.hover(CreativeScreen.tabX(CreativeTabs.COMBAT) + 5, CreativeScreen.tabY(CreativeTabs.COMBAT) + 5)
            assertTrue(tab.any { it.startsWith("POSITION narrator.position.tab.named(narration.tab_navigation.bottom, ") }, tab.toString())
            assertEquals(screen.hover(90, 10).first(), "TITLE gui.narrate.editBox(itemGroup.search, )")
        }
    }
}
