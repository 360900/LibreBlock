/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package org.libreblock.data.container.creative

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.options.OptionKeys
import org.libreblock.data.container.ContainerTestUtil
import org.libreblock.data.container.creative.CreativeTestUtil.id
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.menu.MenuSlot
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.CraftingMenu
import org.libreblock.data.language.lang.GameLanguage
import org.libreblock.data.language.manager.Language
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.KeybindContents
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.narrator.NarrationCollector
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.NarrationTriggers
import org.libreblock.gui.narrator.NarratableScreen
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.events.input.CharInputEvent
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.events.input.MouseMoveEvent
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.checkbox.SwitchElement
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerGUIManager
import org.libreblock.gui.rendering.gui.gui.screen.container.CraftingScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.CreativeMenu
import org.libreblock.gui.rendering.gui.gui.screen.container.CreativeScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.PlayerInventoryScreen
import org.libreblock.gui.rendering.gui.gui.screen.edit.EditTextInput
import org.libreblock.gui.rendering.gui.gui.screen.edit.PageButtonElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogButtonElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.WaitingScreen
import org.libreblock.gui.rendering.gui.gui.screen.social.SocialInteractionsScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.TipTextBox
import org.libreblock.gui.rendering.input.key.KeyDisplayNames
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.common.TagsS2CP
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.recipes.book.RecipeBookTestUtil
import org.libreblock.recipes.book.RecipeBookTypes
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.concurrent.atomic.AtomicInteger

/** ui/creative-inventory 31–33, 37; data/resource-packs 37, 39. Real event and screen dispatch, dummy window and textures. */
@Test(groups = ["creative"])
class CreativeSearchDispatchTest {
    private fun GUIRenderer.open(): CreativeScreen {
        ContainerGUIManager.setContainer(this, context.requireSession().player.items.inventory)
        return gui.screens.single() as CreativeScreen
    }

    private fun GUIRenderer.type(text: String) {
        for (char in text) (context.window as DummyWindow).fire(CharInputEvent(context, char.code))
    }

    private fun GUIRenderer.press(key: KeyCodes) {
        val window = context.window as DummyWindow
        window.fire(KeyInputEvent(context, key, KeyChangeTypes.PRESS))
        window.fire(KeyInputEvent(context, key, KeyChangeTypes.RELEASE))
    }

    private fun GUIRenderer.tick() = gui.elementOrder.single().tick()

    fun `a tag packet replaces matching rows and tooltip tags on tick without a relayout`() {
        val session = CreativeTestUtil.session()
        val creative = session.player.items.creative
        creative.update(false)
        val blocks = creative.contents!![CreativeTabs.BUILDING_BLOCKS].items
        fun send(tag: String, range: IntRange) {
            val buffer = OutByteBuffer().apply {
                writeVarInt(1)
                writeString("minecraft:item")
                writeVarInt(1)
                writeString("lb:$tag")
                writeVarInt(range.count())
                for (i in range) writeVarInt(session.registries.item.getId(blocks[i].item))
            }
            TagsS2CP(PlayInByteBuffer(buffer.toArray(), session)).handle(session)
        }
        send("old_rocks", 0..134)
        session.withGui {
            val screen = open()
            val menu = screen.container
            val contents = menu.contents
            fun tooltip() = CreativeScreen.tooltipExtras(menu, menu.slots[0], menu[0]!!).map { it.message }.filter { it.startsWith("#") }
            type("#ROCKS")
            assertTrue(menu.scrollStep(6))
            assertEquals(tooltip(), listOf("#lb:old_rocks"))
            send("intermediate_rocks", 0..8)
            send("new_rocks", 100..162)
            assertEquals(tooltip(), listOf("#lb:old_rocks"))
            tick()
            assertSame(menu.contents, contents)
            assertEquals(menu.entries.size, 63)
            assertEquals(menu.startRow(), 2)
            assertEquals(menu[0]?.item, blocks[118].item)
            assertEquals(menu[44]?.item, blocks[162].item)
            assertEquals(creative.search.visibleTags, setOf(ResourceLocation.of("lb:new_rocks")))
            assertEquals(tooltip(), listOf("#lb:new_rocks"))
            val results = menu.entries
            creative.search.search("#unrelated")
            tick()
            assertSame(menu.entries, results)
            assertEquals(tooltip(), listOf("#lb:new_rocks"))
            press(KeyCodes.KEY_BACKSPACE)
            assertEquals(screen.searchText, "#ROCK")
            assertEquals(menu.startRow(), 0)
        }
    }

