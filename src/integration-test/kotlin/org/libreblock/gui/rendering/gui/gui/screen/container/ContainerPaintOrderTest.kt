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

package org.libreblock.gui.rendering.gui.gui.screen.container

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.Trade
import org.libreblock.data.container.Container
import org.libreblock.data.container.ContainerTestUtil
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.creative.CreativeTooltip
import org.libreblock.data.container.types.*
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.text.formatting.color.RGBArray
import org.libreblock.data.registries.item.items.Item
import org.libreblock.gui.rendering.camera.Camera
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModels
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.code.CodePointRenderer
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.GUIShader
import org.libreblock.gui.rendering.gui.atlas.Atlas
import org.libreblock.gui.rendering.gui.atlas.AtlasElement
import org.libreblock.gui.rendering.gui.atlas.AtlasManager
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.Screen
import org.libreblock.gui.rendering.gui.hud.HUDManager
import org.libreblock.gui.rendering.gui.hud.elements.captions.SoundCaptions
import org.libreblock.gui.rendering.gui.hud.elements.captions.SoundCaptionsElement
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.GuiBlend
import org.libreblock.gui.rendering.gui.mesh.consumer.CharVertexConsumer
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.models.item.ItemRender
import org.libreblock.gui.rendering.renderer.drawable.Drawable
import org.libreblock.gui.rendering.sound.AudioPlayer
import org.libreblock.gui.rendering.system.base.IntegratedBufferTypes
import org.libreblock.gui.rendering.system.base.RenderSystem
import org.libreblock.gui.rendering.system.base.RenderingCapabilities
import org.libreblock.gui.rendering.system.base.buffer.frame.Framebuffer
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.depth.DepthModes
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.stencil.StencilModes
import org.libreblock.gui.rendering.system.base.buffer.frame.attachment.texture.TextureModes
import org.libreblock.gui.rendering.system.base.texture.TextureStates
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyFramebuffer
import org.libreblock.gui.rendering.system.dummy.shader.DummyNativeShader
import org.libreblock.gui.rendering.system.dummy.texture.DummyTexture
import org.libreblock.gui.rendering.system.opengl.texture.OpenGlTextureData
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.AfterClass
import org.testng.annotations.Test
import java.util.IdentityHashMap

/** What covers what in the container screens: every quad is recorded with the name of its texture, in paint order. */
@Test(groups = ["container"])
class ContainerPaintOrderTest {
    private class Quad(val name: String, val x0: Float, val y0: Float, val x1: Float, val y1: Float, val tint: RGBAColor? = null) {
        override fun toString() = "$name ($x0, $y0)..($x1, $y1)"
    }

