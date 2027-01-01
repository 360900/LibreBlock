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
import org.libreblock.gui.rendering.RenderLoader.reloadTextures
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModels
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.GUIShader
import org.libreblock.gui.rendering.gui.gui.screen.container.BeaconScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerSprites
import org.libreblock.gui.rendering.gui.gui.screen.container.CraftingScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.EnchantmentScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.LoomScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.MerchantScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.RecipeBookPanel
import org.libreblock.gui.rendering.gui.gui.screen.container.StonecutterScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.GuiBlend
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.gui.widgets.Rect
import org.libreblock.gui.rendering.gui.widgets.TooltipPlacement
import org.libreblock.gui.rendering.system.base.texture.loader.file.FileTextureLoader
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.system.dummy.shader.DummyNativeShader
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.textures.TextureTestUtil
import org.libreblock.gui.rendering.textures.TextureTestUtil.argb
import org.libreblock.gui.rendering.textures.TextureTestUtil.png
import org.libreblock.gui.rendering.textures.TextureTestUtil.upload
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasRegistry
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.gui.rendering.util.mesh.integrated.SimpleTextureMeshBuilder
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.s2c.play.recipes.RecipesS2CP
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.play.EmptySlotDisplay
import org.libreblock.protocol.protocol.buffers.play.ItemSlotDisplay
import org.libreblock.protocol.protocol.buffers.play.ShapelessRecipeDisplay
import org.libreblock.recipes.book.RecipeBookCategories
import org.libreblock.recipes.book.RecipeBookEntry
import org.libreblock.recipes.book.RecipeBookTypes
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.lang.reflect.Proxy

/** The buttons of the beacon, enchanting, merchant, loom and stonecutter screens: click sound and highlight, and the texture of the enchanting book. */
@Test(groups = ["container"])
class WorkstationButtonsTest {
    /** The left edges, relative to the image, of the quads drawn with a highlighted sprite, and the top edges; the same for tooltip backgrounds. */
    private class Sink : GuiVertexConsumer {
        val tooltips = mutableListOf<Pair<Int, Int>>()
        val highlighted = linkedSetOf<Pair<Int, Int>>()
        val pictures = mutableListOf<ShaderTexture>()

        private fun add(x: Float, y: Float, texture: ShaderTexture) {
            if (GuiBlend.of(texture.shaderId) == GuiBlend.PREMULTIPLIED) pictures += texture
            val sprite = (texture as? Texture)?.sprite?.id?.path ?: return
            if (sprite.endsWith("_highlighted")) highlighted += Pair(x.toInt(), y.toInt())
            if (sprite.endsWith("tooltip/background")) tooltips += Pair(x.toInt(), y.toInt())
        }