    fun `a relayout between a language change and a registry tick cannot consume the intended row`() {
        val session = CreativeTestUtil.session()
        val key = "lb.estuary"
        val label = mapOf("translate" to key, "fallback" to "Shoal")
        session.replaceBooks(label to 135)
        session.withGui {
            val screen = open()
            val menu = screen.container
            type("ShOaL")
            assertEquals(menu.entries.size, 135)
            assertTrue(menu.scrollStep(6))
            press(KeyCodes.KEY_LEFT)
            session.language = Language(arrayOf(GameLanguage(mapOf(key to "Upland")), session.language))
            session.replaceBooks("Upland" to 1, "Shoal" to 108)
            scaledSize = Vec2f(480, 270)
            gui.onScreenChange()
            tick()
            gui.onScreenChange()
            assertEquals(screen.searchText, "ShOaL")
            assertEquals(menu.entries.size, 108)
            assertEquals(menu.startRow(), 6)
            assertEquals(menu[0]?.components?.get(minecraft("stored_enchantments")), mapOf(1 to 55))
            val results = menu.entries
            tick()
            assertSame(menu.entries, results)
            type("x")
            assertEquals(screen.searchText, "ShOaxL")
            assertEquals(menu.startRow(), 0)
        }
    }

    fun `a resize without infinite materials switches to the survival inventory`() {
        val session = CreativeTestUtil.session()
        session.withGui {
            val screen = open()
            session.player.abilities = session.player.abilities.copy(infiniteMaterials = false)
            scaledSize = Vec2f(480, 270)
            gui.onScreenChange()
            context.queue.work()
            assertFalse(screen.container.creative.sync.attached)
            assertTrue(gui.screens.single() is PlayerInventoryScreen)
        }
    }