    private inner class Painting : GuiVertexConsumer {
        val quads = ArrayList<Quad>()

        private fun add(texture: ShaderTexture?, x0: Float, y0: Float, x1: Float, y1: Float, tint: RGBAColor? = null) {
            quads += Quad(names[texture] ?: "white", x0, y0, x1, y1, tint)
        }

        /** The names of the quads over ([x], [y]), the lowest first. */
        fun at(x: Int, y: Int) = quads.filter { x + 0.5f > it.x0 && x + 0.5f < it.x1 && y + 0.5f > it.y0 && y + 0.5f < it.y1 }.map { it.name }
        fun names() = quads.map { it.name }

        override fun ensureSize(primitives: Int) = Unit
        override fun addQuad(startX: Float, startY: Float, endX: Float, endY: Float, texture: ShaderTexture, uvStartX: Float, uvStartY: Float, uvEndX: Float, uvEndY: Float, tint: RGBAColor, options: GUIVertexOptions?) = add(texture, startX, startY, endX, endY)
        override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?, glintUV: FloatArray?) = Unit
        override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) = add(null, start.x, start.y, end.x, end.y)
        override fun addChar(
            start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f,
            topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?,
        ) = add(texture, start.x, start.y, end.x, end.y, tint)
    }

    private val names = IdentityHashMap<ShaderTexture, String>()

    private fun texture(name: String): Texture = DummyTexture().also { names[it] = name }

    /** Every glyph is 5 by 8, but the one of [BIG] covers the whole window. */
    private inner class Glyph(codePoint: Int) : CodePointRenderer {
        private val big = codePoint == BIG.code
        private val texture = texture(if (big) TITLE else "text")
        override val advance = if (big) 8.0f else 6.0f
        override val quadWidth = 5.0f
        override val quadHeight = 8.0f

        override fun render(position: Vec2f, properties: TextRenderProperties, color: RGBAColor, shadow: RGBAColor?, bold: Boolean, italic: Boolean, scale: Float, consumer: CharVertexConsumer, options: GUIVertexOptions?) {
            val reach = if (big) 500.0f else 0.0f
            consumer.addChar(Vec2f(position.x - reach, position.y - reach), Vec2f(position.x + quadWidth + reach, position.y + quadHeight + reach), texture, Vec2f.EMPTY, Vec2f.ONE, 0.0f, 0.0f, color, options)
        }
    }

    private fun prepare(gui: GUIRenderer) {
        val elements = HashMap<String, AtlasElement>()
        val sprites = object : AbstractMap<String, AtlasElement>() {
            override val entries get() = elements.entries
            override fun get(key: String) = elements.getOrPut(key) { AtlasElement(texture(key), Vec2f.EMPTY, Vec2f.ONE, Vec2i(16, 16), null, null) }
        }
        gui.atlas = AtlasManager(gui.context)
        AtlasManager::class.java.getDeclaredField("loader").apply { isAccessible = true }.set(gui.atlas, null)
        AtlasManager::class.java.getDeclaredField("atlas").apply { isAccessible = true }.set(gui.atlas, mapOf(ContainerSprites.ATLAS to Atlas(sprites)))
        val glyphs = HashMap<Int, CodePointRenderer>()
        gui.context.font = FontManager(object : FontType {
            override fun get(codePoint: Int) = glyphs.getOrPut(codePoint) { Glyph(codePoint) }
        })
    }

    private fun gui(session: PlaySession, size: Vec2f = Vec2f(427.0f, 240.0f)) = GuiRenderTestUtil.create(session, size).also(::prepare)

    private val models = IdentityHashMap<Item, ItemRender?>()

    /** The items are shared with every other test. */
    @AfterClass
    fun restore() = models.forEach { (item, model) -> item.model = model }

    private fun PlaySession.item(name: String, count: Int = 1): ItemStack {
        val item = registries.item[minecraft(name)]!!
        val texture = texture("item:$name")
        if (item !in models) models[item] = item.model
        item.model = object : ItemRender {
            override fun render(gui: GUIRenderer, offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?, size: Vec2f, stack: ItemStack, tints: RGBArray?) = consumer.addQuad(offset, offset + size, texture, Vec2f.EMPTY, Vec2f.ONE, RGBAColor(255, 255, 255), options)
            override fun render(offset: Vec3f, consumer: BlockVertexConsumer, stack: ItemStack, tints: RGBArray?) = Unit
        }
        return ItemStack(item, count)
    }

    private val CraftingScreen.book get() = CraftingScreen::class.java.getDeclaredMethod("getRecipeBook").apply { isAccessible = true }.invoke(this) as RecipeBookPanel

    private fun ContainerScreen<*>.move(x: Int, y: Int) = onMouseMove(Vec2f(left + x, top + y), Vec2f(left + x, top + y))

    private fun ContainerScreen<*>.paint() = Painting().also { forceRender(Vec2f.EMPTY, it, null) }

    /** The names over the image-relative ([x], [y]). */
    private fun ContainerScreen<*>.at(painting: Painting, x: Int, y: Int) = painting.at(left + x, top + y)

    private fun <T : Container> PlaySession.open(menu: T) = menu.also { player.items.containers[it.id] = it; player.items.opened = it }

    fun `the enchanting screen clears a depth target and composites one book quad`() {
        val session = createSession()
        val gui = gui(session)
        val main = DummyFramebuffer()
        val cleared = ArrayList<IntegratedBufferTypes>()
        val dummy = gui.context.system as DummyRenderSystem
        var target: Framebuffer? = null
        var deletes = 0
        val targetSizes = ArrayList<Vec2i>()
        val system = object : RenderSystem by dummy {
            override val textureUnits = org.libreblock.gui.rendering.system.base.texture.TextureUnits(reservePicture = true).apply {
                while (available) allocate()
            }

            override fun createFramebuffer(size: Vec2i, scale: Float, texture: TextureModes?, depth: DepthModes?, stencil: StencilModes?, depthTexture: Boolean, sharedColor: Framebuffer?): Framebuffer {
                targetSizes += size
                assertEquals(texture, TextureModes.GUI_PICTURE)
                assertEquals(depth, DepthModes.DEPTH32F)
                return object : Framebuffer by DummyFramebuffer(size, scale) {
                    override val textureUnit = textureUnits.picture
                    override fun delete() {
                        deletes++
                    }
                }.also { target = it }
            }

            override fun clear(vararg buffers: IntegratedBufferTypes) {
                assertTrue(framebuffer === target)
                cleared.addAll(buffers)
            }
        }
        gui.context::thread.forceSet(Thread.currentThread())
        gui.context::system.forceSet(system)
        gui::guiScale.forceSet(3)
        gui::shader.forceSet(GUIShader(DummyNativeShader(gui.context)))
        system.framebuffer = main
        var draws = 0
        dummy.onDraw = {
            assertTrue(system.framebuffer === target)
            assertTrue(system[RenderingCapabilities.DEPTH_TEST])
            assertTrue(system.depthMask)
            draws++
        }
        gui.context.textures.static.standalone(BlockEntityModels.BOOK_TEXTURE).apply {
            renderData = OpenGlTextureData(0, 0, Vec2f(1.0f, 0.5f))
            state = TextureStates.LOADED
        }
        val menu = session.open(EnchantmentMenu(session, ContainerTestUtil.menuType("enchantment"), null, 5))
        val screen = EnchantmentScreen(gui, menu).apply { onOpen() }
        gui.gui.elementOrder.add(LayoutedGUIElement(screen))
        val active: Screen = screen
        val drawable = active as Drawable
        try {
            gui.prePrepareDraw()
            val painting = RecordingGuiConsumer().also { screen.forceRender(Vec2f.EMPTY, it, null) }
            val quads = painting.quads
            val quad = quads.single { it.texture?.let { image -> GuiBlend.of(image.shaderId) } == GuiBlend.PREMULTIPLIED }
            assertEquals(quad.start, Vec2f(screen.left + 14, screen.top + 14))
            assertEquals(quad.end - quad.start, Vec2f(38, 31))
            assertEquals(quad.uvStart, Vec2f(0, 1))
            assertEquals(quad.uvEnd, Vec2f(1, 0))
            assertEquals(quad.texture!!.transformV(quad.uvStart.y), 1.0f)
            val background = quads.indexOfFirst { names[it.texture] == "bg/enchanting_table" }
            assertTrue(background >= 0 && quads.indexOf(quad) > background)

            drawable.draw()
            gui::guiScale.forceSet(2)
            gui.prePrepareDraw()
            drawable.draw()
            assertEquals(draws, 2)
            assertEquals(targetSizes, listOf(Vec2i(114, 93), Vec2i(76, 62)))
            assertEquals(cleared, List(2) { listOf(IntegratedBufferTypes.COLOR_BUFFER, IntegratedBufferTypes.DEPTH_BUFFER) }.flatten())
            assertTrue(system.framebuffer === main)
        } finally {
            screen.onClose()
            gui.context.queue.work()
        }
        assertEquals(deletes, 2)
    }

    fun `a chest title covers the window and is covered by the label, the slots and the carried stack`() {
        val session = createSession()
        val menu = session.open(ChestMenu(session, ContainerTestUtil.menuType("generic_9x3"), title, 5, 3))
        menu.setItem(0, session.item("stick", 2))
        menu.floating = session.item("diamond")
        val screen = ChestScreen(gui(session), menu).apply { onOpen() }
        screen.move(100, 100)
        val painting = screen.paint()
        assertEquals(screen.at(painting, 2, 2), listOf("white", "bg/generic_54", TITLE))
        assertEquals(screen.at(painting, 9, 19).takeLast(2), listOf(TITLE, "item:stick"))
        assertEquals(screen.at(painting, 20, 28).last(), "text")
        assertEquals(screen.at(painting, 9, screen.imageHeight - 92).takeLast(2), listOf(TITLE, "text"))
        assertEquals(screen.at(painting, 100, 100).last(), "item:diamond")
    }

    fun `one slot is finished before the next`() {
        val session = createSession()
        val menu = session.open(ChestMenu(session, ContainerTestUtil.menuType("generic_9x3"), null, 5, 3))
        for (slot in 0..2) menu.setItem(slot, session.item("stick", 2))
        val screen = ChestScreen(gui(session), menu).apply { onOpen() }
        screen.move(8 + 18 + 4, 22)
        val painted = screen.paint().quads.filter { it.name != "white" && !it.name.startsWith("bg/") && it.y0 in screen.top + 10.0f..screen.top + 30.0f }.map { it.name }
        assertEquals(painted, listOf(
            "item:stick", "text",
            "container/slot_highlight_back", "item:stick", "text", "container/slot_highlight_front",
            "item:stick", "text",
        ))
    }

    fun `quick drag draws one in the preview slots and on the cursor`() {
        val session = createSession()
        val menu = session.open(ChestMenu(session, ContainerTestUtil.menuType("generic_9x3"), null, 5, 3))
        menu.setItem(2, session.item("stick"))
        menu.floating = session.item("stick", 3)
        val screen = ChestScreen(gui(session), menu).apply { onOpen() }
        screen.move(100, 78)
        val (first, second, ordinary) = menu.slots
        screen.input.press(0, first, false, ContainerInput.Modifiers(), 0)
        screen.input.drag(first)
        screen.input.drag(second)
        assertEquals(screen.input.carriedCount(), 1)

        val painting = screen.paint()
        for (slot in listOf(first, second)) {
            assertEquals(screen.at(painting, slot.x + 12, slot.y + 10).takeLast(2), listOf("item:stick", "text"))
        }
        assertEquals(screen.at(painting, 104, 80).takeLast(2), listOf("item:stick", "text"))
        assertEquals(screen.at(painting, ordinary.x + 12, ordinary.y + 10).last(), "item:stick")
    }

    fun `a whole stack dragged over slots leaves a yellow 0 on the cursor, only a stack without items has a red one`() {
        val session = createSession()
        val menu = session.open(ChestMenu(session, ContainerTestUtil.menuType("generic_9x3"), null, 5, 3))
        menu.floating = session.item("stick", 2)
        val screen = ChestScreen(gui(session), menu).apply { onOpen() }
        screen.move(100, 78)
        val (first, second, empty) = menu.slots
        fun count(x: Int, y: Int): RGBAColor? {
            val (centerX, centerY) = screen.left + x + 0.5f to screen.top + y + 0.5f
            return screen.paint().quads.last { it.name == "text" && centerX in it.x0..it.x1 && centerY in it.y0..it.y1 }.tint
        }
        screen.input.press(0, first, false, ContainerInput.Modifiers(), 0)
        screen.input.drag(first)
        screen.input.drag(second)
        assertEquals(screen.input.carriedCount(), 0)
        assertEquals(count(104, 80), ChatColors.YELLOW)

        menu.setItem(2, session.item("stick").counted(0))
        assertEquals(count(empty.x + 12, empty.y + 10), ChatColors.RED)
        assertEquals(count(104, 80), ChatColors.YELLOW)
    }

    fun `an anvil title covers the typed name, but not the cost line`() {
        val session = createSession()
        val menu = session.open(AnvilMenu(session, ContainerTestUtil.menuType("anvil"), title, 5))
        menu.setItem(0, session.item("stick"))
        val screen = AnvilScreen(gui(session), menu).apply { onOpen() }
        screen.setField("renamed")
        menu.data[0] = 5
        menu.setItem(2, session.item("stick"))
        assertTrue(menu.cost > 0)
        val painting = screen.paint()
        val name = screen.at(painting, 63, 26)
        assertTrue("container/anvil/text_field" in name && "text" in name, name.toString())
        assertEquals(name.last(), TITLE)
        assertEquals(screen.at(painting, screen.imageWidth - 9, 68).takeLast(2), listOf(TITLE, "white"))
        assertEquals(screen.at(painting, screen.imageWidth - 14, 71).last(), "text")
    }

    fun `a merchant title covers the offer list, but not the slots and the experience bar`() {
        val session = createSession()
        val menu = session.open(MerchantMenu(session, ContainerTestUtil.menuType("merchant"), title, 6))
        menu.update(List(2) { Trade(session.item("emerald"), session.item("bread"), null, true, 0, 12, 1, 0, 0.0f, 0) }, 0, 5, true, false)
        menu.setItem(0, session.item("diamond"))
        val screen = MerchantScreen(gui(session), menu).apply { onOpen() }
        val painting = screen.paint()
        val list = screen.at(painting, 12, 22)
        assertTrue("widget/button" in list && "item:emerald" in list, list.toString())
        assertEquals(list.last(), TITLE)
        assertEquals(screen.at(painting, 96, 20).takeLast(2), listOf("container/villager/scroller_disabled", TITLE))
        val slot = menu.slots[0]
        assertEquals(screen.at(painting, slot.x + 2, slot.y + 2).last(), "item:diamond")
        assertTrue(screen.at(painting, 137, 17).last().startsWith("container/villager/experience_bar"))
        assertEquals(screen.at(painting, 109, 74).last(), "text")
    }

    fun `a beacon does not draw its title`() {
        val session = createSession()
        val menu = session.open(BeaconMenu(session, ContainerTestUtil.menuType("beacon"), title, 8))
        val painting = BeaconScreen(gui(session), menu).apply { onOpen() }.paint()
        assertFalse(TITLE in painting.names())
        assertTrue("container/beacon/cancel" in painting.names())
    }

    fun `a smithing title covers the template icon and the icons cover the error`() {
        val session = createSession()
        val menu = session.open(SmithingMenu(session, ContainerTestUtil.menuType("smithing"), title, 7))
        val screen = SmithingScreen(gui(session), menu).apply { onOpen() }
        val painting = screen.paint()
        val slot = menu.slots[0]
        assertEquals(screen.at(painting, slot.x + 2, slot.y + 2).takeLast(2), listOf("container/slot/smithing_template_armor_trim", TITLE))
        menu.data[0] = 1
        assertTrue(menu.error)
        val names = screen.paint().names()
        assertTrue(names.indexOf("container/smithing/error") in 0 until names.indexOf("container/slot/smithing_template_armor_trim"), names.toString())
    }

    fun `the inventory window covers a sound caption`() {
        val session = createSession()
        val gui = gui(session, Vec2f(200.0f, 170.0f))
        val audio = AudioPlayer::class.java.allocate()
        audio::captions.forceSet(SoundCaptions<ChatComponent>().apply { play(TextComponent("a caption that is long enough"), Vec3d.EMPTY, Double.POSITIVE_INFINITY, false, System.currentTimeMillis()) })
        session.world.audio = audio
        session.profiles.gui.hud.subtitles = true
        try {
            gui.context::camera.forceSet(Camera(gui.context))
            val hud = HUDManager(gui)
            HUDManager::class.java.getDeclaredField("backgroundCaptions").apply { isAccessible = true }.set(hud, true)
            hud.register(SoundCaptionsElement)
            gui::hud.forceSet(hud)
            val screen = PlayerInventoryScreen(gui, ContainerTestUtil.createInventory(session)).apply { onOpen() }
            val names = screen.paint().names()
            assertEquals(names.first(), "white")
            assertTrue("text" in names.subList(0, names.indexOf("bg/inventory")), names.toString())
        } finally {
            session.profiles.gui.hud.subtitles = false
            session.world.audio = null
        }
    }

    fun `a narrow crafting table with the recipe book open draws no title and no slots`() {
        val session = createSession()
        val menu = session.open(CraftingMenu(session, ContainerTestUtil.menuType("crafting"), title, 5))
        menu.setItem(1, session.item("stick"))
        val narrow = CraftingScreen(gui(session, Vec2f(320.0f, 240.0f)), menu).apply { onOpen() }
        if (!narrow.book.visible) narrow.book.toggle()
        val names = narrow.paint().names()
        assertFalse(TITLE in names || "item:stick" in names || "recipe_book/button" in names, names.toString())
        assertEquals(names.count { it == "bg/crafting_table" }, 2)

        val wide = CraftingScreen(gui(session), menu).apply { onOpen() }
        assertTrue(wide.book.visible)
        val all = wide.paint().names()
        assertTrue(all.indexOf("recipe_book/button") < all.indexOf(TITLE))
        assertTrue(all.indexOf(TITLE) < all.indexOf("item:stick"))
        wide.book.toggle()
    }

    fun `the redstone of a crafter covers the carried stack`() {
        val session = createSession()
        val menu = session.open(CrafterMenu(session, ContainerTestUtil.menuType("crafter_3x3"), title, 5))
        menu.floating = session.item("diamond")
        val names = CrafterScreen(gui(session), menu).apply { onOpen() }.paint().names()
        assertEquals(names.last(), "container/crafter/unpowered_redstone")
        assertTrue(names.indexOf(TITLE) < names.indexOf("item:diamond"))
    }

    fun `a creative tab draws only its own name`() {
        val session = createSession()
        val screen = CreativeScreen(gui(session), session.player.items.inventory)
        val container = CreativeScreen::class.java.superclass.getMethod("getContainer").invoke(screen) as CreativeMenu
        assertEquals(CreativeScreen::class.java.getDeclaredMethod("drawnTitle").invoke(screen).toString(), CreativeTooltip.translate(session, container.tab.translationKey).toString())
    }

    fun `titles are placed by their width, also a negative one`() {
        fun centred(width: Int) = ContainerScreen.Labels(centerTitle = true).plan(title, title, 0, 0, 176, 166) { width }.first().x
        assertEquals(centred(50), 63)
        assertEquals(centred(-101), 138)
        fun merchant(width: Int) = MerchantScreen.labelPlan(title, title, title, 0, 0) { width }.first().x
        assertEquals(merchant(101), 137)
        assertEquals(merchant(-101), 237)
    }

    fun `a title wider than the screen stays on one line`() {
        val session = createSession()
        val menu = session.open(ChestMenu(session, ContainerTestUtil.menuType("generic_9x3"), TextComponent("word ".repeat(40)), 5, 3))
        val screen = ChestScreen(gui(session, Vec2f(320.0f, 240.0f)), menu).apply { onOpen() }
        val rows = screen.paint().quads.filter { it.name == "text" && it.y0 < screen.top + 40 }
        assertEquals(rows.map { it.y0 }.distinct().size, 1)
        assertTrue(rows.last().x1 > 320.0f)
    }

    private companion object {
        const val BIG = 'Ω'
        const val TITLE = "title"
        val title: ChatComponent = TextComponent(BIG.toString())
    }
}
