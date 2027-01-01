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

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import org.libreblock.gui.narrator.NarratableEntry
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.gui.widgets.Composition
import org.libreblock.gui.rendering.gui.widgets.Rect
import org.libreblock.gui.rendering.gui.widgets.WidgetSound
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.options.OptionKeys
import org.libreblock.data.Trade
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.container.ContainerClicks
import org.libreblock.data.container.ItemStackUtil
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.menu.MenuSlot
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.types.*
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.decoration.armorstand.ArmorStand
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.ItemTooltipGenerator
import org.libreblock.data.registries.registries.synced.SyncedData
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.world.map.MapRecord
import org.libreblock.data.world.map.WorldMaps
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModels
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.model.CodeModelEmitter
import org.libreblock.gui.rendering.entities.portrait.EntityPortrait
import org.libreblock.gui.rendering.entities.portrait.GuiPortrait
import org.libreblock.gui.rendering.entities.portrait.GuiPortrait.rotateX
import org.libreblock.gui.rendering.entities.portrait.GuiPortrait.rotateY
import org.libreblock.gui.rendering.entities.portrait.GuiPortrait.rotateZ
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerTooltips.colored
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerTooltips.tr
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.mesh.DrawnState
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.GuiAnimation
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.GlyphWidths
import org.libreblock.gui.rendering.map.GuiMapDrawer
import org.libreblock.gui.rendering.models.item.special.SpecialItemModels
import org.libreblock.gui.rendering.renderer.drawable.Drawable
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.play.block.BeaconEffectC2SP
import org.libreblock.recipes.book.RecipeBookWidget
import org.libreblock.recipes.book.SlotDisplayResolver
import org.libreblock.tags.MinecraftTagTypes
import java.util.Random
import kotlin.math.abs
import kotlin.math.floor

/** crafting: 3x3 grid and recipe book (Screen chrome, Recipe book). */
class CraftingScreen(gui: GUIRenderer, container: CraftingMenu) : ContainerScreen<CraftingMenu>(gui, container) {
    override val titleX get() = 29
    override val recipeBook = RecipeBookPanel(this, RecipeBookWidget.ToggleAnchor.CRAFTING, playerInventory = false)

    override fun drawBackground(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int) {
        canvas.background("crafting_table", left, top, 0, 0, imageWidth, imageHeight)
    }

}

/** The anvil rename field, separated from rendering for direct testing (Animated widgets, Anvil). */
class AnvilField(val menu: AnvilMenu, glyphs: GlyphWidths = GlyphWidths { 6f }) {
    val box = ContainerEditBox(103, 12, AnvilMenu.MAX_NAME, glyphs).apply { model.listener = { menu.rename(it) } }
    val text get() = box.value
    var focused = false
        set(value) {
            field = value
            box.model.setFocused(value)
        }
    private var last: ItemStack? = null
    private var changed = false

    init {
        menu.inputListener = ::reset
        box.model.editable = editable
        // The menu already ran the slot 0 change before the screen attached: the field starts with the hover-name text, so a resize before the first draw keeps the stored name.
        menu.slots[0].stack?.let(::reset)
    }

    val editable get() = !menu.smithing && menu.slots[0].stack != null

    /** A change of slot 0 (inventory/anvil statement 3): the field becomes the hover-name text or empty through the change handler. */
    private fun reset(stack: ItemStack?) {
        last = stack
        changed = true
        box.model.editable = editable
        set(stack?.let { menu.hoverText(it) } ?: "")
    }

    /** Catches up with slot 0 and takes focus when slot 0 changed to a stack while the last input was the mouse. */
    fun poll(keyboard: Boolean) {
        val current = menu.slots[0].stack
        if (current != last) reset(current)
        if (!changed) return
        changed = false
        if (editable && !keyboard) focused = true
    }

    fun set(value: String) = box.model.setValue(value)

    /**
     * A mouse press at the image-relative point, [slot] true over an active slot cell (gaps-10 statements 19 to 22): a left press on a slot unfocuses the field,
     * one on the field box focuses it, even while not editable; every other press keeps the focus.
     */
    fun press(x: Double, y: Double, button: Int, slot: Boolean): Press {
        if (button != 0) return Press.NONE
        if (slot) {
            focused = false
            return Press.SLOT
        }
        if (menu.smithing || !contains(x, y)) return Press.NONE
        focused = true
        return Press.FIELD
    }

    fun contains(x: Double, y: Double) = x >= BOX_X && x < BOX_X + BOX_WIDTH && y >= BOX_Y && y < BOX_Y + BOX_HEIGHT

    /**
     * A rebuild on resize: while editable the field is set to the empty string and back to the text it held, both through the change handler;
     * focus is cleared, the keyboard's initial focus gives the field when it is a stop.
     */
    fun rebuild(keyboard: Boolean) {
        if (editable) {
            val held = text
            set("")
            set(held)
        }
        focused = keyboard && editable
    }

    /** Built again after another screen covered it: the field is empty until the player types or slot 0 changes, and the menu takes the empty name. */
    fun clear(keyboard: Boolean) {
        set("")
        menu.rename("")
        focused = keyboard && editable
    }

    enum class Press { NONE, SLOT, FIELD }

    companion object {
        const val BOX_X = 62
        const val BOX_Y = 24
        const val BOX_WIDTH = 103
        const val BOX_HEIGHT = 12
    }
}

/** anvil: rename text field, repair cost line and error icon (Animated widgets, Anvil). */
class AnvilScreen(gui: GUIRenderer, container: AnvilMenu) : ContainerScreen<AnvilMenu>(gui, container) {
    override val narratesOnResize get() = true
    override val titleX get() = 60
    val field = AnvilField(container, GlyphWidths.of(gui.context)).apply { box.model.compositions = gui.preedit }

    val fieldText get() = field.text
    override val editBoxes get() = listOf(field.box)

    override fun widgetPosition(focused: Any) = if (focused === RENAME_STOP) Pair(left + 62, top + 24) else super.widgetPosition(focused)

    override fun addExtraTabStops() {
        tabOrder.add(RENAME_STOP, 0) { if (field.editable) RENAME_STOP else null }
    }

    override fun stopNarratable(id: Any, rank: Int): NarratableEntry? {
        if (id !== RENAME_STOP) return super.stopNarratable(id, rank)
        val focused = tabOrder.focused === RENAME_STOP
        val hovered = !keyboardInput && field.editable && field.contains(mouseX - left, mouseY - top)
        return NarratableEntry(id, focused, hovered, rank) { WidgetNarration.editBox(it, it.tr("container.repair"), field.text) }
    }

    override fun onOpen() {
        super.onOpen()
        if (tabOrder.focused === RENAME_STOP) field.focused = true
    }

    override fun onFocusMoved(prev: Any?, next: Any?) {
        super.onFocusMoved(prev, next)
        field.focused = next === RENAME_STOP
    }

    override fun onResize() {
        super.onResize()
        field.rebuild(keyboardInput)
        ContainerScreen.openFocus(tabOrder, keyboardInput)
    }

    override fun onReturn() {
        super.onResize()
        field.clear(keyboardInput)
        ContainerScreen.openFocus(tabOrder, keyboardInput)
    }

    private fun checkSlot0() {
        val was = field.focused
        field.poll(keyboardInput)
        if (field.focused && !was) tabOrder.focus(RENAME_STOP)
    }

    fun setField(text: String) = field.set(text)

    override fun drawBackground(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int) {
        checkSlot0()
        canvas.background("anvil", left, top, 0, 0, imageWidth, imageHeight)
        if ((container.slots[0].stack != null || container.slots[1].stack != null) && container.slots[2].stack == null) {
            canvas.sprite("container/anvil/error", left + 99, top + 45, 28, 21)
        }
        if (container.smithing) return
        val sprite = if (field.editable) "container/anvil/text_field" else "container/anvil/text_field_disabled"
        canvas.sprite(sprite, left + 59, top + 20, 110, 16)
    }

    override fun drawWidgets(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int) {
        if (!container.smithing) field.box.draw(canvas.hud, left + 62, top + 24, if (field.editable) HudCanvas.WHITE else 0xFFA0A0A0.toInt())
    }

    override fun drawLabels(canvas: ContainerSprites.Canvas) {
        super.drawLabels(canvas)
        drawPlan(canvas, costPlan(container, left, top, imageWidth) { canvas.hud.width(it) })
    }

    override fun onScreenMousePress(x: Double, y: Double, button: Int, mods: ContainerInput.Modifiers): Boolean {
        val slot = slotAt(x, y)?.takeIf { it.active }
        return when (field.press(x - left, y - top, button, slot != null)) {
            AnvilField.Press.SLOT -> {
                tabOrder.focus(slot)
                false
            }
            AnvilField.Press.FIELD -> {
                if (field.editable) field.box.press(x, mods.shift, pressCount)
                tabOrder.focus(RENAME_STOP)
                true
            }
            AnvilField.Press.NONE -> false
        }
    }

    override val textFieldFocused get() = field.focused && field.editable

    override fun onTextFieldKey(key: KeyCodes, repeat: Boolean, mods: ContainerInput.Modifiers): Boolean {
        if (!field.focused || !field.editable) return false
        if (key == KeyCodes.KEY_TAB) {
            field.focused = false
            return false
        }
        return field.box.key(key, repeat, mods, context.window.layoutKey(key), PlatformInfo.OS == OSTypes.MAC)
    }

    override fun onScreenComposition(composition: Composition?): Boolean {
        if (!field.focused) return false
        field.box.model.preedit.receive(composition)
        return true
    }

    override fun onScreenChar(char: Int): Boolean {
        if (!field.focused || !field.editable) return false
        field.box.model.onChar(char)
        return true
    }

