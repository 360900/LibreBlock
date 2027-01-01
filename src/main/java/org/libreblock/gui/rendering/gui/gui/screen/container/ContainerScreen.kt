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

import org.libreblock.gui.rendering.gui.elements.items.RawItemElement
import org.libreblock.gui.rendering.gui.widgets.Composition
import org.libreblock.gui.rendering.gui.widgets.FocusDirection
import org.libreblock.gui.rendering.gui.widgets.Rect
import org.libreblock.gui.rendering.gui.widgets.WidgetContainer
import org.libreblock.gui.rendering.gui.widgets.WidgetKeys
import org.libreblock.gui.rendering.title.ReloadOverlay
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.container.Container
import org.libreblock.data.container.ContainerClicks
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.menu.MenuSlot
import org.libreblock.data.container.menu.SlotSection
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.StatusEffectInstance
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.ItemBarCalculator
import org.libreblock.gui.narrator.NarratableEntry
import org.libreblock.gui.narrator.NarratableScreen
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.SlotNarration
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerTooltips.tr
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.Colored
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.gui.GUIMeshElement
import org.libreblock.gui.rendering.gui.gui.TickDrawn
import org.libreblock.gui.rendering.gui.gui.screen.Screen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenBackground
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.DrawnState
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.GuiAnimation
import org.libreblock.gui.rendering.gui.mesh.GuiCacheCheck.Companion.sameBits
import org.libreblock.gui.rendering.gui.mesh.KeptContent
import org.libreblock.gui.rendering.gui.mesh.GuiMeshCache
import org.libreblock.gui.rendering.gui.mesh.consumer.CachedGuiVertexConsumer
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.portrait.EntityPortrait
import org.libreblock.gui.rendering.entities.portrait.GuiPortrait
import org.libreblock.gui.rendering.models.item.DisplayContext
import org.libreblock.gui.rendering.models.item.ItemRenderUtil.getModel
import org.libreblock.gui.rendering.models.item.ItemStackDrawer
import org.libreblock.gui.rendering.renderer.drawable.AsyncDrawable
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.util.DepthTree
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.play.item.BundleItemSelectedC2SP
import kotlin.math.roundToInt

