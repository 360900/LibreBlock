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

package org.libreblock.recipes.book

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.SoundCategories
import org.libreblock.data.container.ContainerTestUtil
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.menu.MenuSlot
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.CraftingMenu
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.ItemBarCalculator
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.text.formatting.color.RGBArray
import org.libreblock.data.world.audio.AbstractAudioPlayer
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.container.*
import org.libreblock.gui.rendering.gui.gui.screen.container.recipe.*
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.hud.elements.other.ToastsElement
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.gui.test.ScreenSpriteTestUtil
import org.libreblock.gui.rendering.gui.widgets.Composition
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.models.item.ItemRender
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.play.*
import org.libreblock.recipes.book.RecipeBookTestUtil.sent
import org.testng.Assert.*
import org.testng.annotations.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
@Test(groups = ["recipe_book"])
class RecipeBookFixesTest {
    private class Sounds : AbstractAudioPlayer {
        var played = 0
        override fun play(sound: ResourceLocation, position: Vec3d?, volume: Float, pitch: Float, category: SoundCategories, seed: Long?) { played++ }
        override fun stopAll() = Unit
        override fun stop(sound: ResourceLocation) = Unit
    }
    private class Sink(val events: MutableList<String> = mutableListOf()) : GuiVertexConsumer {
        val textures = mutableListOf<ShaderTexture>()
        private fun record(tint: RGBAColor) { events += "fill:%08X".format(tint.rgba) }
        private fun record(texture: ShaderTexture, tint: RGBAColor) {
            textures += texture
            record(tint)
        }
        override fun ensureSize(primitives: Int) = Unit
        override fun addQuad(startX: Float, startY: Float, endX: Float, endY: Float, texture: ShaderTexture, uvStartX: Float, uvStartY: Float, uvEndX: Float, uvEndY: Float, tint: RGBAColor, options: GUIVertexOptions?) = record(texture, tint)
        override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?, glintUV: FloatArray?) = record(texture, tint)
        override fun addQuad(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) = record(texture, tint)
        override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) = record(tint)
        override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) { events += "char" }
    }
    private class Model(val events: MutableList<String>? = null) : ItemRender {
        val sizes = mutableListOf<Float>()
        override fun render(gui: GUIRenderer, offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?, size: Vec2f, stack: ItemStack, tints: RGBArray?) {
            sizes += size.x
            events?.add("item:${size.x}")
        }
        override fun render(offset: Vec3f, consumer: BlockVertexConsumer, stack: ItemStack, tints: RGBArray?) = Unit
    }
    private fun item(name: String, model: Model) = object : Item(minecraft(name)) {}.apply { this.model = model }

    private fun gui(session: PlaySession, size: Vec2f = Vec2f(427, 240)): GUIRenderer = GuiRenderTestUtil.create(session, size)
    private fun keys(gui: GUIRenderer, key: KeyCodes, down: Boolean) {
        gui.context.events.fire(KeyInputEvent(gui.context, key, if (down) KeyChangeTypes.PRESS else KeyChangeTypes.RELEASE))
    }
    private fun panel(screen: ContainerScreen<*>): RecipeBookPanel =
        ContainerScreen::class.java.getDeclaredMethod("getRecipeBook").apply { isAccessible = true }.invoke(screen) as RecipeBookPanel

    private fun png(width: Int, height: Int, color: Int): ByteArray {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        for (x in 0 until width) for (y in 0 until height) image.setRGB(x, y, color)
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    }

    private fun loadRecipeSprites(session: PlaySession, gui: GUIRenderer, vararg sprites: String) {
        val assets = MemoryAssetsManager()
        val texture = png(1, 1, 0xFF00FF00.toInt())
        for (sprite in sprites) assets.push(minecraft("textures/gui/sprites/$sprite.png"), texture)
        session.assets += assets
        RecipeBookSprites.register(gui.atlas)
        gui.atlas.load()
    }

    private fun openCrafting(session: PlaySession, size: Vec2f = Vec2f(427, 240)): Pair<CraftingScreen, GUIRenderer> {
        val gui = gui(session, size)
        val menu = CraftingMenu(session, ContainerTestUtil.menuType("crafting"), null, 1)
        session.player.items.containers[1] = menu
        return Pair(CraftingScreen(gui, menu).also { it.onOpen() }, gui)
    }
    fun `only the current recipe-book screen takes a ghost reply`() {
        val s = createSession()
        val (screen, _) = openCrafting(s)
        assertSame(s.player.recipeBook.screen, screen.container)
        screen.onHide()
        assertNull(s.player.recipeBook.screen)
        screen.onOpen()
        assertSame(s.player.recipeBook.screen, screen.container)
        screen.onClose()
        assertNull(s.player.recipeBook.screen)
    }
    fun `tick show keeps the wide layout and refreshes the filter button`() {
        val s = createSession()
        val furnace = ContainerTestUtil.createFurnace(s)
        val screen = FurnaceScreen(gui(s), furnace).also { it.onOpen() }
        val panel = panel(screen)
        val left = screen.left
        val toggle = Pair(panel.toggleX, panel.toggleY)
        s.player.recipeBook.settings(booleanArrayOf(false, false, true, true, false, false, false, false))
        screen.tick()
        assertTrue(panel.widget.visible)
        assertTrue(panel.widget.filterButton)
        assertEquals(screen.left, left)
        assertEquals(Pair(panel.toggleX, panel.toggleY), toggle)
        assertEquals(s.sent(), listOf("2F 01 01 01"))
    }
    fun `hidden time does not advance clock or squeeze timers`() {
        val s = createSession()
        s.player.recipeBook.setOpen(RecipeBookTypes.CRAFTING, true)
        s.player.recipeBook.add(listOf(Pair(RecipeBookTestUtil.entry(1), 0)), false)
        val (screen, _) = openCrafting(s)
        val panel = panel(screen)
        val widget = panel.widget
        val sink = Sink()
        var now = 0L
        panel.element.clock = { now }
        s.player.recipeBook.setOpen(RecipeBookTypes.CRAFTING, false)
        screen.tick()
        screen.drawAsync()
        screen.forceRender(Vec2f.EMPTY, sink, null)
        now += 80_000_000L
        screen.drawAsync()
        screen.forceRender(Vec2f.EMPTY, sink, null)
        s.player.recipeBook.setOpen(RecipeBookTypes.CRAFTING, true)
        screen.tick()
        now += 10_000_000L
        screen.drawAsync()
        screen.forceRender(Vec2f.EMPTY, sink, null)
        assertEquals(widget.clock, 0.2, 1.0e-6)
        s.player.recipeBook.setOpen(RecipeBookTypes.CRAFTING, false)
        screen.tick()
        widget.tabSqueeze[1] = RecipeBookLayout.SQUEEZE
        widget.buttonSqueeze[0] = RecipeBookLayout.SQUEEZE
        widget.frame(10.0f, control = false)
        assertEquals(widget.tabSqueeze[1], RecipeBookLayout.SQUEEZE)
        assertEquals(widget.buttonSqueeze[0], RecipeBookLayout.SQUEEZE)
    }

    fun `one screen frame advances the visible recipe cycle once`() {
        val session = createSession()
        session.player.recipeBook.setOpen(RecipeBookTypes.CRAFTING, true)
        val (screen, _) = openCrafting(session)
        val book = panel(screen)
        var reads = 0
        book.element.clock = { reads++ * 30L * session.world.ticks.nanosPerTick }

        screen.drawAsync()
        screen.forceRender(Vec2f.EMPTY, Sink(), null)

        assertEquals(book.widget.cycle, 1)
    }

    fun `the wheel turns pages silently and the page buttons click`() {
        val s = createSession()
        val sounds = Sounds().also { s.world.audio = it }
        s.player.recipeBook.setOpen(RecipeBookTypes.CRAFTING, true)
        s.player.recipeBook.add((1..21).map { Pair(RecipeBookTestUtil.entry(it), 0) }, false)
        val (screen, _) = openCrafting(s)
        val panel = panel(screen)
        val widget = panel.widget
        val pointer = Vec2f(widget.panelX + 70, widget.panelY + 80)
        screen.onScroll(pointer, Vec2f(0, -1))
        assertEquals(widget.page, 1)
        screen.onScroll(pointer, Vec2f(0, 1))
        assertEquals(widget.page, 0)
        assertEquals(sounds.played, 0)
        panel.element.press(widget.panelX + 98, widget.panelY + 145, MouseButtons.LEFT)
        assertEquals(widget.page, 1)
        assertEquals(sounds.played, 1)
    }
    fun `keyboard navigates the tab strip`() {
        val s = createSession()
        val sounds = Sounds().also { s.world.audio = it }
        s.player.recipeBook.setOpen(RecipeBookTypes.CRAFTING, true)
        s.player.recipeBook.add(listOf(Pair(RecipeBookTestUtil.entry(1, RecipeBookCategories.CRAFTING_EQUIPMENT), 0), Pair(RecipeBookTestUtil.entry(2, RecipeBookCategories.CRAFTING_BUILDING_BLOCKS), 0)), false)
        val (screen, gui) = openCrafting(s)
        val widget = panel(screen).widget
        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        screen.onKey(KeyCodes.KEY_DOWN, KeyChangeTypes.PRESS)
        assertEquals(widget.selected, RecipeBookTypes.CRAFTING.tabs.indexOf(RecipeBookCategories.CRAFTING_EQUIPMENT))
        assertEquals(sounds.played, 1)
        screen.onKey(KeyCodes.KEY_DOWN, KeyChangeTypes.PRESS)
        assertEquals(widget.selected, RecipeBookTypes.CRAFTING.tabs.indexOf(RecipeBookCategories.CRAFTING_BUILDING_BLOCKS))
        keys(gui, KeyCodes.KEY_LEFT_CONTROL, true)
        screen.onKey(KeyCodes.KEY_1, KeyChangeTypes.PRESS)
        assertEquals(widget.selected, 0)
        screen.onKey(KeyCodes.KEY_9, KeyChangeTypes.PRESS)
        assertEquals(widget.selected, RecipeBookTypes.CRAFTING.tabs.indexOf(RecipeBookCategories.CRAFTING_BUILDING_BLOCKS))
        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        assertEquals(widget.selected, 0)
        keys(gui, KeyCodes.KEY_LEFT_SHIFT, true)
        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        assertEquals(widget.selected, RecipeBookTypes.CRAFTING.tabs.indexOf(RecipeBookCategories.CRAFTING_BUILDING_BLOCKS))
        keys(gui, KeyCodes.KEY_LEFT_SHIFT, false)
        keys(gui, KeyCodes.KEY_LEFT_CONTROL, false)
    }
    fun `up and down at the ends of the tab strip are left to focus navigation`() {
        val s = createSession()
        s.player.recipeBook.setOpen(RecipeBookTypes.CRAFTING, true)
        s.player.recipeBook.add(listOf(Pair(RecipeBookTestUtil.entry(1, RecipeBookCategories.CRAFTING_EQUIPMENT), 0), Pair(RecipeBookTestUtil.entry(2, RecipeBookCategories.CRAFTING_BUILDING_BLOCKS), 0)), false)
        val (screen, _) = openCrafting(s)
        val panel = panel(screen)
        val widget = panel.widget
        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        val strip = screen.tabOrder.focused!!
        assertEquals(widget.selected, 0)
        assertEquals(panel.position(strip), Pair(RecipeBookLayout.tabX(widget.panelX) - 2, RecipeBookLayout.tabY(widget.panelY, 0)))
        assertFalse(panel.onKey(KeyCodes.KEY_UP, false))
        screen.onKey(KeyCodes.KEY_UP, KeyChangeTypes.PRESS)
        assertSame(screen.tabOrder.focused, strip, "nothing lies above the first tab")
        assertEquals(widget.selected, 0)
        repeat(widget.tabs.size - 1) { screen.onKey(KeyCodes.KEY_DOWN, KeyChangeTypes.PRESS) }
        assertSame(screen.tabOrder.focused, strip)
        val last = RecipeBookTypes.CRAFTING.tabs.indexOf(widget.tabs.last())
        assertEquals(widget.selected, last)
        assertFalse(panel.onKey(KeyCodes.KEY_DOWN, false))
        screen.onKey(KeyCodes.KEY_DOWN, KeyChangeTypes.PRESS)
        val below = screen.tabOrder.focused
        assertTrue(below != null && below !== strip, "down at the last tab leaves the strip")
        val tabBottom = RecipeBookLayout.tabY(widget.panelY, widget.tabs.lastIndex) + 27
        val belowY = if (below is MenuSlot) screen.top + below.y - 1 else panel.position(below!!)!!.second
        assertTrue(belowY >= tabBottom, "focus moved below the strip")
        assertEquals(widget.selected, last)
    }
    fun `keyboard focuses and activates filter page and recipe buttons`() {
        val s = createSession()
        s.player.recipeBook.setOpen(RecipeBookTypes.CRAFTING, true)
        val result = org.libreblock.protocol.protocol.buffers.play.ItemSlotDisplay(s.registries.item.getId(s.registries.item[minecraft("stone")]!!))
        val display = org.libreblock.protocol.protocol.buffers.play.ShapelessRecipeDisplay(emptyList(), result, org.libreblock.protocol.protocol.buffers.play.EmptySlotDisplay)
        val entries = mutableListOf(Pair(RecipeBookTestUtil.entry(1, group = 1, display = display), 0), Pair(RecipeBookTestUtil.entry(2, group = 1, display = display), 0))
        for (id in 3..23) entries += Pair(RecipeBookTestUtil.entry(id, display = display), 0)
        s.player.recipeBook.add(entries, true)
        val (screen, gui) = openCrafting(s)
        val sprites = listOf(true, false).flatMap { filtering ->
            listOf(true, false).map { highlighted -> RecipeBookWidget.filterSprite(RecipeBookTypes.CRAFTING, filtering, highlighted) }
        } + listOf(true, false).flatMap { forward ->
            listOf(true, false).map { highlighted -> RecipeBookWidget.pageSprite(forward, highlighted) }
        }
        loadRecipeSprites(s, gui, *sprites.toTypedArray())
        val panel = panel(screen)
        val widget = panel.widget
        val sink = Sink()
        val hud = HudCanvas(gui, Vec2f.EMPTY, sink, null)
        val canvas = ContainerSprites.Canvas(hud)
        repeat(3) { screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS) }
        screen.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS)
        assertTrue(widget.filterButton)
        assertEquals(s.sent(), listOf("2F 00 01 01"))
        sink.textures.clear()
        panel.draw(canvas, 0, 0)
        assertTrue(sink.textures.contains(RecipeBookSprites[gui, RecipeBookWidget.filterSprite(RecipeBookTypes.CRAFTING, filtering = true, highlighted = true)]!!.texture))
        assertFalse(sink.textures.contains(RecipeBookSprites[gui, RecipeBookWidget.filterSprite(RecipeBookTypes.CRAFTING, filtering = true, highlighted = false)]!!.texture))
        assertTrue(panel.drawTooltip(canvas, 0, 0) { _, _, _, _ -> })
        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        assertTrue(panel.drawTooltip(canvas, 0, 0) { _, _, _, _ -> })
        screen.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS)
        assertTrue(s.sent().single().startsWith("27 01 "))
        keys(gui, KeyCodes.KEY_LEFT_CONTROL, true)
        screen.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS)
        assertNotNull(widget.overlay)
        keys(gui, KeyCodes.KEY_LEFT_CONTROL, false)
        screen.onKey(KeyCodes.KEY_ESCAPE, KeyChangeTypes.PRESS)
        assertNull(widget.overlay)
        screen.onKey(KeyCodes.KEY_TAB, KeyChangeTypes.PRESS)
        screen.onKey(KeyCodes.KEY_ENTER, KeyChangeTypes.PRESS)
        assertEquals(widget.page, 1)
        sink.textures.clear()
        panel.draw(canvas, 0, 0)
        assertTrue(sink.textures.contains(RecipeBookSprites[gui, RecipeBookWidget.pageSprite(forward = false, highlighted = true)]!!.texture))
        assertFalse(sink.textures.contains(RecipeBookSprites[gui, RecipeBookWidget.pageSprite(forward = false, highlighted = false)]!!.texture))
    }
    fun `ghost slots draw the item between the fills and decorate only results`() {
        val s = createSession()
        val events = mutableListOf<String>()
        val model = Model(events)
        val custom = item("ghost_test", model)
        val stack = ItemStack(custom, count = 2, components = ItemComponents(added = mapOf(minecraft("max_damage") to 100, minecraft("damage") to 10)))
        val menu = CraftingMenu(s, ContainerTestUtil.menuType("crafting"), null, 1).also { s.player.items.containers[1] = it }
        val gui = gui(s)
        val widget = RecipeBookWidget(s, menu, RecipeBookMenu.of(menu)!!, RecipeBookWidget.ToggleAnchor.CRAFTING)
        val element = RecipeBookElement(gui, widget, largeResult = false)
        val canvas = RecipeBookCanvas(gui, Vec2f.EMPTY, Sink(events), null)
        s.player.recipeBook.ghost = GhostRecipe(menu.id, 0, mapOf(1 to listOf(stack)))
        element.drawGhost(canvas) { Pair(10, 10) }
        assertEquals(events, listOf("fill:FF000030", "item:16.0", "fill:FFFFFF30"))
        events.clear()
        s.player.recipeBook.ghost = GhostRecipe(menu.id, 0, mapOf(0 to listOf(stack)))
        element.drawGhost(canvas) { Pair(10, 10) }
        assertEquals(events.take(3), listOf("fill:FF000030", "item:16.0", "fill:FFFFFF30"))
        val decorations = events.drop(3)
        val bar = ItemBarCalculator.evaluate(stack, s.registries)!!
        assertTrue(decorations.contains("fill:000000FF"), events.toString())
        assertTrue(decorations.contains("fill:%06XFF".format(bar.color)), events.toString())
        assertTrue(decorations.contains("char"), events.toString())
    }
    fun `overlay open consumes a toggle press and closes only the overlay`() {
        val s = createSession()
        s.player.recipeBook.setOpen(RecipeBookTypes.CRAFTING, true)
        val result = ItemSlotDisplay(s.registries.item.getId(s.registries.item[minecraft("stone")]!!))
        val display = ShapelessRecipeDisplay(emptyList(), result, EmptySlotDisplay)
        s.player.recipeBook.add(listOf(Pair(RecipeBookTestUtil.entry(1, group = 1, display = display), 0), Pair(RecipeBookTestUtil.entry(2, group = 1, display = display), 0)), true)
        val (screen, _) = openCrafting(s)
        val panel = panel(screen)
        val widget = panel.widget
        widget.openOverlay(0, widget.buttonX(0), widget.buttonY(0))
        assertNotNull(widget.overlay)
        assertTrue(panel.onMousePress(panel.toggleX.toDouble(), panel.toggleY.toDouble(), 0))
        assertNull(widget.overlay)
        assertTrue(widget.visible)
        assertTrue(s.sent().isEmpty())
    }
    fun `narrow visible book hides the toggle and gives it no tooltip`() {
        val s = createSession()
        s.player.recipeBook.setOpen(RecipeBookTypes.CRAFTING, true)
        s.player.recipeBook.add(listOf(Pair(RecipeBookTestUtil.entry(1), 0)), true)
        val (screen, gui) = openCrafting(s, Vec2f(320, 240))
        val panel = panel(screen)
        val sink = Sink()
        val canvas = ContainerSprites.Canvas(HudCanvas(gui, Vec2f.EMPTY, sink, null))
        assertFalse(panel.drawTooltip(canvas, panel.toggleX + 18, panel.toggleY + 9) { _, _, _, _ -> })
    }
    fun `overlay keeps its craftability snapshot and miniatures use 0_375 scale`() {
        val s = createSession()
        s.player.recipeBook.setOpen(RecipeBookTypes.CRAFTING, true)
        val stick = s.registries.item[minecraft("stick")]!!
        val craftable = RecipeBookEntry(1, RecipeBookTestUtil.SHAPELESS, 1, RecipeBookCategories.CRAFTING_BUILDING_BLOCKS, emptyList())
        val uncraftable = RecipeBookEntry(2, RecipeBookTestUtil.SHAPELESS, 1, RecipeBookCategories.CRAFTING_BUILDING_BLOCKS, listOf(setOf(stick)))
        s.player.recipeBook.add(listOf(Pair(craftable, 0), Pair(uncraftable, 0)), true)
        val menu = CraftingMenu(s, ContainerTestUtil.menuType("crafting"), null, 1)
        val widget = RecipeBookWidget(s, menu, RecipeBookMenu.of(menu)!!, RecipeBookWidget.ToggleAnchor.CRAFTING).apply { layout(427, 240) }
        widget.openOverlay(0, widget.buttonX(0), widget.buttonY(0))
        val overlay = widget.overlay!!
        assertTrue(overlay.isCraftable(craftable))
        assertFalse(overlay.isCraftable(uncraftable))
        s.player.items.inventory.setItem(36, ItemStack(stick))
        widget.tick()
        assertTrue(widget.buttons.single().isCraftable(uncraftable))
        assertFalse(overlay.isCraftable(uncraftable))
        val gui = gui(s)
        val model = Model()
        val canvas = RecipeBookCanvas(gui, Vec2f.EMPTY, Sink(), null)
        canvas.item(ItemStack(item("mini_test", model)), 0f, 0f, 0.375f)
        assertEquals(model.sizes.single(), 6.0f, 1.0e-4f)
        val toastModel = Model()
        val stack = ItemStack(item("toast_test", toastModel))
        ToastsElement(gui).RecipeToast(org.libreblock.recipes.book.RecipeToast(stack, stack)).draw(HudCanvas(gui, Vec2f.EMPTY, Sink(), null), 0f, 0f, 0L)
        assertEquals(toastModel.sizes, listOf(9.6f, 16.0f))
    }
    fun `recipe buttons draw undecorated items`() {
        val s = createSession()
        val events = mutableListOf<String>()
        val model = Model(events)
        val custom = item("button_test", model)
        s.registries.item.add(9999, custom)
        s.player.recipeBook.setOpen(RecipeBookTypes.CRAFTING, true)
        val components = ItemComponents(added = mapOf(minecraft("max_damage") to 100, minecraft("damage") to 10))
        val result = ItemStackSlotDisplay(ItemStackTemplate(9999, 1, components))
        val entry = RecipeBookEntry(1, org.libreblock.protocol.protocol.buffers.play.ShapelessRecipeDisplay(emptyList(), result, org.libreblock.protocol.protocol.buffers.play.EmptySlotDisplay), null, RecipeBookCategories.CRAFTING_BUILDING_BLOCKS, emptyList())
        s.player.recipeBook.add(listOf(Pair(entry, 0)), true)
        val widget = CraftingMenu(s, ContainerTestUtil.menuType("crafting"), null, 1).let { RecipeBookWidget(s, it, RecipeBookMenu.of(it)!!, RecipeBookWidget.ToggleAnchor.CRAFTING) }.apply { layout(427, 240) }
        val gui = gui(s)
        val element = RecipeBookElement(gui, widget, largeResult = false)
        val consumer = Sink(events)
        element.draw(Vec2f.EMPTY, consumer, null, -100, -100)
        assertTrue(events.contains("item:16.0"))
        assertTrue(events.dropWhile { !it.startsWith("item:") }.none { it.startsWith("fill:") })
    }
    fun `trim seeds belong to each display object`() {
        val s = CreativeTestUtil.session()
        val resolver = SlotDisplayResolver(s)
        fun item(name: String) = ItemSlotDisplay(s.registries.item.getId(s.registries.item[minecraft(name)]!!))
        fun material(name: String) = ItemStackSlotDisplay(ItemStackTemplate(s.registries.item.getId(s.registries.item[minecraft(name)]!!), 1, ItemComponents(added = mapOf(minecraft("provides_trim_material") to 1))))
        val bases = CompositeSlotDisplay(listOf("iron_helmet", "iron_chestplate", "iron_leggings", "iron_boots", "diamond_helmet", "diamond_chestplate", "diamond_leggings", "diamond_boots").map(::item))
        val materials = CompositeSlotDisplay(listOf("gold_ingot", "copper_ingot", "iron_ingot", "diamond").map(::material))
        val a = SmithingTrimSlotDisplay(bases, materials, Codecs.IdOr(0, null))
        val b = SmithingTrimSlotDisplay(bases, materials, Codecs.IdOr(0, null))
        val first = resolver.resolve(a)
        assertTrue(first.isNotEmpty())
        assertEquals(resolver.resolve(a).map { it?.item to it?.components }, first.map { it?.item to it?.components })
        assertNotEquals(resolver.resolve(b).map { it?.item to it?.components }, first.map { it?.item to it?.components })
    }
    fun `a squeezed tab scales its icon with the sprite`() {
        val s = createSession()
        s.player.recipeBook.setOpen(RecipeBookTypes.CRAFTING, true)
        s.player.recipeBook.add(listOf(Pair(RecipeBookTestUtil.entry(1), 0)), false)
        val (screen, _) = openCrafting(s)
        val panel = panel(screen)
        val compass = s.registries.item[minecraft("compass")]!!
        val previous = compass.model
        val sizes = mutableListOf<Vec2f>()
        compass.model = object : ItemRender {
            override fun render(gui: GUIRenderer, offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?, size: Vec2f, stack: ItemStack, tints: RGBArray?) { sizes += Vec2f(size.x, size.y) }
            override fun render(offset: Vec3f, consumer: BlockVertexConsumer, stack: ItemStack, tints: RGBArray?) = Unit
        }
        try {
            panel.widget.tabSqueeze[0] = 7.5f
            panel.element.draw(Vec2f.EMPTY, Sink(), null, Int.MIN_VALUE, Int.MIN_VALUE)
        } finally {
            compass.model = previous
        }
        assertEquals(sizes.single().y, sizes.single().x * 1.1f, 1.0e-4f)
    }
    fun `search box draws the text field sprite and keeps its shadowed hint while empty`() {
        val s = createSession()
        s.player.recipeBook.setOpen(RecipeBookTypes.CRAFTING, true)
        val (screen, gui) = openCrafting(s)
        ScreenSpriteTestUtil.load(s, gui, FIELD, HIGHLIGHTED)
        val panel = panel(screen)
        val widget = panel.widget
        fun draw(mouseX: Int = Int.MIN_VALUE, mouseY: Int = Int.MIN_VALUE, keyboard: Boolean = false): RecordingGuiConsumer =
            RecordingGuiConsumer().also { panel.element.draw(Vec2f.EMPTY, it, null, mouseX, mouseY, RecipeBookElement.Focus(keyboard = keyboard)) }
        fun sprites(consumer: RecordingGuiConsumer) = ScreenSpriteTestUtil.drawn(gui, consumer, FIELD, HIGHLIGHTED).map { it.first }.distinct()
        val idle = draw()
        val frame = ScreenSpriteTestUtil.drawn(gui, idle, FIELD, HIGHLIGHTED)
        assertEquals(frame.map { it.first }.distinct(), listOf(FIELD))
        assertEquals(Pair(frame.minOf { it.second.start.x }, frame.minOf { it.second.start.y }), Pair(widget.panelX + 25.0f, widget.panelY + 13.0f))
        assertEquals(Pair(frame.maxOf { it.second.end.x }, frame.maxOf { it.second.end.y }), Pair(widget.panelX + 106.0f, widget.panelY + 27.0f))
        val hint = idle.chars.map { it.tint }.distinct()
        assertEquals(hint.size, 2, "hint and its shadow")

        val overX = widget.panelX + 30
        val overY = widget.panelY + 18
        assertEquals(sprites(draw(overX, overY)), listOf(HIGHLIGHTED), "hovered with the mouse")
        assertEquals(sprites(draw(overX, overY, keyboard = true)), listOf(FIELD), "the mouse does not hover in keyboard mode")

        widget.searchFocused = true
        val editing = draw()
        assertEquals(sprites(editing), listOf(HIGHLIGHTED))
        assertTrue(editing.chars.none { it.tint in hint }, "the empty focused field hides its hint while editing")
        widget.setSearch("a")
        assertTrue(draw().chars.none { it.tint in hint }, "no hint once text is typed")
    }

    fun `recipe book widgets request their cursor shapes`() {
        val s = createSession()
        s.player.recipeBook.setOpen(RecipeBookTypes.CRAFTING, true)
        val result = ItemSlotDisplay(s.registries.item.getId(s.registries.item[minecraft("stone")]!!))
        val display = ShapelessRecipeDisplay(emptyList(), result, EmptySlotDisplay)
        val entries = mutableListOf<Pair<RecipeBookEntry, Int>>()
        entries += Pair(RecipeBookTestUtil.entry(1, category = RecipeBookCategories.CRAFTING_EQUIPMENT, display = display), 0)
        entries += Pair(RecipeBookTestUtil.entry(2, group = 1, display = display), 0)
        entries += Pair(RecipeBookTestUtil.entry(3, group = 1, display = display), 0)
        for (id in 4..22) entries += Pair(RecipeBookTestUtil.entry(id, display = display), 0)
        s.player.recipeBook.add(entries, true)
        val (screen, gui) = openCrafting(s)
        val panel = panel(screen)
        val widget = panel.widget
        gui.widgetInput.setType(InputType.MOUSE)
        fun shape(x: Int, y: Int): CursorShapes {
            screen.onMouseMove(Vec2f(x.toFloat(), y.toFloat()), Vec2f(x.toFloat(), y.toFloat()))
            ContainerScreen::class.java.getDeclaredMethod("updateCursor").apply { isAccessible = true }.invoke(screen)
            gui.updateCursor()
            return gui.context.window.cursorShape
        }
        assertEquals(shape(widget.panelX + 30, widget.panelY + 18), CursorShapes.IBEAM)
        assertEquals(shape(widget.panelX + 115, widget.panelY + 18), CursorShapes.HAND)
        assertEquals(shape(RecipeBookLayout.tabX(widget.panelX) + 5, RecipeBookLayout.tabY(widget.panelY, 0) + 5), CursorShapes.ARROW)
        assertEquals(shape(RecipeBookLayout.tabX(widget.panelX) + 5, RecipeBookLayout.tabY(widget.panelY, 1) + 5), CursorShapes.HAND)
        assertEquals(shape(widget.buttonX(0) + 5, widget.buttonY(0) + 5), CursorShapes.HAND)
        assertEquals(shape(widget.panelX + 98, widget.panelY + 145), CursorShapes.HAND)
        assertEquals(shape(panel.toggleX + 5, panel.toggleY + 5), CursorShapes.HAND)
        val opener = widget.buttons.indexOfFirst { it.entries.size > 1 }
        assertTrue(opener >= 0)
        widget.openOverlay(opener, widget.buttonX(opener), widget.buttonY(opener))
        val overlay = widget.overlay!!
        assertEquals(shape(overlay.buttonX(0) + 5, overlay.buttonY(0) + 5), CursorShapes.HAND)
        assertEquals(shape(widget.panelX + 30, widget.panelY + 18), CursorShapes.ARROW)
    }

    fun `only the left mouse button focuses the recipe book search box`() {
        val s = createSession()
        s.player.recipeBook.setOpen(RecipeBookTypes.CRAFTING, true)
        val (screen, _) = openCrafting(s)
        val panel = panel(screen)
        val element = panel.element
        val widget = panel.widget
        panel.element.draw(Vec2f.EMPTY, Sink(), null, Int.MIN_VALUE, Int.MIN_VALUE)
        element.searchBox.model.setValue("abcdef")
        val x = widget.panelX + 27
        val y = widget.panelY + 18
        assertTrue(element.press(x, y, MouseButtons.RIGHT))
        assertFalse(widget.searchFocused)
        assertEquals(element.searchBox.model.cursor, 6)
        assertEquals(element.searchBox.model.selectionStart, 6)
        assertTrue(element.press(x, y, MouseButtons.MIDDLE))
        assertFalse(widget.searchFocused)
        assertEquals(element.searchBox.model.cursor, 6)
        val magnifierX = widget.panelX + 12
        assertTrue(element.press(magnifierX, y, MouseButtons.RIGHT))
        assertFalse(widget.searchFocused)
        assertTrue(element.press(magnifierX, y, MouseButtons.MIDDLE))
        assertFalse(widget.searchFocused)
        assertTrue(element.press(x, y, MouseButtons.LEFT))
        assertTrue(widget.searchFocused)
    }

    fun `the chat key drops only the character of its own key press in the recipe book`() {
        val s = createSession()
        s.player.recipeBook.setOpen(RecipeBookTypes.CRAFTING, true)
        val (screen, _) = openCrafting(s)
        val panel = panel(screen)
        val bindings = screen.guiRenderer.context.environment.profiles.controls.bindings
        val saved = bindings[ContainerGUIManager.CHAT]
        try {
            bindings[ContainerGUIManager.CHAT] = KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_T))
            screen.onKey(KeyCodes.KEY_T, KeyChangeTypes.PRESS)
            assertTrue(panel.widget.searchFocused)
            screen.onCharPress('t'.code)
            assertEquals(panel.widget.search, "")
            panel.widget.searchFocused = false
            screen.onKey(KeyCodes.KEY_T, KeyChangeTypes.PRESS)
            screen.onKey(KeyCodes.KEY_T, KeyChangeTypes.RELEASE)
            screen.onKey(KeyCodes.KEY_S, KeyChangeTypes.PRESS)
            screen.onCharPress('s'.code)
            assertEquals(panel.widget.search, "s")
        } finally {
            if (saved == null) bindings.remove(ContainerGUIManager.CHAT) else bindings[ContainerGUIManager.CHAT] = saved
        }
    }

    fun `focusing the focused search box delivers the stored composition again`() {
        val s = createSession()
        s.player.recipeBook.setOpen(RecipeBookTypes.CRAFTING, true)
        val gui = gui(s)
        val composition = Composition.convert("か", -1, 0)!!
        gui.preedit.route(composition)
        val menu = CraftingMenu(s, ContainerTestUtil.menuType("crafting"), null, 1)
        s.player.items.containers[1] = menu
        val screen = CraftingScreen(gui, menu)
        gui.gui.push(screen)
        val panel = panel(screen)
        val element = panel.element
        val widget = panel.widget
        var now = 0L
        val box = element.searchBox.model
        box.clock = { now }
        gui.widgetInput.setType(InputType.MOUSE)
        val x = widget.panelX + 30
        val y = widget.panelY + 18
        assertTrue(element.press(x, y, MouseButtons.LEFT))
        assertSame(box.preedit.composition, composition)
        now = 300
        assertFalse(box.preedit.caretShown())
        assertTrue(element.press(x, y, MouseButtons.LEFT))
        assertSame(box.preedit.composition, composition)
        assertTrue(box.preedit.caretShown())
    }

    fun `search box without its sprites draws the plain frame`() {
        val s = createSession()
        s.player.recipeBook.setOpen(RecipeBookTypes.CRAFTING, true)
        val (screen, _) = openCrafting(s)
        val panel = panel(screen)
        val events = mutableListOf<String>()
        panel.element.draw(Vec2f.EMPTY, Sink(events), null, Int.MIN_VALUE, Int.MIN_VALUE)
        fun framed(border: String) = events.zipWithNext().contains(Pair(border, "fill:000000FF"))
        assertTrue(framed("fill:A0A0A0FF"), events.toString())
        assertFalse(framed("fill:FFFFFFFF"), events.toString())
        panel.widget.searchFocused = true
        events.clear()
        panel.element.draw(Vec2f.EMPTY, Sink(events), null, Int.MIN_VALUE, Int.MIN_VALUE)
        assertTrue(framed("fill:FFFFFFFF"), events.toString())
        assertFalse(framed("fill:A0A0A0FF"), events.toString())
    }
    fun `wide panel draws after screen widgets and before the carried item`() {
        val s = createSession()
        s.player.recipeBook.setOpen(RecipeBookTypes.CRAFTING, true)
        s.player.recipeBook.add(listOf(Pair(RecipeBookTestUtil.entry(1), 0)), true)
        val menu = CraftingMenu(s, ContainerTestUtil.menuType("crafting"), null, 1)
        val screen = OrderScreen(gui(s), menu).also { it.onOpen() }
        val events = mutableListOf<String>()
        screen.forceRender(Vec2f.EMPTY, Sink(events), null)
        val foreground = events.indexOf("fill:040506FF")
        val panel = events.indexOf("fill:000000FF")
        assertTrue(foreground >= 0 && panel > foreground, events.toString())
    }
    private companion object {
        const val FIELD = "widget/text_field"
        const val HIGHLIGHTED = "widget/text_field_highlighted"
    }
    private class OrderScreen(gui: GUIRenderer, menu: CraftingMenu) : ContainerScreen<CraftingMenu>(gui, menu, 176, 166) {
        val book = RecipeBookPanel(this, RecipeBookWidget.ToggleAnchor.CRAFTING, false)
        override val recipeBook get() = book
        override fun drawBackground(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int) {
            canvas.hud.fill(0, 0, 1, 1, 0xFF010203.toInt())
        }
        override fun drawForeground(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int) {
            canvas.hud.fill(0, 1, 1, 2, 0xFF040506.toInt())
        }
    }
}
