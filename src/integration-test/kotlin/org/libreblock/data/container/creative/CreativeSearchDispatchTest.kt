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
import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.options.OptionKeys
import org.libreblock.data.container.creative.CreativeTestUtil.id
import org.libreblock.data.language.lang.GameLanguage
import org.libreblock.data.language.manager.Language
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.KeybindContents
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.events.input.CharInputEvent
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.types.dummy.DummyFontType
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerGUIManager
import org.libreblock.gui.rendering.gui.gui.screen.container.CreativeScreen
import org.libreblock.gui.rendering.input.key.KeyDisplayNames
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.common.TagsS2CP
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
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
    private fun PlaySession.withGui(test: GUIRenderer.() -> Unit) {
        val previous = CreativeInventory.selected
        val keyboard = ContainerGUIManager.lastInputKeyboard
        val context = Rendering(RenderEnvironment.from(this)).context
        context.session = this
        context.window.size = Vec2i(427, 240)
        context.textures.loadDefaultTextures()
        context.font = FontManager(DummyFontType)
        context.input.init()
        val renderer = GUIRenderer(context)
        try {
            CreativeInventory.selected = CreativeTabs.SEARCH
            renderer.test()
        } finally {
            renderer.unload()
            context.system.destroy()
            context.window.destroy()
            CreativeInventory.selected = previous
            ContainerGUIManager.lastInputKeyboard = keyboard
        }
    }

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
            val gate = SearchGate()
            session.language = SearchLanguage(Language(arrayOf(GameLanguage(mapOf(key to "Upland")), session.language))) { gate.pause() }
            gate.duringBuild { session.replaceBooks("Upland" to 1, "Shoal" to 108) }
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

    fun `detaching during a reload cannot borrow the next session's key name`() {
        val old = CreativeTestUtil.session()
        val next = CreativeTestUtil.session()
        val title = mapOf("text" to "Marshkey ", "extra" to listOf(mapOf("keybind" to "key.jump")))
        old.replaceBooks(title to 1)
        next.replaceBooks(title to 1)
        old.withGui {
            val previous = KeybindContents.resolver
            val window = context.window as DummyWindow
            val gate = SearchGate()
            val jump = OptionKeys.BINDINGS.getValue("key.jump")
            val bindings = old.profiles.controls.bindings
            val original = bindings[jump]
            val nextBindings = next.profiles.controls.bindings
            val nextOriginal = nextBindings[jump]
            val caller = Thread.currentThread()
            try {
                bindings[jump] = KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_J))
                window.layout = mapOf(KeyCodes.KEY_J to "v")
                KeybindContents.resolver = { name ->
                    assertSame(Thread.currentThread(), caller, "worker consulted the active renderer")
                    OptionKeys.BINDINGS[name]?.let { KeyDisplayNames.of(context, it) }
                }
                val first = open()
                type("Marshkey v")
                assertEquals(first.container[0]?.id, "enchanted_book")
                old.language = SearchLanguage { gate.pause() }
                gate.duringBuild {
                    gui.clear()
                    context.session = null
                    old.onDetached()
                    nextBindings[jump] = KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_K))
                    window.layout = mapOf(KeyCodes.KEY_K to "q")
                    context.environment = RenderEnvironment.from(next)
                    context.session = next
                }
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

    fun `opening and reloading each translate once in the background and idle ticks do no indexing`() {
        val session = CreativeTestUtil.session()
        val caller = Thread.currentThread()
        val foreground = AtomicInteger()
        val background = AtomicInteger()
        val language = SearchLanguage { if (Thread.currentThread() === caller) foreground.incrementAndGet() else background.incrementAndGet() }
        session.language = language
        session.withGui {
            val screen = open()
            val menu = screen.container
            type("stone")
            val opening = background.get()
            assertTrue(opening > 0)
            val initial = menu.entries
            repeat(12) { tick() }
            assertSame(menu.entries, initial)
            menu.creative.onTags()
            tick()
            assertSame(menu.entries, initial)
            assertEquals(background.get(), opening)
            val beforeReload = foreground.get()
            session.language = language
            assertEquals(foreground.get(), beforeReload)
            tick()
            assertNotSame(menu.entries, initial)
            gui.onScreenChange()
            val refreshed = menu.entries
            repeat(12) { tick() }
            assertSame(menu.entries, refreshed)
            val refresh = background.get() - opening
            println("Search: ${menu.contents[CreativeTabs.SEARCH].items.size} entries, translations opening=$opening reload=$refresh foreground=${foreground.get()}")
            assertEquals(refresh, opening)
            assertFalse(menu.entries.isEmpty())
        }
    }
}
