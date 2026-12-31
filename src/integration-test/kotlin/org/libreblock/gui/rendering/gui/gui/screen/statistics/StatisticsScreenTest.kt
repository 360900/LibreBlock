/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui.screen.statistics

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.SoundCategories
import org.libreblock.data.container.creative.withGui
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.statistics.StatisticsCounter
import org.libreblock.data.registries.statistics.StatisticsLists
import org.libreblock.data.world.audio.AbstractAudioPlayer
import org.libreblock.gui.narrator.NarrationElements
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.NarrationTriggers
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.popper.PopperManager
import org.libreblock.gui.rendering.gui.gui.popper.item.ItemInfoPopper
import org.libreblock.gui.rendering.gui.gui.popper.text.TextPopper
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSprites
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.mesh.GuiAnimation
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.gui.widgets.ScrollingLabel
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.gui.test.ScreenSpriteTestUtil
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.input.key.manager.InputManager
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.textures.TextureTestUtil
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["gui"])
class StatisticsScreenTest {
    private val width = 1920

    private class Recorder(override val trigger: NarrationTriggers) : NarrationOutput {
        val parts = mutableListOf<String>()
        override fun tr(key: String, vararg data: Any?) = if (data.isEmpty()) key else "$key(${data.joinToString()})"
        override fun add(type: NarrationElements, vararg text: String) {
            parts += "$type ${text.joinToString()}"
        }

        override fun nest() = this
    }

    private class RecordingAudio : AbstractAudioPlayer {
        val played = mutableListOf<Pair<ResourceLocation, Float>>()

        override fun play(sound: ResourceLocation, position: Vec3d?, volume: Float, pitch: Float, category: SoundCategories, seed: Long?) {
            played += sound to volume
        }

        override fun stopAll() = Unit
        override fun stop(sound: ResourceLocation) = Unit
    }

    private fun create(): Pair<GUIRenderer, StatisticsScreen> {
        val renderer = GuiRenderTestUtil.create(Vec2f(width.toFloat(), 1080.0f))
        val session = SessionTestUtil.createSession()
        session.player.statistics = StatisticsCounter().apply {
            this[StatisticsLists.ITEM_COLUMNS[0], session.registries.item[minecraft("stone")]!!] = 1
            this[StatisticsLists.KILLED, session.registries.entityType[minecraft("zombie")]!!] = 1
        }
        renderer.context.session = session
        return Pair(renderer, StatisticsScreen(renderer))
    }

    private fun StatisticsScreen.receive() {
        StatisticsScreen::class.java.getDeclaredField("received").apply { isAccessible = true }.setBoolean(this, true)
        StatisticsScreen::class.java.getDeclaredMethod("load").apply { isAccessible = true }.invoke(this)
    }

    private fun StatisticsScreen.highlighted(index: Int) = StatisticsScreen::class.java.getDeclaredMethod("highlighted", Int::class.javaPrimitiveType).apply { isAccessible = true }.invoke(this, index) as Boolean

    private fun StatisticsScreen.click(x: Int, y: Int) = onMouseAction(Vec2f(x.toFloat(), y.toFloat()), MouseButtons.LEFT, MouseActions.PRESS, 1)

    private fun StatisticsScreen.clickTab(index: Int) = click(StatisticsLists.tabBarX(width) + index * StatisticsLists.tabWidth(width) + 5, 10)

    /** The first row of the current list (top 24, row padding 2); the mobs tab is used as its rows are selectable. */
    private fun StatisticsScreen.clickRow() = click(StatisticsLists.rowLeft(width) + 10, 30)

    private fun session() = SessionTestUtil.createSession().apply {
        player.statistics = StatisticsCounter().apply {
            this[StatisticsLists.ITEM_COLUMNS[0], registries.item[minecraft("stone")]!!] = 1
            this[StatisticsLists.KILLED, registries.entityType[minecraft("zombie")]!!] = 1
        }
    }

    /** The focused Done button draws the highlighted sprite. */
    fun `focused done button draws the highlighted sprite`() {
        val session = session()
        val renderer = GuiRenderTestUtil.create(session, Vec2f(width.toFloat(), 1080.0f))
        ScreenSpriteTestUtil.loadButton(session, renderer)
        val screen = StatisticsScreen(renderer)
        screen.receive()
        renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        assertTrue(screen.narratables().last().focused)
        val recording = RecordingGuiConsumer()
        screen.forceRender(Vec2f.EMPTY, recording, null)
        assertEquals(ScreenSpriteTestUtil.button(renderer, recording), "hovered")
    }

