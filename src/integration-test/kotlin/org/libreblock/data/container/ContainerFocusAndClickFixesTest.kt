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

package org.libreblock.data.container

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.observer.map.MapObserver.Companion.observeMap
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.options.OptionKeys
import org.libreblock.data.Trade
import org.libreblock.data.container.creative.CreativeTabs
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.creative.withGui
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.types.*
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.animal.horse.Horse
import org.libreblock.data.entities.entities.animal.horse.Llama
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.registries.registries.synced.KnownPackRepository
import org.libreblock.data.registries.registries.synced.SyncedRegistryCollector
import org.libreblock.data.text.*
import org.libreblock.data.text.events.click.ChangePageClickEvent
import org.libreblock.data.text.events.click.ClickEvent
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.events.input.KeyInputEvent
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.code.CodePointRenderer
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.container.*
import org.libreblock.gui.rendering.gui.gui.screen.container.recipe.RecipeBookElement
import org.libreblock.gui.rendering.gui.gui.screen.edit.LecternScreen
import org.libreblock.gui.rendering.gui.gui.screen.edit.PageButtonElement
import org.libreblock.gui.rendering.gui.test.RecordingGuiConsumer
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.GuiMeshCache
import org.libreblock.gui.rendering.gui.mesh.consumer.CharVertexConsumer
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.input.interaction.InteractionManagerKeys
import org.libreblock.gui.rendering.input.key.manager.InputManager
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.window.CursorModes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.libreblock.input.interaction.InteractionSpecUtil
import org.libreblock.input.interaction.InteractionSpecUtil.packets
import org.libreblock.protocol.network.session.play.PacketTestUtil.assertNoPacket
import org.libreblock.protocol.network.session.play.PacketTestUtil.assertPacket
import org.libreblock.protocol.network.session.play.PacketTestUtil.test
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.c2s.play.TradeC2SP
import org.libreblock.protocol.packets.c2s.play.block.BlockInteractC2SP
import org.libreblock.protocol.packets.c2s.play.container.CloseContainerC2SP
import org.libreblock.protocol.packets.c2s.play.container.ContainerButtonC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.PunchC2SP
import org.libreblock.protocol.packets.c2s.play.recipe.RecipeBookC2SP
import org.libreblock.protocol.packets.s2c.play.container.CloseContainerS2CP
import org.libreblock.protocol.packets.s2c.play.container.OpenContainerS2CP
import org.libreblock.protocol.packets.s2c.play.recipes.RecipesS2CP
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.play.*
import org.libreblock.recipes.book.*
import org.libreblock.tags.*
import org.libreblock.test.testInfiniteMaterials
import org.testng.Assert.*
import org.testng.annotations.Test

/** Keyboard focus, click and display rules of spec inventory/containers. */
@Test(groups = ["container"])
class ContainerFocusAndClickFixesTest {
    private fun PlaySession.item(name: String, count: Int = 1, components: ItemComponents = ItemComponents.EMPTY) = ItemStack(registries.item[minecraft(name)]!!, count, components = components)
    private fun PlaySession.id(name: String) = registries.item.getId(registries.item[minecraft(name)]!!)

    private fun gui(session: PlaySession): GUIRenderer = GuiRenderTestUtil.create(session).apply { context::input.forceSet(InputManager(context)) }

    private fun GUIRenderer.hold(key: KeyCodes, down: Boolean) {
        @Suppress("UNCHECKED_CAST")
        val pressed = InputManager::class.java.getDeclaredField("pressed").apply { isAccessible = true }.get(context.input) as MutableSet<KeyCodes>
        if (down) pressed += key else pressed -= key
    }

    private fun ContainerScreen<*>.key(key: KeyCodes, type: KeyChangeTypes = KeyChangeTypes.PRESS) = onKey(key, type)

    private fun invoke(screen: Any, name: String, vararg args: Any): Any? = generateSequence<Class<*>>(screen.javaClass) { it.superclass }
        .firstNotNullOf { type -> type.declaredMethods.firstOrNull { it.name == name && it.parameterCount == args.size } }.apply { isAccessible = true }.invoke(screen, *args)

    fun `stonecutter recipes take arrow focus, scroll into view, activate on Return and lose focus on a rebuild`() {
        val s = createSession()
        s.player.items.recipes.stonecutter = List(16) { RecipesS2CP.StonecutterRecipe(Codecs.IdSet(null, intArrayOf(s.id("stone"))), ItemSlotDisplay(s.id("stone_slab"))) }
        val menu = StonecutterMenu(s, ContainerTestUtil.menuType("stonecutter"), null, 5).also { s.player.items.containers[5] = it }
        menu.setItem(0, s.item("stone"))
        val gui = gui(s)
        val screen = StonecutterScreen(gui, menu).apply { onOpen() }
        val canvas = ContainerSprites.Canvas(HudCanvas(gui, Vec2f.EMPTY, GuiMeshCache(gui.context, gui.halfSize), null))
        invoke(screen, "drawBackground", canvas, 0, 0)
        screen.key(KeyCodes.KEY_TAB)
        screen.tabOrder.focus(StonecutterScreen.RecipeFocus(8))
        screen.key(KeyCodes.KEY_DOWN)
        assertEquals(screen.tabOrder.focused, StonecutterScreen.RecipeFocus(12))
        assertEquals(screen.scrollAmount, 18.0)
        screen.key(KeyCodes.KEY_RIGHT)
        assertEquals(invoke(screen, "focusedTarget"), Pair(screen.left + 52 + 16 + 2, screen.top + 15 + 54 - 18 - 2))
        screen.key(KeyCodes.KEY_ENTER)
        assertEquals(menu.selected, 13)
        assertTrue(s.test().take() is ContainerButtonC2SP)
        menu.setItem(0, s.item("granite"))
        invoke(screen, "drawBackground", canvas, 0, 0)
        assertNull(screen.tabOrder.focused)
    }

    fun `a repeat of the inventory key closes the screen`() {
        val s = createSession()
        val screen = PlayerInventoryScreen(gui(s), ContainerTestUtil.createInventory(s)).apply { onOpen() }
        assertTrue(screen.key(KeyCodes.KEY_E, KeyChangeTypes.REPEAT))
        assertTrue(screen.canPop)
    }

    /** A held key sends one press and then only repeats, until its release. */
    private fun ContainerScreen<*>.hold(key: KeyCodes, repeats: Int = 2) {
        key(key)
        repeat(repeats) { key(key, KeyChangeTypes.REPEAT) }
        key(key, KeyChangeTypes.RELEASE)
    }

    fun `a held Return or trade key presses a trade button again, a slot only once`() {
        val s = createSession()
        val menu = MerchantMenu(s, ContainerTestUtil.menuType("merchant"), null, 6).also { s.player.items.containers[6] = it }
        menu.update(List(3) { Trade(s.item("emerald"), s.item("bread"), null, true, 0, 12, 1, 0, 0.0f, 0) }, 1, 0, true, false)
        val screen = MerchantScreen(gui(s), menu).apply { onOpen() }
        fun trades() = generateSequence { s.test().take() }.filterIsInstance<TradeC2SP>().map { it.id }.toList()
        screen.key(KeyCodes.KEY_TAB)
        screen.tabOrder.focus(MerchantScreen.TradeFocus(1))
        trades()
        screen.hold(KeyCodes.KEY_ENTER)
        assertEquals(trades(), listOf(1, 1, 1))
        screen.hold(KeyCodes.KEY_R)
        assertEquals(trades(), listOf(1, 1, 1))

        val inv = ContainerTestUtil.createInventory(s)
        inv.setItem(36, s.item("stone", 3))
        val sent = ArrayList<Triple<Int, Int, Int>>()
        val input = ContainerInput(inv) { slot, button, mode -> sent += Triple(slot, button, mode) }
        for (repeat in listOf(false, true, true)) input.keyPress(KeyCodes.KEY_ENTER, repeat, inv.slots[36], null, ContainerInput.Modifiers(), 0L, selection = true)
        assertEquals(sent, listOf(Triple(36, 0, Container.PICKUP)))
        sent.clear()
        for (repeat in listOf(false, true, true)) input.keyPress(KeyCodes.KEY_Q, repeat, null, inv.slots[36], ContainerInput.Modifiers(), 0L, drop = true)
        assertEquals(sent, List(3) { Triple(36, 0, Container.THROW) })
    }