    companion object {
        private val RENAME_STOP = Any()

        /** The cost line: right edge at image width − 10, top at y 69, over a 0x4F000000 fill from 2 pixels left of it to image width − 8, y 67 to 79 (Animated widgets, Anvil). */
        fun costPlan(menu: AnvilMenu, left: Int, top: Int, imageWidth: Int, measure: (ChatComponent) -> Int): List<Draw> {
            val cost = menu.cost
            if (cost <= 0) return emptyList()
            val tooExpensive = cost >= AnvilMenu.TOO_EXPENSIVE && !menu.infiniteMaterials
            if (!tooExpensive && menu.slots[2].stack == null) return emptyList()
            val lang = menu.session.language
            val line = if (tooExpensive) lang.tr("container.repair.expensive") else lang.tr("container.repair.cost", cost)
            val color = if (tooExpensive || !menu.takeable) 0xFFFF6060.toInt() else 0xFF80FF20.toInt()
            val x = left + imageWidth - 10 - measure(line)
            return listOf(Draw.Fill(x - 2, top + 67, left + imageWidth - 8, top + 79, 0x4F000000), Draw.Text(line, x, top + 69, color, true))
        }
    }
}

/** Beacon selection state machine, separated from rendering for direct testing (Animated widgets, Beacon). */
class BeaconState(val menu: BeaconMenu) {
    var primary: ResourceLocation? = null
        private set
    var secondary: ResourceLocation? = null
        private set

    private var lastLevels = menu.data[0]
    private var lastPrimary = menu.data[1]
    private var lastSecondary = menu.data[2]

    init {
        syncFromData()
    }

    fun pollData() {
        val l = menu.data[0]
        val p = menu.data[1]
        val s = menu.data[2]
        if (l != lastLevels || p != lastPrimary || s != lastSecondary) {
            lastLevels = l
            lastPrimary = p
            lastSecondary = s
            syncFromData()
        }
    }

    private fun syncFromData() {
        primary = decode(menu.data[1])
        secondary = decode(menu.data[2])
    }

    private fun decode(code: Int): ResourceLocation? {
        if (code <= 0) return null
        return (menu.session.registries.statusEffect.getOrNull(code - 1) as? org.libreblock.data.registries.identified.Identified)?.identifier
    }

    private fun encode(id: ResourceLocation?): Int? {
        if (id == null) return null
        val effect = menu.session.registries.statusEffect[id] ?: return null
        return menu.session.registries.statusEffect.getId(effect)
    }

    fun isActive(tier: Int) = tier < menu.levels
    val upgradeVisible get() = primary != null
    val confirmActive get() = menu.slots[0].stack != null && primary != null

    fun selectPrimary(effect: ResourceLocation) {
        if (primary == effect) return
        primary = effect
        if (secondary != effect) secondary = null
    }

    fun selectSecondary(effect: ResourceLocation) {
        if (secondary == effect) return
        secondary = effect
    }

    fun confirm(): Boolean {
        if (!confirmActive) return false
        menu.session.connection.send(BeaconEffectC2SP(encode(primary), encode(secondary)))
        menu.close()
        return true
    }

    /** Every beacon button in Tab order: speed, haste, resistance, jump boost, strength, regeneration, upgrade, confirm, cancel (Animated widgets, Beacon). */
    fun buttons(): List<BeaconButton> = buildList {
        for ((tier, list) in TIERS.withIndex()) for ((column, effect) in list.withIndex()) {
            add(BeaconButton(effect.path, ContainerFormulas.beaconX(tier, list.size, column), ContainerFormulas.beaconY(tier), effect, true, true, isActive(tier), primary == effect))
        }
        add(BeaconButton(REGENERATION.path, ContainerFormulas.beaconX(3, 2, 0), ContainerFormulas.beaconY(3), REGENERATION, false, true, isActive(3), secondary == REGENERATION))
        add(BeaconButton(UPGRADE, 168, 47, primary, false, upgradeVisible, isActive(3), primary != null && secondary == primary))
        add(BeaconButton(CONFIRM, 164, 107, null, false, true, confirmActive, false))
        add(BeaconButton(CANCEL, 190, 107, null, false, true, true, false))
    }

    /** The visible button whose 22 × 22 area holds the image-relative point. */
    fun buttonAt(x: Int, y: Int): BeaconButton? = buttons().firstOrNull { it.visible && x in it.x until it.x + 22 && y in it.y until it.y + 22 }

    /** The effect name (with " II" for the upgrade), gui.done or gui.cancel. */
    fun tooltip(button: BeaconButton): ChatComponent? {
        val lang = menu.session.language
        return when (button.id) {
            CONFIRM -> lang.tr("gui.done")
            CANCEL -> lang.tr("gui.cancel")
            else -> {
                val effect = button.effect ?: return null
                val name = lang.tr("effect.${effect.namespace}.${effect.path}")
                if (button.id == UPGRADE) BaseComponent(name, TextComponent(" II")) else name
            }
        }
    }

    /** One beacon button; [x] and [y] relative to the image. */
    data class BeaconButton(val id: String, val x: Int, val y: Int, val effect: ResourceLocation?, val primary: Boolean, val visible: Boolean, val active: Boolean, val selected: Boolean) {
        fun background(highlight: Boolean) = when {
            !active -> "container/beacon/button_disabled"
            selected -> "container/beacon/button_selected"
            highlight -> "container/beacon/button_highlighted"
            else -> "container/beacon/button"
        }

        /** The 22 × 22 background and the 18 × 18 icon at plus (2, 2); nothing while hidden. */
        fun plan(left: Int, top: Int, highlight: Boolean): List<Draw> {
            if (!visible) return emptyList()
            val x = left + this.x
            val y = top + this.y
            val icon = when {
                id == CONFIRM -> Draw.Sprite("container/beacon/confirm", x + 2, y + 2, 18, 18)
                id == CANCEL -> Draw.Sprite("container/beacon/cancel", x + 2, y + 2, 18, 18)
                effect != null -> Draw.Effect(effect, x + 2, y + 2, 18, 18)
                else -> null
            }
            return listOfNotNull(Draw.Sprite(background(highlight), x, y, 22, 22), icon)
        }
    }

    companion object {
        const val UPGRADE = "upgrade"
        const val CONFIRM = "confirm"
        const val CANCEL = "cancel"

        val TIERS = listOf(
            listOf(minecraft("speed"), minecraft("haste")),
            listOf(minecraft("resistance"), minecraft("jump_boost")),
            listOf(minecraft("strength")),
        )
        val REGENERATION = minecraft("regeneration")
        val PAYMENT_ITEMS = listOf(
            minecraft("netherite_ingot") to 20,
            minecraft("emerald") to 41,
            minecraft("diamond") to 63,
            minecraft("gold_ingot") to 86,
            minecraft("iron_ingot") to 108,
        )
    }
}

/** beacon: effect/upgrade/confirm/cancel buttons, headings and payment item icons (Animated widgets, Beacon). */
class BeaconScreen(gui: GUIRenderer, container: BeaconMenu) : ContainerScreen<BeaconMenu>(gui, container, 230, 219) {
    override val drawTitle get() = false
    override val drawInventoryLabel get() = false
    val state = BeaconState(container)

    override fun rebuildTabOrder() {
        tabOrder.clear()
        tabStops(tabOrder, state)
    }

    override fun onTick() {
        state.pollData()
    }

    override fun drawBackground(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int) {
        state.pollData()
        canvas.background("beacon", left, top, 0, 0, imageWidth, imageHeight)
        drawPlan(canvas, paymentPlan(session, left, top))
    }

    override fun drawLabels(canvas: ContainerSprites.Canvas) {
        drawPlan(canvas, headings(session.language.tr("block.minecraft.beacon.primary"), session.language.tr("block.minecraft.beacon.secondary"), left, top) { canvas.hud.width(it) })
    }

    override fun drawWidgets(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int) {
        val hovered = state.buttonAt(mouseX - left, mouseY - top)?.id
        for (button in state.buttons()) {
            drawPlan(canvas, button.plan(left, top, highlighted(button.id, button.id == hovered)))
        }
    }

    override fun drawExtraTooltip(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int): Boolean {
        val focused = tabOrder.focused?.let { id -> state.buttons().firstOrNull { it.visible && it.id == id } }
        val button = tooltipButton(focused, state.buttonAt(mouseX - left, mouseY - top)) ?: return false
        val text = state.tooltip(button) ?: return false
        ContainerTooltips.drawButton(canvas, listOf(text), mouseX, mouseY, Rect(left + button.x, top + button.y, 22, 22), keyboardInput)
        return true
    }

    /** Effect and upgrade buttons are titled by the effect name alone; confirm and cancel are plain buttons with their tooltip as hint. */
    override fun stopNarratable(id: Any, rank: Int): NarratableEntry? {
        val button = state.buttons().firstOrNull { it.id == id } ?: return super.stopNarratable(id, rank)
        val focused = tabOrder.focused == id
        val hovered = !keyboardInput && state.buttonAt(mouseX.toInt() - left, mouseY.toInt() - top)?.id == id
        return NarratableEntry(id, focused, hovered, rank) { output ->
            val name = state.tooltip(button)?.plain ?: return@NarratableEntry
            if (button.effect != null) WidgetNarration.button(output, name, true, focused) else WidgetNarration.button(output, WidgetNarration.buttonTitle(output, name), true, focused, name)
        }
    }

    override fun onScreenMousePress(x: Double, y: Double, button: Int, mods: ContainerInput.Modifiers): Boolean {
        if (button != 0) return false
        press(state.buttonAt(floor(x).toInt() - left, floor(y).toInt() - top) ?: return false)
        return true
    }

    override fun activateFocusedWidget(): Boolean {
        val id = tabOrder.focused
        press(state.buttons().firstOrNull { it.id == id } ?: return super.activateFocusedWidget())
        return true
    }

    override fun widgetPosition(focused: Any) = state.buttons().firstOrNull { it.id == focused }?.let { Pair(left + it.x, top + it.y) } ?: super.widgetPosition(focused)

    private fun press(pressed: BeaconState.BeaconButton) {
        if (!pressed.active) return
        WidgetSound.playClick(guiRenderer)
        when {
            pressed.id == BeaconState.CANCEL -> closeFromClient()
            pressed.id == BeaconState.CONFIRM -> if (state.confirm()) closeFromClient()
            pressed.primary -> pressed.effect?.let { state.selectPrimary(it) }
            else -> pressed.effect?.let { state.selectSecondary(it) }
        }
    }