    /** Tab and sort clicks play at the widget volume 0.25. */
    fun `tab and sort clicks play at the widget volume`() {
        val session = session()
        val audio = RecordingAudio()
        session.world.audio = audio
        val renderer = GuiRenderTestUtil.create(session, Vec2f(width.toFloat(), 1080.0f))
        val screen = StatisticsScreen(renderer)
        screen.receive()
        screen.clickTab(1)
        screen.click(StatisticsLists.rowLeft(width) + 2 + StatisticsLists.columnX(0) - 18 + 5, 34)
        assertEquals(audio.played.map { it.first }, List(2) { minecraft("ui.button.click") })
        assertTrue(audio.played.all { it.second == 0.25f }, audio.played.toString())
    }

    private fun StatisticsScreen.focus() = narratables().let { Pair(it[0].focused, it[1].focused) }

    /** Tab labels are scrolling labels from x + 1 to x + w − 1, their text top 8 when selected and 10 otherwise; a label wider than its tab is clipped to it */
    fun `tab labels follow the scrolling label rule`() {
        val (renderer, screen) = create()
        screen.receive()
        val names = listOf(TextComponent("i"), TextComponent("ii"), TextComponent("W".repeat(60)).color(ChatColors.RED))
        StatisticsScreen::class.java.getDeclaredField("tabNames").apply { isAccessible = true }.set(screen, names)
        val chars = RecordingGuiConsumer().also { screen.forceRender(Vec2f.EMPTY, it, null) }.chars.filter { it.start.y < 22.0f }
        val x = StatisticsLists.tabBarX(width)
        val w = StatisticsLists.tabWidth(width)
        fun label(index: Int) = chars.filter { it.start.x >= x + index * w && it.start.x < x + (index + 1) * w && it.tint == RGBAColor(0xFF, 0xFF, 0xFF) }
        assertEquals(label(0).minOf { it.start.x }, ScrollingLabel.textLeft(x + 1, x + w - 1, x + w / 2, HudCanvas.width(renderer, names[0]), 0L).toFloat())
        assertEquals(label(0).minOf { it.start.y } + 2, label(1).minOf { it.start.y })
        val long = chars.filter { it.tint == ChatColors.RED }
        assertTrue(long.isNotEmpty() && long.all { it.start.x >= x + 2 * w + 1 && it.end.x <= x + 3 * w - 1 }, long.toString())
    }

    /** A label wider than its tab keeps the cached screen redrawing every frame; laid out on one unbounded line it scrolls from its first glyph at the left bound to its final glyph at the right bound */
    fun `a long tab label scrolls to its final glyphs`() {
        val (renderer, screen) = create()
        screen.receive()
        val long = TextComponent("W".repeat(60) + "i").color(ChatColors.RED)
        StatisticsScreen::class.java.getDeclaredField("tabNames").apply { isAccessible = true }.set(screen, listOf(TextComponent("i"), TextComponent("ii"), long))
        val w = StatisticsLists.tabWidth(width)
        val left = StatisticsLists.tabBarX(width) + 2 * w + 1
        val right = left + w - 2
        fun red() = RecordingGuiConsumer().also { screen.forceRender(Vec2f.EMPTY, it, null) }.chars.filter { it.tint == ChatColors.RED }
        val i = RecordingGuiConsumer().also { TextElement(renderer, TextComponent("i"), background = null).render(Vec2f.EMPTY, it, null) }.chars.first()
        val previous = ScrollingLabel.clock
        try {
            ScrollingLabel.clock = { 0L }
            // what a cached draw records as the cache's animated flag, which redraws it every frame
            val outer = GuiAnimation.enter()
            screen.forceRender(Vec2f.EMPTY, RecordingGuiConsumer(), null)
            assertTrue(GuiAnimation.leave(outer))
            val end = red()
            assertEquals(end.map { it.start.y }.distinct().size, 1, end.toString())
            val last = end.maxBy { it.end.x }
            assertEquals(last.end.x - last.start.x, i.end.x - i.start.x)
            assertTrue(last.end.x <= right && last.end.x >= right - 1, end.toString())

            val overflow = HudCanvas.width(renderer, long) - (right - left)
            ScrollingLabel.clock = { (ScrollingLabel.period(overflow) * 500).toLong() }
            assertEquals(red().minOf { it.start.x }, left.toFloat())
        } finally {
            ScrollingLabel.clock = previous
        }
    }

