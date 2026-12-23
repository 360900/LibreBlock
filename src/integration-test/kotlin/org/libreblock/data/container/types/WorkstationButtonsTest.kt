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

package org.libreblock.data.container.types

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.profile.profiles.rendering.textures.TextureFiltering
import org.libreblock.data.Trade
import org.libreblock.data.container.Container
import org.libreblock.data.container.ContainerTestUtil
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.audio.AbstractAudioPlayer
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.container.BeaconScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerSprites
import org.libreblock.gui.rendering.gui.gui.screen.container.EnchantmentScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.LoomScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.MerchantScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.StonecutterScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.system.base.texture.loader.file.FileTextureLoader
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.textures.TextureTestUtil
import org.libreblock.gui.rendering.textures.TextureTestUtil.png
import org.libreblock.gui.rendering.textures.TextureTestUtil.upload
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasRegistry
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.s2c.play.recipes.RecipesS2CP
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.play.ItemSlotDisplay
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.annotations.Test
import java.lang.reflect.Proxy

/** The buttons of the beacon, enchanting, merchant, loom and stonecutter screens: click sound and highlight, and the texture of the enchanting book. */
@Test(groups = ["container"])
class WorkstationButtonsTest {
    /** The left edges, relative to the image, of the quads drawn with a highlighted sprite, and the top edges. */
    private class Sink : GuiVertexConsumer {
        val highlighted = linkedSetOf<Pair<Int, Int>>()
        val shapes = linkedSetOf<ShaderTexture>()

        private fun add(x: Float, y: Float, texture: ShaderTexture) {
            if ((texture as? Texture)?.sprite?.id?.path?.endsWith("_highlighted") == true) highlighted += Pair(x.toInt(), y.toInt())
        }