    companion object {
        /** The Tab stops (Keyboard Tab order): each beacon button while visible and active (effect and upgrade rank 3, confirm and cancel 7), then the slot groups. */
        fun tabStops(order: TabOrder, state: BeaconState) {
            for (button in state.buttons()) {
                val id = button.id
                order.add(id, if (id == BeaconState.CONFIRM || id == BeaconState.CANCEL) 7 else 3) {
                    state.buttons().first { it.id == id }.takeIf { it.visible && it.active }?.id
                }
            }
            order.addSlots(state.menu)
        }

        /** The primary and secondary headings centred at x 62 and 169, y 10, in 0xFFE0E0E0 with shadow (common rule 6). */
        fun headings(primary: ChatComponent, secondary: ChatComponent, left: Int, top: Int, measure: (ChatComponent) -> Int) = listOf(
            Draw.Text(primary, left + 62 - measure(primary) / 2, top + 10, HEADING_COLOR, true),
            Draw.Text(secondary, left + 169 - measure(secondary) / 2, top + 10, HEADING_COLOR, true),
        )

        /** The payment item icons: default stacks of one, no decorations. */
        fun paymentPlan(session: PlaySession, left: Int, top: Int): List<Draw.Item> = BeaconState.PAYMENT_ITEMS.mapNotNull { (id, x) ->
            val stack = session.registries.item[id]?.let { ItemStackUtil.of(it) } ?: return@mapNotNull null
            Draw.Item(stack, left + x, top + 109, decorations = false)
        }

        const val HEADING_COLOR = 0xFFE0E0E0.toInt()
    }
}

/** enchantment: three option buttons, seeded random names, clue tooltips and book animation (Animated widgets, Enchantment). */
class EnchantmentScreen(gui: GUIRenderer, container: EnchantmentMenu) : ContainerScreen<EnchantmentMenu>(gui, container), Drawable {
    private val random = Random()
    private val bookRandom = Random()
    var bookOpen = 0.0f
        private set
    var bookFlip = 0.0f
        private set
    var previousOpen = 0.0f
        private set
    var previousFlip = 0.0f
        private set
    private var flipTarget = 0.0f
    private var flipVelocity = 0.0f
    private var lastSlot0: ItemStack? = null
    private val bookTexture = context.textures.static.standalone(BlockEntityModels.BOOK_TEXTURE)
    private val picture = EnchantmentBookPicture(gui)

    internal fun prepareBookPicture() {
        if (!stale && bookTexture.uploaded) picture.prepare()
    }

    override fun addDrawn(state: DrawnState) {
        super.addDrawn(state)
        state.add(picture.texture)
    }

    override fun draw() {
        val texture = bookTexture.takeIf { it.uploaded } ?: return
        val (open, flip) = bookPose()
        picture.draw(open, flip, texture)
    }

    override fun onClose() {
        super.onClose()
        context.queue += picture::close
    }

    override fun rebuildTabOrder() {
        tabOrder.clear()
        tabStops(tabOrder, container)
    }

    override fun onTick() {
        val current = container.slots[0].stack
        if (!ContainerClicks.same(current, lastSlot0)) {
            lastSlot0 = current
            do {
                flipTarget += bookRandom.nextInt(4) - bookRandom.nextInt(4)
            } while (abs(flipTarget - bookFlip) <= 1.0f)
        }
        previousOpen = bookOpen
        previousFlip = bookFlip
        val anyCost = (0 until 3).any { container.cost(it) != 0 }
        bookOpen = (bookOpen + if (anyCost) 0.2f else -0.2f).coerceIn(0.0f, 1.0f)
        val delta = ((flipTarget - bookFlip) * 0.4f).coerceIn(-0.2f, 0.2f)
        flipVelocity += (delta - flipVelocity) * 0.9f
        bookFlip += flipVelocity
    }

    override fun drawBackground(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int) {
        canvas.background("enchanting_table", left, top, 0, 0, imageWidth, imageHeight)
        drawBook(canvas)
        random.setSeed(container.seed.toLong())
        val hovered = optionAt(mouseX, mouseY)
        for (i in 0 until 3) {
            drawPlan(canvas, optionPlan(container, i, left, top, highlighted(OptionFocus(i), hovered == i), random) { canvas.hud.width(it) })
        }
    }

    private fun drawBook(canvas: ContainerSprites.Canvas) {
        val hud = canvas.hud
        val image = picture.texture ?: return
        val x = hud.offset.x + (left + BOOK_X) * hud.scale
        val y = hud.offset.y + (top + BOOK_Y) * hud.scale
        hud.consumer.addQuad(x, y, x + BOOK_WIDTH * hud.scale, y + BOOK_HEIGHT * hud.scale, image, 0.0f, 1.0f, 1.0f, 0.0f, HudCanvas.argb(HudCanvas.WHITE), hud.options)
    }

    private fun bookPose(): Pair<Float, Float> {
        val p = bookPartial(session.world.runsNormally, session.world.environment.partial)
        val open = previousOpen + p * (bookOpen - previousOpen)
        val flip = previousFlip + p * (bookFlip - previousFlip)
        return Pair(open, flip)
    }

    override fun drawExtraTooltip(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int): Boolean {
        val option = tooltipButton((tabOrder.focused as? OptionFocus)?.index, optionAt(mouseX, mouseY)) ?: return false
        val lines = optionTooltip(container, option)
        if (lines.isEmpty()) return false
        ContainerTooltips.drawButton(canvas, lines, mouseX, mouseY, bounds(OptionFocus(option), 108, 19), keyboardInput)
        return true
    }

    /** The option button under ([x], [y]): 108 by 19 pixels each, stacked from (60, 14). */
    private fun optionAt(x: Int, y: Int): Int? {
        if (x !in (left + 60) until (left + 168) || y !in (top + 14) until (top + 14 + 19 * 3)) return null
        return (y - (top + 14)) / 19
    }

    /** The option list: the clue as button title; the cost lines as hint, none with infinite materials, empty without a clue. */
    override fun stopNarratable(id: Any, rank: Int): NarratableEntry? {
        if (id !== OPTIONS_STOP) return super.stopNarratable(id, rank)
        return groupNarratable(id, rank, 3, optionAt(mouseX.toInt(), mouseY.toInt()), (tabOrder.focused as? OptionFocus)?.index, { output, i -> WidgetNarration.listPosition(output, "narrator.position.list", 3, i) }, { WidgetNarration.groupUsage(it, "narration.group_navigation.usage.enchantment", WidgetNarration.Directions.VERTICAL, 3) }) { output, i, focused ->
            val lines = optionTooltip(container, i).map { it.plain }
            val hint = if (lines.isEmpty()) "" else if (container.infiniteMaterials) null else lines.drop(2).joinToString("\n")
            WidgetNarration.button(output, WidgetNarration.buttonTitle(output, lines.firstOrNull() ?: ""), container.active(i), focused, hint)
        }
    }

    override fun onScreenMousePress(x: Double, y: Double, button: Int, mods: ContainerInput.Modifiers): Boolean {
        if (button != 0) return false
        val i = optionAt(floor(x).toInt(), floor(y).toInt()) ?: return false
        if (container.active(i)) ContainerClicks.button(container, i)
        return true
    }

    override fun activateFocusedWidget(): Boolean {
        val focus = tabOrder.focused as? OptionFocus ?: return super.activateFocusedWidget()
        if (container.active(focus.index)) ContainerClicks.button(container, focus.index)
        return true
    }

    override fun listStep(focused: Any, key: KeyCodes): Any? {
        var index = (focused as? OptionFocus ?: return null).index
        do index = TabOrder.gridStep(index, 3, 1, key) ?: return null while (!container.active(index))
        return OptionFocus(index)
    }

    override fun widgetPosition(focused: Any) = (focused as? OptionFocus)?.let { Pair(left + 60, top + 14 + 19 * it.index) } ?: super.widgetPosition(focused)

    data class OptionFocus(val index: Int)