    /** The menu background is drawn once: the lists draw no background of their own. */
    fun `list area gets the menu background once`() {
        val session = SessionTestUtil.createSession()
        val renderer = GuiRenderTestUtil.create(session, Vec2f(width.toFloat(), 1080.0f))
        session.assets += MemoryAssetsManager().apply { push(minecraft("${ScreenSprites.IN_WORLD_MENU_BACKGROUND}.png"), TextureTestUtil.png(1, 1, 0)) }
        ScreenSpriteTestUtil.load(session, renderer)
        val recording = RecordingGuiConsumer()
        StatisticsScreen(renderer).forceRender(Vec2f.EMPTY, recording, null)
        val drawn = ScreenSpriteTestUtil.drawn(renderer, recording, ScreenSprites.IN_WORLD_MENU_BACKGROUND).map { it.second }
        assertEquals(drawn.count { it.start.x <= 5.0f && it.end.x > 5.0f && it.start.y <= 500.0f && it.end.y > 500.0f }, 1)
    }

    /** The header fills the top 24 px and the menu background starts below it. */
    fun `menu background starts below the tab header`() {
        val session = SessionTestUtil.createSession()
        val renderer = GuiRenderTestUtil.create(session, Vec2f(width.toFloat(), 1080.0f))
        session.assets += MemoryAssetsManager().apply {
            push(minecraft("${ScreenSprites.IN_WORLD_MENU_BACKGROUND}.png"), TextureTestUtil.png(32, 32, 0))
            push(minecraft("${ScreenSprites.TAB_HEADER_BACKGROUND}.png"), TextureTestUtil.png(16, 16, 0))
        }
        ScreenSpriteTestUtil.load(session, renderer)
        val recording = RecordingGuiConsumer()
        StatisticsScreen(renderer).forceRender(Vec2f.EMPTY, recording, null)
        val menu = ScreenSpriteTestUtil.drawn(renderer, recording, ScreenSprites.IN_WORLD_MENU_BACKGROUND).map { it.second }
        assertTrue(menu.isNotEmpty())
        assertTrue(menu.all { it.start.y >= 24.0f }, "menu top: ${menu.minOfOrNull { it.start.y }}, count: ${menu.size}")
        assertEquals(menu.minOf { it.start.y }, 24.0f)
        val header = ScreenSpriteTestUtil.drawn(renderer, recording, ScreenSprites.TAB_HEADER_BACKGROUND).map { it.second }
        assertTrue(header.isNotEmpty())
        assertTrue(header.all { it.start.y >= 0.0f && it.end.y <= 24.0f }, "header: ${header.minOfOrNull { it.start.y }}..${header.maxOfOrNull { it.end.y }}")
        assertEquals(header.minOf { it.start.y }, 0.0f)
        assertEquals(header.maxOf { it.end.y }, 24.0f)
    }

    /** The statistics arriving replace the loading tabs and focus the tab bar. */
    fun `loaded statistics focus the tab bar`() {
        val (_, screen) = create()
        assertFalse(screen.narratables().first().focused)
        screen.receive()
        assertTrue(screen.narratables().first().focused)
    }

    fun `loading tabs show no tooltip`() {
        val (_, screen) = create()
        val x = StatisticsLists.tabBarX(width) + StatisticsLists.tabWidth(width) + 5.0f
        screen.onMouseMove(Vec2f(x, 10.0f), Vec2f(x, 10.0f))
        assertEquals(screen.field("tooltip"), null)
    }

    /** An empty tab explains itself under the pointer, but not while the keyboard is in use. */
    fun `an empty tab shows its tooltip only in mouse mode`() {
        val renderer = GuiRenderTestUtil.create(SessionTestUtil.createSession().apply { player.statistics = StatisticsCounter() }, Vec2f(width.toFloat(), 1080.0f))
        val screen = StatisticsScreen(renderer)
        screen.receive()
        val hover = StatisticsScreen::class.java.getDeclaredMethod("hoverTooltip").apply { isAccessible = true }
        val tab = Vec2f(StatisticsLists.tabBarX(width) + StatisticsLists.tabWidth(width) + 5.0f, 10.0f)
        StatisticsScreen::class.java.getDeclaredField("mouse").apply { isAccessible = true }.set(screen, tab._0)
        renderer.widgetInput.setType(InputType.MOUSE)
        assertNotNull(hover.invoke(screen))
        renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        assertNull(hover.invoke(screen))
    }