    fun `arrow presses run the key steps, so Return after moving away and back is no double press`() {
        val s = createSession()
        val inv = ContainerTestUtil.createInventory(s)
        val screen = PlayerInventoryScreen(gui(s), inv).apply { onOpen() }
        screen.key(KeyCodes.KEY_TAB)
        screen.tabOrder.focus(inv.slots[36])
        screen.key(KeyCodes.KEY_ENTER)
        screen.key(KeyCodes.KEY_ENTER, KeyChangeTypes.RELEASE)
        screen.key(KeyCodes.KEY_RIGHT)
        screen.key(KeyCodes.KEY_LEFT)
        assertSame(screen.focusedSlot, inv.slots[36])
        screen.key(KeyCodes.KEY_ENTER)
        assertFalse(screen.input.doublePress)
    }

    fun `drop key sends mode 4 while carrying and shift double-click collects only the clicked slot's container`() {
        val s = createSession()
        val inv = ContainerTestUtil.createInventory(s)
        val sent = ArrayList<Triple<Int, Int, Int>>()
        val input = ContainerInput(inv) { slot, button, mode -> sent += Triple(slot, button, mode) }
        inv.floating = s.item("stone")
        input.keyPress(KeyCodes.KEY_Q, false, null, inv.slots[36].also { inv.setItem(36, s.item("stone", 3)) }, ContainerInput.Modifiers(), 0L, drop = true)
        assertEquals(sent, listOf(Triple(36, 0, Container.THROW)))

        inv.floating = null
        sent.clear()
        for (slot in listOf(1, 9, 10)) inv.setItem(slot, s.item("oak_planks"))
        inv.lastQuickMoved = s.item("oak_planks")
        val shift = ContainerInput.Modifiers(shift = true)
        input.press(0, inv.slots[9], false, shift, 0L)
        input.release(0, inv.slots[9], false, shift)
        input.press(0, inv.slots[9], false, shift, 10L)
        sent.clear()
        input.release(0, inv.slots[9], false, shift)
        assertEquals(sent.map { it.first }, listOf(9, 10))
    }

    fun `shift double-click collects the brewing fuel that was just shift-clicked`() {
        val s = createSession()
        s.registries.misc.rawUpdate(mapOf("item_components" to mapOf("minecraft:blaze_powder" to mapOf("minecraft:brewing_fuel" to mapOf("uses" to 1)))), s.registries)
        val menu = BrewingStandMenu(s, ContainerTestUtil.menuType("brewing_stand"), null, 1)
        for (slot in listOf(5, 6)) menu.setItem(slot, s.item("blaze_powder"))
        val input = ContainerInput(menu)
        val shift = ContainerInput.Modifiers(shift = true)
        for (time in listOf(0L, 10L)) {
            input.press(0, menu.slots[5], false, shift, time)
            assertEquals(menu[4]?.count, 1)
            input.release(0, menu.slots[5], false, shift)
        }
        assertEquals(menu[4]?.count, 2)
        assertNull(menu[6])
    }

    fun `the repeat trade key works on a mouse button`() {
        val s = createSession()
        val menu = MerchantMenu(s, ContainerTestUtil.menuType("merchant"), null, 6).also { s.player.items.containers[6] = it }
        menu.update(List(2) { Trade(s.item("emerald"), s.item("bread"), null, true, 0, 12, 1, 0, 0.0f, 0) }, 1, 0, true, false)
        menu.selectTrade(1)
        s.test().take()
        val gui = gui(s)
        val screen = MerchantScreen(gui, menu).apply { onOpen() }
        val bindings = gui.context.environment.profiles.controls.bindings
        val name = OptionKeys.BINDINGS["key.repeatRecipeOrTrade"]!!
        val saved = bindings[name]
        try {
            bindings[name] = KeyBinding(KeyActions.PRESS to setOf(KeyCodes.MOUSE_BUTTON_4))
            screen.onMouseAction(Vec2f.EMPTY, MouseButtons[KeyCodes.MOUSE_BUTTON_4]!!, MouseActions.PRESS, 1)
            assertEquals((s.test().take() as TradeC2SP).id, 1)
        } finally {
            if (saved == null) bindings.remove(name) else bindings[name] = saved
        }
    }

    fun `a one-slot drag previews its placed count while the carried stack stays whole`() {
        val s = createSession()
        val chest = ContainerTestUtil.createChest(s)
        chest.floating = s.item("stone", 10)
        val input = ContainerInput(chest) { _, _, _ -> }
        input.press(0, chest.slots[0], false, ContainerInput.Modifiers(), 0L)
        input.drag(chest.slots[0])
        assertEquals(input.dragSlots, setOf(chest.slots[0]))
        assertEquals(input.preview(chest.slots[0]), 10)
        assertEquals(input.carriedCount(), 10)
        input.endDrag()
    }

    fun `scroll lists take the wheel only inside their list rectangle`() {
        val s = createSession()
        val gui = gui(s)
        fun wheel(screen: ContainerScreen<*>, x: Int, y: Int) = screen.onScroll(Vec2f((screen.left + x).toFloat(), (screen.top + y).toFloat()), Vec2f(0f, -1f))

        val loom = LoomMenu(s, ContainerTestUtil.menuType("loom"), null, 4).also { s.player.items.containers[4] = it }
        loom.setItem(2, s.item("flower_banner_pattern", 1, ItemComponents(added = mapOf(ItemRules.PROVIDES_BANNER_PATTERNS to Codecs.IdSet(null, IntArray(20) { it })))))
        loom.setItem(0, s.item("white_banner"))
        loom.setItem(1, s.item("red_dye"))
        assertEquals(loom.selectable.size, 20)
        val loomScreen = LoomScreen(gui, loom).apply { onOpen() }
        for ((x, y) in listOf(60 to 13, 115 to 68)) {
            loomScreen.scroll.amount = 0.0
            assertTrue(wheel(loomScreen, x, y))
            assertEquals(loomScreen.scrollAmount, 14.0, "loom $x $y")
        }
        for ((x, y) in listOf(59 to 13, 116 to 13, 60 to 12, 60 to 69, 119 to 20)) {
            loomScreen.scroll.amount = 0.0
            assertFalse(wheel(loomScreen, x, y))
            assertEquals(loomScreen.scrollAmount, 0.0, "loom $x $y")
        }

        s.player.items.recipes.stonecutter = List(16) { RecipesS2CP.StonecutterRecipe(Codecs.IdSet(null, intArrayOf(s.id("stone"))), ItemSlotDisplay(s.id("stone_slab"))) }
        val cutter = StonecutterMenu(s, ContainerTestUtil.menuType("stonecutter"), null, 5).also { s.player.items.containers[5] = it }
        cutter.setItem(0, s.item("stone"))
        val cutterScreen = StonecutterScreen(gui, cutter).apply { onOpen() }
        for ((x, y) in listOf(52 to 15, 115 to 68)) {
            cutterScreen.scroll.amount = 0.0
            assertTrue(wheel(cutterScreen, x, y))
            assertEquals(cutterScreen.scrollAmount, 18.0, "stonecutter $x $y")
        }
        for ((x, y) in listOf(51 to 15, 116 to 15, 52 to 14, 52 to 69, 119 to 20)) {
            cutterScreen.scroll.amount = 0.0
            assertFalse(wheel(cutterScreen, x, y))
            assertEquals(cutterScreen.scrollAmount, 0.0, "stonecutter $x $y")
        }

        val merchant = MerchantMenu(s, ContainerTestUtil.menuType("merchant"), null, 6).also { s.player.items.containers[6] = it }
        merchant.update(List(10) { Trade(s.item("emerald"), s.item("bread"), null, true, 0, 12, 1, 0, 0.0f, 0) }, 1, 0, true, false)
        for ((x, y, expected) in listOf(Triple(5, 18, 20.0), Triple(92, 156, 20.0), Triple(4, 18, 0.0), Triple(93, 18, 0.0), Triple(5, 17, 0.0), Triple(5, 157, 0.0), Triple(94, 30, 0.0))) {
            val screen = MerchantScreen(gui, merchant).apply { onOpen() }
            assertEquals(wheel(screen, x, y), expected > 0.0, "merchant $x $y")
            assertEquals(screen.scrollAmount, expected, "merchant $x $y")
        }
    }