    companion object {
        private val OPTIONS_STOP = Any()
        private val ALT_FONT = minecraft("alt")
        const val BOOK_X = 14
        const val BOOK_Y = 14
        const val BOOK_WIDTH = 38
        const val BOOK_HEIGHT = 31

        /** The frame's partial tick for the book: the game-time partial tick, or 1 while the level is not running normally (gaps-10 statement 2). */
        fun bookPartial(runsNormally: Boolean, partial: Float) = if (runsNormally) partial else 1.0f

        /** The openness passed to the model, 1.25 × o with the time term fixed at 0 (gaps-10 statement 3). */
        fun bookOpenness(open: Float) = 1.25f * open

        /** Page flip clamp(frac(F + c) × 1.6 − 0.3, 0, 1), c 0.25 or 0.75 (gaps-10 statement 3). */
        fun pageFlip(flip: Float, offset: Float): Float {
            val value = flip + offset
            return ((value - floor(value)) * 1.6f - 0.3f).coerceIn(0.0f, 1.0f)
        }

        /**
         * Model space (blocks) to GUI pixels for the book rectangle at ([x0], [y0]): (x0 + 19, y0 + 17) + (40, 40, −40) × M p with
         * M = Ry(180) × Rx(25) × T((0.2, 0.1, 0.25) × k) × Ry(−90k − 90) × Rx(180), k = 1 − o (gaps-10 statements 4 and 5).
         */
        fun bookMatrix(open: Float, x0: Int, y0: Int): Mat4f = MMat4f().apply {
            val k = 1.0f - open
            translateAssign(x0 + 19.0f, y0 + 17.0f, 0.0f)
            scaleAssign(Vec3f(40.0f, 40.0f, -40.0f))
            rotateY(180.0f)
            rotateX(25.0f)
            translateAssign(0.2f * k, 0.1f * k, 0.25f * k)
            rotateY(-90.0f * k - 90.0f)
            rotateX(180.0f)
        }.unsafe

        /** The book model's quads at open amount [open] and flip [flip], textured with [texture]. */
        fun bookQuads(open: Float, flip: Float, texture: ShaderTexture): List<EntityPortrait.Quad> {
            val poses = BlockEntityRenderLogic.bookPoses(bookOpenness(open), pageFlip(flip, 0.25f), pageFlip(flip, 0.75f))
            return CodeModelEmitter.quads(BlockEntityModels.BOOK, MMat4f().unsafe, poses).map { quad ->
                val uv = PackedUVArray().apply { for (vertex in 0 until 4) this[vertex] = texture.transformUV(quad.uvs[vertex * 2], quad.uvs[vertex * 2 + 1]) }
                EntityPortrait.Quad(quad.positions, uv, texture, -1)
            }
        }

        /** Draws the book [quads] at open amount [open] for the image at ([left], [top]), GUI pixels mapped by [offset] and [scale]. */
        fun drawBookQuads(quads: List<EntityPortrait.Quad>, open: Float, left: Int, top: Int, offset: Vec2f, scale: Float, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
            val x0 = left + BOOK_X
            val y0 = top + BOOK_Y
            GuiPortrait.draw(quads, bookMatrix(open, x0, y0), x0, y0, x0 + BOOK_WIDTH, y0 + BOOK_HEIGHT, offset, scale, consumer, options, cull = true)
        }

        /** The off-screen target of the book in pixels at GUI scale [scale] (gaps-10 statement 7). */
        fun bookTarget(scale: Int) = Pair(BOOK_WIDTH * scale, BOOK_HEIGHT * scale)

        /** The Tab stops (Keyboard Tab order): the option list (rank 7, its first active option), then the slot groups. */
        fun tabStops(order: TabOrder, menu: EnchantmentMenu) {
            order.add(OPTIONS_STOP, 7, member = { it is OptionFocus }) { (0 until 3).firstOrNull { menu.active(it) }?.let { OptionFocus(it) } }
            order.addSlots(menu)
        }

        /**
         * The draw plan of option [i] (spec Enchantment table): background, then while the cost is not 0 the level sprite, the random name
         * drawn from [random] (seeded by the caller from data slot 3 before the first option) and the cost text.
         */
        fun optionPlan(menu: EnchantmentMenu, i: Int, left: Int, top: Int, highlight: Boolean, random: Random, measure: (ChatComponent) -> Int): List<Draw> {
            val bx = left + 60
            val by = top + 14 + 19 * i
            val cost = menu.cost(i)
            val active = menu.active(i)
            val background = when {
                !active -> "container/enchanting_table/enchantment_slot_disabled"
                highlight -> "container/enchanting_table/enchantment_slot_highlighted"
                else -> "container/enchanting_table/enchantment_slot"
            }
            val plan = arrayListOf<Draw>(Draw.Sprite(background, bx, by, 108, 19))
            if (cost == 0) return plan
            plan += Draw.Sprite("container/enchanting_table/level_${i + 1}${if (active) "" else "_disabled"}", bx + 1, by, 16, 16)
            val costText = TextComponent(cost)
            val costWidth = measure(costText)
            val name = TextComponent(ContainerFormulas.enchantmentWords(random), font = ALT_FONT)
            val nameColor = when {
                !active -> 0xFF342F25.toInt()
                highlight -> 0xFFFFFF80.toInt()
                else -> 0xFF685E4A.toInt()
            }
            val shownName = ContainerTooltips.prefixText(name, 86 - costWidth, measure)
            plan += Draw.Text(shownName, bx + 20, by + 2, nameColor, false)
            plan += Draw.Text(costText, bx + 108 - 2 - costWidth, by + 9, if (active) 0xFF80FF20.toInt() else 0xFF407F10.toInt(), true)
            return plan
        }

        /** Builds the clue tooltip lines for enchantment option [i] (spec Enchantment table). */
        fun optionTooltip(menu: EnchantmentMenu, i: Int): List<ChatComponent> {
            val cost = menu.cost(i)
            val clueId = menu.clue(i)
            val levelClue = menu.levelClue(i)
            if (cost <= 0 || clueId < 0 || levelClue < 0) return emptyList()
            val enchFull = ContainerTooltips.tooltipContext(menu.session).enchantmentName(clueId, levelClue) ?: return emptyList()
            val lang = menu.session.language
            val lines = ArrayList<ChatComponent>()
            lines += lang.tr("container.enchant.clue", enchFull).colored(ChatColors.WHITE)
            if (!menu.infiniteMaterials) {
                lines += ChatComponent.EMPTY
                val playerLevel = menu.session.player.experienceCondition.level
                if (playerLevel < cost) {
                    lines += lang.tr("container.enchant.level.requirement", cost).colored(ChatColors.RED)
                } else {
                    val req = i + 1
                    val lapisKey = if (req == 1) "container.enchant.lapis.one" else "container.enchant.lapis.many"
                    val levelKey = if (req == 1) "container.enchant.level.one" else "container.enchant.level.many"
                    lines += lang.tr(lapisKey, req).colored(if (menu.lapis >= req) ChatColors.GRAY else ChatColors.RED)
                    lines += lang.tr(levelKey, req).colored(ChatColors.GRAY)
                }
            }
            return lines
        }
    }
}

/** grindstone: error icon at (92, 31) (Animated widgets, Grindstone). */
class GrindstoneScreen(gui: GUIRenderer, container: GrindstoneMenu) : ContainerScreen<GrindstoneMenu>(gui, container) {
    override fun drawBackground(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int) {
        canvas.background("grindstone", left, top, 0, 0, imageWidth, imageHeight)
        if ((container.slots[0].stack != null || container.slots[1].stack != null) && container.slots[2].stack == null) {
            canvas.sprite("container/grindstone/error", left + 92, top + 31, 28, 21)
        }
    }
}

/** smithing: cycling template icons, server error flag and error tooltip (Animated widgets, Smithing). */
class SmithingScreen(gui: GUIRenderer, container: SmithingMenu) : ContainerScreen<SmithingMenu>(gui, container) {
    override val titleX get() = 44
    override val titleY get() = 15
    private val slotIcons = listOf(SlotIcons(TEMPLATE_ICONS), SlotIcons(), SlotIcons())
    private val template get() = when (container.slots[0].stack?.item?.identifier) {
        NETHERITE_TEMPLATE -> NETHERITE
        in TRIM_TEMPLATES -> TRIM
        else -> null
    }

    override fun onTick() {
        val template = template
        slotIcons[0].tick(TEMPLATE_ICONS)
        slotIcons[1].tick(template?.base.orEmpty())
        slotIcons[2].tick(template?.addition.orEmpty())
    }

    override fun drawBackground(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int) {
        canvas.background("smithing", left, top, 0, 0, imageWidth, imageHeight)
        if (container.error) canvas.sprite("container/smithing/error", left + 65, top + 46, 28, 21)
        drawPlan(canvas, backgroundPlan(session.ticker.timer.unfrozen()))
        drawStand(canvas)
    }

    fun backgroundPlan(partial: Float): List<Draw.Sprite> = buildList {
        for ((index, icons) in slotIcons.withIndex()) {
            val slot = container.slots[index]
            if (slot.stack == null) icons.append(this, left + slot.x, top + slot.y, partial)
        }
    }

    private class SlotIcons(private var icons: List<String> = emptyList()) {
        private var ticks = 0L
        private var index = 0

        fun tick(next: List<String>) {
            if (next != icons) {
                icons = next
                index = 0
            }
            if (icons.isEmpty()) return
            ticks++
            if (ticks % CYCLE_TICKS == 0L) index = (index + 1) % icons.size
        }

        fun append(plan: MutableList<Draw.Sprite>, x: Int, y: Int, partial: Float) {
            if (icons.isEmpty()) return
            val alpha = if (icons.size == 1 || ticks < CYCLE_TICKS) 1.0f else minOf(ticks % CYCLE_TICKS + partial, FADE_TICKS) / FADE_TICKS
            if (icons.size > 1 && ticks >= CYCLE_TICKS && ticks % CYCLE_TICKS <= FADE_TICKS) GuiAnimation.mark()
            if (alpha < 1.0f) plan += icon(Math.floorMod(index - 1, icons.size), x, y, 1.0f - alpha)
            plan += icon(index, x, y, alpha)
        }

        private fun icon(index: Int, x: Int, y: Int, alpha: Float) =
            Draw.Sprite("container/slot/${icons[index]}", x, y, 16, 16, 0xFFFFFF or ((alpha * 255.0f).toInt() shl 24))
    }

    /** The armour-stand preview of the result inside (121, 20) to (161, 80) at scale 25 (Smithing). */
    private fun drawStand(canvas: ContainerSprites.Canvas) {
        val stand = stand ?: return
        equip(session, stand, container.slots[3].stack)
        val portrait = portrait(stand) ?: return
        val matrix = GuiPortrait.place(left + 121, top + 20, left + 161, top + 80, 25.0f, 1.0f) {
            rotateX(25.0f)
            rotateZ(180.0f)
        }
        drawPortrait(canvas, portrait.quads(EntityPortrait.Pose(210.0f, 0.0f, 25.0f)), matrix, 121, 20, 161, 80, portrait.tree)
    }

    private val stand by lazy {
        val type = session.registries.entityType[ArmorStand.identifier] ?: return@lazy null
        val stand = runCatching { type.build(session, session.player.physics.position, EntityRotation(0.0f, 0.0f), null, null)?.apply { init() } }.getOrNull() as? ArmorStand
        stand?.apply { data[ArmorStand.FLAGS_DATA] = (SHOW_ARMS or NO_BASE_PLATE).toByte() }
    }

    override fun drawExtraTooltip(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int): Boolean {
        if (errorTooltip(container.error, mouseX - left, mouseY - top)) {
            val lines = ContainerTooltips.wrapText(session.language.tr("container.upgrade.error_tooltip"), 115) { canvas.hud.width(it) }
            ContainerTooltips.drawLines(canvas, lines, mouseX, mouseY, titleLines = 0)
            return true
        }
        return false
    }