        override fun ensureSize(primitives: Int) = Unit
        override fun addQuad(startX: Float, startY: Float, endX: Float, endY: Float, texture: ShaderTexture, uvStartX: Float, uvStartY: Float, uvEndX: Float, uvEndY: Float, tint: RGBAColor, options: GUIVertexOptions?) = add(startX, startY, texture)
        override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?, glintUV: FloatArray?) = Unit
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
        val sprites = listOf("widget/button", "container/beacon/button", "container/enchanting_table/enchantment_slot", "container/loom/pattern", "container/stonecutter/recipe").flatMap { listOf(it, "${it}_highlighted") } + "tooltip/background"
        context.textures.atlases = TextureAtlasRegistry.build(TextureTestUtil.Pack(sprites.associate { minecraft("textures/gui/sprites/$it.png") to png(8, 8, 0xFFFF0000.toInt()) }), 0, TextureFiltering.NONE, 2, 16384)
    }

    private fun bookDraw(gui: GUIRenderer, screen: EnchantmentScreen, texture: Texture): Pair<ShaderTexture, DummyVertexBuffer> {
        val system = gui.context.system as DummyRenderSystem
        gui.context::thread.forceSet(Thread.currentThread())
        gui::shader.forceSet(GUIShader(DummyNativeShader(gui.context)))
        lateinit var model: DummyVertexBuffer
        system.onDraw = { buffer ->
            model = buffer as DummyVertexBuffer
            val shader = system.shader.shader!!.native as DummyNativeShader
            assertEquals(shader.samplers["uBook"], ShaderTextureIds.array(texture.shaderId))
            assertSame(model.struct, SimpleTextureMeshBuilder.SimpleTextureMeshStruct)
            val ids = model.data.asList().chunked(model.struct.floats).map { it[5].toRawBits() }.toSet()
            assertEquals(ids, setOf(texture.shaderId))
        }
        try {
            screen.prepareBookPicture()
            screen.draw()
        } finally {
            system.onDraw = null
        }
        val picture = draw(gui, screen, "drawBackground", 0, 0).pictures.single()
        assertEquals(ShaderTextureIds.array(picture.shaderId), system.textureUnits.picture)
        return picture to model
    }

    fun `the enchanting book uses the plain texture, not the blocks atlas sprite`() {
        val session = createSession()
        val file = minecraft("textures/entity/enchantment/enchanting_table_book.png")
        session.assets += TextureTestUtil.Pack(mapOf(file to png(64, 32, 0xFFFF0000.toInt())))
        val gui = gui(session)
        gui.context.upload()
        val array = gui.context.textures.static
        val sprite = array.sprite(TextureAtlasType.BLOCKS, minecraft("entity/enchantment/enchanting_table_book"), file = file)
        val screen = EnchantmentScreen(gui, session.open(EnchantmentMenu(session, ContainerTestUtil.menuType("enchantment"), null, 9))).apply { onOpen() }
        try {
            val texture = array.standalone(file)
            array.load(null)
            array.upload(null)
            assertNull(texture.sprite)
            assertEquals((texture.loader as FileTextureLoader).file, file)
            assertTrue(sprite.shaderId != texture.shaderId)
            bookDraw(gui, screen, texture)
        } finally {
            screen.onClose()
            gui.context.queue.work()
        }
    }

    fun `the enchanting book keeps its texture when the resources reload while it is open`() {
        val session = createSession()
        val book = BlockEntityModels.BOOK_TEXTURE
        val files = mutableMapOf(book to png(64, 32, 0xFFFF0000.toInt()))
        session.assets += TextureTestUtil.Pack(files)
        val gui = gui(session)
        val context = gui.context
        context.upload()
        val registered = context.textures.static.standalone(book)
        context.textures.static.load(null)
        context.textures.static.upload(null)
        assertTrue(registered.uploaded)
        val screen = EnchantmentScreen(gui, session.open(EnchantmentMenu(session, ContainerTestUtil.menuType("enchantment"), null, 9))).apply { onOpen() }
        try {
            val (before, model) = bookDraw(gui, screen, registered)
            files[book] = png(64, 64, 0xFF0000FF.toInt())
            context.reloadTextures()
            assertTrue(registered.uploaded)
            assertEquals(registered.argb(0, 0), 0xFF0000FF.toInt())
            assertSame(context.textures.static.standalone(book), registered)
            val (after, rebuilt) = bookDraw(gui, screen, registered)
            assertSame(after, before)
            assertNotSame(rebuilt, model)
        } finally {
            screen.onClose()
            context.queue.work()
        }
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
        assertHighlight(gui, MerchantScreen(gui, session.merchant()).apply { onOpen() }, "drawWidgets", MerchantScreen.TradeFocus(0), Pair(5, 18), Pair(5, 38))

        val beacon = BeaconScreen(gui, session.beacon()).apply { onOpen() }
        val (speed, haste) = listOf("speed", "haste").map { id -> beacon.state.buttons().first { it.id == id }.let { Pair(it.x, it.y) } }
        assertHighlight(gui, beacon, "drawWidgets", "speed", speed, haste)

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

    /** The top-left of the one tooltip's text with the mouse at ([x], [y]), or null. */
    private fun tooltip(gui: GUIRenderer, screen: ContainerScreen<*>, x: Int, y: Int): Pair<Int, Int>? {
        val method = ContainerScreen::class.java.getDeclaredMethod("drawTooltip", ContainerSprites.Canvas::class.java, Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, List::class.java).apply { isAccessible = true }
        fun draw() = Sink().also { method.invoke(screen, ContainerSprites.Canvas(HudCanvas(gui, Vec2f.EMPTY, it, null)), x, y, null) }
        draw()
        gui.context.queue.work()
        return draw().tooltips.singleOrNull()?.let { Pair(it.first + 12, it.second + 12) }
    }

    /**
     * After keyboard input below the [focused] button, wherever the mouse is, and nothing while [elsewhere] has the focus or none has; after mouse input at
     * the mouse on the [hovered] one, a [plain] tooltip in the menu placement.
     */
    private fun assertTooltips(gui: GUIRenderer, screen: ContainerScreen<*>, focus: Any, focused: Rect, hovered: Rect, plain: Boolean = true, elsewhere: Any = "another widget") {
        val mouse = Pair(hovered.x + 5, hovered.y + 5)
        val size = gui.scaledSize
        fun atMouse(widget: Rect) = TooltipPlacement.hover(widget.x + 5, widget.y + 5, 0, 8, size.x.toInt(), size.y.toInt(), widget.takeIf { plain })
        val below = Pair(focused.x + 3, focused.bottom + 4)
        tooltip(gui, screen, mouse.first, mouse.second)
        gui.widgetInput.setType(InputType.KEYBOARD_TAB)
        screen.tabOrder.focus(focus)
        assertEquals(tooltip(gui, screen, 0, 0), below, "focused")
        assertEquals(tooltip(gui, screen, mouse.first, mouse.second), below, "focused, the mouse on another button")
        assertEquals(tooltip(gui, screen, focused.x + 5, focused.y + 5), below, "focused, the mouse on it")
        screen.tabOrder.focus(elsewhere)
        assertNull(tooltip(gui, screen, mouse.first, mouse.second), "another widget focused")
        screen.tabOrder.clearFocus()
        assertNull(tooltip(gui, screen, mouse.first, mouse.second), "nothing focused")
        screen.tabOrder.focus(focus)
        gui.widgetInput.setType(InputType.MOUSE)
        assertNull(tooltip(gui, screen, 0, 0))
        assertEquals(tooltip(gui, screen, mouse.first, mouse.second), atMouse(hovered), "hovered")
        assertEquals(tooltip(gui, screen, focused.x + 5, focused.y + 5), atMouse(focused), "hovered and focused")
    }

    private fun ContainerScreen<*>.rect(x: Int, y: Int, width: Int, height: Int) = Rect(left + x, top + y, width, height)

    fun `beacon button tooltips`() {
        val session = createSession()
        val gui = gui(session)
        val screen = BeaconScreen(gui, session.beacon()).apply { onOpen() }
        val (speed, haste) = listOf("speed", "haste").map { id -> screen.state.buttons().first { it.id == id }.let { screen.rect(it.x, it.y, 22, 22) } }
        assertTooltips(gui, screen, "speed", speed, haste)
    }

    fun `stonecutter recipe tooltips`() {
        val session = createSession()
        val gui = gui(session)
        val stone = session.registries.item.getId(session.registries.item[minecraft("stone")]!!)
        session.player.items.recipes.stonecutter = List(2) { RecipesS2CP.StonecutterRecipe(Codecs.IdSet(null, intArrayOf(stone)), ItemSlotDisplay(stone)) }
        val menu = session.open(StonecutterMenu(session, ContainerTestUtil.menuType("stonecutter"), null, 5)).apply { setItem(0, session.stack("stone")) }
        val screen = StonecutterScreen(gui, menu).apply { onOpen() }
        assertTooltips(gui, screen, StonecutterScreen.RecipeFocus(0), screen.rect(52, 15, 16, 18), screen.rect(68, 15, 16, 18), plain = false)
    }

    fun `recipe book button tooltips`() {
        val session = createSession()
        val gui = gui(session)
        session.player.recipeBook.setOpen(RecipeBookTypes.CRAFTING, true)
        val stone = ItemSlotDisplay(session.registries.item.getId(session.registries.item[minecraft("stone")]!!))
        val display = ShapelessRecipeDisplay(emptyList(), stone, EmptySlotDisplay)
        session.player.recipeBook.add((1..2).map { Pair(RecipeBookEntry(it, display, null, RecipeBookCategories.CRAFTING_BUILDING_BLOCKS, emptyList()), 0) }, true)
        val screen = CraftingScreen(gui, session.open(CraftingMenu(session, ContainerTestUtil.menuType("crafting"), null, 1))).apply { onOpen() }
        val panel = ContainerScreen::class.java.getDeclaredMethod("getRecipeBook").apply { isAccessible = true }.invoke(screen) as RecipeBookPanel
        val widget = panel.widget
        val toggle = Rect(panel.toggleX, panel.toggleY, 20, 18)
        val filter = Rect(widget.panelX + 110, widget.panelY + 12, 26, 16)
        val buttons = List(2) { Rect(widget.buttonX(it), widget.buttonY(it), 25, 25) }

        gui.widgetInput.setType(InputType.KEYBOARD_TAB)
        screen.tabOrder.clearFocus()
        val stops = generateSequence { screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS); screen.tabOrder.focused }.take(12).distinct().associateBy { panel.bounds(it) }
        gui.widgetInput.setType(InputType.MOUSE)
        assertTooltips(gui, screen, stops.getValue(toggle), toggle, filter)
        assertTooltips(gui, screen, stops.getValue(filter), filter, toggle)
        assertTooltips(gui, screen, stops.getValue(buttons[0]), buttons[0], buttons[1], plain = false)
    }

    fun `the focused slot's tooltip replaces the hovered slot's`() {
        val session = createSession()
        val gui = gui(session)
        val menu = session.beacon()
        val slots = menu.slots.takeLast(2)
        for (slot in slots) menu.setItem(slot.index, session.stack("stone"))
        val screen = BeaconScreen(gui, menu).apply { onOpen() }
        val (focused, hovered) = slots.map { screen.rect(it.x - 1, it.y - 1, 18, 18) }
        screen.onMouseMove(Vec2f(hovered.x + 5, hovered.y + 5), Vec2f(hovered.x + 5, hovered.y + 5))
        gui.widgetInput.setType(InputType.KEYBOARD_TAB)
        screen.tabOrder.focus(slots[0])
        val size = gui.scaledSize
        assertEquals(tooltip(gui, screen, hovered.x + 5, hovered.y + 5), TooltipPlacement.keyboard(0, 8, size.x.toInt(), size.y.toInt(), focused))
    }
}