    fun `scroll lists sync their inputs before the wheel moves them`() {
        val s = createSession()
        val gui = gui(s)
        fun wheel(screen: ContainerScreen<*>, x: Int, y: Int, amount: Float) = screen.onScroll(Vec2f((screen.left + x).toFloat(), (screen.top + y).toFloat()), Vec2f(0f, amount))

        val recipe = { input: String -> RecipesS2CP.StonecutterRecipe(Codecs.IdSet(null, intArrayOf(s.id(input))), ItemSlotDisplay(s.id("stone_slab"))) }
        s.player.items.recipes.stonecutter = List(16) { recipe("stone") } + List(16) { recipe("granite") }
        val cutter = StonecutterMenu(s, ContainerTestUtil.menuType("stonecutter"), null, 5).also { s.player.items.containers[5] = it }
        cutter.setItem(0, s.item("stone"))
        val cutterScreen = StonecutterScreen(gui, cutter).apply { onOpen() }
        assertTrue(wheel(cutterScreen, 60, 20, -1f))
        assertEquals(cutterScreen.scrollAmount, 18.0)
        // A new input rebuilds the list at the top before this wheel applies, so the next redraw keeps the wheel's offset.
        cutter.setItem(0, s.item("granite"))
        assertTrue(wheel(cutterScreen, 60, 20, -1f))
        assertEquals(cutterScreen.scrollAmount, 18.0)
        invoke(cutterScreen, "syncInput")
        assertEquals(cutterScreen.scrollAmount, 18.0)

        val merchant = MerchantMenu(s, ContainerTestUtil.menuType("merchant"), null, 6).also { s.player.items.containers[6] = it }
        val trades = { count: Int -> List(count) { Trade(s.item("emerald"), s.item("bread"), null, true, 0, 12, 1, 0, 0.0f, 0) } }
        merchant.update(trades(10), 1, 0, true, false)
        val merchantScreen = MerchantScreen(gui, merchant).apply { onOpen() }
        repeat(4) { assertTrue(wheel(merchantScreen, 20, 30, -1f)) }
        assertEquals(merchantScreen.scrollAmount, 61.0)
        // Eight offers leave a maximum of 21: the wheel clamps to it first, then one notch up gives 1.
        merchant.update(trades(8), 1, 0, true, false)
        assertTrue(wheel(merchantScreen, 20, 30, 1f))
        assertEquals(merchantScreen.scrollAmount, 1.0)
    }

    fun `drag preview turns yellow only when capped`() {
        val s = createSession()
        val chest = ContainerTestUtil.createChest(s)
        chest.setItem(0, s.item("stone", 63))
        for ((carried, button, color) in listOf(Triple(2, 1, HudCanvas.WHITE), Triple(10, 0, ContainerScreen.CAPPED_COUNT))) {
            chest.floating = s.item("stone", carried)
            val input = ContainerInput(chest) { _, _, _ -> }
            input.press(button, chest.slots[0], false, ContainerInput.Modifiers(), 0L)
            input.drag(chest.slots[0])
            input.drag(chest.slots[1])
            val item = ContainerScreen.slotPlan(chest.slots[0], 0, 0, false, input.preview(chest.slots[0]), chest.floating).filterIsInstance<Draw.Item>().single()
            assertEquals(Pair(item.count, item.countColor), Pair(64, color))
            input.endDrag()
        }
    }

    fun `wrapped tooltip lines keep their styling and the bundle more cell counts hidden items`() {
        val text = BaseComponent(TextComponent("aaaa bbbb", ChatColors.AQUA, FormattingCodes.set().apply { add(FormattingCodes.ITALIC) }))
        val lines = ContainerTooltips.wrapText(text, 30) { it.message.length * 6 }
        assertEquals(lines.map { it.message }, listOf("aaaa", "bbbb"))
        assertTrue(lines.all { it is TextComponent && it.color == ChatColors.AQUA && FormattingCodes.ITALIC in it.formatting })

        val s = createSession()
        val bundle = s.item("bundle", 1, ItemComponents(added = mapOf(ItemRules.BUNDLE_CONTENTS to List(13) { s.item("stone", 2) })))
        assertEquals(ContainerTooltips.bundlePreview(s, bundle)!!.hidden, 10)
    }

    fun `mount slots take only items that mount can equip`() {
        val s = createSession()
        val type = s.registries.entityType[minecraft("horse")]!!
        s.tags = TagManager(mapOf(MinecraftTagTypes.ENTITY_TYPE to TagList(mapOf(HorseMenu.CAN_WEAR_HORSE_ARMOR to Tag<RegistryItem>(setOf(type))))))
        val horse = HorseMenu(s, 2, 0, Horse(s, type, EntityData(s), Vec3d.EMPTY, EntityRotation.EMPTY))
        assertFalse(horse.slots[1].mayPlace(s.item("white_carpet")))
        assertTrue(horse.slots[1].mayPlace(s.item("iron_horse_armor")))
        val llama = HorseMenu(s, 2, 0, Llama(s, s.registries.entityType[minecraft("llama")]!!, EntityData(s), Vec3d.EMPTY, EntityRotation.EMPTY))
        assertTrue(llama.slots[1].mayPlace(s.item("white_carpet")))
        assertFalse(llama.slots[1].mayPlace(s.item("iron_horse_armor")))
    }

    fun `player armour slots take only items the player may equip`() {
        val s = createSession()
        val inv = ContainerTestUtil.createInventory(s)
        fun helmet(allowed: String) = s.item("iron_helmet", 1, ItemComponents(added = mapOf(ItemRules.EQUIPPABLE to mapOf("slot" to "head", "allowed_entities" to allowed))))
        assertTrue(inv.slots[5].mayPlace(s.item("iron_helmet")))
        assertTrue(inv.slots[5].mayPlace(helmet("minecraft:player")))
        assertFalse(inv.slots[5].mayPlace(helmet("minecraft:horse")))
    }

    fun `lectern screen gets initial keyboard focus from its first visible control`() {
        val s = createSession()
        val lectern = LecternMenu(s, ContainerTestUtil.menuType("lectern"), null, 5).also { s.player.items.containers[5] = it }
        fun book(pages: Int) = s.item("writable_book", 1, ItemComponents(added = mapOf(LecternState.WRITABLE_BOOK_CONTENT to mapOf("pages" to List(pages) { "p$it" }))))
        lectern.setItem(0, book(3))
        val gui = gui(s)
        gui.widgetInput.setType(InputType.KEYBOARD_TAB)
        val screen = LecternScreen(gui, lectern)
        screen.forceSilentApply()
        val first = screen.narratables().first().element
        assertTrue(first is PageButtonElement && first.forward)
        assertSame(screen.focused?.element, first)
    }

    fun `change_page in a lectern asks the server and keeps the page`() {
        val s = createSession()
        val lectern = LecternMenu(s, ContainerTestUtil.menuType("lectern"), null, 5).also { s.player.items.containers[5] = it }
        lectern.setItem(0, s.item("writable_book", 1, ItemComponents(added = mapOf(LecternState.WRITABLE_BOOK_CONTENT to mapOf("pages" to List(9) { "p$it" })))))
        lectern.setData(0, 2)
        val screen = LecternScreen(gui(s), lectern)
        screen.tick()
        val click = LecternScreen::class.java.getDeclaredMethod("click", ClickEvent::class.java).apply { isAccessible = true }
        s.assertNoPacket()
        click.invoke(screen, ChangePageClickEvent(5))
        val packet = s.test().take() as ContainerButtonC2SP
        assertEquals(ContainerButtonC2SP::class.java.getDeclaredField("buttonId").apply { isAccessible = true }.get(packet), 104)
        screen.tick()
        assertEquals(screen.model.page, 2)
        click.invoke(screen, ChangePageClickEvent(3))
        s.assertNoPacket()
        lectern.setData(0, 4)
        screen.tick()
        assertEquals(screen.model.page, 4)
    }