    protected override fun emptySlotTooltip(slot: MenuSlot): List<ChatComponent>? {
        if (slot.stack != null) return null
        if (slot.index == 0) return listOf(session.language.tr("container.upgrade.missing_template_tooltip"))
        if (slot.index != 1 && slot.index != 2) return null
        val kind = template?.kind ?: return null
        val key = if (slot.index == 1) "base_slot_description" else "additions_slot_description"
        return listOf(session.language.tr("item.minecraft.smithing_template.$kind.$key"))
    }

    private class Template(val kind: String, val base: List<String>, val addition: List<String>)

    companion object {
        private const val SHOW_ARMS = 0x04
        private const val NO_BASE_PLATE = 0x08
        private val SLOTS = mapOf("head" to EquipmentSlots.HEAD, "chest" to EquipmentSlots.CHEST, "legs" to EquipmentSlots.LEGS, "feet" to EquipmentSlots.FEET)
        private val TEMPLATE_ICONS = listOf("smithing_template_armor_trim", "smithing_template_netherite_upgrade")
        private val NETHERITE_TEMPLATE = minecraft("netherite_upgrade_smithing_template")
        private val TRIM_TEMPLATES = listOf("sentry", "dune", "coast", "wild", "ward", "eye", "vex", "tide", "snout", "rib", "spire", "wayfinder", "shaper", "silence", "raiser", "host", "flow", "bolt")
            .map { minecraft("${it}_armor_trim_smithing_template") }.toSet()
        private val TRIM = Template("armor_trim", listOf("helmet", "chestplate", "leggings", "boots"), listOf("ingot", "redstone_dust", "lapis_lazuli", "quartz", "diamond", "emerald", "amethyst_shard"))
        private val NETHERITE = Template("netherite_upgrade", listOf("helmet", "sword", "chestplate", "pickaxe", "leggings", "axe", "boots", "hoe", "shovel", "nautilus_armor", "spear"), listOf("ingot"))
        private const val CYCLE_TICKS = 30
        private const val FADE_TICKS = 4.0f

        /** Whether the error tooltip shows: the flag is set and the image-relative mouse is in the box one pixel larger than the icon, 64 ≤ x < 94 and 45 ≤ y < 68. */
        fun errorTooltip(error: Boolean, x: Int, y: Int) = error && x in 64 until 94 && y in 45 until 68

        /** The result on the head, chest, legs or feet when its equippable slot says so, otherwise in the left hand (the stand's off hand). */
        fun equip(session: PlaySession, stand: ArmorStand, result: ItemStack?) {
            for (slot in EquipmentSlots.VALUES) stand.equipment[slot] = null
            result ?: return
            stand.equipment[SLOTS[ItemRules.equipmentSlot(session, result)] ?: EquipmentSlots.OFF_HAND] = result
        }
    }
}

/**
 * The scroll amount of a rebuilt scroll list (Animated widgets, Loom and Stonecutter). The list is rebuilt when an input stack changes item or
 * components (count changes alone do not rebuild); a remembering list (the loom) starts at the amount it had the last time it showed buttons,
 * any other list at the top.
 */
class ListScroll(val list: ContainerFormulas.ScrollList, private val remember: Boolean) {
    var amount = 0.0
    private var remembered = 0.0
    private var shown = false
    private var inputs: List<ItemStack?>? = null

    /** Rebuilds when [current] differs from the last inputs; [content] rebuilds the list and returns its content height. Returns whether it rebuilt. */
    fun sync(current: List<ItemStack?>, content: () -> Int): Boolean {
        val last = inputs
        if (last != null && last.size == current.size && current.indices.all { ItemRules.same(current[it], last[it]) }) return false
        inputs = current
        if (remember && shown) remembered = amount
        val height = content()
        shown = height > 0
        amount = if (remember) remembered.coerceIn(0.0, list.max(height).toDouble()) else 0.0
        return true
    }
}

/** The first of [count] buttons in [columns] columns and rows of [rowHeight] pixels that a list scrolled by [amount] draws. */
private fun firstVisible(amount: Double, rowHeight: Int, columns: Int, count: Int) = minOf(amount.toInt() / rowHeight * columns, count - 1).coerceAtLeast(0)

/** loom: 4x4 pattern scroll list with remembered scroll, empty icons and 6-layer error (Animated widgets, Loom). */
class LoomScreen(gui: GUIRenderer, container: LoomMenu) : ContainerScreen<LoomMenu>(gui, container) {
    override val titleY get() = 4
    val scroll = ListScroll(ContainerFormulas.LOOM, remember = true)
    val scrollAmount get() = scroll.amount
    private var draggingBar = false
    private var lastDragY = 0.0

    private val showButtons get() = container.slots[0].stack != null && container.slots[1].stack != null && container.layers() < LoomMenu.MAX_LAYERS && container.selectable.isNotEmpty()
    private val contentHeight get() = if (showButtons) ((container.selectable.size + 3) / 4) * 14 else 0

    override fun addExtraTabStops() {
        tabOrder.add(LIST_STOP, 7, member = { it is PatternFocus }) { if (showButtons) PatternFocus(firstVisible(scrollAmount, 14, 4, container.selectable.size)) else null }
    }

    private fun syncInputs() {
        val rebuilt = scroll.sync(listOf(container.slots[0].stack, container.slots[1].stack, container.slots[2].stack)) {
            container.update()
            contentHeight
        }
        if (rebuilt && tabOrder.focused is PatternFocus) tabOrder.clearFocus()
    }

    override fun drawBackground(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int) {
        syncInputs()
        canvas.background("loom", left, top, 0, 0, imageWidth, imageHeight)
        if (container.slots[0].stack == null) canvas.sprite("container/slot/banner", left + 13, top + 26, 16, 16)
        if (container.slots[1].stack == null) canvas.sprite("container/slot/dye", left + 33, top + 26, 16, 16)
        if (container.slots[2].stack == null) canvas.sprite("container/slot/banner_pattern", left + 23, top + 45, 16, 16)

        val max = ContainerFormulas.LOOM.max(contentHeight)
        val thumbY = top + 13 + ContainerFormulas.LOOM.thumbY(scrollAmount, contentHeight)
        canvas.sprite(if (max > 0) "container/loom/scroller" else "container/loom/scroller_disabled", left + 119, if (max > 0) thumbY else top + 13, 12, 15)

        if (showButtons) {
            val shift = scrollAmount.toInt()
            val list = canvas.clipped(left + 60, top + 13, 56, 56)
            val hovered = patternAt(mouseX, mouseY)
            for (i in container.selectable.indices) {
                val bx = left + 60 + (i % 4) * 14
                val by = top + 13 + (i / 4) * 14 - shift
                if (by + 14 <= top + 13 || by >= top + 69) continue
                val sprite = when {
                    i == container.selected -> "container/loom/pattern_selected"
                    highlighted(PatternFocus(i), i == hovered) -> "container/loom/pattern_highlighted"
                    else -> "container/loom/pattern"
                }
                list.sprite(sprite, bx, by, 14, 14)
                drawPlan(list, patternIcon(patternAsset(session, container.selectable[i]) ?: continue, bx, by))
            }
        }
        val result = container.slots[3].stack
        val layers = container.layers()
        if (result != null && layers < LoomMenu.MAX_LAYERS) {
            val color = DyeColors.NAME_MAP[result.item.identifier.path.removeSuffix("_banner")]
            if (color != null) drawPlan(canvas, previewPlan(color, SpecialItemModels.patterns(result.components, session.registries), left, top))
        }
        if (container.slots[0].stack != null && layers >= LoomMenu.MAX_LAYERS) {
            canvas.sprite("container/loom/error", left + 138, top + 52, 26, 26)
        }
    }

    private fun patternAt(x: Int, y: Int): Int? {
        if (!showButtons || x !in (left + 60) until (left + 116) || y !in (top + 13) until (top + 69)) return null
        return (y - (top + 13) + scrollAmount.toInt()) / 14 * 4 + (x - (left + 60)) / 14
    }

    /** The pattern grid: each button titled by its pattern's colour name, "Selected: " while selected. */
    override fun stopNarratable(id: Any, rank: Int): NarratableEntry? {
        if (id !== LIST_STOP) return super.stopNarratable(id, rank)
        val count = container.selectable.size
        return groupNarratable(id, rank, count, patternAt(mouseX.toInt(), mouseY.toInt()), (tabOrder.focused as? PatternFocus)?.index, { output, i -> WidgetNarration.gridPosition(output, 4, count, i) }, { WidgetNarration.groupUsage(it, "narration.group_navigation.usage.pattern", WidgetNarration.Directions.ANY, count) }) { output, i, focused ->
            WidgetNarration.button(output, selectedTitle(output, i == container.selected, WidgetNarration.buttonTitle(output, patternTooltip(container, i)?.plain ?: "")), true, focused)
        }
    }

    override fun drawExtraTooltip(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int): Boolean {
        val pattern = tooltipButton((tabOrder.focused as? PatternFocus)?.index, patternAt(mouseX, mouseY)) ?: return false
        val line = patternTooltip(container, pattern) ?: return false
        ContainerTooltips.drawButton(canvas, listOf(line), mouseX, mouseY, bounds(PatternFocus(pattern), 14, 14), keyboardInput)
        return true
    }

    override fun onScreenMousePress(x: Double, y: Double, button: Int, mods: ContainerInput.Modifiers): Boolean {
        if (button != 0) return false
        val max = ContainerFormulas.LOOM.max(contentHeight)
        if (max > 0 && x >= left + 119 && x <= left + 131 && y >= top + 13 && y < top + 69) {
            draggingBar = true
            lastDragY = y
            return true
        }
        val idx = patternAt(floor(x).toInt(), floor(y).toInt())?.takeIf { it in container.selectable.indices } ?: return false
        press(idx)
        return true
    }

    private fun press(index: Int) {
        val wasSelected = container.selected == index
        if (ContainerClicks.button(container, index) && !wasSelected) session.world.audio?.play2D(SELECT_PATTERN)
    }

    override fun activateFocusedWidget() = (tabOrder.focused as? PatternFocus)?.let { press(it.index); true } ?: super.activateFocusedWidget()