/** Base container screen (spec inventory/containers, Common screen geometry and Client click model). */
abstract class ContainerScreen<C : Container>(
    guiRenderer: GUIRenderer,
    val container: C,
    var imageWidth: Int = 176,
    var imageHeight: Int = 166,
) : Screen(guiRenderer), AsyncDrawable, NarratableScreen, TickDrawn {
    val session = container.session
    override val menuBlur get() = false
    override val isInGameInterface get() = true
    val input = ContainerInput(container) { slot, button, mode -> sendClick(slot, button, mode) }
    val tabOrder = TabOrder { !bookCovers }

    var left = 0
        protected set
    var top = 0
        protected set

    var mouseX = 0.0
        protected set
    var mouseY = 0.0
        protected set
    private var pointedSlot: MenuSlot? = null

    /** The slot under the pointer while the last input was the mouse; the keyboard acts on [focusedSlot] alone. */
    val hoveredSlot: MenuSlot? get() = if (keyboardInput) null else pointedSlot

    /** Whether the last input was the keyboard: the client's input type (ui/widgets "Input model"), which the events this screen gets keep current. */
    val keyboardInput get() = guiRenderer.widgetInput.inputType.isKeyboard

    /** A visible recipe book on a narrow screen covers the screen: its slots and the toggle are hidden, so they are no Tab stops, candidates or targets. */
    protected val bookCovers get() = recipeBook?.let { it.visible && screenWidth() < ContainerFormulas.WIDE_SCREEN } == true

    protected open val titleX get() = 8
    protected open val titleY get() = 6
    protected open val centerTitle get() = false
    protected open val drawTitle get() = true
    protected open val inventoryLabelX get() = 8
    protected open val inventoryLabelY get() = imageHeight - 94
    protected open val drawInventoryLabel get() = true
    protected open val showEffects get() = false
    protected open val recipeBook: RecipeBookPanel? get() = null

    /** The edit boxes that mouse drags and releases go to, besides the recipe book search. */
    protected open val editBoxes: List<ContainerEditBox> get() = emptyList()

    /** The click count of the current press, 2 or more for a double click. */
    protected var pressCount = 1

    private val bundleScrolls = HashMap<MenuSlot, ContainerFormulas.BundleScroll>()
    private var bundleScrollsRebuild = 0
    private var lastHoveredBundle = -1
    private var carriedX = Double.NaN
    private var carriedY = Double.NaN
    private var lastFrameMs = 0L
    private var closed = false
    private val chosenAt = session.player.items.serverChanges
    /** The server opened or closed a menu after this screen was chosen: it neither opens nor closes its menu. */
    protected var stale = false
        private set
    private var initialized = false
    private var hidden = false
    /** Another screen replaces this one without closing its menu. */
    var keepsMenu = false
    private var portrait: EntityPortrait? = null

    override var canPop = false

    val focusedSlot: MenuSlot? get() = if (!keyboardInput || bookCovers) null else (tabOrder.focused as? MenuSlot)?.takeIf { it.active }

    /** Whether active effects are shown beside the screen, hiding HUD effects. */
    open fun hidesHudEffects(): Boolean {
        if (!showEffects) return false
        return guiRenderer.scaledSize.x.toInt() - (left + imageWidth + 2) >= 32
    }

    protected fun screenWidth() = guiRenderer.scaledSize.x.toInt()
    protected fun screenHeight() = guiRenderer.scaledSize.y.toInt()

    protected open fun updateLayout() {
        val book = recipeBook
        if (book != null) {
            book.updateLayout(screenWidth(), screenHeight())
            left = book.widget.imageLeft
        } else {
            left = ContainerFormulas.imageLeft(screenWidth(), imageWidth, false)
        }
        top = ContainerFormulas.imageTop(screenHeight(), imageHeight)
    }

    protected open fun rebuildTabOrder() {
        tabOrder.clear()
        recipeBook?.addTabStops(tabOrder, isPlayerInventory = false)
        addExtraTabStops()
        tabOrder.addSlots(container)
    }

    protected open fun addExtraTabStops() = Unit

    protected open fun onResize() {
        bundleScrolls.clear()
        updateLayout()
        rebuildTabOrder()
        if (keyboardInput) openFocus(tabOrder, true)
    }

    override fun onOpen() {
        if (stale || !session.player.items.activate(container, chosenAt)) {
            stale = true
            context.queue += { closeFromClient() }
            return
        }
        if (recipeBook != null) session.player.recipeBook.screen = container
        container.onOpen()
        container.beforeSlotRebuild = ::leaveRebuiltSlots
        if (!initialized) {
            initialized = true
            updateLayout()
            rebuildTabOrder()
            if (keyboardInput) openFocus(tabOrder, true)
        } else if (hidden) {
            onReturn()
        }
        hidden = false
        if (guiRenderer.overlayPhase == ReloadOverlay.Phases.FADE_OUT) onMouseLeave()
        cacheUpToDate = false
    }

    /** The screen over this one closed: it is laid out again. */
    protected open fun onReturn() = onResize()

    /** Another screen opened over this one: the menu stays open but runs its closing step, a recipe book search box capturing text input loses focus. */
    override fun onHide() {
        super.onHide()
        hidden = true
        if (!stale) container.onClose()
        leaveRecipeBookScreen()
        val book = recipeBook ?: return
        if (!book.searchFocused) return
        val previous = tabOrder.focused
        tabOrder.clearFocus()
        book.onFocusChanged(previous, null)
    }

    private fun leaveRecipeBookScreen() {
        if (session.player.recipeBook.screen === container) session.player.recipeBook.screen = null
    }

    override fun onClose() {
        super.onClose()
        leaveRecipeBookScreen()
        if (closed) return
        closed = true
        if (container.beforeSlotRebuild == ::leaveRebuiltSlots) container.beforeSlotRebuild = null
        guiRenderer.releaseCursor(this)
        if (lastHoveredBundle >= 0) {
            ContainerClicks.deselectBundle(container, lastHoveredBundle)
            lastHoveredBundle = -1
        }
        if (!stale) if (keepsMenu) container.onClose() else container.close()
        portrait?.unload()
        portrait = null
        tooltipLayer.unload()
    }

    /** Closes from the client. */
    fun closeFromClient() {
        if (closed) return
        if (lastHoveredBundle >= 0) {
            ContainerClicks.deselectBundle(container, lastHoveredBundle)
            lastHoveredBundle = -1
        }
        canPop = true
        val element = guiRenderer.gui.elementOrder.firstOrNull { (it as? org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement<*>)?.element === this }
        if (element != null) guiRenderer.gui.pop(element) else if (!stale) container.close()
    }

    override fun addDrawn(state: DrawnState) {
        super.addDrawn(state)
        state.add(container.revision)
        state.add(session.player.items.inventory.revision)
        state.add(container.floating)
        input.addDrag(state)
    }

    override fun drawAsync() {
        input.refreshDrag()
        recipeBook?.frame()
        super<Screen>.drawAsync()
    }

    override fun forceSilentApply() {
        super.forceSilentApply()
        if (initialized && !hidden) onResize()
        cacheUpToDate = false
    }

    override fun tick() {
        super.tick()
        if (!session.player.isAlive) {
            closeFromClient()
            return
        }
        recipeBook?.tick()
        onTick()
    }

    protected open fun onTick() = Unit

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        super.forceRender(offset, consumer, options)
        guiRenderer.hud?.drawBackgroundCaptions(offset, consumer, options)
        updateLayout()
        if (recipeBook?.moving == true) GuiAnimation.mark()
        val canvas = ContainerSprites.Canvas(HudCanvas(guiRenderer, offset, consumer, options))
        val mx = mouseX.toInt()
        val my = mouseY.toInt()
        val narrowBook = refreshHover()
        updateCursor()

        val effect = if (showEffects) effectsPlan(effectRows(session), left, top, imageWidth, screenWidth(), mx, my) { canvas.hud.width(it) } else null
        val effectTooltip = effect?.second
        val book = recipeBook

        // Narrow and visible: no labels, slots, items, ghosts or toggle; the background is drawn twice, then the book.
        if (book != null && book.visible && narrowBook) {
            drawBackground(canvas, mx, my)
            effect?.let { drawPlan(canvas, it.first) }
            ScreenBackground.gradient(canvas.hud, ScreenSpec.IN_GAME_TOP, ScreenSpec.IN_GAME_BOTTOM)
            drawBackground(canvas, mx, my)
            book.draw(canvas, mx, my)
            drawCarried(canvas, mx, my)
            recordTooltip(mx, my, effectTooltip)
            return
        }

        drawBackground(canvas, mx, my)
        content.draw(offset, consumer, options, !cacheUpToDate) { target ->
            drawContent(ContainerSprites.Canvas(HudCanvas(guiRenderer, offset, target, options)), mx, my, effect?.first)
            // Tooltip, in its own layer above the composition popup
            recordTooltip(mx, my, effectTooltip)
        }
    }

    /** Everything above the background: kept while only a portrait in the background moves. */
    private val content by lazy { KeptContent(guiRenderer) }

    private fun drawContent(canvas: ContainerSprites.Canvas, mx: Int, my: Int, effects: List<Draw>?) {
        val book = recipeBook
        // The title covers the background and the widgets, the inventory label and the slots cover the title
        effects?.let { drawPlan(canvas, it) }
        book?.drawToggle(canvas, mx, my, tabOrder.focused)
        drawWidgets(canvas, mx, my)
        drawLabels(canvas)

        // Slots in section order, each section in menu index order, each finished before the next
        val bySection = container.slots.groupBy { it.section }
        for (section in SlotSection.entries) {
            for (slot in bySection[section] ?: continue) {
                if (!slot.active) continue
                drawSlot(canvas, slot, slotHighlight(slot, slot === hoveredSlot, slot === focusedSlot))
            }
        }
        book?.drawGhost(canvas, left, top)
        drawForeground(canvas, mx, my)
        if (book != null && book.visible) book.draw(canvas, mx, my)

        drawCarried(canvas, mx, my)
        drawOverCarried(canvas)
    }

    private val tooltipRecorder by lazy { GuiMeshCache(context, guiRenderer.halfSize) }
    private var tooltip = FloatArray(0)
    override val tooltipLayer: GUIMeshElement<*> = GUIMeshElement(TooltipLayer())

    /** Draws the tooltip off screen; the tooltip layer is rebuilt only when what it draws changed. */
    private fun recordTooltip(mouseX: Int, mouseY: Int, effectTooltip: List<ChatComponent>?) {
        val recorder = tooltipRecorder
        recorder.clear()
        recorder.halfSize = guiRenderer.halfSize
        drawTooltip(ContainerSprites.Canvas(HudCanvas(guiRenderer, Vec2f.EMPTY, recorder, null)), mouseX, mouseY, effectTooltip)
        val drawn = recorder.data.toArray()
        if (drawn.sameBits(tooltip)) return
        tooltip = drawn
        tooltipLayer.element.cacheUpToDate = false
    }

    private inner class TooltipLayer : Element(guiRenderer) {
        override fun forceSilentApply() = Unit

        override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
            if (consumer !is CachedGuiVertexConsumer) return
            consumer.data.add(tooltip)
            consumer.held.add(tooltipRecorder.held)
        }
    }

    protected abstract fun drawBackground(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int)

    /** The follow rule: [entity] drawn inside ([x0], [y0]) to ([x1], [y1]) relative to the image at [scale] pixels per block, facing the mouse. */
    protected fun drawEntity(canvas: ContainerSprites.Canvas, entity: Entity, x0: Int, y0: Int, x1: Int, y1: Int, scale: Float, offset: Float, mouseX: Int, mouseY: Int) {
        val portrait = portrait(entity) ?: return
        GuiAnimation.mark()
        val divisor = (entity as? LivingEntity)?.let { it.attributes[MinecraftAttributes.SCALE].toFloat() } ?: 1.0f
        val height = entity.dimensions.y / divisor
        val (body, head, pitch) = ContainerFormulas.follow(left + x0, top + y0, left + x1, top + y1, scale, offset, height, entity.eyeHeight / divisor, mouseX, mouseY)
        val matrix = GuiPortrait.follow(left + x0, top + y0, left + x1, top + y1, scale, height / 2.0f + offset, -pitch)
        drawPortrait(canvas, portrait.quads(EntityPortrait.Pose(body, head, pitch), -pitch), matrix, x0, y0, x1, y1, portrait.tree)
    }

    /** The mount of a mount screen inside (26, 18) to (78, 70) at scale 17 with a vertical follow offset of 0.25 (Mount screens). */
    protected fun drawMount(canvas: ContainerSprites.Canvas, mount: Entity, mouseX: Int, mouseY: Int) = drawEntity(canvas, mount, 26, 18, 78, 70, 17.0f, 0.25f, mouseX, mouseY)

    /** Draws portrait [quads] placed by [matrix], clipped to ([x0], [y0]) to ([x1], [y1]) relative to the image, with the [tree] of the portrait. */
    protected fun drawPortrait(canvas: ContainerSprites.Canvas, quads: List<EntityPortrait.Quad>, matrix: Mat4f, x0: Int, y0: Int, x1: Int, y1: Int, tree: DepthTree) {
        val hud = canvas.hud
        GuiPortrait.draw(quads, matrix, left + x0, top + y0, left + x1, top + y1, hud.offset, hud.scale, hud.consumer, hud.options, tree = tree)
    }

    /** The portrait of [entity], kept while the screen shows the same entity. */
    protected fun portrait(entity: Entity): EntityPortrait? {
        if (context.session !== container.session) return null
        this.portrait?.let { if (it.entity === entity) return it else it.unload() }
        val entities = context.renderer[EntitiesRenderer] ?: return null
        return EntityPortrait(entities, entity).also { this.portrait = it }
    }

    /** The widgets of the screen, below the title. */
    protected open fun drawWidgets(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int) = Unit

    /** What the screen draws after its slots. */
    protected open fun drawForeground(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int) = Unit

    /** What the screen draws over everything but the tooltip, the carried stack included. */
    protected open fun drawOverCarried(canvas: ContainerSprites.Canvas) = Unit

    protected open val labels: Labels get() = Labels(titleX, titleY, centerTitle, drawTitle, inventoryLabelX, inventoryLabelY, drawInventoryLabel)

    protected open fun drawLabels(canvas: ContainerSprites.Canvas) {
        drawPlan(canvas, labels.plan(drawnTitle(), session.language.tr("container.inventory"), left, top, imageWidth, imageHeight) { canvas.hud.width(it) })
    }

    protected open fun screenTitle(): ChatComponent? = container.title

    /** The text drawn in the title label; the logical screen title stays [screenTitle]. */
    protected open fun drawnTitle(): ChatComponent? = screenTitle()

    override val narrationTitle get() = screenTitle()?.plain ?: ""

    /** One candidate per slot group plus the screen's own stops, ranked by the Tab order. */
    override fun narratables(): List<NarratableEntry> {
        val sections = container.slots.groupBy { it.section }
        return tabOrder.available().mapNotNull { (id, rank) -> if (id is SlotSection) slotGroup(id, sections[id] ?: return@mapNotNull null, rank) else stopNarratable(id, rank) }
    }

    /** The candidate of a non-slot stop; every available stop counts even when it narrates nothing. */
    protected open fun stopNarratable(id: Any, rank: Int): NarratableEntry? {
        val focused = tabOrder.focused === id
        return recipeBook?.narratable(id, rank, focused, keyboardInput, mouseX.toInt(), mouseY.toInt()) ?: NarratableEntry(id, focused, false, rank) {}
    }

    /**
     * A group of [count] buttons: the [hovered] child unless the trigger is the keyboard, else the [focused] one, narrated one level
     * deeper by [child] with whether it is the focused one, then the group's [position] and, while focused, its [usage].
     */
    protected fun groupNarratable(id: Any, rank: Int, count: Int, hovered: Int?, focused: Int?, position: (NarrationOutput, Int) -> String?, usage: (NarrationOutput) -> String?, child: (NarrationOutput, Int, Boolean) -> Unit): NarratableEntry {
        val pointed = hovered?.takeIf { !keyboardInput && it in 0 until count }
        val selected = focused?.takeIf { it in 0 until count }
        return NarratableEntry(id, selected != null, pointed != null, rank) { output ->
            val index = WidgetNarration.narratedRow(output.trigger, pointed, selected) ?: return@NarratableEntry
            WidgetNarration.group(output, { child(it, index, index == selected) }, position(output, index), usage(output), selected != null)
        }
    }

    /** [title] wrapped in `narrator.select` while [selected]. */
    protected fun selectedTitle(output: NarrationOutput, selected: Boolean, title: String) = if (selected) output.tr("narrator.select", title) else title

    private fun slotGroup(section: SlotSection, slots: List<MenuSlot>, rank: Int): NarratableEntry {
        val members = slots.filter { it.active }
        val focused = focusedSlot?.takeIf { it in members }
        val hovered = hoveredSlot?.takeIf { !keyboardInput && it in members }
        return NarratableEntry(section, focused != null, hovered != null, rank) { output ->
            val slot = WidgetNarration.narratedRow(output.trigger, hovered, focused) ?: return@NarratableEntry
            val shape = SlotNarration.shape(members.map { it.x to it.y })
            val index = members.indexOf(slot)
            SlotNarration.group(output, slotTitle(output, slot, groupName(output, section), SlotNarration.position(output, shape, members.size, index)), slotHint(slot), slotUsage(output, slot, slot === focused), SlotNarration.groupUsage(output, shape, members.size), focused != null)
        }
    }

    protected open fun groupName(output: NarrationOutput, section: SlotSection) = when (section) {
        SlotSection.CONTAINER -> narrationTitle
        SlotSection.DESTROY_ITEM -> output.tr("inventory.binSlot")
        else -> output.tr("narration.slot_group.${section.name.lowercase()}")
    }

    protected fun narrationStack(output: NarrationOutput, stack: ItemStack): SlotNarration.Stack {
        val name = ContainerTooltips.hoverName(session, stack).plain
        return SlotNarration.Stack(SlotNarration.item(output, stack.count, name), name, ItemRules.bundle(session, stack))
    }

    /** The slot title: contents, the slot's own name or the group name, and the position. */
    protected open fun slotTitle(output: NarrationOutput, slot: MenuSlot, group: String, position: String?) =
        SlotNarration.title(output, slot.stack?.let { narrationStack(output, it).narration }, slot.narrationName?.let { output.tr(it) } ?: group, position)

    /** The slot usage text. */
    protected open fun slotUsage(output: NarrationOutput, slot: MenuSlot, focused: Boolean): String? {
        val carried = container.floating
        val stack = slot.stack
        return SlotNarration.usage(output, focused, container.spectator, carried?.let { narrationStack(output, it) }, stack?.let { narrationStack(output, it) }, stack != null && slot.mayPickup(), carried != null && slot.mayPlace(carried))
    }

    /** The tooltip the screen would build now, whether or not it is shown. */
    protected open fun slotHint(slot: MenuSlot): String? {
        val stack = slot.stack
        if (stack != null) return SlotNarration.hint(ContainerTooltips.buildLines(session, stack, ContainerGUIManager.advancedTooltips, creativeTooltip(slot), extraSlotTooltipLines(slot, stack)).map { it.plain })
        recipeBook?.ghostStackFor(slot)?.let { ghost -> return SlotNarration.hint(ContainerTooltips.buildLines(session, ghost, ContainerGUIManager.advancedTooltips).map { it.plain }, ghost = true) }
        return emptySlotTooltip(slot)?.joinToString("\n") { it.plain }
    }

    protected open fun drawSlot(canvas: ContainerSprites.Canvas, slot: MenuSlot, highlight: Boolean) {
        drawPlan(canvas, slotPlan(slot, left, top, highlight, input.preview(slot), container.floating, imageWidth))
    }

    /** Draws a plan in order. */
    protected fun drawPlan(canvas: ContainerSprites.Canvas, plan: List<Draw>) {
        for (op in plan) when (op) {
            is Draw.Item -> drawItem(canvas, op.stack, op.x, op.y, op.count, op.countColor, op.decorations, op.holderless, seed = op.seed)
            is Draw.Effect -> canvas.hud.effectIcon(op.effect, op.x, op.y)
            else -> canvas.draw(op)
        }
    }

    protected fun drawItem(
        canvas: ContainerSprites.Canvas,
        stack: ItemStack,
        x: Int,
        y: Int,
        countOverride: Int? = null,
        countColor: Int = HudCanvas.WHITE,
        decorations: Boolean = true,
        holderless: Boolean = false,
        scale: Float = 1.0f,
        seed: Int = 0,
    ) {
        val hud = canvas.hud
        val size = Vec2f(16.0f * scale, 16.0f * scale)
        val pos = hud.offset + Vec2f(x.toFloat(), y.toFloat())
        val models = context.models.item.models
        if (models.loaded) {
            ItemStackDrawer.gui(context, models.resolve(stack, DisplayContext.GUI, session.player.takeUnless { holderless }, seed), stack, pos, size, hud.consumer, hud.options)
        } else {
            stack.item.getModel(session)?.render(guiRenderer, pos, hud.consumer, hud.options, size, stack, context.tints.getItemTint(stack))
        }
        if (!decorations) return
        drawDurabilityBar(hud, stack, x, y)
        HudSpec.cooldownOverlay(y, session.player.items.cooldown.fraction(stack, session.world.environment.partial))?.let { (top, bottom) ->
            GuiAnimation.mark()
            hud.fill(x, top, x + 16, bottom, COOLDOWN_COLOR)
        }
        val count = countOverride ?: stack.count
        if (countOverride != null || count != 1) {
            val label = if (countOverride == null) RawItemElement.countText(count) else TextComponent(count)
            hud.text(label, x + 17 - hud.width(label), y + 9, countColor, shadow = true)
        }
    }

    private fun drawDurabilityBar(hud: HudCanvas, stack: ItemStack, x: Int, y: Int) {
        val bar = ItemBarCalculator.evaluate(stack, session.registries) ?: return
        for (rect in HudSpec.itemBar(x, y, bar.width, bar.color)) hud.fill(rect[0], rect[1], rect[2], rect[3], rect[4])
    }

    private fun drawCarried(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int) {
        val carried = container.floating
        val now = System.currentTimeMillis()
        val elapsed = if (lastFrameMs > 0) (now - lastFrameMs).toDouble() else 0.0
        lastFrameMs = now
        if (carried == null) {
            carriedX = Double.NaN
            carriedY = Double.NaN
            return
        }
        val target = if (keyboardInput) focusedTarget() else null
        val (dx, dy) = if (target != null) {
            if (carriedX.isNaN()) {
                carriedX = target.first.toDouble()
                carriedY = target.second.toDouble()
            } else {
                carriedX = ContainerFormulas.carriedStep(carriedX, target.first.toDouble(), elapsed)
                carriedY = ContainerFormulas.carriedStep(carriedY, target.second.toDouble(), elapsed)
                if (carriedX.roundToInt() != target.first || carriedY.roundToInt() != target.second) GuiAnimation.mark()
            }
            Pair(carriedX.roundToInt(), carriedY.roundToInt())
        } else {
            carriedX = Double.NaN
            carriedY = Double.NaN
            Pair(mouseX - 8, mouseY - 8)
        }
        val count = input.carriedCount()
        val override = if (input.dragging && input.dragSlots.size >= 2) count else null
        val color = if (override != null && count <= 0) 0xFFFFFF55.toInt() else HudCanvas.WHITE
        drawItem(canvas, carried, dx, dy, countOverride = override, countColor = color)
    }

    /** The keyboard target of the carried item: the focused widget's top-left plus (2, −2). */
    protected open fun focusedTarget(): Pair<Int, Int>? {
        val focused = tabOrder.focused ?: return null
        val (x, y) = if (focused is MenuSlot) Pair(left + focused.x - 1, top + focused.y - 1) else widgetPosition(focused) ?: return null
        return Pair(x + 2, y - 2)
    }

    /** The absolute top-left of a focused widget that is not a slot. */
    protected open fun widgetPosition(focused: Any): Pair<Int, Int>? = recipeBook?.position(focused)

    protected open fun drawTooltip(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int, effectTooltip: List<ChatComponent>?) {
        if (drawSlotTooltip(canvas, focusedSlot, mouseX, mouseY)) return
        if (recipeBook?.drawTooltip(canvas, mouseX, mouseY, ::drawItem) == true) return
        if (drawExtraTooltip(canvas, mouseX, mouseY)) return
        if (effectTooltip != null) return ContainerTooltips.drawLines(canvas, effectTooltip, mouseX, mouseY, titleLines = 0)
        drawSlotTooltip(canvas, hoveredSlot, mouseX, mouseY)
    }

    /** The tooltip of [slot]: at the mouse while hovered, else at its cell; false when it has none. */
    private fun drawSlotTooltip(canvas: ContainerSprites.Canvas, slot: MenuSlot?, mouseX: Int, mouseY: Int): Boolean {
        if (slot == null || !slot.active) return false
        val focusedCell = if (slot === hoveredSlot) null else intArrayOf(left + slot.x - 1, top + slot.y - 1, left + slot.x + 17, top + slot.y + 17)
        val stack = slot.stack
        if (stack != null) {
            if (container.floating != null && ContainerTooltips.bundlePreview(session, stack) == null) return false
            ContainerTooltips.drawItemTooltip(
                canvas, session, stack, mouseX, mouseY, focusedCell, container.bundleSelection[slot.index] ?: -1,
                advanced = ContainerGUIManager.advancedTooltips,
                creative = creativeTooltip(slot),
                extraLines = extraSlotTooltipLines(slot, stack),
            ) { s, ix, iy -> drawItem(canvas, s, ix, iy) }
            return true
        }
        val ghost = recipeBook?.ghostStackFor(slot)
        if (ghost != null) {
            ContainerTooltips.drawItemTooltip(canvas, session, ghost, mouseX, mouseY, focusedCell, advanced = ContainerGUIManager.advancedTooltips) { s, ix, iy -> drawItem(canvas, s, ix, iy) }
            return true
        }
        ContainerTooltips.drawLines(canvas, emptySlotTooltip(slot) ?: return false, mouseX, mouseY, focusedCell)
        return true
    }

    /** The rectangle of the button that takes focus as [focus]. */
    protected fun bounds(focus: Any, width: Int, height: Int): Rect = widgetPosition(focus)!!.let { (x, y) -> Rect(x, y, width, height) }

    /** The button whose tooltip shows: the one with focus after keyboard input, when nothing counts as hovered, else the one under the mouse. */
    protected fun <T : Any> tooltipButton(focused: T?, hovered: T?): T? = if (keyboardInput) focused else hovered

    protected open fun drawExtraTooltip(canvas: ContainerSprites.Canvas, mouseX: Int, mouseY: Int): Boolean = false
    protected open fun extraSlotTooltipLines(slot: MenuSlot, stack: ItemStack): List<ChatComponent> = emptyList()
    protected open fun creativeTooltip(slot: MenuSlot?): Boolean = false
    protected open fun emptySlotTooltip(slot: MenuSlot): List<ChatComponent>? = null

    protected open fun requestedCursor(): CursorShapes? = recipeBook?.cursor(mouseX.toInt(), mouseY.toInt())

    private fun updateCursor() {
        val shape = requestedCursor()
        guiRenderer.requestCursor(this, shape)
    }

    protected fun slotAt(x: Double, y: Double): MenuSlot? = slotUnder(container.slots, left, top, x, y)

    protected open fun isOutside(x: Double, y: Double): Boolean {
        val book = recipeBook
        val visible = book?.visible == true
        if (visible && book!!.overTabs(x, y)) return false
        return ContainerFormulas.outside(x, y, left, top, imageWidth, imageHeight, visible)
    }

    /** Hit-tests the pointer again and leaves a bundle slot no longer under it; returns whether a narrow-screen recipe book covers the slots. */
    private fun refreshHover(): Boolean {
        val narrowBook = bookCovers
        pointedSlot = if (narrowBook) null else slotAt(mouseX, mouseY)
        updateBundleHover()
        return narrowBook
    }

    /** The slots are about to be replaced (a creative tab change): the hovered bundle slot is left while it is still in place. */
    private fun leaveRebuiltSlots() {
        if (lastHoveredBundle >= 0) ContainerClicks.deselectBundle(container, lastHoveredBundle)
        lastHoveredBundle = -1
        pointedSlot = null
    }

    private fun updateBundleHover() {
        val current = hoveredSlot?.takeIf { s -> s.stack?.let { ItemRules.inTag(session, ContainerClicks.BUNDLES, it) } == true }?.index ?: -1
        if (lastHoveredBundle >= 0 && lastHoveredBundle != current) {
            ContainerClicks.deselectBundle(container, lastHoveredBundle)
        }
        lastHoveredBundle = current
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f) = onMouseMove(position, absolute)

    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        mouseX = absolute.x.toDouble()
        mouseY = absolute.y.toDouble()
        refreshHover()
        if (guiRenderer.pointerDrags) {
            for (box in editBoxes) box.drag(mouseX)
            recipeBook?.element?.searchBox?.drag(mouseX)
        }
        onScreenMouseMove(mouseX, mouseY)
        cacheUpToDate = false
        return true
    }

    override fun onPointerDrag() {
        refreshHover()
        input.drag(pointedSlot)
        cacheUpToDate = false
    }

    /** The screen shows again without a pointer while the reload overlay fades out; under a covering one keys still act on the hovered slot. */
    override fun onMouseLeave(): Boolean {
        if (guiRenderer.overlayPhase != ReloadOverlay.Phases.FADE_OUT) return super.onMouseLeave()
        mouseX = GUIRenderer.NO_POINTER.x.toDouble()
        mouseY = GUIRenderer.NO_POINTER.y.toDouble()
        refreshHover()
        cacheUpToDate = false
        return true
    }

    protected open fun onScreenMouseMove(x: Double, y: Double) = Unit

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        mouseX = position.x.toDouble()
        mouseY = position.y.toDouble()
        guiRenderer.widgetInput.onMouseButton()
        val btn = mapMouseButton(button)
        val mods = modifiers()
        val code = KeyCodes.entries.first { MouseButtons[it] == button }
        val pick = ContainerGUIManager.bound(guiRenderer, ContainerGUIManager.PICK_ITEM, code)
        var narrowBook = bookCovers
        pointedSlot = if (narrowBook) null else slotAt(mouseX, mouseY)

        if (action == MouseActions.PRESS) {
            pressCount = count
            val book = recipeBook
            if (repeatPressed(code)) {
                cacheUpToDate = false
                return true
            }
            val taken = book != null && book.onMousePress(mouseX, mouseY, btn, count)
            if (book != null) {
                // A toggle press changes the image position (and narrow state); route the rest of this press with the new layout.
                updateLayout()
                narrowBook = bookCovers
                pointedSlot = if (narrowBook) null else slotAt(mouseX, mouseY)
                if (taken) {
                    cacheUpToDate = false
                    return true
                }
            }
            if (onScreenMousePress(mouseX, mouseY, btn, mods)) {
                cacheUpToDate = false
                return true
            }
            if (narrowBook) return true
            val slot = hoveredSlot
            if (btn == 0 && slot != null) moveFocus(slot)
            onSlotPress(btn, slot, isOutside(mouseX, mouseY), mods, System.currentTimeMillis(), pick, ContainerGUIManager.swapButton(guiRenderer, code))
            cacheUpToDate = false
            return true
        }
        if (action == MouseActions.RELEASE) {
            if (!input.swallowRelease) {
                for (box in editBoxes) box.release()
                recipeBook?.element?.searchBox?.release()
                onScreenMouseRelease(mouseX, mouseY, btn)
            }
            onSlotRelease(btn, hoveredSlot, isOutside(mouseX, mouseY), mods, pick)
            cacheUpToDate = false
            return true
        }
        return true
    }

    /** Where [input] sends its clicks: the local click and the click packet. */
    protected open fun sendClick(slot: Int, button: Int, mode: Int) {
        if (slot >= 0) recipeBook?.slotClicked(slot)
        ContainerClicks.click(container, slot, button, mode)
    }

    protected open fun onSlotPress(button: Int, slot: MenuSlot?, outside: Boolean, mods: ContainerInput.Modifiers, time: Long, pickItem: Boolean, swap: Int? = null) {
        input.press(button, slot, outside, mods, time, pickItem, swap)
    }

    protected open fun onSlotRelease(button: Int, slot: MenuSlot?, outside: Boolean, mods: ContainerInput.Modifiers, pickItem: Boolean) {
        input.release(button, slot, outside, mods, pickItem)
    }

    /** Handles the repeat-recipe-or-trade key bound to the mouse button [code]. */
    protected open fun repeatPressed(code: KeyCodes): Boolean = recipeBook?.repeatPressed(code) == true

    protected open fun onScreenMousePress(x: Double, y: Double, button: Int, mods: ContainerInput.Modifiers): Boolean = false
    protected open fun onScreenMouseRelease(x: Double, y: Double, button: Int) = Unit

    override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
        mouseX = position.x.toDouble()
        mouseY = position.y.toDouble()
        guiRenderer.widgetInput.onMouseWheel()
        // The slot under the pointer may have changed since the last frame (a resize or a slot rebuild): hit-test before choosing the bundle.
        updateLayout()
        refreshHover()
        val slot = hoveredSlot
        if (slot != null && handleBundleScroll(slot, scrollOffset.x.toDouble(), scrollOffset.y.toDouble())) {
            cacheUpToDate = false
            return true
        }
        if (recipeBook?.onScroll(mouseX, mouseY, scrollOffset.y.toDouble()) == true) {
            cacheUpToDate = false
            return true
        }
        if (onScreenScroll(mouseX, mouseY, scrollOffset.x.toDouble(), scrollOffset.y.toDouble())) {
            cacheUpToDate = false
            return true
        }
        return false
    }

    protected open fun onScreenScroll(x: Double, y: Double, dx: Double, dy: Double): Boolean = false

    private fun handleBundleScroll(slot: MenuSlot, dx: Double, dy: Double) = BundleSlotScroll.scroll(container, slot, bundleScroll(slot), dx, dy)

    /** The scroll tracker of [slot]; a slot rebuild (a creative tab change) drops the trackers of the old slots. */
    private fun bundleScroll(slot: MenuSlot): ContainerFormulas.BundleScroll {
        if (bundleScrollsRebuild != container.slotRebuilds) {
            bundleScrolls.clear()
            bundleScrollsRebuild = container.slotRebuilds
        }
        return bundleScrolls.getOrPut(slot) { ContainerFormulas.BundleScroll() }
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        guiRenderer.widgetInput.onKeyEvent(WidgetKeys.fromKeyCode(key, repeat = type == KeyChangeTypes.REPEAT), true, capturesTextInput)
        recipeBook?.onKeyEvent()
        onKeyEvent()
        val mods = modifiers()

        // Escape handling
        if (key == KeyCodes.KEY_ESCAPE) {
            if (type != KeyChangeTypes.RELEASE) {
                if (recipeBook?.escape() == true) {
                    updateLayout()
                    cacheUpToDate = false
                    return true
                }
                if (lastHoveredBundle >= 0) {
                    ContainerClicks.deselectBundle(container, lastHoveredBundle)
                    lastHoveredBundle = -1
                }
                canPop = true
                return true
            }
            return true
        }

        if (type == KeyChangeTypes.PRESS || type == KeyChangeTypes.REPEAT) {
            if (onTextFieldKey(key, type == KeyChangeTypes.REPEAT, mods)) {
                cacheUpToDate = false
                return true
            }
            // Recipe book keys (search box typing, T focus search, R repeat)
            if (recipeBook?.onKey(key, type == KeyChangeTypes.REPEAT) == true) {
                cacheUpToDate = false
                return true
            }
            // a key the focused text field does not use is no slot key; it goes on to the F3 keys
            if (capturesTextInput && key != KeyCodes.KEY_TAB) return false
            // The inventory key closes the screen (unless a text field captured it above); a key repeat is a press
            if (ContainerGUIManager.bound(guiRenderer, ContainerGUIManager.INVENTORY, key)) {
                closeFromClient()
                return true
            }
            if (onScreenKey(key, type == KeyChangeTypes.REPEAT, mods)) {
                cacheUpToDate = false
                return true
            }
            // Tab and arrow navigation; the key still reaches the slot key handling below
            val arrow = key == KeyCodes.KEY_UP || key == KeyCodes.KEY_DOWN || key == KeyCodes.KEY_LEFT || key == KeyCodes.KEY_RIGHT
            if (key == KeyCodes.KEY_TAB || arrow) {
                if (arrow) {
                    moveFocus(key)
                } else {
                    val prev = tabOrder.focused
                    val next = tabOrder.step(backward = mods.shift)
                    if (prev != next) onFocusMoved(prev, next)
                }
                tabOrder.focused?.let { reveal(it) }
            }

            val selection = key == KeyCodes.KEY_ENTER || key == KeyCodes.KEY_SPACE || key == KeyCodes.KEY_KP_ENTER
            if (selection && tabOrder.focused != null && tabOrder.focused !is MenuSlot) {
                if (activateFocusedWidget()) {
                    cacheUpToDate = false
                    return true
                }
            }
            val swap = ContainerGUIManager.swapButton(guiRenderer, key)
            val drop = ContainerGUIManager.bound(guiRenderer, ContainerGUIManager.DROP, key)
            val pick = ContainerGUIManager.bound(guiRenderer, ContainerGUIManager.PICK_ITEM, key)
            onSlotKeyPress(key, type == KeyChangeTypes.REPEAT, focusedSlot, hoveredSlot, mods, System.currentTimeMillis(), selection, swap, drop, pick)
            cacheUpToDate = false
            return key == KeyCodes.KEY_TAB || arrow || selection || swap != null || drop || pick
        }
        val selection = key == KeyCodes.KEY_ENTER || key == KeyCodes.KEY_SPACE || key == KeyCodes.KEY_KP_ENTER
        if (selection) {
            onSlotKeyRelease(focusedSlot, mods)
            cacheUpToDate = false
        }
        return selection
    }

    protected open fun onTextFieldKey(key: KeyCodes, repeat: Boolean, mods: ContainerInput.Modifiers): Boolean = false

    /** Whether a focused text field of the screen itself (not the recipe book's) takes the keys. */
    protected open val textFieldFocused: Boolean get() = false

    override val capturesTextInput get() = recipeBook?.searchFocused == true || textFieldFocused

    protected open fun onScreenKey(key: KeyCodes, repeat: Boolean, mods: ContainerInput.Modifiers): Boolean = false
    protected open fun activateFocusedWidget(): Boolean {
        val book = recipeBook ?: return false
        if (!book.activateFocused(tabOrder.focused)) return false
        updateLayout()
        return true
    }

    protected open fun onSlotKeyPress(key: KeyCodes, repeat: Boolean, focused: MenuSlot?, hovered: MenuSlot?, mods: ContainerInput.Modifiers, time: Long, selection: Boolean, swap: Int?, drop: Boolean, pickItem: Boolean) {
        input.keyPress(key, repeat, focused, hovered, mods, time, selection, swap, drop, pickItem)
    }

    protected open fun onSlotKeyRelease(focused: MenuSlot?, mods: ContainerInput.Modifiers) {
        input.keyRelease(focused, mods)
    }

    /** The member of the focused list next to [focused] in the direction of the arrow [key]; null keeps the focus. */
    protected open fun listStep(focused: Any, key: KeyCodes): Any? = null

    /** Scrolls a list so that its keyboard-focused member [focused] is in view. */
    protected open fun reveal(focused: Any) = Unit

    /**
     * The widget an arrow [key] moves to from [focused] when its own list has no neighbour there, chosen by the same
     * rules as widget arrow navigation: the nearest widget overlapping the focused widget's edge strip, else the one
     * whose facing edge centre is closest beyond that strip. Null when none lies that way.
     */
    private fun spatialStep(focused: Any, key: KeyCodes): Any? {
        val book = recipeBook ?: return null
        val from = book.bounds(focused) ?: return null
        val direction = when (key) {
            KeyCodes.KEY_UP -> FocusDirection.UP
            KeyCodes.KEY_DOWN -> FocusDirection.DOWN
            KeyCodes.KEY_LEFT -> FocusDirection.LEFT
            KeyCodes.KEY_RIGHT -> FocusDirection.RIGHT
            else -> return null
        }
        val candidates = ArrayList<Pair<Any, Rect>>()
        for (slot in container.slots) if (slot.active) candidates += slot to Rect(left + slot.x - 1, top + slot.y - 1, 18, 18)
        for ((id, _) in tabOrder.available()) {
            if (id is SlotSection || id == focused) continue
            book.bounds(id)?.let { candidates += id to it }
        }
        val strip = from.borderStrip(direction)
        candidates.filter { WidgetContainer.candidateQualifies(it.second, strip, direction) }
            .minWithOrNull(compareBy(WidgetContainer.arrowComparator(direction)) { it.second })?.let { return it.first }
        val (rx, ry) = strip.directionSideCenter(direction)
        return candidates.filter { WidgetContainer.fallbackQualifies(it.second, rx, ry, direction) }
            .minByOrNull { WidgetContainer.fallbackDistance(it.second, rx, ry, direction) }?.first
    }

    /** Whether button [id] is highlighted: when hovered with the mouse, when focused with the keyboard. */
    protected fun highlighted(id: Any, hovered: Boolean) = guiRenderer.widgetInput.isHighlighted(hovered, tabOrder.focused == id)

    /** The focus went from [prev] to [next]. */
    protected open fun onFocusMoved(prev: Any?, next: Any?) {
        recipeBook?.onFocusChanged(prev, next)
    }

    private fun moveFocus(slot: MenuSlot) {
        val prev = tabOrder.focused
        if (prev === slot) return
        tabOrder.focus(slot)
        onFocusMoved(prev, slot)
    }

    private fun moveFocus(key: KeyCodes) {
        val focused = tabOrder.focused
        if (focused != null && focused !is MenuSlot) {
            val next = listStep(focused, key) ?: spatialStep(focused, key) ?: return
            tabOrder.focus(next)
            onFocusMoved(focused, next)
            return
        }
        val current = focused as? MenuSlot ?: return onFocusMoved(null, tabOrder.focusFirst())
        val candidates = container.slots.filter { it.active && it !== current }
        val best = candidates.filter { s ->
            when (key) {
                KeyCodes.KEY_LEFT -> s.x < current.x
                KeyCodes.KEY_RIGHT -> s.x > current.x
                KeyCodes.KEY_UP -> s.y < current.y
                KeyCodes.KEY_DOWN -> s.y > current.y
                else -> false
            }
        }.minByOrNull { s ->
            val dx = kotlin.math.abs(s.x - current.x)
            val dy = kotlin.math.abs(s.y - current.y)
            when (key) {
                KeyCodes.KEY_LEFT, KeyCodes.KEY_RIGHT -> dx + dy * 4
                else -> dy + dx * 4
            }
        }
        if (best != null) tabOrder.focus(best)
    }

    override fun onCharPress(char: Int): Boolean {
        if (recipeBook?.onChar(char) == true) {
            cacheUpToDate = false
            return true
        }
        if (onScreenChar(char)) {
            cacheUpToDate = false
            return true
        }
        return true
    }

    protected open fun onScreenChar(char: Int): Boolean = false

    /** The recipe book's search box, else the screen's own focused box. */
    override fun onComposition(composition: Composition?) {
        if (recipeBook?.onComposition(composition) == true || onScreenComposition(composition)) cacheUpToDate = false
    }

    protected open fun onScreenComposition(composition: Composition?): Boolean = false

    /** Every key press or release, before it is handled; ends text input ignoring. */
    protected open fun onKeyEvent() = Unit

    protected fun modifiers() = ContainerInput.Modifiers(
        shift = guiRenderer.isKeyDown(ModifierKeys.SHIFT),
        control = guiRenderer.isKeyDown(ModifierKeys.CONTROL),
        alt = guiRenderer.isKeyDown(ModifierKeys.ALT),
        command = guiRenderer.isKeyDown(ModifierKeys.SUPER),
    )

    /** Title and player inventory label positions; [inventoryY] null is image height − 94. */
    data class Labels(
        val titleX: Int = 8,
        val titleY: Int = 6,
        val centerTitle: Boolean = false,
        val drawTitle: Boolean = true,
        val inventoryX: Int = 8,
        val inventoryY: Int? = null,
        val drawInventory: Boolean = true,
    ) {
        fun plan(title: ChatComponent?, inventory: ChatComponent, left: Int, top: Int, imageWidth: Int, imageHeight: Int, measure: (ChatComponent) -> Int): List<Draw.Text> = buildList {
            if (drawTitle && title != null) add(Draw.Text(title, if (centerTitle) left + (imageWidth - measure(title)) / 2 else left + titleX, top + titleY, LABEL_COLOR, false))
            if (drawInventory) add(Draw.Text(inventory, left + inventoryX, top + (inventoryY ?: (imageHeight - 94)), LABEL_COLOR, false))
        }
    }

    /** One active effect row: display name, duration text, ambient flag and effect id. */
    data class EffectRow(val name: ChatComponent, val duration: ChatComponent, val ambient: Boolean, val effect: ResourceLocation?)

    companion object {
        const val LABEL_COLOR = 0xFF404040.toInt()
        const val PREVIEW_FILL = 0x80FFFFFF.toInt()
        const val CAPPED_COUNT = 0xFFFFFF55.toInt()

        /** Whether a slot draws its highlight sprites: keyboard focus, or mouse hover when the slot allows it. */
        fun slotHighlight(slot: MenuSlot, hovered: Boolean, focused: Boolean) = focused || (hovered && slot.hoverHighlight)

        /** The draw plan of one slot; [preview] is the uncapped quick-drag preview count or −1. */
        fun slotPlan(slot: MenuSlot, left: Int, top: Int, highlight: Boolean, preview: Int, carried: ItemStack?, imageWidth: Int = 176): List<Draw> {
            if (!slot.active) return emptyList()
            val sx = left + slot.x
            val sy = top + slot.y
            val seed = slot.x + slot.y * imageWidth
            val plan = ArrayList<Draw>()
            if (highlight) plan += Draw.Sprite("container/slot_highlight_back", sx - 4, sy - 4, 24, 24)
            val stack = slot.stack
            val icon = slot.icon
            if (stack == null && icon != null) {
                plan += Draw.Sprite(icon, sx, sy, 16, 16)
            } else if (preview >= 0 && carried != null) {
                plan += Draw.Fill(sx, sy, sx + 16, sy + 16, PREVIEW_FILL)
                val cap = ContainerInput.cap(slot, carried)
                plan += Draw.Item(carried, sx, sy, count = minOf(preview, cap), countColor = if (preview > cap) CAPPED_COUNT else HudCanvas.WHITE, holderless = slot.holderless, seed = seed)
            } else if (stack != null) {
                plan += Draw.Item(stack, sx, sy, holderless = slot.holderless, seed = seed)
            }
            if (highlight) plan += Draw.Sprite("container/slot_highlight_front", sx - 4, sy - 4, 24, 24)
            return plan
        }

        /** The active slot whose 18 × 18 cell holds (x, y). */
        fun slotUnder(slots: List<MenuSlot>, left: Int, top: Int, x: Double, y: Double): MenuSlot? = slots.firstOrNull { slot ->
            val sx = left + slot.x - 1
            val sy = top + slot.y - 1
            slot.active && x >= sx && x < sx + 18 && y >= sy && y < sy + 18
        }

        /** The focus on opening: the first stop when the last input was the keyboard. */
        fun openFocus(order: TabOrder, keyboard: Boolean): Any? = if (keyboard) order.focusFirst() else null

        /** Whether a stack takes a scroll as a bundle: in the bundles tag with at least one shown item. */
        fun bundleTakesScroll(session: PlaySession, stack: ItemStack) = ItemRules.inTag(session, ContainerClicks.BUNDLES, stack) && ContainerFormulas.bundleShown(ItemRules.bundleContents(session, stack).size) > 0

        /** Active effects in their natural order, not reversed. */
        fun sortedEffects(effects: Collection<StatusEffectInstance>): List<StatusEffectInstance> = effects.sortedWith(compareBy(HudSpec.EFFECT_ORDER) {
            HudSpec.EffectKey(it.ambient, it.infinite, if (it.infinite) -1 else it.remaining, (it.type as? Colored)?.color?.rgb ?: 0)
        })

        fun effectRows(session: PlaySession, effects: Collection<StatusEffectInstance> = session.player.effects.values()): List<EffectRow> = sortedEffects(effects).map {
            EffectRow(ContainerTooltips.effectDisplayName(session.language, it), effectDuration(session.language, it, session.world.ticks.rate), it.ambient, (it.type as? Identified)?.identifier)
        }

        /** Duration text of a row: the infinite translation, else the duration at the level's tick rate. */
        fun effectDuration(lang: Translator, effect: StatusEffectInstance, tickRate: Float): ChatComponent = if (effect.infinite) lang.forceTranslate(minecraft("effect.duration.infinite")) else TextComponent(HudSpec.effectDuration(effect.remaining, tickRate))

        /** Active effects beside the image: the draw plan and the compact-row tooltip under the mouse, if any. */
        fun effectsPlan(rows: List<EffectRow>, left: Int, top: Int, imageWidth: Int, screenWidth: Int, mouseX: Int, mouseY: Int, measure: (ChatComponent) -> Int): Pair<List<Draw>, List<ChatComponent>?> {
            val (x0, max, step) = ContainerFormulas.effects(left, imageWidth, screenWidth, rows.size) ?: return Pair(emptyList(), null)
            val plan = ArrayList<Draw>()
            var tooltip: List<ChatComponent>? = null
            for ((i, row) in rows.withIndex()) {
                val y = top + i * step
                val w = ContainerFormulas.effectRowWidth(max, measure(row.name), measure(row.duration))
                val inner = w - 39
                plan += Draw.Sprite(if (row.ambient) "container/inventory/effect_background_ambient" else "container/inventory/effect_background", x0, y, w, 32)
                var clipped = false
                if (inner > 0) {
                    val (shown, wasClipped) = ContainerTooltips.clipText(row.name.message, inner) { measure(TextComponent(it)) }
                    clipped = wasClipped
                    plan += Draw.Text(if (clipped) TextComponent(shown) else row.name, x0 + 32, y + 7, HudCanvas.WHITE, true)
                    plan += Draw.Text(row.duration, x0 + 32, y + 16, EFFECT_DURATION_COLOR, true)
                }
                row.effect?.let { plan += Draw.Effect(it, x0 + 7, y + 7, 18, 18) }
                if ((inner <= 0 || clipped) && tooltip == null && mouseX in x0..(x0 + w) && mouseY in y..(y + step)) tooltip = listOf(row.name, row.duration)
            }
            return Pair(plan, tooltip)
        }

        const val EFFECT_DURATION_COLOR = 0xFF808080.toInt()
        private const val COOLDOWN_COLOR = 0x7FFFFFFF

        fun mapMouseButton(button: MouseButtons) = when (button) {
            MouseButtons.LEFT, MouseButtons.BUTTON_1 -> 0
            MouseButtons.RIGHT, MouseButtons.BUTTON_2 -> 1
            MouseButtons.MIDDLE, MouseButtons.BUTTON_3 -> 2
            MouseButtons.BUTTON_4 -> 4
            MouseButtons.BUTTON_5 -> 5
            MouseButtons.BUTTON_6 -> 6
            MouseButtons.BUTTON_7 -> 7
            MouseButtons.BUTTON_8, MouseButtons.LAST -> 8
        }
    }
}