    fun `lectern book swap clamps the shown page, not data slot 0`() {
        val s = createSession()
        val lectern = LecternMenu(s, ContainerTestUtil.menuType("lectern"), null, 5).also { s.player.items.containers[5] = it }
        fun book(pages: Int) = s.item("writable_book", 1, ItemComponents(added = mapOf(LecternState.WRITABLE_BOOK_CONTENT to mapOf("pages" to List(pages) { "p$it" }))))
        lectern.setItem(0, book(3))
        lectern.setData(0, 5)
        val screen = LecternScreen(gui(s), lectern)
        screen.tick()
        assertEquals(screen.model.page, 2)
        lectern.setItem(0, book(10))
        lectern.setData(0, 5)
        screen.tick()
        assertEquals(screen.model.page, 2)
    }

    fun `lectern book swap clamps the existing shown page and does not re-read data slot 0`() {
        val s = createSession()
        val lectern = LecternMenu(s, ContainerTestUtil.menuType("lectern"), null, 5).also { s.player.items.containers[5] = it }
        fun book(pages: Int) = s.item("writable_book", 1, ItemComponents(added = mapOf(LecternState.WRITABLE_BOOK_CONTENT to mapOf("pages" to List(pages) { "p$it" }))))
        lectern.setItem(0, book(5))
        lectern.setData(0, 4)
        val screen = LecternScreen(gui(s), lectern)
        screen.tick()
        assertEquals(screen.model.page, 4)
        val changes = lectern.pageChanges
        lectern.setItem(0, book(2))
        lectern.setData(0, 4)
        assertEquals(lectern.pageChanges, changes)
        screen.tick()
        assertEquals(screen.model.page, 1)
        lectern.setItem(0, book(5))
        screen.tick()
        assertEquals(screen.model.page, 1)
    }