    override fun listStep(focused: Any, key: KeyCodes) = (focused as? PatternFocus)?.let { TabOrder.gridStep(it.index, container.selectable.size, 4, key) }?.let { PatternFocus(it) }

    override fun reveal(focused: Any) { if (focused is PatternFocus) scroll.amount = ContainerFormulas.LOOM.reveal(scroll.amount, focused.index / 4 * 14, 14, contentHeight) }

    override fun widgetPosition(focused: Any) = (focused as? PatternFocus)?.let { Pair(left + 60 + it.index % 4 * 14, top + 13 + it.index / 4 * 14 - scrollAmount.toInt()) } ?: super.widgetPosition(focused)

    data class PatternFocus(val index: Int)

    override fun onScreenMouseMove(x: Double, y: Double) {
        if (!draggingBar) return
        if (guiRenderer.pointerDrags) scroll.amount = ContainerFormulas.LOOM.drag(scrollAmount, y - lastDragY, y, top + 13, contentHeight)
        lastDragY = y
    }

    override fun onScreenMouseRelease(x: Double, y: Double, button: Int) {
        if (button == 0) draggingBar = false
    }

    override fun onScreenScroll(x: Double, y: Double, dx: Double, dy: Double): Boolean {
        if (x < left + 60 || x >= left + 116 || y < top + 13 || y >= top + 69) return false
        syncInputs()
        scroll.amount = ContainerFormulas.LOOM.wheel(scrollAmount, dy, contentHeight) ?: return false
        return true
    }

    companion object {
        private val LIST_STOP = Any()
        val SELECT_PATTERN = minecraft("ui.loom.select_pattern")

        /** The tooltip of pattern button [i]: the pattern's translation key, a dot and the dye slot item's colour name, white without a dye component (Animated widgets, Loom). */
        fun patternTooltip(menu: LoomMenu, i: Int): ChatComponent? {
            val id = menu.selectable.getOrNull(i) ?: return null
            val key = SyncedData.entry(menu.session.registries, LoomMenu.BANNER_PATTERN, id)?.get("translation_key") ?: return null
            return ItemTooltipGenerator.bannerPatternName(key.toString(), menu.color.name.lowercase(), menu.session.language)
        }

        private val PATTERN_GRAY = BlockEntityRenderLogic.dyeTint(DyeColors.GRAY)

        /** The synced pattern's asset id, or its name for an entry without data. */
        fun patternAsset(session: PlaySession, id: Int): String? {
            val (name, data) = session.registries.synced[LoomMenu.BANNER_PATTERN]?.getOrNull(id) ?: return null
            return ResourceLocation.of((data?.get("asset_id") ?: name).toString()).toMinifiedString()
        }

        /** The pattern icon of a button at ([x], [y]): a 5 × 10 fill in the gray dye tint at (x + 4, y + 2) under u 0 to 21/64, v 1/64 to 41/64 of the pattern's banner sprite. */
        fun patternIcon(asset: String, x: Int, y: Int) = listOf(
            Draw.Fill(x + 4, y + 2, x + 9, y + 12, PATTERN_GRAY),
            Draw.Texture(BlockEntityRenderLogic.bannerPatternSprite(asset).texture(), x + 4, y + 2, 5, 10, 0.0f, 1.0f / 64.0f, 21.0f / 64.0f, 41.0f / 64.0f),
        )

        /**
         * The result preview inside (141, 8) to (161, 48): the 20 × 40 flag face (u 1/64 to 21/64, v 1/64 to 41/64) of the banner body sprite, the base layer
         * tinted [color] and the first 16 pattern [layers] tinted with their dyes (rendering/block-entity-models 24 to 26).
         */
        fun previewPlan(color: DyeColors, layers: List<Pair<String, DyeColors>>, left: Int, top: Int): List<Draw> {
            fun face(sprite: String, tint: Int) = Draw.Texture(BlockEntityRenderLogic.bannerPatternSprite(sprite).texture(), left + 141, top + 8, 20, 40, 1.0f / 64.0f, 1.0f / 64.0f, 21.0f / 64.0f, 41.0f / 64.0f, tint)
            val plan = arrayListOf(face("banner_base", HudCanvas.WHITE), face("base", BlockEntityRenderLogic.dyeTint(color)))
            for ((pattern, dye) in layers.take(16)) plan += face(pattern, BlockEntityRenderLogic.dyeTint(dye))
            return plan
        }
    }
}

/** stonecutter: 4x3 recipe scroll list rebuilt at top on item/component change (Animated widgets, Stonecutter). */
class StonecutterScreen(gui: GUIRenderer, container: StonecutterMenu) : ContainerScreen<StonecutterMenu>(gui, container) {
    override val titleY get() = 5
    val scroll = ListScroll(ContainerFormulas.STONECUTTER, remember = false)
    val scrollAmount get() = scroll.amount
    private var draggingBar = false
    private var lastDragY = 0.0

    private val recipes get() = container.recipes()
    private val contentHeight get() = ((recipes.size + 3) / 4) * 18

    override fun addExtraTabStops() {
        tabOrder.add(LIST_STOP, 7, member = { it is RecipeFocus }) { if (recipes.isNotEmpty()) RecipeFocus(firstVisible(scrollAmount, 18, 4, recipes.size)) else null }
    }

    private fun syncInput() {
        if (scroll.sync(listOf(container.slots[0].stack)) { contentHeight } && tabOrder.focused is RecipeFocus) tabOrder.clearFocus()
    }

    override fun drawBackground(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int) {
        syncInput()
        canvas.background("stonecutter", left, top, 0, 0, imageWidth, imageHeight)
        val max = ContainerFormulas.STONECUTTER.max(contentHeight)
        val thumbY = top + 15 + ContainerFormulas.STONECUTTER.thumbY(scrollAmount, contentHeight)
        canvas.sprite(if (max > 0) "container/stonecutter/scroller" else "container/stonecutter/scroller_disabled", left + 119, if (max > 0) thumbY else top + 15, 12, 15)

        val list = recipes
        val clipped = canvas.clipped(left + 52, top + 15, 64, 54)
        val shift = scrollAmount.toInt()
        val hovered = recipeAt(mouseX, mouseY)
        for ((i, recipe) in list.withIndex()) {
            val bx = left + 52 + (i % 4) * 16
            val by = top + 15 + (i / 4) * 18 - shift
            if (by + 18 <= top + 15 || by >= top + 69) continue
            val sprite = when {
                i == container.selected -> "container/stonecutter/recipe_selected"
                highlighted(RecipeFocus(i), i == hovered) -> "container/stonecutter/recipe_highlighted"
                else -> "container/stonecutter/recipe"
            }
            clipped.sprite(sprite, bx, by, 16, 18)
            val stack = SlotDisplayResolver(session).first(recipe.result)
            if (stack != null) drawItem(clipped, stack, bx, by + 1)
        }
    }

    private fun recipeAt(x: Int, y: Int): Int? {
        if (x !in (left + 52) until (left + 116) || y !in (top + 15) until (top + 69)) return null
        return (y - (top + 15) + scrollAmount.toInt()) / 18 * 4 + (x - (left + 52)) / 16
    }

    /** The recipe grid: "Recipe for <result> button", "Selected: " while selected. */
    override fun stopNarratable(id: Any, rank: Int): NarratableEntry? {
        if (id !== LIST_STOP) return super.stopNarratable(id, rank)
        val list = recipes
        return groupNarratable(id, rank, list.size, recipeAt(mouseX.toInt(), mouseY.toInt()), (tabOrder.focused as? RecipeFocus)?.index, { output, i -> WidgetNarration.gridPosition(output, 4, list.size, i) }, { WidgetNarration.groupUsage(it, "narration.group_navigation.usage.recipe", WidgetNarration.Directions.ANY, list.size) }) { output, i, focused ->
            val name = SlotDisplayResolver(session).first(list[i].result)?.let { ContainerTooltips.hoverName(session, it).plain } ?: ""
            WidgetNarration.button(output, selectedTitle(output, i == container.selected, output.tr("narration.recipe", WidgetNarration.buttonTitle(output, name))), true, focused)
        }
    }

    override fun drawExtraTooltip(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int): Boolean {
        val index = tooltipButton((tabOrder.focused as? RecipeFocus)?.index, recipeAt(mouseX, mouseY)) ?: return false
        val stack = recipes.getOrNull(index)?.let { SlotDisplayResolver(session).first(it.result) } ?: return false
        val cell = if (keyboardInput) ContainerTooltips.cell(bounds(RecipeFocus(index), 16, 18)) else null
        ContainerTooltips.drawItemTooltip(canvas, session, stack, mouseX, mouseY, cell, advanced = ContainerGUIManager.advancedTooltips) { s, ix, iy -> drawItem(canvas, s, ix, iy) }
        return true
    }

    override fun onScreenMousePress(x: Double, y: Double, button: Int, mods: ContainerInput.Modifiers): Boolean {
        if (button != 0) return false
        val max = ContainerFormulas.STONECUTTER.max(contentHeight)
        if (max > 0 && x >= left + 119 && x <= left + 131 && y >= top + 15 && y < top + 69) {
            draggingBar = true
            lastDragY = y
            return true
        }
        return press(recipeAt(floor(x).toInt(), floor(y).toInt()) ?: return false)
    }

    private fun press(index: Int): Boolean {
        if (index !in recipes.indices || !ContainerClicks.button(container, index)) return false
        session.world.audio?.play2D(SELECT_RECIPE)
        return true
    }

    override fun activateFocusedWidget() = (tabOrder.focused as? RecipeFocus)?.let { press(it.index); true } ?: super.activateFocusedWidget()

    override fun listStep(focused: Any, key: KeyCodes) = (focused as? RecipeFocus)?.let { TabOrder.gridStep(it.index, recipes.size, 4, key) }?.let { RecipeFocus(it) }

    override fun reveal(focused: Any) { if (focused is RecipeFocus) scroll.amount = ContainerFormulas.STONECUTTER.reveal(scroll.amount, focused.index / 4 * 18, 18, contentHeight) }