    /** Only one of the tab bar and the list holds focus: a row click moves it to the list, a tab click back to the bar. */
    fun `clicks move focus between the tab bar and the list`() {
        val (_, screen) = create()
        screen.receive()
        screen.clickTab(2)
        assertEquals(screen.focus(), Pair(true, false))
        screen.clickRow()
        assertEquals(screen.focus(), Pair(false, true))
        screen.clickTab(2)
        assertEquals(screen.focus(), Pair(true, false))
        screen.clickRow()
        screen.clickTab(1)
        assertEquals(screen.focus(), Pair(true, false))
        screen.clickTab(2)
        assertEquals(screen.focus(), Pair(true, false))
    }

    /** In keyboard mode the selected tab of the focused bar is highlighted; without a hovered tab nothing is in mouse mode. */
    fun `selected tab is highlighted while the bar has keyboard focus`() {
        val (renderer, screen) = create()
        screen.receive()
        renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        assertEquals((0 until 3).map { screen.highlighted(it) }, listOf(true, false, false))
        screen.clickTab(2)
        assertEquals((0 until 3).map { screen.highlighted(it) }, listOf(false, false, true))
        screen.clickRow()
        assertEquals((0 until 3).map { screen.highlighted(it) }, listOf(false, false, false))
        screen.clickTab(2)
        assertEquals((0 until 3).map { screen.highlighted(it) }, listOf(false, false, true))
        renderer.widgetInput.setType(InputType.MOUSE)
        assertEquals((0 until 3).map { screen.highlighted(it) }, listOf(false, false, false))
    }

    /** Control with Tab moves to the next active tab, with Shift back, wrapping; Control with a digit picks that tab, clamped to the last. */
    fun `control tab and control digits select tabs`() {
        val (renderer, screen) = create()
        screen.receive()
        val input = InputManager::class.java.allocate()
        val pressed = KeyCodes.set().apply { add(KeyCodes.KEY_LEFT_CONTROL) }
        InputManager::class.java.getDeclaredField("pressed").apply { isAccessible = true }.set(input, pressed)
        renderer.context::input.forceSet(input)
        val tab = StatisticsScreen::class.java.getDeclaredField("tab").apply { isAccessible = true }
        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        assertEquals(tab.getInt(screen), 1)
        screen.onKey(KeyCodes.KEY_9, KeyChangeTypes.PRESS)
        assertEquals(tab.getInt(screen), 2)
        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        assertEquals(tab.getInt(screen), 0)
        pressed.add(KeyCodes.KEY_LEFT_SHIFT)
        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        assertEquals(tab.getInt(screen), 2)
        screen.onKey(KeyCodes.KEY_KP_2, KeyChangeTypes.PRESS)
        assertEquals(tab.getInt(screen), 1)
    }