    fun `the tooltip is drawn in its own layer, rebuilt only when it changes`() {
        val s = createSession()
        val gui = gui(s)
        var size = 0
        val screen = object : ChestScreen(gui, ContainerTestUtil.createChest(s)) {
            override fun drawTooltip(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int, effectTooltip: List<ChatComponent>?) {
                if (size > 0) canvas.hud.fill(0, 0, size, size, 0xFF123456.toInt())
            }
        }.apply { onOpen() }
        var calls = 0
        val sink = object : GuiVertexConsumer {
            override fun ensureSize(primitives: Int) = Unit
            override fun addQuad(startX: Float, startY: Float, endX: Float, endY: Float, texture: ShaderTexture, uvStartX: Float, uvStartY: Float, uvEndX: Float, uvEndY: Float, tint: RGBAColor, options: GUIVertexOptions?) { calls++ }
            override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?, glintUV: FloatArray?) { calls++ }
            override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) { calls++ }
            override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) { calls++ }
        }
        val layer = screen.tooltipLayer.element
        fun layer() = GuiMeshCache(gui.context, gui.halfSize).also { layer.render(Vec2f.EMPTY, it, null) }.data.size

        screen.forceRender(Vec2f.EMPTY, sink, null)
        val withoutTooltip = calls
        assertEquals(layer(), 0)

        size = 4
        calls = 0
        screen.forceRender(Vec2f.EMPTY, sink, null)
        assertEquals(calls, withoutTooltip)
        assertFalse(layer.cacheUpToDate)
        val drawn = layer()
        assertTrue(drawn > 0)
        assertTrue(layer.cacheUpToDate)

        screen.forceRender(Vec2f.EMPTY, sink, null)
        assertTrue(layer.cacheUpToDate)

        size = 8
        screen.forceRender(Vec2f.EMPTY, sink, null)
        assertFalse(layer.cacheUpToDate)
        assertEquals(layer(), drawn)
    }

    /** Colours are bits in a float and mostly not a number: two of them compare as equal. */
    fun `a tooltip that only changes its colour is rebuilt`() {
        val s = createSession()
        val gui = gui(s).apply { context.font = NO_GLYPHS }
        var color = 0xFFFFFFFF.toInt()
        val screen = object : ChestScreen(gui, ContainerTestUtil.createChest(s)) {
            override fun drawTooltip(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int, effectTooltip: List<ChatComponent>?) = canvas.hud.fill(0, 0, 4, 4, color)
        }.apply { onOpen() }
        val layer = screen.tooltipLayer.element
        fun frame() {
            screen.cacheUpToDate = false
            screen.render(Vec2f.EMPTY, GuiMeshCache(gui.context, gui.halfSize), null)
        }
        fun layer() = GuiMeshCache(gui.context, gui.halfSize).also { layer.render(Vec2f.EMPTY, it, null) }
        frame()
        layer()
        frame()
        assertTrue(layer.cacheUpToDate)
        color = 0xFFFFFF55.toInt()
        frame()
        assertFalse(layer.cacheUpToDate)
    }

    fun `an open container is drawn again only when something changed`() {
        val s = createSession()
        val gui = gui(s).apply { context.font = NO_GLYPHS }
        val container = ContainerTestUtil.createChest(s)
        var draws = 0
        val screen = object : ChestScreen(gui, container) {
            override fun drawTooltip(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int, effectTooltip: List<ChatComponent>?) { draws++ }
        }.apply { onOpen() }
        fun frame() {
            screen.drawAsync()
            screen.render(Vec2f.EMPTY, GuiMeshCache(gui.context, gui.halfSize), null)
        }
        repeat(2) { frame() }
        draws = 0
        repeat(5) { frame() }
        assertEquals(draws, 0)
        container.setItem(3, s.item("bread"))
        repeat(3) { frame() }
        assertEquals(draws, 1)
        s.player.items.inventory.setItem(40, s.item("emerald"))
        repeat(3) { frame() }
        assertEquals(draws, 2)
    }

    fun `an open container follows the drag, also when no mouse move is behind it`() {
        val s = createSession()
        val gui = gui(s).apply { context.font = NO_GLYPHS }
        val container = ContainerTestUtil.createChest(s)
        container.floating = s.item("stone", 10)
        var draws = 0
        val screen = object : ChestScreen(gui, container) {
            override fun drawTooltip(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int, effectTooltip: List<ChatComponent>?) { draws++ }
        }.apply { onOpen() }
        fun redraws(name: String, change: () -> Unit) {
            change()
            draws = 0
            repeat(3) {
                screen.drawAsync()
                screen.render(Vec2f.EMPTY, GuiMeshCache(gui.context, gui.halfSize), null)
            }
            assertEquals(draws, 1, name)
        }
        redraws("the start") { screen.cacheUpToDate = false }
        redraws("the press") { screen.input.press(0, container.slots[0], false, ContainerInput.Modifiers(), 0L) }
        redraws("the first slot") { screen.input.drag(container.slots[0]) }
        redraws("the second slot") { screen.input.drag(container.slots[1]) }
        redraws("the third slot") { screen.input.drag(container.slots[2]) }
        redraws("a slot that no longer fits") { container.setItem(1, s.item("bread")) }
        assertEquals(screen.input.dragSlots.map { it.index }, listOf(0, 2))
        redraws("the end") { screen.input.endDrag() }
    }

    fun `discounted single-item cost draws its struck-through count 1`() {
        val s = createSession()
        val emerald = s.item("emerald")
        val plan = MerchantScreen.buttonPlan(Trade(emerald, s.item("bread"), null, true, 0, 12, 1, 1, 0.0f, 0), 0, 0, false)
        assertEquals(plan.subList(1, 5), listOf(
            Draw.Item(emerald, 5, 1, count = 1),
            Draw.Count(1, 5, 1),
            plan[3],
            Draw.Count(2, 19, 1),
        ))
        assertEquals((plan[3] as Draw.Sprite).path, "container/villager/discount_strikethrough")
    }

    fun `a hidden tooltip shows no bundle preview`() {
        val s = createSession()
        val contents = ItemRules.BUNDLE_CONTENTS to listOf(s.item("stone"))
        assertNotNull(ContainerTooltips.bundlePreview(s, s.item("bundle", 1, ItemComponents(added = mapOf(contents)))))
        val hidden = ItemComponents(added = mapOf(contents, ContainerTooltips.TOOLTIP_DISPLAY to mapOf("hide_tooltip" to true)))
        assertNull(ContainerTooltips.bundlePreview(s, s.item("bundle", 1, hidden)))
    }

    fun `merchant trade button tooltips are not wrapped`() {
        val s = createSession()
        val menu = MerchantMenu(s, ContainerTestUtil.menuType("merchant"), null, 6).also { s.player.items.containers[6] = it; s.player.items.opened = it }
        val output = s.item("bread", 1, ItemComponents(added = mapOf(minecraft("custom_name") to "A very long trade result name that is far wider than the wrap width")))
        menu.update(listOf(Trade(s.item("emerald"), output, null, true, 0, 12, 1, 0, 0.0f, 0)), 1, 0, true, false)
        val gui = gui(s)
        val screen = MerchantScreen(gui, menu).apply { onOpen() }
        val rows = HashSet<Float>()
        val sink = object : GuiVertexConsumer {
            override fun ensureSize(primitives: Int) = Unit
            override fun addQuad(startX: Float, startY: Float, endX: Float, endY: Float, texture: ShaderTexture, uvStartX: Float, uvStartY: Float, uvEndX: Float, uvEndY: Float, tint: RGBAColor, options: GUIVertexOptions?) = Unit
            override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?, glintUV: FloatArray?) = Unit
            override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) = Unit
            override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) { rows += start.y }
        }
        val canvas = ContainerSprites.Canvas(HudCanvas(gui, Vec2f.EMPTY, sink, null))
        assertEquals(invoke(screen, "drawExtraTooltip", canvas, screen.left + 75, screen.top + 23), true)
        assertTrue(rows.maxOrNull()!! - rows.minOrNull()!! <= 1.0f)
    }

    fun `bundle selected item name sits above the grid without moving it`() {
        val s = createSession()
        val gui = gui(s)
        val canvas = ContainerSprites.Canvas(HudCanvas(gui, Vec2f.EMPTY, NoVertices, null))
        val bundle = s.item("bundle", 1, ItemComponents(added = mapOf(ItemRules.BUNDLE_CONTENTS to List(3) { s.item("stone") })))
        fun positions(selected: Int) = ArrayList<Pair<Int, Int>>().also { out -> ContainerTooltips.drawItemTooltip(canvas, s, bundle, 20, 20, selectedBundleIndex = selected) { _, x, y -> out += Pair(x, y) } }
        val plain = positions(-1)
        assertEquals(plain.size, 3)
        assertEquals(positions(0), plain)
    }

    fun `merchant refill takes payment stacks whose item and components satisfy the cost`() {
        val s = createSession()
        val menu = MerchantMenu(s, ContainerTestUtil.menuType("merchant"), null, 6).also { s.player.items.containers[6] = it }
        menu.update(listOf(Trade(s.item("emerald"), s.item("bread"), null, true, 0, 12, 1, 0, 0.0f, 0)), 1, 0, true, false)
        menu.setItem(3, s.item("emerald", 5, ItemComponents(added = mapOf(ContainerTooltips.CUSTOM_NAME to TextComponent("Coin")))))
        menu.selectTrade(0)
        assertEquals(menu.slots[0].stack?.count, 5)
    }

    fun `a focused trade shows its tooltip until the mouse is used`() {
        val s = createSession()
        val menu = MerchantMenu(s, ContainerTestUtil.menuType("merchant"), null, 6).also { s.player.items.containers[6] = it }
        menu.update(List(2) { Trade(s.item("emerald"), s.item("bread"), null, true, 0, 12, 1, 0, 0.0f, 0) }, 1, 0, true, false)
        val gui = gui(s)
        val screen = MerchantScreen(gui, menu).apply { onOpen() }
        screen.key(KeyCodes.KEY_TAB)
        assertEquals(screen.tabOrder.focused, MerchantScreen.TradeFocus(0))
        val canvas = ContainerSprites.Canvas(HudCanvas(gui, Vec2f.EMPTY, NoVertices, null))
        fun shown(x: Int, y: Int) = invoke(screen, "drawExtraTooltip", canvas, screen.left + x, screen.top + y) as Boolean
        assertTrue(shown(30, 43))
        assertTrue(shown(30, 63))
        assertTrue(shown(30, 23))
        gui.widgetInput.setType(InputType.MOUSE)
        assertFalse(shown(30, 23))
        assertFalse(shown(30, 63))
        assertTrue(shown(8, 23))
    }

    fun `recipe book keyboard, Tab leaves the search box, cycle runs on game ticks, overlay takes focus and keyboard clicks clear the ghost`() {
        val s = createSession()
        val menu = CraftingMenu(s, ContainerTestUtil.menuType("crafting"), null, 1).also { s.player.items.containers[1] = it; s.player.items.opened = it }
        s.player.recipeBook.setOpen(RecipeBookTypes.CRAFTING, true)
        s.player.recipeBook.add((1..5).map { Pair(RecipeBookEntry(20 + it, ShapelessRecipeDisplay(emptyList(), ItemSlotDisplay(s.id("stone")), EmptySlotDisplay), 2, RecipeBookCategories.CRAFTING_BUILDING_BLOCKS, emptyList()), 0) }, replace = true)
        val gui = gui(s)
        val screen = CraftingScreen(gui, menu).apply { onOpen() }
        val panel = invoke(screen, "getRecipeBook") as RecipeBookPanel
        panel.widget.tick()

        var now = 0L
        panel.element.clock = { now }
        s.world.ticks.state(40.0f, false)
        now += 50_000_000L
        panel.element.frame()
        assertEquals(panel.widget.clock, 2.0, 1.0E-6)

        repeat(3) { screen.key(KeyCodes.KEY_TAB) }
        assertFalse(panel.widget.searchFocused)
        screen.key(KeyCodes.KEY_ENTER)
        assertTrue((s.test().take() as RecipeBookC2SP).filterActive)
        screen.key(KeyCodes.KEY_ENTER)
        s.test().take()
        screen.key(KeyCodes.KEY_TAB)
        val grid = screen.tabOrder.focused
        gui.hold(KeyCodes.KEY_LEFT_CONTROL, true)
        screen.key(KeyCodes.KEY_ENTER)
        gui.hold(KeyCodes.KEY_LEFT_CONTROL, false)
        assertNotNull(panel.widget.overlay)
        assertNotSame(screen.tabOrder.focused, grid)

        s.player.recipeBook.ghost = GhostRecipe.of(s, menu, ShapelessRecipeDisplay(listOf(ItemSlotDisplay(s.id("oak_log"))), ItemSlotDisplay(s.id("oak_planks")), EmptySlotDisplay))
        assertNotNull(s.player.recipeBook.ghost)
        screen.input.keyPress(KeyCodes.KEY_ENTER, false, menu.slots[1], null, ContainerInput.Modifiers(), 0L, selection = true)
        assertNull(s.player.recipeBook.ghost)
    }

    fun `Control and Return on a recipe button with one shown recipe opens no overlay`() {
        val s = createSession()
        val menu = CraftingMenu(s, ContainerTestUtil.menuType("crafting"), null, 1).also { s.player.items.containers[1] = it; s.player.items.opened = it }
        s.player.recipeBook.setOpen(RecipeBookTypes.CRAFTING, true)
        s.player.recipeBook.add(listOf(Pair(RecipeBookEntry(21, ShapelessRecipeDisplay(emptyList(), ItemSlotDisplay(s.id("stone")), EmptySlotDisplay), 2, RecipeBookCategories.CRAFTING_BUILDING_BLOCKS, emptyList()), 0)), replace = true)
        val gui = gui(s)
        val screen = CraftingScreen(gui, menu).apply { onOpen() }
        val panel = invoke(screen, "getRecipeBook") as RecipeBookPanel
        panel.widget.tick()
        repeat(3) { screen.key(KeyCodes.KEY_TAB) }
        screen.key(KeyCodes.KEY_ENTER)
        s.test().take()
        screen.key(KeyCodes.KEY_ENTER)
        s.test().take()
        screen.key(KeyCodes.KEY_TAB)
        val grid = screen.tabOrder.focused
        assertNotNull(panel.widget.buttons.singleOrNull())
        gui.hold(KeyCodes.KEY_LEFT_CONTROL, true)
        screen.key(KeyCodes.KEY_ENTER)
        gui.hold(KeyCodes.KEY_LEFT_CONTROL, false)
        assertNull(panel.widget.overlay)
        assertSame(screen.tabOrder.focused, grid)
    }

    fun `an extra mouse button release leaves the creative carried stack alone`() {
        val s = createSession()
        s.player.testInfiniteMaterials()
        val creative = ContainerTestUtil.createCreative(s)
        for (tab in listOf(CreativeTabs.BUILDING_BLOCKS, CreativeTabs.INVENTORY)) {
            creative.selectTab(tab, listOf(s.item("granite")))
            creative.floating = s.item("stone", 3)
            creative.creativeClick(null, 4, Container.PICKUP, outside = true)
            assertEquals(creative.floating?.count, 3, tab.toString())
        }
        creative.selectTab(CreativeTabs.BUILDING_BLOCKS, listOf(s.item("granite")))
        creative.creativeClick(creative.slots[0], 4, Container.PICKUP, false)
        creative.creativeClick(creative.slots[0], 5, Container.QUICK_MOVE, false)
        assertEquals(creative.floating?.count, 3)
        s.assertNoPacket()
    }

    fun `a lectern page is clamped against the book present when it arrives`() {
        val s = createSession()
        val lectern = LecternMenu(s, ContainerTestUtil.menuType("lectern"), null, 5).also { s.player.items.containers[5] = it }
        fun book(pages: Int) = s.item("writable_book", 1, ItemComponents(added = mapOf(LecternState.WRITABLE_BOOK_CONTENT to mapOf("pages" to List(pages) { "p$it" }))))
        lectern.setItem(0, book(3))
        val screen = LecternScreen(gui(s), lectern)
        screen.tick()
        lectern.setData(0, 5)
        lectern.setItem(0, book(6))
        screen.tick()
        assertEquals(screen.model.page, 2)
    }

    fun `a focused mount slot that becomes inactive loses keyboard actions`() {
        val s = createSession()
        val type = s.registries.entityType[minecraft("horse")]!!
        fun tags(saddle: Boolean) = TagManager(mapOf(MinecraftTagTypes.ENTITY_TYPE to TagList(mapOf(HorseMenu.CAN_EQUIP_SADDLE to Tag<RegistryItem>(if (saddle) setOf(type) else emptySet())))))
        s.tags = tags(true)
        val menu = HorseMenu(s, 2, 0, Horse(s, type, EntityData(s), Vec3d.EMPTY, EntityRotation.EMPTY)).also { s.player.items.containers[2] = it }
        val screen = HorseScreen(gui(s), menu).apply { onOpen() }
        screen.key(KeyCodes.KEY_TAB)
        assertSame(screen.focusedSlot, menu.slots[0])
        s.tags = tags(false)
        assertNull(screen.focusedSlot)
    }

    fun `a menu id outside the registry fails to decode and leaves the open menu`() {
        val s = createSession()
        val chest = ContainerTestUtil.createChest(s)
        s.player.items.opened = chest
        val out = PlayOutByteBuffer(s)
        out.writeVarInt(3)
        out.writeVarInt(9999)
        out.writeNBT("Box")
        assertThrows(IllegalArgumentException::class.java) { OpenContainerS2CP(PlayInByteBuffer(out.toArray(), s)) }
        assertSame(s.player.items.opened, chest)
    }

    private fun PlaySession.serverClose(id: Int) {
        val out = PlayOutByteBuffer(this).apply { writeVarInt(id) }
        CloseContainerS2CP(PlayInByteBuffer(out.toArray(), this)).handle(this)
    }

    fun `a click before the inventory key acts in the tick that opens the screen`() {
        for ((button, packet) in listOf(KeyCodes.MOUSE_BUTTON_LEFT to PunchC2SP::class, KeyCodes.MOUSE_BUTTON_RIGHT to BlockInteractC2SP::class)) {
            val s = InteractionSpecUtil.create().session
            s.world[BlockPosition(0, 65, 2)] = InteractionSpecUtil.stone(s)
            val interactions = s.camera.interactions
            s.withGui {
                gui.initPlay()
                InteractionManagerKeys(context.input, interactions).register()
                context.window.cursorMode = CursorModes.DISABLED
                context.queue.work()
                for (key in listOf(button, KeyCodes.KEY_E)) {
                    context.events.fire(KeyInputEvent(context, key, KeyChangeTypes.PRESS))
                    context.events.fire(KeyInputEvent(context, key, KeyChangeTypes.RELEASE))
                }
                context.queue.work()
                interactions.tick()

                assertTrue(s.packets().any { it::class == packet }, "click $button must act in the opening tick")
                assertTrue(gui.screens.single() is PlayerInventoryScreen)
                interactions.tick()
                assertTrue(s.packets().isEmpty(), "the click must not be replayed")
            }
        }
    }

    fun `a server close for any window id closes the current chest without replying`() {
        val s = createSession()
        s.withGui {
            ContainerGUIManager.register(this)
            for (id in listOf(1, 0, 2, 3)) {
                val previous = ContainerTestUtil.createChest(s, id = 1)
                s.player.items.opened = previous
                val chest = ContainerTestUtil.createChest(s, id = 2)
                s.player.items.opened = chest
                context.queue.work()
                assertSame((gui.screens.single() as ChestScreen).container, chest)
                assertSame(s.player.items.containers[1], previous)

                s.serverClose(id)
                context.queue.work()
                assertNull(s.player.items.opened, "window id $id")
                assertNull(s.player.items.containers[chest.id])
                assertTrue(gui.screens.isEmpty())
                s.assertNoPacket()
            }
        }
    }

    fun `a server close for window zero closes the creative inventory without replying`() {
        val s = CreativeTestUtil.session()
        s.withGui {
            ContainerGUIManager.register(this)
            ContainerGUIManager.openInventory(s)
            context.queue.work()
            assertTrue(gui.screens.single() is CreativeScreen)

            s.serverClose(0)
            context.queue.work()
            assertNull(s.player.items.opened)
            assertTrue(gui.screens.isEmpty())
            s.assertNoPacket()
        }
    }

    fun `removing a living player closes the chest on the next screen tick`() {
        val s = createSession()
        val chest = ContainerTestUtil.createChest(s)
        val player = s.player
        s.world.entities.add(1, null, player)
        s.withGui {
            ContainerGUIManager.setContainer(this, chest)
            val screen = gui.screens.single() as ChestScreen
            s.world.entities.remove(player)
            assertTrue(player.health > 0.0)
            assertSame(player.items.opened, chest)

            screen.tick()
            assertNull(player.items.opened)
            assertTrue(gui.screens.isEmpty())
            s.assertPacket(CloseContainerC2SP(chest.id))
            s.assertNoPacket()
        }
    }

    fun `the loom result quick move neither swings nor keeps a crafting remainder rule`() {
        val s = createSession()
        val loom = LoomMenu(s, ContainerTestUtil.menuType("loom"), null, 4)
        loom.setItem(0, s.item("white_banner", 2))
        loom.setItem(1, s.item("red_dye", 2))
        for (index in 4 until 40) loom.slots[index].stack = s.item("stone", 64)
        loom.slots[39].stack = s.item("white_banner", 15)
        loom.slots[3].stack = s.item("white_banner", 2)
        loom.click(3, 0, Container.QUICK_MOVE)
        assertEquals(loom[39]?.count, 16)
        assertEquals(loom[3]?.count, 1)
        assertNull(s.player.swing.active)
        assertEquals(loom[0]?.count, 1)
        assertEquals(loom[1]?.count, 1)
    }

    fun `extra mouse buttons keep their number and a bound swap needs a slot under the pointer`() {
        assertEquals(listOf(MouseButtons.BUTTON_4, MouseButtons.BUTTON_5, MouseButtons.BUTTON_8).map { ContainerScreen.mapMouseButton(it) }, listOf(4, 5, 8))
        val s = createSession()
        val inv = ContainerTestUtil.createInventory(s)
        val sent = ArrayList<Triple<Int, Int, Int>>()
        val input = ContainerInput(inv) { slot, button, mode -> sent += Triple(slot, button, mode) }
        inv.setItem(9, s.item("stone"))
        input.press(4, null, false, ContainerInput.Modifiers(), 0L, swap = 0)
        assertTrue(sent.isEmpty())
        input.press(4, inv.slots[9], false, ContainerInput.Modifiers(), 0L, swap = 0)
        assertEquals(sent, listOf(Triple(9, 0, Container.SWAP)))
    }

    fun `an open recipe overlay takes an extra button press and closes`() {
        val s = createSession()
        val menu = CraftingMenu(s, ContainerTestUtil.menuType("crafting"), null, 1).also { s.player.items.containers[1] = it; s.player.items.opened = it }
        s.player.recipeBook.setOpen(RecipeBookTypes.CRAFTING, true)
        s.player.recipeBook.add((1..5).map { Pair(RecipeBookEntry(20 + it, ShapelessRecipeDisplay(emptyList(), ItemSlotDisplay(s.id("stone")), EmptySlotDisplay), 2, RecipeBookCategories.CRAFTING_BUILDING_BLOCKS, emptyList()), 0) }, replace = true)
        val screen = CraftingScreen(gui(s), menu).apply { onOpen() }
        val panel = invoke(screen, "getRecipeBook") as RecipeBookPanel
        panel.widget.tick()
        panel.widget.openOverlay(0, 0, 0)
        assertNotNull(panel.widget.overlay)
        assertTrue(panel.onMousePress(1000.0, 1000.0, 4))
        assertNull(panel.widget.overlay)
    }

    fun `the release swallowed after the recipe book toggle reaches no widget`() {
        val s = createSession()
        var released = 0
        val screen = object : ChestScreen(gui(s), ContainerTestUtil.createChest(s)) {
            override fun onScreenMouseRelease(x: Double, y: Double, button: Int) {
                released++
            }
        }.apply { onOpen() }
        screen.input.swallowRelease = true
        screen.onMouseAction(Vec2f.EMPTY, MouseButtons.LEFT, MouseActions.RELEASE, 1)
        assertEquals(released, 0)
        assertFalse(screen.input.swallowRelease)
        screen.onMouseAction(Vec2f.EMPTY, MouseButtons.LEFT, MouseActions.RELEASE, 1)
        assertEquals(released, 1)
    }

    private fun GUIRenderer.assertStaleScreenDropped(s: PlaySession, closedId: Int? = null) {
        context.queue.work()
        assertTrue(gui.screens.isEmpty())
        assertNull(s.player.items.opened)
        if (closedId != null) assertNull(s.player.items.containers[closedId])
        assertSame(s.player.items.containers[0], s.player.items.inventory)
        s.assertNoPacket()
    }

    fun `a server close between choosing and opening a chest screen keeps it closed`() {
        val s = createSession()
        s.withGui {
            val chest = ContainerTestUtil.createChest(s, id = 2).also { s.player.items.opened = it }
            val screen = ContainerGUIFactories.build(this, chest)!!
            s.serverClose(0)
            gui.push(screen)
            assertStaleScreenDropped(s, 2)
        }
    }

    fun `a server close between choosing and opening a lectern screen keeps it closed`() {
        val s = createSession()
        s.withGui {
            val lectern = LecternMenu(s, ContainerTestUtil.menuType("lectern"), null, 5)
            s.player.items.containers[5] = lectern
            s.player.items.opened = lectern
            val screen = ContainerGUIFactories.build(this, lectern)!!
            assertTrue(screen is LecternScreen)
            s.serverClose(0)
            gui.push(screen)
            assertStaleScreenDropped(s, 5)
        }
    }

    fun `a server close between choosing and opening the creative inventory keeps it closed and switching still works`() {
        val s = CreativeTestUtil.session()
        s.withGui {
            s.player.items.opened = s.player.items.inventory
            val screen = ContainerGUIFactories.build(this, s.player.items.inventory)!!
            assertTrue(screen is CreativeScreen)
            s.serverClose(0)
            gui.push(screen)
            assertFalse((screen as CreativeScreen).container.creative.sync.attached)
            assertStaleScreenDropped(s)

            ContainerGUIManager.register(this)
            ContainerGUIManager.openInventory(s)
            context.queue.work()
            assertTrue(gui.screens.single() is CreativeScreen)
            assertTrue(s.player.items.opened is CreativeMenu)
            s.player.abilities = s.player.abilities.copy(infiniteMaterials = false)
            scaledSize = Vec2f(480, 270)
            gui.onScreenChange()
            context.queue.work()
            assertTrue(gui.screens.single() is PlayerInventoryScreen)
            assertSame(s.player.items.opened, s.player.items.inventory)
        }
    }

    fun `a server close while the survival inventory hands over to the creative one opens neither`() {
        for (interrupted in listOf(false, true)) {
            val s = CreativeTestUtil.session()
            s.withGui {
                val creative = s.player.abilities
                s.player.abilities = creative.copy(infiniteMaterials = false)
                ContainerGUIManager.openInventory(s)
                ContainerGUIManager.setContainer(this)
                assertTrue(gui.screens.single() is PlayerInventoryScreen)
                s.player.abilities = creative
                // leaving the survival screen clears the crafting result, between choosing and opening the creative screen
                val inventory = s.player.items.inventory
                inventory.slots[0].stack = s.item("stone")
                var closed = false
                if (interrupted) inventory.items::slots.observeMap(this) {
                    if (closed || inventory[0] != null) return@observeMap
                    closed = true
                    s.serverClose(0)
                }
                ContainerGUIManager.setContainer(this)
                context.queue.work()
                assertSame(s.player.items.containers[0], s.player.items.inventory)
                assertEquals(closed, interrupted)
                if (interrupted) {
                    assertTrue(gui.screens.isEmpty())
                    assertNull(s.player.items.opened)
                } else {
                    assertTrue(gui.screens.single() is CreativeScreen)
                }
            }
        }
    }

    private object NoVertices : GuiVertexConsumer {
        override fun ensureSize(primitives: Int) = Unit
        override fun addQuad(startX: Float, startY: Float, endX: Float, endY: Float, texture: ShaderTexture, uvStartX: Float, uvStartY: Float, uvEndX: Float, uvEndY: Float, tint: RGBAColor, options: GUIVertexOptions?) = Unit
        override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?, glintUV: FloatArray?) = Unit
        override fun addQuad(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) = Unit
        override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) = Unit
        override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) = Unit
    }

    private class DrawnSprites : GuiVertexConsumer by NoVertices {
        val quads = ArrayList<Pair<Float, Float>>()
        override fun addQuad(startX: Float, startY: Float, endX: Float, endY: Float, texture: ShaderTexture, uvStartX: Float, uvStartY: Float, uvEndX: Float, uvEndY: Float, tint: RGBAColor, options: GUIVertexOptions?) { quads += Pair(startX, startY) }
    }

    fun `bundle preview draws each stack in its cell and sums the hidden counts`() {
        val s = createSession()
        val canvas = ContainerSprites.Canvas(HudCanvas(gui(s), Vec2f.EMPTY, NoVertices, null))
        fun preview(contents: List<ItemStack>) = ContainerTooltips.bundlePreview(s, s.item("bundle", 1, ItemComponents(added = mapOf(ItemRules.BUNDLE_CONTENTS to contents))))!!
        fun items(contents: List<ItemStack>) = ArrayList<Pair<Int, Int>>().also { out -> ContainerTooltips.drawBundlePreview(canvas, s, preview(contents), 0, 0, -1, emptyList()) { _, x, y -> out += Pair(x, y) } }
        assertEquals(items(List(3) { s.item("stone") }), listOf(Pair(28, 4), Pair(52, 4), Pair(76, 4)))
        assertEquals(items(List(13) { s.item("stone") }).first(), Pair(76, 4))
        assertEquals(preview(List(13) { s.item("stone") }).hidden, 5)
        assertEquals(preview(List(12) { s.item("stone") } + s.item("stone", 10)).hidden, 14)
        assertEquals(preview(List(14) { s.item("stone") }).hidden, 5)
        assertEquals(preview(List(16) { s.item("stone") }).hidden, 5)
        assertEquals(preview(List(17) { s.item("stone") }).hidden, 9)
    }

    fun `a bundle preview with an invalid weight draws nothing but keeps its size`() {
        val s = createSession()
        val sink = DrawnSprites()
        val canvas = ContainerSprites.Canvas(HudCanvas(gui(s), Vec2f.EMPTY, sink, null))
        val preview = ContainerTooltips.BundlePreview(List(5) { s.item("stone") }, null, 5, 2, 0)
        var drawn = 0
        ContainerTooltips.drawBundlePreview(canvas, s, preview, 0, 0, 0, emptyList()) { _, _, _ -> drawn++ }
        assertEquals(drawn, 0)
        assertTrue(sink.quads.isEmpty())
        assertEquals(ContainerTooltips.bundlePreviewHeight(preview, emptyList()), 2 * 24 + 13 + 8)
    }

    /** Draws the tooltip of [focus] with the pointer at two places away from it and on it: after keyboard input nothing is hovered and a focused widget's tooltip stands at the widget, after mouse input it stands at the pointer. */
    private fun ContainerScreen<*>.focusedTooltip(focus: Any, own: Pair<Int, Int>, draw: ContainerScreen<*>.(ContainerSprites.Canvas, Int, Int) -> Boolean = { canvas, x, y -> invoke(this, "drawExtraTooltip", canvas, x, y) as Boolean }) {
        key(KeyCodes.KEY_TAB)
        tabOrder.focus(focus)
        fun chars(x: Int, y: Int): List<Pair<Float, Float>> {
            val recording = RecordingGuiConsumer()
            assertTrue(draw(ContainerSprites.Canvas(HudCanvas(guiRenderer, Vec2f.EMPTY, recording, null)), left + x, top + y), "$focus has no tooltip with the pointer at $x, $y")
            return recording.chars.map { Pair(it.start.x, it.start.y) }
        }
        val away = chars(2, 2)
        assertTrue(away.isNotEmpty())
        assertEquals(chars(8, 150), away)
        assertEquals(chars(own.first, own.second), away)
        guiRenderer.widgetInput.setType(InputType.MOUSE)
        assertNotEquals(chars(own.first, own.second), away)
        guiRenderer.widgetInput.setType(InputType.KEYBOARD_TAB)
    }

    fun `a focused beacon button shows its tooltip at the button`() {
        val s = createSession()
        val menu = BeaconMenu(s, ContainerTestUtil.menuType("beacon"), null, 4).also { s.player.items.containers[4] = it }
        menu.data[0] = 4
        val screen = BeaconScreen(gui(s), menu).apply { onOpen() }
        val button = screen.state.buttons().first()
        screen.focusedTooltip(button.id, Pair(button.x + 4, button.y + 4))
        screen.tabOrder.focus("another widget")
        val canvas = ContainerSprites.Canvas(HudCanvas(screen.guiRenderer, Vec2f.EMPTY, RecordingGuiConsumer(), null))
        assertEquals(invoke(screen, "drawExtraTooltip", canvas, screen.left + button.x + 4, screen.top + button.y + 4), false)
    }

    fun `a focused enchanting option shows its tooltip at the option`() {
        val s = createSession()
        val menu = EnchantmentMenu(s, ContainerTestUtil.menuType("enchantment"), null, 1).also { s.player.items.containers[1] = it }
        menu.setData(0, 5)
        menu.setData(4, 0)
        menu.setData(7, 2)
        EnchantmentScreen(gui(s), menu).apply { onOpen() }.focusedTooltip(EnchantmentScreen.OptionFocus(0), Pair(64, 18))
    }

    fun `a focused loom pattern shows its tooltip at the pattern`() {
        val s = createSession()
        val patterns = listOf("base", "flower").map { minecraft(it) to mapOf("asset_id" to "minecraft:$it", "translation_key" to "block.minecraft.banner.$it") }
        SyncedRegistryCollector().apply { addEntries(LoomMenu.BANNER_PATTERN, patterns) }.finish(s.registries, TagManager(), KnownPackRepository.EMPTY, emptySet(), strict = false)
        val menu = LoomMenu(s, ContainerTestUtil.menuType("loom"), null, 4).also { s.player.items.containers[4] = it }
        menu.setItem(2, s.item("flower_banner_pattern", 1, ItemComponents(added = mapOf(ItemRules.PROVIDES_BANNER_PATTERNS to Codecs.IdSet(null, intArrayOf(0, 1))))))
        menu.setItem(0, s.item("white_banner"))
        menu.setItem(1, s.item("red_dye"))
        LoomScreen(gui(s), menu).apply { onOpen() }.focusedTooltip(LoomScreen.PatternFocus(1), Pair(60 + 14 + 4, 13 + 4))
    }

    fun `a focused stonecutter recipe shows its tooltip at the recipe`() {
        val s = createSession()
        s.player.items.recipes.stonecutter = List(3) { RecipesS2CP.StonecutterRecipe(Codecs.IdSet(null, intArrayOf(s.id("stone"))), ItemSlotDisplay(s.id("stone_slab"))) }
        val menu = StonecutterMenu(s, ContainerTestUtil.menuType("stonecutter"), null, 5).also { s.player.items.containers[5] = it }
        menu.setItem(0, s.item("stone"))
        StonecutterScreen(gui(s), menu).apply { onOpen() }.focusedTooltip(StonecutterScreen.RecipeFocus(1), Pair(52 + 16 + 4, 15 + 4))
    }

    fun `the focused recipe book button shows its tooltip at the button`() {
        val s = createSession()
        val menu = CraftingMenu(s, ContainerTestUtil.menuType("crafting"), null, 1).also { s.player.items.containers[1] = it; s.player.items.opened = it }
        val screen = CraftingScreen(gui(s), menu).apply { onOpen() }
        val panel = invoke(screen, "getRecipeBook") as RecipeBookPanel
        val toggle = RecipeBookPanel::class.java.getDeclaredField("STOP_TOGGLE").apply { isAccessible = true }.get(null)
        screen.focusedTooltip(toggle, Pair(panel.toggleX - screen.left + 4, panel.toggleY - screen.top + 4)) { canvas, x, y -> panel.drawTooltip(canvas, x, y) { _, _, _, _ -> } }
    }

    private companion object {
        val NO_GLYPHS = FontManager(object : FontType {
            override fun get(codePoint: Int) = object : CodePointRenderer {
                override val advance = 5.0f
                override val quadWidth = 5.0f
                override val quadHeight = 8.0f
                override val topOffset = 0.0f
                override fun render(position: Vec2f, properties: TextRenderProperties, color: RGBAColor, shadow: RGBAColor?, bold: Boolean, italic: Boolean, scale: Float, consumer: CharVertexConsumer, options: GUIVertexOptions?) = Unit
            }
        })
    }
}