    override fun widgetPosition(focused: Any) = (focused as? RecipeFocus)?.let { Pair(left + 52 + it.index % 4 * 16, top + 15 + it.index / 4 * 18 - scrollAmount.toInt()) } ?: super.widgetPosition(focused)

    data class RecipeFocus(val index: Int)

    override fun onScreenMouseMove(x: Double, y: Double) {
        if (!draggingBar) return
        if (guiRenderer.pointerDrags) scroll.amount = ContainerFormulas.STONECUTTER.drag(scrollAmount, y - lastDragY, y, top + 15, contentHeight)
        lastDragY = y
    }

    override fun onScreenMouseRelease(x: Double, y: Double, button: Int) {
        if (button == 0) draggingBar = false
    }

    override fun onScreenScroll(x: Double, y: Double, dx: Double, dy: Double): Boolean {
        if (x < left + 52 || x >= left + 116 || y < top + 15 || y >= top + 69) return false
        syncInput()
        scroll.amount = ContainerFormulas.STONECUTTER.wheel(scrollAmount, dy, contentHeight) ?: return false
        return true
    }

    companion object {
        private val LIST_STOP = Any()
        val SELECT_RECIPE = minecraft("ui.stonecutter.select_recipe")
    }
}

/** cartography_table: scaled/duplicated/locked map preview and error icon (Animated widgets, Cartography table). */
class CartographyScreen(gui: GUIRenderer, container: CartographyMenu) : ContainerScreen<CartographyMenu>(gui, container) {
    override val titleY get() = 4

    override fun drawBackground(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int) {
        canvas.background("cartography_table", left, top, 0, 0, imageWidth, imageHeight)
        val map = container.slots[0].stack
        val preview = computePreview(map, container.slots[1].stack, session.world.maps, map != null && isExtendableMap(session, map))
        val hud = canvas.hud
        for (op in previewPlan(preview, left, top)) {
            if (op !is Draw.MapImage) {
                canvas.draw(op)
                continue
            }
            GuiMapDrawer.draw(context, hud.consumer, hud.options, hud.offset.x + op.x, hud.offset.y + op.y, op.scale, preview.mapId ?: continue, preview.record ?: continue)
        }
    }

    /** The saved map data of the map slot item, when loaded: its lock, scale and whether the item is in minecraft:extendable_maps. */
    data class MapState(val locked: Boolean, val scale: Int, val extendable: Boolean)

    enum class PreviewMode {
        PLAIN,
        SCALING,
        DUPLICATING,
        LOCKING,
    }

    /** The preview background, the error icon and the loaded map drawn in it. */
    data class PreviewState(val mode: PreviewMode, val showError: Boolean, val mapId: Int?, val record: MapRecord?)

    companion object {
        private val EXTENDABLE_MAPS = minecraft("extendable_maps")

        fun isExtendableMap(session: PlaySession, stack: ItemStack): Boolean {
            val tag = session.tags[MinecraftTagTypes.ITEM]?.get(EXTENDABLE_MAPS) ?: return ItemRules.isItem(stack, ItemRules.FILLED_MAP)
            return stack.item in tag
        }

        /** The preview of the addition (Animated widgets, Cartography table); [map] is the loaded saved map data of the map slot item, null when there is no map-id item or its data is not loaded. */
        fun preview(addition: ItemStack?, map: MapState?): Pair<PreviewMode, Boolean> {
            val paper = addition != null && ItemRules.isItem(addition, ItemRules.PAPER)
            val copy = addition != null && ItemRules.isItem(addition, ItemRules.MAP)
            val glass = addition != null && ItemRules.isItem(addition, ItemRules.GLASS_PANE)
            val unscalable = map != null && (!map.extendable || map.scale >= 4)
            val failed = paper && map != null && (map.locked || unscalable)
            val mode = when {
                paper && !failed -> PreviewMode.SCALING
                copy -> PreviewMode.DUPLICATING
                glass -> PreviewMode.LOCKING
                else -> PreviewMode.PLAIN
            }
            return Pair(mode, map != null && ((map.locked && (paper || glass)) || (paper && unscalable)))
        }

        fun computePreview(mapStack: ItemStack?, addition: ItemStack?, maps: WorldMaps, isExtendable: Boolean): PreviewState {
            val mapId = mapStack?.components?.mapId
            val record = mapId?.let { maps[it] }
            val (mode, error) = preview(addition, record?.let { MapState(it.locked, it.scale.toInt(), isExtendable) })
            return PreviewState(mode, error, if (record != null) mapId else null, record)
        }

        fun previewPlan(addition: ItemStack?, map: MapState?, left: Int, top: Int): List<Draw> {
            val (mode, error) = preview(addition, map)
            return previewPlan(mode, error, map != null, left, top)
        }

        fun previewPlan(preview: PreviewState, left: Int, top: Int) = previewPlan(preview.mode, preview.showError, preview.record != null, left, top)

        private fun previewPlan(mode: PreviewMode, error: Boolean, loaded: Boolean, left: Int, top: Int): List<Draw> {
            val plan = ArrayList<Draw>()
            fun image(x: Int, y: Int, scale: Float) {
                if (loaded) plan += Draw.MapImage(left + x, top + y, scale)
            }
            when (mode) {
                PreviewMode.SCALING -> {
                    plan += Draw.Sprite("container/cartography_table/scaled_map", left + 67, top + 13, 66, 66)
                    image(85, 31, 0.226f)
                }
                PreviewMode.DUPLICATING -> {
                    plan += Draw.Sprite("container/cartography_table/duplicated_map", left + 83, top + 13, 50, 66)
                    image(86, 16, 0.34f)
                    plan += Draw.Sprite("container/cartography_table/duplicated_map", left + 67, top + 29, 50, 66)
                    image(70, 32, 0.34f)
                }
                else -> {
                    plan += Draw.Sprite("container/cartography_table/map", left + 67, top + 13, 66, 66)
                    image(71, 17, 0.45f)
                    if (mode == PreviewMode.LOCKING) plan += Draw.Sprite("container/cartography_table/locked", left + 118, top + 60, 10, 14)
                }
            }
            if (error) plan += Draw.Sprite("container/cartography_table/error", left + 35, top + 31, 28, 21)
            return plan
        }
    }
}

/** merchant: trade scroll list, discounts, out-of-stock, xp bar and repeat key (Animated widgets, Merchant). */
class MerchantScreen(gui: GUIRenderer, container: MerchantMenu) : ContainerScreen<MerchantMenu>(gui, container, 276, 166) {
    var scrollAmount = 0.0
        private set
    private var draggingBar = false
    private var lastDragY = 0.0
    private var lastOffers: List<Trade>? = null

    private val contentHeight get() = container.offers.size * 20

    override fun rebuildTabOrder() {
        tabOrder.clear()
        tabStops(tabOrder, container) { scrollAmount }
    }

    private fun syncScroll() {
        if (container.offers === lastOffers) return
        if (lastOffers != null && tabOrder.focused is TradeFocus) tabOrder.clearFocus()
        lastOffers = container.offers
        scrollAmount = scrollAmount.coerceIn(0.0, ContainerFormulas.MERCHANT.max(contentHeight).toDouble())
    }

    override fun drawBackground(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int) {
        syncScroll()
        canvas.background("villager", left, top, 0, 0, imageWidth, imageHeight, sheetWidth = 512, sheetHeight = 256)
        val selected = container.offers.getOrNull(container.selected)
        if (selected != null && MerchantMenu.outOfStock(selected)) {
            canvas.sprite("container/villager/out_of_stock", left + 182, top + 35, 28, 21)
        }
    }

    override fun drawLabels(canvas: ContainerSprites.Canvas) {
        drawPlan(canvas, labelPlan(title(container), session.language.tr("container.inventory"), session.language.tr("merchant.trades"), left, top) { canvas.hud.width(it) })
    }

    override fun drawForeground(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int) = drawPlan(canvas, barPlan(container, left, top))

    override fun drawWidgets(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int) {
        val list = canvas.clipped(left + 5, top + 18, 88, 139)
        for ((i, offer) in container.offers.withIndex()) {
            val bx = left + 5
            val by = top + buttonY(i, scrollAmount)
            if (by + 20 <= top + 18 || by >= top + 157) continue
            val hovered = mouseX in bx until (bx + 88) && mouseY in by until (by + 20) && mouseY in (top + 18) until (top + 157)
            drawPlan(list, buttonPlan(offer, bx, by, highlighted(TradeFocus(i), hovered)))
        }
        canvas.draw(scrollerPlan(container, scrollAmount, left, top))
    }

    override fun drawExtraTooltip(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int): Boolean {
        val selected = container.offers.getOrNull(container.selected)
        val rx = mouseX - left
        val ry = mouseY - top
        val focused = (tabOrder.focused as? TradeFocus)?.takeIf { keyboardInput }
        if (focused != null) container.offers.getOrNull(focused.index)?.let { offer ->
            ContainerTooltips.drawLines(canvas, listOf(focusedTradeNarration(session, offer)), mouseX, mouseY, ContainerTooltips.cell(bounds(focused, 88, 20)), titleLines = 0)
            return true
        }
        if (selected != null && MerchantMenu.outOfStock(selected) && container.canRestock && rx in 185..208 && ry in 34..56) {
            ContainerTooltips.drawLines(canvas, listOf(session.language.tr("merchant.deprecated")), mouseX, mouseY, titleLines = 0)
            return true
        }
        if (!keyboardInput) tradeTooltip(container, scrollAmount, rx, ry)?.let { stack ->
            ContainerTooltips.drawItemTooltip(canvas, session, stack, mouseX, mouseY, advanced = ContainerGUIManager.advancedTooltips, split = false) { s, ix, iy -> drawItem(canvas, s, ix, iy) }
            return true
        }
        return false
    }