        override fun ensureSize(primitives: Int) = Unit
        override fun addQuad(startX: Float, startY: Float, endX: Float, endY: Float, texture: ShaderTexture, uvStartX: Float, uvStartY: Float, uvEndX: Float, uvEndY: Float, tint: RGBAColor, options: GUIVertexOptions?) = add(startX, startY, texture)
        override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?, glintUV: FloatArray?) {
            shapes += texture
        }
        override fun addQuad(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) = add(start.x, start.y, texture)
        override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) = Unit
        override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) = Unit
    }

    private fun PlaySession.stack(name: String, count: Int = 1) = ItemStack(registries.item[minecraft(name)]!!, count)

    private fun <T : Container> PlaySession.open(menu: T) = menu.also { player.items.containers[it.id] = it; player.items.opened = it }

    private fun PlaySession.clicks(): MutableList<List<Any?>> {
        val clicks = mutableListOf<List<Any?>>()
        world.audio = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(AbstractAudioPlayer::class.java)) { _, method, arguments -> if (method.name == "play2D") clicks += arguments.toList(); null } as AbstractAudioPlayer
        return clicks
    }

    private fun PlaySession.merchant() = open(MerchantMenu(this, ContainerTestUtil.menuType("merchant"), null, 6)).apply {
        update(List(2) { Trade(stack("emerald"), stack("bread"), null, true, 0, 12, 1, 0, 0.0f, 0) }, 1, 0, true, false)
    }

    private fun PlaySession.beacon() = open(BeaconMenu(this, ContainerTestUtil.menuType("beacon"), null, 8)).apply { data[0] = 1 }

    private fun ContainerScreen<*>.press(x: Int, y: Int, button: MouseButtons = MouseButtons.LEFT) {
        onMouseAction(Vec2f(left + x, top + y), button, MouseActions.PRESS, 1)
    }

    private fun ContainerScreen<*>.activate(target: Any) {
        guiRenderer.widgetInput.setType(InputType.KEYBOARD_SELECTION)
        tabOrder.focus(target)
        onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS)
    }

    private val click = listOf<Any?>(minecraft("ui.button.click"), 0.25f, 1.0f)

    fun `an active beacon button clicks, an inactive one is silent`() {
        val session = createSession()
        val clicks = session.clicks()
        val screen = BeaconScreen(GuiRenderTestUtil.create(session), session.beacon()).apply { onOpen() }
        val buttons = screen.state.buttons().associateBy { it.id }
        fun press(id: String, button: MouseButtons = MouseButtons.LEFT) = buttons[id]!!.let { screen.press(it.x + 5, it.y + 5, button) }

        press("resistance")
        press("confirm")
        press("speed", MouseButtons.RIGHT)
        assertEquals(clicks, emptyList<Any>())
        press("speed")
        assertEquals(screen.state.primary, minecraft("speed"))
        press("speed")
        assertEquals(clicks, listOf(click, click))
        assertEquals(screen.state.primary, minecraft("speed"))
        screen.activate("haste")
        assertEquals(screen.state.primary, minecraft("haste"))
        assertEquals(clicks.size, 3)
    }

    fun `a trade button clicks by mouse and by keyboard`() {
        val session = createSession()
        val clicks = session.clicks()
        val menu = session.merchant()
        val screen = MerchantScreen(GuiRenderTestUtil.create(session), menu).apply { onOpen() }
        screen.press(30, 18 + 45)
        assertEquals(clicks, emptyList<Any>())
        screen.press(30, 18 + 25)
        assertEquals(menu.selected, 1)
        assertEquals(clicks, listOf(click))
        screen.activate(MerchantScreen.TradeFocus(0))
        assertEquals(menu.selected, 0)
        assertEquals(clicks, listOf(click, click))
    }

    /** The image-relative origins of the buttons [screen] highlights with the mouse at ([x], [y]). */
    private fun highlighted(gui: GUIRenderer, screen: ContainerScreen<*>, layer: String, x: Int, y: Int) =
        draw(gui, screen, layer, x, y).highlighted.mapTo(linkedSetOf()) { Pair(it.first - screen.left, it.second - screen.top) }

    private fun draw(gui: GUIRenderer, screen: ContainerScreen<*>, layer: String, x: Int, y: Int): Sink {
        val method = screen.javaClass.getDeclaredMethod(layer, ContainerSprites.Canvas::class.java, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType).apply { isAccessible = true }
        fun draw() = Sink().also { method.invoke(screen, ContainerSprites.Canvas(HudCanvas(gui, Vec2f.EMPTY, it, null)), screen.left + x, screen.top + y) }
        draw()
        gui.context.queue.work()
        return draw()
    }

    private fun gui(session: PlaySession) = GuiRenderTestUtil.create(session).apply {
        context::queue.forceSet(Queue(runner = Runnable::run))
        context.profile = session.profiles.rendering
        val sprites = listOf("widget/button", "container/beacon/button", "container/enchanting_table/enchantment_slot", "container/loom/pattern", "container/stonecutter/recipe").flatMap { listOf(it, "${it}_highlighted") }
        context.textures.atlases = TextureAtlasRegistry.build(TextureTestUtil.Pack(sprites.associate { minecraft("textures/gui/sprites/$it.png") to png(8, 8, 0xFFFF0000.toInt()) }), 0, TextureFiltering.NONE, 2, 16384)
    }

    fun `the enchanting book uses the plain texture, not the blocks atlas sprite`() {
        val session = createSession()
        val gui = gui(session)
        val file = minecraft("textures/entity/enchantment/enchanting_table_book.png")
        gui.context.upload()
        gui.context.textures.static.sprite(TextureAtlasType.BLOCKS, minecraft("entity/enchantment/enchanting_table_book"), file = file)
        val screen = EnchantmentScreen(gui, session.open(EnchantmentMenu(session, ContainerTestUtil.menuType("enchantment"), null, 9))).apply { onOpen() }
        val texture = draw(gui, screen, "drawBackground", 0, 0).shapes.single() as Texture
        assertNull(texture.sprite)
        assertEquals((texture.loader as FileTextureLoader).file, file)
    }

    private fun assertHighlight(gui: GUIRenderer, screen: ContainerScreen<*>, layer: String, focus: Any, focused: Pair<Int, Int>, hovered: Pair<Int, Int>) {
        fun highlighted() = highlighted(gui, screen, layer, hovered.first + 5, hovered.second + 5)
        highlighted()
        gui.widgetInput.setType(InputType.KEYBOARD_TAB)
        screen.tabOrder.focus(focus)
        assertEquals(highlighted(), setOf(focused))
        gui.widgetInput.setType(InputType.MOUSE)
        assertEquals(highlighted(), setOf(hovered))
    }

    fun `only the focused button is highlighted with the keyboard and only the hovered one with the mouse`() {
        val session = createSession()
        val gui = gui(session)
        assertHighlight(gui, MerchantScreen(gui, session.merchant()).apply { onOpen() }, "drawForeground", MerchantScreen.TradeFocus(0), Pair(5, 18), Pair(5, 38))

        val beacon = BeaconScreen(gui, session.beacon()).apply { onOpen() }
        val (speed, haste) = listOf("speed", "haste").map { id -> beacon.state.buttons().first { it.id == id }.let { Pair(it.x, it.y) } }
        assertHighlight(gui, beacon, "drawForeground", "speed", speed, haste)

        val enchantment = session.open(EnchantmentMenu(session, ContainerTestUtil.menuType("enchantment"), null, 9))
        for (option in 0 until 3) enchantment.data[option] = 1
        enchantment.setItem(1, session.stack("lapis_lazuli", 3))
        session.player.experienceCondition = session.player.experienceCondition.copy(level = 30)
        assertHighlight(gui, EnchantmentScreen(gui, enchantment).apply { onOpen() }, "drawBackground", EnchantmentScreen.OptionFocus(0), Pair(60, 14), Pair(60, 33))

        val loom = session.open(LoomMenu(session, ContainerTestUtil.menuType("loom"), null, 4)).apply {
            setItem(2, ItemStack(session.registries.item[minecraft("flower_banner_pattern")]!!, 1, components = ItemComponents(added = mapOf(ItemRules.PROVIDES_BANNER_PATTERNS to Codecs.IdSet(null, intArrayOf(0, 1, 2))))))
            setItem(0, session.stack("white_banner"))
            setItem(1, session.stack("white_dye"))
        }
        assertHighlight(gui, LoomScreen(gui, loom).apply { onOpen() }, "drawBackground", LoomScreen.PatternFocus(0), Pair(60, 13), Pair(74, 13))

        val stoneId = session.registries.item.getId(session.registries.item[minecraft("stone")]!!)
        session.player.items.recipes.stonecutter = List(2) { RecipesS2CP.StonecutterRecipe(Codecs.IdSet(null, intArrayOf(stoneId)), ItemSlotDisplay(stoneId)) }
        val stonecutter = session.open(StonecutterMenu(session, ContainerTestUtil.menuType("stonecutter"), null, 5)).apply { setItem(0, session.stack("stone")) }
        assertHighlight(gui, StonecutterScreen(gui, stonecutter).apply { onOpen() }, "drawBackground", StonecutterScreen.RecipeFocus(0), Pair(52, 15), Pair(68, 15))
    }
}