    /** Tab traversal reaches the tab bar and Done, arrows select tabs, and Enter is handled by the focused tab bar. */
    fun `keyboard traversal selects tabs and moves focus`() {
        val (renderer, screen) = create()
        renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        val input = InputManager::class.java.allocate()
        InputManager::class.java.getDeclaredField("pressed").apply { isAccessible = true }.set(input, KeyCodes.set())
        renderer.context::input.forceSet(input)
        screen.receive()
        val tab = StatisticsScreen::class.java.getDeclaredField("tab").apply { isAccessible = true }
        screen.onKey(KeyCodes.KEY_RIGHT, KeyChangeTypes.PRESS)
        assertEquals(1, tab.getInt(screen))
        screen.onKey(KeyCodes.KEY_LEFT, KeyChangeTypes.PRESS)
        assertEquals(0, tab.getInt(screen))
        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        assertFalse(screen.narratables()[0].focused)
        assertTrue(screen.narratables()[1].focused)
        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        assertTrue(screen.narratables().last().focused)
        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        assertTrue(screen.narratables()[0].focused)
        screen.onKey(KeyCodes.KEY_LEFT, KeyChangeTypes.PRESS)
        assertEquals(tab.getInt(screen), 0)
        screen.clickTab(2)
        screen.onKey(KeyCodes.KEY_RIGHT, KeyChangeTypes.PRESS)
        assertEquals(tab.getInt(screen), 2)
        screen.clickTab(0)
        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        screen.onKey(KeyCodes.KEY_UP, KeyChangeTypes.PRESS)
        assertTrue(screen.narratables()[0].focused)
        assertTrue(screen.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS))
        assertEquals(0, tab.getInt(screen))
    }

    /** The item list header narrates the column button under the mouse, never while the keyboard drives the screen. */
    fun `item header narrates the hovered column only under mouse input`() {
        val (renderer, screen) = create()
        screen.receive()
        screen.clickTab(1)
        val column = Vec2f((StatisticsLists.rowLeft(width) + 2 + StatisticsLists.columnX(1) - 18 + 5).toFloat(), 34.0f)
        StatisticsScreen::class.java.getDeclaredField("mouse").apply { isAccessible = true }.set(screen, column._0)

        renderer.widgetInput.setType(InputType.MOUSE)
        val mouse = Recorder(NarrationTriggers.MOUSE).also { screen.narratables()[1].narrate(it) }.parts
        assertTrue(mouse.any { "stat_type.minecraft.broken" in it }, mouse.toString())
        assertTrue("USAGE narration.button.usage.hovered" in mouse, mouse.toString())

        renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        val keyboard = Recorder(NarrationTriggers.KEYBOARD).also { screen.narratables()[1].narrate(it) }.parts
        assertFalse(keyboard.any { "stat_type" in it }, keyboard.toString())
    }

    /** Every tab narrates its loading text until the statistics arrive. */
    fun `loading tabs narrate their loading text`() {
        val (renderer, screen) = create()
        val hint = "HINT multiplayer.downloadingStats"
        fun narrate(trigger: NarrationTriggers) = Recorder(trigger).also { screen.narratables()[0].narrate(it) }.parts
        assertTrue(hint in narrate(NarrationTriggers.KEYBOARD))

        renderer.widgetInput.setType(InputType.MOUSE)
        val tab = Vec2f((StatisticsLists.tabBarX(width) + StatisticsLists.tabWidth(width) + 5).toFloat(), 10.0f)
        StatisticsScreen::class.java.getDeclaredField("mouse").apply { isAccessible = true }.set(screen, tab._0)
        assertTrue(hint in narrate(NarrationTriggers.MOUSE))

        screen.receive()
        assertFalse(hint in narrate(NarrationTriggers.MOUSE))
        assertTrue("HINT " in narrate(NarrationTriggers.KEYBOARD))
    }

    /** The row's item narrates only over its slot, and gets its tooltip hint only once drawn there. */
    fun `item rows narrate their item only under the pointer`() {
        val renderer = GuiRenderTestUtil.create(session(), Vec2f(width.toFloat(), 1080.0f))
        val screen = StatisticsScreen(renderer)
        screen.receive()
        screen.clickTab(1)
        renderer.widgetInput.setType(InputType.MOUSE)
        val items = (screen.field("lists") as List<*>)[1]!!
        val shown = items.javaClass.getDeclaredField("shownTooltips").apply { isAccessible = true }.get(items) as Set<*>
        val pointer = StatisticsScreen::class.java.getDeclaredField("mouse").apply { isAccessible = true }
        fun narrateAt(x: Int): List<String> {
            pointer.set(screen, Vec2f((StatisticsLists.rowLeft(width) + x).toFloat(), 55.0f)._0)
            screen.forceRender(Vec2f.EMPTY, RecordingGuiConsumer(), null)
            return Recorder(NarrationTriggers.MOUSE).also { screen.narratables()[1].narrate(it) }.parts
        }

        assertEquals(narrateAt(100), listOf("POSITION narrator.position.list(2, 2)"))
        assertTrue(shown.isEmpty(), "the item widget was not hovered")
        val slot = narrateAt(10)
        assertTrue(slot.any { it.startsWith("TITLE narration.item(") }, slot.toString())
        assertEquals(shown.size, 1)
    }

    private fun StatisticsScreen.field(name: String) = StatisticsScreen::class.java.getDeclaredField(name).apply { isAccessible = true }.get(this)

    private fun Any.call(name: String) = javaClass.getDeclaredMethod(name).apply { isAccessible = true }.invoke(this)

    private fun StatisticsScreen.narrateList() = Recorder(NarrationTriggers.KEYBOARD).also { narratables()[1].narrate(it) }.parts

    /** Arrows walk the item header buttons and rows: the focused button is highlighted, narrated and sorts on Enter, a focused row shows its item tooltip. */
    fun `item header buttons and rows take keyboard focus`() {
        val session = create().first.context.session!!
        session.withGui {
            val screen = StatisticsScreen(this)
            widgetInput.setType(InputType.KEYBOARD_ARROW)
            screen.receive()
            screen.onKey(KeyCodes.KEY_RIGHT, KeyChangeTypes.PRESS)
            val items = (screen.field("lists") as List<*>)[1]!!
            screen.onKey(KeyCodes.KEY_DOWN, KeyChangeTypes.PRESS)
            assertEquals(screen.focus(), Pair(false, true))
            assertEquals(items.call("getFocusedColumn"), 0)
            assertTrue(screen.narrateList().any { "stat_type.minecraft.mined" in it })
            assertTrue("USAGE narration.button.usage.focused" in screen.narrateList())
            assertTrue(screen.field("tooltip") is TextPopper)
            screen.onKey(KeyCodes.KEY_LEFT, KeyChangeTypes.PRESS)
            screen.onKey(KeyCodes.KEY_RIGHT, KeyChangeTypes.PRESS)
            assertEquals(items.call("getFocusedColumn"), 1)
            assertTrue(screen.narrateList().any { "stat_type.minecraft.broken" in it })

            val mouse = StatisticsScreen::class.java.getDeclaredField("mouse").apply { isAccessible = true }
            mouse.set(screen, Vec2f((StatisticsLists.rowLeft(scaledSize.x.toInt()) + 2 + StatisticsLists.columnX(2) - 18 + 5).toFloat(), 34.0f)._0)
            widgetInput.setType(InputType.MOUSE)
            val keyboardPass = screen.narrateList()
            assertTrue(keyboardPass.any { "stat_type.minecraft.broken" in it } && keyboardPass.none { "stat_type.minecraft.crafted" in it }, "a keyboard pass narrates the focused column: $keyboardPass")
            val mousePass = Recorder(NarrationTriggers.MOUSE).also { screen.narratables()[1].narrate(it) }.parts
            assertTrue(mousePass.any { "stat_type.minecraft.crafted" in it } && "USAGE narration.button.usage.hovered" in mousePass, "a mouse pass narrates the column under the pointer: $mousePass")
            mouse.set(screen, null)
            widgetInput.setType(InputType.KEYBOARD_ARROW)
            assertTrue(screen.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS))
            val sort = items.javaClass.getDeclaredField("sort").apply { isAccessible = true }.get(items) as StatisticsLists.Sort
            assertEquals(Pair(sort.column, sort.direction), Pair(1, -1))
            screen.onKey(KeyCodes.KEY_DOWN, KeyChangeTypes.PRESS)
            assertEquals(items.call("getFocusedColumn"), null)
            assertEquals((screen.field("tooltip") as ItemInfoPopper).stack.item.identifier, minecraft("stone"))
            screen.onKey(KeyCodes.KEY_UP, KeyChangeTypes.PRESS)
            assertEquals(items.call("getFocusedColumn"), 0)
            screen.onKey(KeyCodes.KEY_DOWN, KeyChangeTypes.PRESS)
            screen.onKey(KeyCodes.KEY_DOWN, KeyChangeTypes.PRESS)
            assertTrue(screen.narratables().last().focused)
            assertEquals(screen.field("tooltip"), null)
        }
    }

    private val Any.selected get() = javaClass.superclass.getDeclaredField("selected").apply { isAccessible = true }.getInt(this)
    private val Any.scroll get() = javaClass.superclass.getDeclaredField("scroll").apply { isAccessible = true }.getDouble(this)

    /** The mobs tab of a 427 × 240 screen with eight rows, its list 183 high. */
    private fun mobs(test: GUIRenderer.(StatisticsScreen, Any) -> Unit) {
        val session = session()
        for (name in listOf("zombie", "skeleton", "creeper", "spider", "cow", "pig", "sheep", "chicken")) session.player.statistics!![StatisticsLists.KILLED, session.registries.entityType[minecraft(name)]!!] = 1
        session.withGui {
            val screen = StatisticsScreen(this)
            screen.receive()
            screen.click(StatisticsLists.tabBarX(427) + 2 * StatisticsLists.tabWidth(427) + 5, 10)
            test(screen, (screen.field("lists") as List<*>)[2]!!)
        }
    }

    /** Selectable lists pick a row when focused and move the selection with Up and Down; past the ends and on Left or Right they drop it and focus moves on. */
    fun `rows of selectable lists take keyboard focus`() = mobs { screen, list ->
        fun press(key: KeyCodes) = screen.onKey(key, KeyChangeTypes.PRESS)
        widgetInput.setType(InputType.KEYBOARD_ARROW)
        press(KeyCodes.KEY_DOWN)
        assertEquals(list.selected, 0)
        repeat(7) { press(KeyCodes.KEY_DOWN) }
        assertEquals(list.selected, 7)
        assertEquals(list.scroll, 8 * 36 + 4 - 183.0)
        press(KeyCodes.KEY_DOWN)
        assertEquals(list.selected, -1)
        assertTrue(screen.narratables().last().focused)
        press(KeyCodes.KEY_UP)
        assertEquals(list.selected, 7)
        press(KeyCodes.KEY_LEFT)
        assertEquals(list.selected, -1)
        assertTrue(screen.narratables().none { it.focused })
        press(KeyCodes.KEY_TAB)
        press(KeyCodes.KEY_TAB)
        assertEquals(list.selected, 0)
        press(KeyCodes.KEY_UP)
        assertEquals(list.selected, -1)
        assertEquals(screen.focus(), Pair(true, false))
    }

    fun `clicking a cut off row scrolls it into view`() = mobs { screen, list ->
        val x = StatisticsLists.rowLeft(427) + 10
        screen.click(x, 100)
        assertEquals(Pair(list.selected, list.scroll), Pair(2, 0.0))
        screen.click(x, 206)
        assertEquals(Pair(list.selected, list.scroll), Pair(5, 37.0))
    }

    /** A taller GUI clamps the scroll to the new maximum and keeps the selection; shrinking back does not restore the old scroll. */
    fun `resizing clamps the scroll and keeps the selection`() = mobs { screen, list ->
        widgetInput.setType(InputType.KEYBOARD_ARROW)
        repeat(8) { screen.onKey(KeyCodes.KEY_DOWN, KeyChangeTypes.PRESS) }
        assertEquals(list.selected, 7)
        assertEquals(list.scroll, 8 * 36 + 4 - 183.0)
        scaledSize = Vec2f(427.0f, 300.0f)
        screen.onGuiResize()
        assertEquals(list.scroll, 8 * 36 + 4 - (300 - 24 - 33).toDouble())
        assertEquals(list.selected, 7)
        scaledSize = Vec2f(427.0f, 240.0f)
        screen.onGuiResize()
        assertEquals(list.scroll, 49.0)
        assertEquals(list.selected, 7)
        scaledSize = Vec2f(427.0f, 400.0f)
        screen.onGuiResize()
        assertEquals(list.scroll, 0.0)
        assertEquals(list.selected, 7)
    }

    /** Rows and header buttons under the pointer are highlighted only in mouse mode. */
    fun `a resting pointer highlights nothing under keyboard input`() = mobs { screen, _ ->
        ScreenSpriteTestUtil.load(context.session!!, this, "container/slot", "statistics/header")
        val mouse = StatisticsScreen::class.java.getDeclaredField("mouse").apply { isAccessible = true }
        fun draw() = RecordingGuiConsumer().also { screen.forceRender(Vec2f.EMPTY, it, null) }
        fun outlines() = draw().quads.count { it.start.x == StatisticsLists.rowLeft(427).toFloat() && it.end.x == StatisticsLists.rowLeft(427) + 280.0f && it.start.y == 26.0f }
        mouse.set(screen, Vec2f(StatisticsLists.rowLeft(427) + 10.0f, 30.0f)._0)
        widgetInput.setType(InputType.MOUSE)
        assertEquals(outlines(), 1)
        widgetInput.setType(InputType.KEYBOARD_TAB)
        assertEquals(outlines(), 0)

        fun slots() = ScreenSpriteTestUtil.drawn(this, draw(), "container/slot").count { it.second.start.y == 29.0f }
        screen.onKey(KeyCodes.KEY_LEFT, KeyChangeTypes.PRESS)
        mouse.set(screen, Vec2f(StatisticsLists.rowLeft(427) + 2.0f + StatisticsLists.columnX(2) - 13, 34.0f)._0)
        assertEquals(slots(), 0)
        widgetInput.setType(InputType.MOUSE)
        assertEquals(slots(), 1)
    }

    /** Mined blocks add their own item: none for blocks without one, and seeds take the mined count of the stem that is their item's block. */
    fun `items tab maps mined blocks through their own item`() {
        val (renderer, screen) = create()
        val session = renderer.context.session!!
        val block = { name: String -> session.registries.block[minecraft(name)]!! }
        session.player.statistics!!.apply {
            for (name in listOf("kelp_plant", "potted_dandelion", "candle_cake", "wall_torch")) this[StatisticsLists.MINED, block(name)] = 1
            this[StatisticsLists.MINED, block("attached_pumpkin_stem")] = 5
            this[StatisticsLists.MINED, block("pumpkin_stem")] = 2
        }
        screen.receive()
        val items = (screen.field("lists") as List<*>)[1]!!
        val rows = items.javaClass.getDeclaredField("rows").apply { isAccessible = true }.get(items) as List<*>
        assertEquals(rows.map { (it as Item).identifier }.toSet(), setOf(minecraft("stone"), minecraft("torch"), minecraft("pumpkin_seeds")))
        val itemBlocks = StatisticsScreen::class.java.getDeclaredMethod("getItemBlocks").apply { isAccessible = true }.invoke(screen) as Map<*, *>
        assertEquals((itemBlocks[session.registries.item[minecraft("pumpkin_seeds")]] as Block?)?.identifier, minecraft("pumpkin_stem"))
    }

    fun `an empty statistics tab shows the not allowed cursor`() {
        val renderer = GuiRenderTestUtil.create(SessionTestUtil.createSession().apply { player.statistics = StatisticsCounter() }, Vec2f(width.toFloat(), 1080.0f))
        renderer::popper.forceSet(PopperManager(renderer))
        renderer::currentMousePosition.forceSet(DataObserver(Vec2f.EMPTY))
        val tab = Vec2f(StatisticsLists.tabBarX(width) + StatisticsLists.tabWidth(width) + 5, 10)
        StatisticsScreen(renderer).apply { receive() }.onMouseMove(tab, tab)
        renderer.updateCursor()
        assertEquals(renderer.context.window.cursorShape, CursorShapes.NOT_ALLOWED)
    }

    /** The next tab's list had no focused row, so its first row was taken as focused without being shown so. */
    fun `selecting a tab from the list drops the list focus`() {
        val (renderer, screen) = create()
        screen.receive()
        renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        val input = InputManager::class.java.allocate()
        InputManager::class.java.getDeclaredField("pressed").apply { isAccessible = true }.set(input, KeyCodes.set().apply { add(KeyCodes.KEY_LEFT_CONTROL) })
        renderer.context::input.forceSet(input)
        screen.clickTab(2)
        screen.clickRow()
        assertEquals(screen.focus(), Pair(false, true))
        screen.onKey(KeyCodes.KEY_1, KeyChangeTypes.PRESS)
        assertEquals(screen.focus(), Pair(false, false))
    }

    /** Opening the loading screen in keyboard mode runs the initial forward tab navigation to the tab bar. */
    fun `opening in keyboard mode focuses the loading tab bar`() {
        val (renderer, screen) = create()
        renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        screen.onOpen()
        assertTrue(screen.narratables().first().focused)
        assertFalse(screen.narratables().last().focused)
    }

    fun `opening in mouse mode focuses nothing while loading`() {
        val (renderer, screen) = create()
        renderer.widgetInput.setType(InputType.MOUSE)
        screen.onOpen()
        assertFalse(screen.narratables().first().focused)
        assertFalse(screen.narratables().last().focused)
    }

    fun `rebuilding in keyboard mode focuses the tab bar`() {
        val (renderer, screen) = create()
        renderer.widgetInput.setType(InputType.MOUSE)
        screen.onOpen()
        renderer.widgetInput.setType(InputType.KEYBOARD_ARROW)
        screen.onGuiResize()
        assertTrue(screen.narratables().first().focused)
    }

    fun `rebuilding in mouse mode drops the focus`() {
        val (renderer, screen) = create()
        renderer.widgetInput.setType(InputType.KEYBOARD_TAB)
        screen.onOpen()
        renderer.widgetInput.setType(InputType.MOUSE)
        screen.onGuiResize()
        assertFalse(screen.narratables().first().focused)
        assertFalse(screen.narratables().last().focused)
    }
}