    fun `a session switch keeps each search's key names until its own reload`() {
        val old = CreativeTestUtil.session()
        val next = CreativeTestUtil.session()
        val title = mapOf("text" to "Marshkey ", "extra" to listOf(mapOf("keybind" to "key.jump")))
        old.replaceBooks(title to 1)
        next.replaceBooks(title to 1)
        old.withGui {
            val previous = KeybindContents.resolver
            val window = context.window as DummyWindow
            val jump = OptionKeys.BINDINGS.getValue("key.jump")
            val bindings = old.profiles.controls.bindings
            val original = bindings[jump]
            val nextBindings = next.profiles.controls.bindings
            val nextOriginal = nextBindings[jump]
            try {
                bindings[jump] = KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_J))
                window.layout = mapOf(KeyCodes.KEY_J to "v")
                KeybindContents.resolver = { name -> OptionKeys.BINDINGS[name]?.let { KeyDisplayNames.of(context, it) } }
                val first = open()
                type("Marshkey v")
                assertEquals(first.container[0]?.id, "enchanted_book")
                gui.clear()
                context.session = null
                old.onDetached()
                nextBindings[jump] = KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_K))
                window.layout = mapOf(KeyCodes.KEY_K to "q")
                context.environment = RenderEnvironment.from(next)
                context.session = next
                val second = open()
                assertSame(second.session, next)
                assertTrue(second.searchText.isEmpty())
                type("Marshkey q")
                assertEquals(second.container[0]?.id, "enchanted_book")
                val oldSearch = old.player.items.creative.search
                assertEquals(oldSearch.search("marshkey v").map { it.id }, listOf("enchanted_book"))
                assertTrue(oldSearch.search("marshkey q").isEmpty())
                assertTrue(next.player.items.creative.search.search("marshkey v").isEmpty())
                window.layout = mapOf(KeyCodes.KEY_K to "y")
                assertTrue(CreativeTooltip.base(second.container[0]!!, next).any { it.message.equals("Marshkey y", ignoreCase = true) })
                assertTrue(next.player.items.creative.search.search("marshkey y").isEmpty())
                next.language = next.language
                tick()
                assertTrue(second.container.entries.isEmpty())
                assertEquals(next.player.items.creative.search.search("marshkey y").size, 1)
            } finally {
                KeybindContents.resolver = previous
                if (original == null) bindings.remove(jump) else bindings[jump] = original
                if (nextOriginal == null) nextBindings.remove(jump) else nextBindings[jump] = nextOriginal
            }
        }
    }

    fun `a number key over a search result swaps its hotbar slot instead of typing`() {
        val session = CreativeTestUtil.session()
        session.withGui {
            val screen = open()
            val menu = screen.container
            val stack = menu.slots.first { it is CreativeMenu.CreativeGridSlot && it.stack != null }.stack!!
            val window = context.window as DummyWindow
            window.fire(MouseMoveEvent(context, position = Vec2f(134.0f, 79.0f), delta = Vec2f.EMPTY))
            window.fire(KeyInputEvent(context, KeyCodes.KEY_1, KeyChangeTypes.PRESS))
            window.fire(CharInputEvent(context, '1'.code))
            window.fire(KeyInputEvent(context, KeyCodes.KEY_1, KeyChangeTypes.RELEASE))
            assertEquals(screen.searchText, "")
            val slot = session.player.items.inventory.getHotbarSlot(0)!!
            assertEquals(slot.item, stack.item)
            assertEquals(slot.count, ItemRules.maxStackSize(stack))
        }
    }

    fun `the creative screen title is container creative inventory`() {
        val session = CreativeTestUtil.session()
        session.withGui {
            val screen = open()
            assertEquals(screen.narrationTitle, "Creative Inventory")
        }
    }

    private fun GUIRenderer.hoverNarration(screen: CreativeScreen, slot: MenuSlot, session: PlaySession): String {
        val window = context.window as DummyWindow
        window.fire(MouseMoveEvent(context, position = Vec2f(screen.left + slot.x + 8.0f, screen.top + slot.y + 8.0f), delta = Vec2f.EMPTY))
        val entry = screen.narratables().single { it.hovered }
        val collector = NarrationCollector()
        collector.update(
            NarrationTriggers.MOUSE,
            { key, data -> session.language.forceTranslate(ResourceLocation.of(key), null, false, null, *data).plain },
        ) { entry.narrate(it) }
        return collector.collect(true)
    }

    fun `the creative tooltip variant applies only to grid cells`() {
        val session = CreativeTestUtil.session()
        val hidden = ItemStack(session.registries.item[minecraft("stone")]!!, components = ItemComponents(mapOf(
            minecraft("tooltip_display") to mapOf("split_lines" to true, "hide_tooltip" to true, "hidden_components" to emptyList<Any>()),
        )))
        session.player.items.inventory.setHotbarSlot(0, hidden)
        val previous = ContainerGUIManager.advancedTooltips
        ContainerGUIManager.advancedTooltips = true
        try {
            session.withGui {
                val screen = open()
                val wrapped = screen.container.slots.first { it is CreativeMenu.WrappedSlot && it.wrapped.index == 36 }
                val grid = screen.container.slots.first { it is CreativeMenu.CreativeGridSlot }
                grid.stack = hidden
                val wrappedNarration = hoverNarration(screen, wrapped, session)
                assertTrue(wrappedNarration.contains("Stone"))
                assertFalse(wrappedNarration.contains("minecraft:stone"))
                val gridNarration = hoverNarration(screen, grid, session)
                assertTrue(gridNarration.contains("minecraft:stone"))
            }
        } finally {
            ContainerGUIManager.advancedTooltips = previous
        }
    }

    fun `a reload indexes once and ticks, tag updates and typing do no translation`() {
        val session = CreativeTestUtil.session()
        val translations = AtomicInteger()
        val language = SearchLanguage { translations.incrementAndGet() }
        session.language = language
        session.withGui {
            val screen = open()
            val menu = screen.container
            assertTrue(translations.get() > 0)
            val opened = translations.get()
            type("stone")
            val initial = menu.entries
            repeat(12) { tick() }
            assertSame(menu.entries, initial)
            menu.creative.onTags()
            tick()
            assertEquals(translations.get(), opened)
            session.language = language
            val reload = translations.get() - opened
            assertTrue(reload > 0)
            tick()
            assertNotSame(menu.entries, initial)
            gui.onScreenChange()
            val refreshed = menu.entries
            repeat(12) { tick() }
            assertSame(menu.entries, refreshed)
            assertFalse(menu.entries.isEmpty())
        }
    }

    fun `narration wiring of edit boxes buttons checkboxes waiting and social tabs`() {
        val session = CreativeTestUtil.session()
        session.withGui {
            fun narrate(trigger: NarrationTriggers = NarrationTriggers.SYSTEM, block: (NarrationOutput) -> Unit): String {
                val collector = NarrationCollector()
                collector.update(trigger, { key, data -> session.language.forceTranslate(minecraft(key), *data).plain }, block)
                return collector.collect(true)
            }
            val edit = EditTextInput(this, "oak", 32, TextRenderProperties(), narration = "gui.recipebook.search_box")
            assertEquals(narrate { edit.narrate(it, false) }, session.language.forceTranslate(minecraft("gui.narrate.editBox"), session.language.forceTranslate(minecraft("gui.recipebook.search_box")).plain, "oak").plain)
            val page = PageButtonElement(this, true, false) {}
            assertEquals(narrate { page.narrate(it, false) }, session.language.forceTranslate(minecraft("gui.narrate.button"), session.language.forceTranslate(minecraft("book.page_button.next"))).plain + ". " + session.language.forceTranslate(minecraft("narration.button.usage.hovered")).plain)
            val box = TipTextBox(this, "a", 32, 100, { TextComponent("D") }) {}.apply { narrationName = { "Seed" } }
            assertEquals(narrate { box.narrate(it, false) }, session.language.forceTranslate(minecraft("gui.narrate.editBox"), "Seed", "a").plain + ". D")
            val button = DialogButtonElement(this, "OK", 100, TextComponent("D")) {}
            assertEquals(narrate { button.narrate(it, false) }, session.language.forceTranslate(minecraft("gui.narrate.button"), "OK").plain + ". D. " + session.language.forceTranslate(minecraft("narration.button.usage.hovered")).plain)
            val one = SwitchElement(this, "L", parent = null, tooltip = TextComponent("T")) {}
            assertFalse(narrate { one.narrate(it, false) }.contains(". T"))
            val three = SwitchElement(this, "L\nL\nL", parent = null, tooltip = TextComponent("T")) {}
            assertTrue(narrate { three.narrate(it, false) }.contains(". T"))
            val waiting = WaitingScreen(this)
            assertTrue(waiting is NarratableScreen)
            assertEquals(waiting.narrationTitle, session.language.forceTranslate(minecraft("gui.waitingForResponse.title")).plain)
            repeat(101) { waiting.tick() }
            assertEquals(waiting.narratables().size, 1)
            val social = SocialInteractionsScreen(this)
            val entries = social.narratables()
            assertTrue(entries.none { it.element is SocialInteractionsScreen.TabButton })
            assertTrue(narrate { entries.first().narrate(it) }.isNotEmpty())
        }
    }

    fun `recipe book panel narrates category tabs and recipe grid`() {
        val session = CreativeTestUtil.session()
        session.player.recipeBook.setOpen(RecipeBookTypes.CRAFTING, true)
        session.player.recipeBook.add(listOf(Pair(RecipeBookTestUtil.entry(1), 0)), false)
        session.withGui {
            val screen = CraftingScreen(this, CraftingMenu(session, ContainerTestUtil.menuType("crafting"), null, 1))
            screen.onOpen()
            fun narrate(text: (NarrationOutput) -> Unit): String {
                val collector = NarrationCollector()
                collector.update(NarrationTriggers.SYSTEM, { key, data -> session.language.forceTranslate(minecraft(key), *data).plain }, text)
                return collector.collect(true)
            }
            val texts = screen.narratables().map { narrate(it.narrate) }.filter { it.isNotEmpty() }
            assertTrue(texts.any { it.contains(session.language.forceTranslate(minecraft("gui.narrate.tab"), "").plain) })
            val grid = screen.tabOrder.available()[3].first
            screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
            screen.tabOrder.focus(grid)
            assertTrue(screen.narratables().filter { it.focused }.any { narrate(it.narrate).contains(session.language.forceTranslate(minecraft("narration.recipe"), "").plain) })
        }
    }
}