    /** The trade list: each button titled by its trade text, without "button". */
    override fun stopNarratable(id: Any, rank: Int): NarratableEntry? {
        if (id !== TRADES_STOP) return super.stopNarratable(id, rank)
        val offers = container.offers
        val x = mouseX.toInt() - left
        val y = mouseY.toInt() - top
        val hovered = if (x in 5 until 93 && y in 18 until 157) (y - 18 + scrollAmount.toInt()) / 20 else null
        return groupNarratable(id, rank, offers.size, hovered, (tabOrder.focused as? TradeFocus)?.index, { output, i -> WidgetNarration.listPosition(output, "narrator.position.list", offers.size, i) }, { WidgetNarration.groupUsage(it, "narration.group_navigation.usage.trade", WidgetNarration.Directions.VERTICAL, offers.size) }) { output, i, focused ->
            WidgetNarration.button(output, focusedTradeNarration(session, offers[i]).plain, true, focused)
        }
    }

    override fun onScreenMousePress(x: Double, y: Double, button: Int, mods: ContainerInput.Modifiers): Boolean {
        if (button != 0) return false
        val max = ContainerFormulas.MERCHANT.max(contentHeight)
        if (max > 0 && x >= left + 94 && x <= left + 100 && y >= top + 18 && y < top + 157) {
            draggingBar = true
            lastDragY = y
            return true
        }
        if (x >= left + 5 && x < left + 93 && y >= top + 18 && y < top + 157) {
            val idx = ((y - (top + 18) + scrollAmount.toInt()).toInt()) / 20
            if (idx in container.offers.indices) {
                press(idx)
                return true
            }
        }
        return false
    }

    override fun onScreenMouseMove(x: Double, y: Double) {
        if (!draggingBar) return
        if (guiRenderer.pointerDrags) scrollAmount = ContainerFormulas.MERCHANT.drag(scrollAmount, y - lastDragY, y, top + 18, contentHeight)
        lastDragY = y
    }

    override fun onScreenMouseRelease(x: Double, y: Double, button: Int) {
        if (button == 0) draggingBar = false
    }

    override fun onScreenScroll(x: Double, y: Double, dx: Double, dy: Double): Boolean {
        if (x < left + 5 || x >= left + 93 || y < top + 18 || y >= top + 157) return false
        syncScroll()
        scrollAmount = ContainerFormulas.MERCHANT.wheel(scrollAmount, dy, contentHeight) ?: return false
        return true
    }

    override fun activateFocusedWidget(): Boolean {
        val focus = tabOrder.focused as? TradeFocus ?: return super.activateFocusedWidget()
        if (focus.index in container.offers.indices) press(focus.index)
        return true
    }

    private fun press(index: Int) {
        WidgetSound.playClick(guiRenderer)
        container.selectTrade(index)
    }

    override fun listStep(focused: Any, key: KeyCodes) = (focused as? TradeFocus)?.let { TabOrder.gridStep(it.index, container.offers.size, 1, key) }?.let { TradeFocus(it) }

    override fun reveal(focused: Any) { if (focused is TradeFocus) scrollAmount = ContainerFormulas.MERCHANT.reveal(scrollAmount, focused.index * 20, 20, contentHeight) }

    override fun widgetPosition(focused: Any) = (focused as? TradeFocus)?.let { Pair(left + 5, top + buttonY(it.index, scrollAmount)) } ?: super.widgetPosition(focused)

    override fun onScreenKey(key: KeyCodes, repeat: Boolean, mods: ContainerInput.Modifiers) = repeatPressed(key)

    override fun repeatPressed(code: KeyCodes): Boolean {
        if (!OptionKeys.matches(guiRenderer.context.environment.profiles.controls, "key.repeatRecipeOrTrade", code) || container.selected !in container.offers.indices) return false
        container.selectTrade(container.selected)
        return true
    }

    data class TradeFocus(val index: Int)

    companion object {
        private val TRADES_STOP = Any()
        private const val BAR_X = 136
        private const val BAR_Y = 16

        /** The merchant title: the base title, with the level name through merchant.title when the level is 1 to 5 and the bar is shown. */
        fun title(menu: MerchantMenu): ChatComponent {
            val language = menu.session.language
            val base = menu.title ?: language.tr("entity.minecraft.villager")
            if (menu.level !in 1..5 || !menu.showProgress) return base
            return language.tr("merchant.title", base, language.tr("merchant.level.${menu.level}"))
        }

        /** The title centred on x 187, the inventory label at (107, 72) and the trades heading centred on x 53. */
        fun labelPlan(title: ChatComponent, inventory: ChatComponent, trades: ChatComponent, left: Int, top: Int, measure: (ChatComponent) -> Int) = listOf(
            Draw.Text(title, left + 187 - measure(title) / 2, top + 6, LABEL_COLOR, false),
            Draw.Text(inventory, left + 107, top + 72, LABEL_COLOR, false),
            Draw.Text(trades, left + 53 - measure(trades) / 2, top + 6, LABEL_COLOR, false),
        )

        /** The Tab stops (Keyboard Tab order): the trade list (rank 3, its first button drawn at the [scroll] amount), then the slot groups. */
        fun tabStops(order: TabOrder, menu: MerchantMenu, scroll: () -> Double = { 0.0 }) {
            order.add(TRADES_STOP, 3, member = { it is TradeFocus }) { if (menu.offers.isNotEmpty()) TradeFocus(firstVisible(scroll(), 20, 1, menu.offers.size)) else null }
            order.addSlots(menu)
        }

        /** The image-relative top of trade button [index] at the scroll [amount]. */
        fun buttonY(index: Int, amount: Double) = 18 + index * 20 - amount.toInt()

        /** The experience bar (spec Merchant): background, filled part and future segment, only with offers, the bar shown and level below 5. */
        fun barPlan(menu: MerchantMenu, left: Int, top: Int): List<Draw> {
            if (menu.offers.isEmpty() || !menu.showProgress || menu.level >= 5) return emptyList()
            val plan = arrayListOf<Draw>(Draw.Sprite("container/villager/experience_bar_background", left + BAR_X, top + BAR_Y, 102, 5))
            val (filled, next) = ContainerFormulas.merchantBar(menu.level, menu.experience, menu.futureXp) ?: return plan
            if (filled > 0) plan += Draw.Region("container/villager/experience_bar_current", 102, 5, 0, 0, left + BAR_X, top + BAR_Y, filled, 5)
            if (next > 0) plan += Draw.Region("container/villager/experience_bar_result", 102, 5, filled, 0, left + BAR_X + filled, top + BAR_Y, next, 5)
            return plan
        }

        /** The 6 × 27 scroller at x 94: disabled at the list top when the list cannot scroll. */
        fun scrollerPlan(menu: MerchantMenu, amount: Double, left: Int, top: Int): Draw.Sprite {
            val content = menu.offers.size * 20
            if (ContainerFormulas.MERCHANT.max(content) <= 0) return Draw.Sprite("container/villager/scroller_disabled", left + 94, top + 18, 6, 27)
            return Draw.Sprite("container/villager/scroller", left + 94, top + 18 + ContainerFormulas.MERCHANT.thumbY(amount, content), 6, 27)
        }

        /** One 88 × 20 trade button at (x, y): background, cost A (struck-through base count and discounted count when discounted), cost B, arrow, result. */
        fun buttonPlan(offer: Trade, x: Int, y: Int, highlight: Boolean): List<Draw> {
            val plan = arrayListOf<Draw>(Draw.Sprite(if (highlight) "widget/button_highlighted" else "widget/button", x, y, 88, 20))
            val input1 = offer.input1
            if (input1 != null) {
                val discounted = MerchantMenu.discountedCount(offer)
                if (discounted != input1.count) {
                    plan += Draw.Item(input1, x + 5, y + 1, count = input1.count)
                    plan += Draw.Sprite("container/villager/discount_strikethrough", x + 12, y + 13, 9, 2)
                    plan += Draw.Count(discounted, x + 19, y + 1)
                } else {
                    plan += Draw.Item(input1, x + 5, y + 1)
                }
            }
            offer.input2?.let { plan += Draw.Item(it, x + 35, y + 1) }
            plan += Draw.Sprite(if (MerchantMenu.outOfStock(offer)) "container/villager/trade_arrow_out_of_stock" else "container/villager/trade_arrow", x + 55, y + 4, 10, 9)
            offer.output?.let { plan += Draw.Item(it, x + 68, y + 1) }
            return plan
        }

        /** The index of the trade button under the image-relative mouse, or null outside the list area or below the last offer. */
        fun hoveredTrade(menu: MerchantMenu, amount: Double, x: Int, y: Int): Int? {
            if (x !in 5 until 93 || y !in 18 until 157) return null
            return ((y - 18 + amount.toInt()) / 20).takeIf { it in menu.offers.indices }
        }

        /** The item tooltip of the trade button under the image-relative mouse: cost A below x + 20, cost B strictly between x + 30 and x + 50, the result above x + 65. */
        fun tradeTooltip(menu: MerchantMenu, amount: Double, x: Int, y: Int): ItemStack? {
            val offer = menu.offers.getOrNull(hoveredTrade(menu, amount, x, y) ?: return null) ?: return null
            val relative = x - 5
            return when {
                relative < 20 -> MerchantMenu.discountedStack(offer)
                relative > 30 && relative < 50 -> offer.input2
                relative > 65 -> offer.output
                else -> null
            }
        }

        /** Focused trade button tooltip (spec Merchant). */
        fun focusedTradeNarration(session: PlaySession, offer: Trade): ChatComponent {
            val lang = session.language
            fun describe(stack: ItemStack?): ChatComponent {
                if (stack == null) return ChatComponent.EMPTY
                val joined = ContainerTooltips.buildLines(session, stack).joinToString(" ") { it.message }
                return lang.tr("narration.count_and_item", stack.count, joined)
            }
            val costA = describe(MerchantMenu.discountedStack(offer))
            val result = describe(offer.output)
            val base = if (offer.input2 == null) lang.tr("narration.trade_offer.one_cost", costA, result)
            else lang.tr("narration.trade_offer.two_costs", costA, describe(offer.input2), result)
            return if (MerchantMenu.outOfStock(offer)) lang.tr("narration.trade_offer.out_of_stock", base) else base
        }
    }
}
