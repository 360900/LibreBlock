/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.narrator.NarratableEntry
import org.libreblock.gui.narrator.NarrationElements
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.LayoutedElement
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.elements.primitive.DynamicImageElement
import org.libreblock.gui.rendering.gui.gui.EscapeHandler
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogTooltip
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.LanguageSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.SymlinkWarningScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ListScrollBar
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenBackground
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSprites
import org.libreblock.gui.rendering.gui.gui.screen.spec.WorldListModel
import org.libreblock.gui.rendering.gui.gui.screen.spec.WorldListSpec
import org.libreblock.gui.rendering.gui.gui.screen.title.multiplayer.ServerEntryElement
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.gui.input.MouseCapturing
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.ClippedGuiVertexConsumer.Companion.scissor
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.ScrollArea
import org.libreblock.gui.rendering.gui.widgets.SelectionList
import org.libreblock.gui.rendering.gui.widgets.WidgetSound
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.singleplayer.SingleplayerManager
import org.libreblock.singleplayer.StaleProcesses
import org.libreblock.singleplayer.WorldStore
import org.libreblock.singleplayer.WorldSummary
import java.nio.file.Path
import java.util.Date
import java.util.concurrent.CompletableFuture

/** The Select World screen (spec ui/world-list statements 12 to 29). */
class SelectWorldScreen(
    guiRenderer: GUIRenderer,
    val store: WorldStore = WorldStore(),
    /** The server manager the optimizer runs the world with. */
    val managers: (WorldStore) -> SingleplayerManager = { SingleplayerManager(it) },
    private val loader: (WorldStore) -> List<WorldSummary> = {
        it.adopt()
        it.summaries()
    },
) : WorldScreen(guiRenderer), EscapeHandler {
    private val title = tr("selectWorld.title")
    val model = WorldListModel { guiRenderer.widgetInput.inputType.isKeyboard }
    val flows = WorldFlows(this)
    private fun searchHint() = TextComponent(tr("gui.selectWorld.search").message, color = ChatColors.GRAY).italic()
    val search = add(relabelledHint(TextBoxElement(guiRenderer, maxLength = WorldListSpec.NAME_LENGTH, onChangeCallback = { searched() }, hint = searchHint()), ::searchHint).apply { size = Vec2f(WorldListSpec.SEARCH_WIDTH, WorldListSpec.SEARCH_HEIGHT) })
    val list = add(ListElement())
    val play = add(WorldButton(guiRenderer, tr("selectWorld.select"), WorldListSpec.WIDE) { model.selected?.let(::open) })
    val create = add(WorldButton(guiRenderer, tr("selectWorld.create"), WorldListSpec.WIDE) { flows.create() })
    val edit = add(WorldButton(guiRenderer, tr("selectWorld.edit"), WorldListSpec.NARROW) { model.selected?.let(flows::edit) })
    val delete = add(WorldButton(guiRenderer, tr("selectWorld.delete"), WorldListSpec.NARROW) { model.selected?.let(flows::delete) })
    val recreate = add(WorldButton(guiRenderer, tr("selectWorld.recreate"), WorldListSpec.NARROW) { model.selected?.let(flows::recreate) })
    val back = add(WorldButton(guiRenderer, tr("gui.back"), WorldListSpec.NARROW) { leave() })
    private val buttons = listOf(play, create, edit, delete, recreate, back)
    private val icons = HashMap<String, DynamicImageElement?>()
    private var generation = 0
    private var ready: Result<List<WorldSummary>>? = null
    private var built = false

    /** [StaleProcesses.ended] before the latest load. */
    private var ended = 0
    private var upward = false

    /** Set before a screen that pops back here when cancelled (world creation, starting a world): the return reloads (statement 21). */
    var reloadOnReturn = false
    override val keepsState get() = true
    override val animated get() = model.loading
    override val narrationTitle get() = title.message

    init {
        updateButtons()
    }

    /**
     * Reads the summaries in the background; the shown rows stay until they are ready. Worlds whose server is still being
     * stopped are locked, and the list loads again when one of them is free.
     */
    fun reload() {
        val generation = synchronized(this) {
            ready = null
            ++generation
        }
        ended = StaleProcesses.ended
        val stopping = flows.stopping
        if (stopping.isNotEmpty()) {
            model.shown?.let {
                model.fill(it.stopping(stopping.keys))
                refilled()
            }
            CompletableFuture.anyOf(*stopping.values.toTypedArray()).thenRun {
                context.queue += { if (synchronized(this) { generation == this.generation }) reload() }
            }
        }
        Thread({
            val result = try {
                Result.success(loader(store).stopping(stopping.keys))
            } catch (error: Throwable) {
                Result.failure(error)
            }
            synchronized(this) { if (generation == this.generation) ready = result }
        }, "world-list").apply {
            isDaemon = true
            start()
        }
    }

    private fun List<WorldSummary>.stopping(directories: Set<Path>) = map { if (it.directory in directories) it.copy(locked = true, stopping = true) else it }

    /** Takes the summary set of the latest load when it is ready. A server left by an earlier client that ended since frees its world, so the list loads anew. */
    fun poll() {
        if (built && ended != StaleProcesses.ended) reload()
        val result = synchronized(this) { ready.also { ready = null } } ?: return
        val set = result.getOrElse {
            show(WorldErrorScreen(guiRenderer, tr("selectWorld.unable_to_load"), tr("selectWorld.load_folder_access")) { flows.toTitle() })
            return
        }
        if (set.isEmpty()) return flows.create(toTitle = true)
        icons.clear()
        model.fill(set)
        refilled()
    }

    private fun searched() {
        if (model.search(search.value)) refilled()
    }

    private fun refilled() {
        changed()
        guiRenderer.gui.narration.changed(this)
    }

    fun changed() {
        updateButtons()
        list.refreshHover()
        list.cacheUpToDate = false
        cacheUpToDate = false
    }

    /** Statement 27. */
    private fun updateButtons() {
        val state = model.buttons
        play.textElement.text = tr(state.play)
        play.disabled = !state.playActive
        edit.disabled = !state.edit
        delete.disabled = !state.delete
        recreate.disabled = !state.recreate
        val fixing = model.tooltips
        edit.tooltip = if (fixing) tr("selectWorld.requiresFileFixingTooltip.edit") else null
        play.tooltip = if (fixing) tr("selectWorld.requiresFileFixingTooltip.play") else null
        recreate.tooltip = if (fixing) tr("selectWorld.requiresFileFixingTooltip.recreate") else null
    }

    /** Statements 26, 28 and 29. */
    fun open(summary: WorldSummary) {
        if (!summary.primaryAction) return
        if (summary.kind == WorldSummary.Kind.LINK) return show(SymlinkWarningScreen(guiRenderer, "world") { back(false) })
        flows.open(summary)
    }

    override fun layout(width: Int, height: Int) {
        val layout = WorldListSpec.layout(width, height, HudCanvas.width(guiRenderer, title))
        move(search, layout.search.x, layout.search.y)
        list.size = Vec2f(width, layout.listHeight)
        model.height = layout.listHeight
        move(list, 0, layout.listTop)
        for ((button, point) in buttons.zip(layout.buttons)) move(button, point.x, point.y)
    }

    override fun drawForeground(canvas: HudCanvas) {
        val layout = WorldListSpec.layout(width, height, canvas.width(title))
        canvas.text(title, layout.title.x, layout.title.y)
    }

    /** Statement 12: the first layout starts the load; the search box takes the initial focus in either input mode (statement 16). */
    override fun onOpen() {
        val first = !built
        built = true
        super.onOpen()
        if (first || reloadOnReturn) reload()
        reloadOnReturn = false
        if (first) focus(search, editing = true)
    }

    override fun relayoutKeep() {
        super.relayoutKeep()
        model.resize()
    }

    override fun tick() {
        super.tick()
        poll()
    }

    override fun drawAsync() {
        poll()
        super.drawAsync()
    }

    override fun onEscape() = leave()

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (type != KeyChangeTypes.RELEASE) upward = key == KeyCodes.KEY_UP || (key == KeyCodes.KEY_TAB && context.input.isKeyDown(ModifierKeys.SHIFT))
        return super.onKey(key, type)
    }

    override fun onNavigated(element: Element) {
        if (element !== list) return
        model.enter(upward)
        changed()
    }

    /** The search box by its label and the list by its hovered or selected entry. */
    override fun narratables() = super.narratables().map { entry ->
        when (entry.element) {
            search -> NarratableEntry(search, entry.focused, entry.hovered) { it.add(NarrationElements.TITLE, tr("gui.narrate.editBox", tr("selectWorld.search").plain, search.value).plain) }
            list -> {
                val hovered = list.hoveredRow?.takeIf { !guiRenderer.widgetInput.inputType.isKeyboard }
                NarratableEntry(list, entry.focused, hovered != null) { output ->
                    val selected = if (model.loading) 0 else model.selectedIndex
                    val index = WidgetNarration.narratedRow(output.trigger, hovered, selected) ?: return@NarratableEntry
                    val title = if (model.loading) tr("selectWorld.loading_list").plain else narration(index) ?: return@NarratableEntry
                    WidgetNarration.selectionList(output, title, index, model.rows, entry.focused)
                }
            }
            else -> entry
        }
    }

    fun narration(): String? = narration(model.selectedIndex)

    fun narration(index: Int?): String? {
        if (model.loading) return tr("selectWorld.loading_list").plain
        val summary = index?.let { model.entries.getOrNull(it) } ?: return null
        return WorldListSpec.narration(tr("narrator.select", tr("narrator.select.world_info", summary.displayName, Date(summary.lastPlayed).toString(), info(summary).plain).plain).plain, summary.state == WorldSummary.State.LOCKED, summary.experimental, tr("selectWorld.locked").plain, tr("selectWorld.experimental").plain)
    }

    private fun leave() = flows.toTitle()

    /** Replaces every screen above this one with [screen]: the 26.4 screens of these flows replace each other. */
    fun show(screen: LayoutedElement) {
        val self = guiRenderer.gui.find(this) ?: return guiRenderer.gui.push(screen)
        val layouted = guiRenderer.gui.layout(screen)
        guiRenderer.gui.rearrange { stack ->
            stack.subList(0, stack.indexOf(self).coerceAtLeast(0)).clear()
            stack.add(0, layouted)
        }
    }

    /** Makes this screen current again, with a fresh summary load when [reload] (statement 21). */
    fun back(reload: Boolean) {
        val self = guiRenderer.gui.find(this) ?: return
        guiRenderer.gui.rearrange { stack -> stack.subList(0, stack.indexOf(self).coerceAtLeast(0)).clear() }
        if (reload) reload()
    }

    private fun icon(summary: WorldSummary): DynamicImageElement? = icons.getOrPut(summary.folder) {
        val bytes = store.icon(summary)
        val texture: DynamicTexture? = if (bytes == null) ServerEntryElement.defaultFavicon(guiRenderer) else context.textures.dynamic.pushRaw("world-icon:${summary.folder}:${bytes.contentHashCode()}") { bytes }
        texture?.let { DynamicImageElement(guiRenderer, it, size = Vec2f(WorldListSpec.ICON, WorldListSpec.ICON), parent = list) }
    }

    /** Statement 24 as one line with 0xFF808080 for the parts without their own colour. */
    fun info(summary: WorldSummary): ChatComponent = if (summary.stopping) TextComponent(IntegratedLanguage.LANGUAGE.forceTranslate(libreblock(STOPPING)).message, color = HudCanvas.argb(WorldSummary.YELLOW)) else BaseComponent(summary.info().map { part ->
        val text = if (part.literal) part.key else tr(part.key, *part.args.map { if (it is WorldSummary.InfoPart) tr(it.key).message else it }.toTypedArray()).message
        TextComponent(text, color = HudCanvas.argb(part.color ?: WorldListSpec.SECONDARY)).let { if (part.italic) it.italic() else it }
    }.toMutableList())

    /** Statement 23: a line clamped at 231 pixels with `...`. */
    fun clamped(text: ChatComponent): ChatComponent = if (TextLayout.width(text, context.font) <= WorldListSpec.CLAMP) text else TextLayout.ellipsis(text, WorldListSpec.CLAMP.toFloat(), context.font)

    fun details(summary: WorldSummary): ChatComponent = TextComponent(summary.folder + if (summary.lastPlayed != -1L) " (" + RecoveryScreen.date(summary.lastPlayed) + ")" else "", color = HudCanvas.argb(WorldListSpec.SECONDARY))

    /** The list of statements 15, 18, 23 and 25. */
    inner class ListElement : Element(guiRenderer), MouseCapturing {
        private val tooltip = DialogTooltip(guiRenderer)
        private val bar = ScrollArea(0, 0, 0, 0)
        private var shownTooltip: ChatComponent? = null
        private var hand = false
        private var focused = false
        private var mouse: Pair<Vec2f, Vec2f>? = null
        private var grab: Float? = null
        val hoveredRow: Int?
            get() = if (model.loading) null else mouse?.first?.let { model.rowAt(it.x.toInt(), it.y.toInt(), rowLeft) }
        override val canFocus get() = model.rows > 0
        override val narratable get() = true
        override val isCapturingMouse get() = grab != null

        private val rowLeft get() = size.x.toInt() / 2 - WorldListSpec.ROW_WIDTH / 2

        private fun syncBar(): ScrollArea {
            bar.width = size.x.toInt()
            bar.height = size.y.toInt()
            bar.barX = rowLeft + WorldListSpec.ROW_WIDTH + 8
            bar.contentHeight = WorldListSpec.ROW_HEIGHT * model.rows + 2 * WorldListSpec.ROW_INSET
            bar.step = (WorldListSpec.ROW_HEIGHT / 2).toDouble()
            bar.amount = model.scroll
            return bar
        }

        override fun onFocusChange(focused: Boolean) {
            this.focused = focused
            cacheUpToDate = false
        }

        override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
            if (button != MouseButtons.LEFT || action != MouseActions.PRESS) return false
            val bar = syncBar()
            if (bar.press(position.x.toDouble(), position.y.toDouble(), 1)) {
                updateMouse(position)
                grab = position.y
                updateCursor(position)
                return true
            }
            val index = model.rowAt(position.x.toInt(), position.y.toInt(), rowLeft) ?: return false
            val x = position.x.toInt() - rowLeft - WorldListSpec.ROW_INSET
            val y = position.y.toInt() - WorldListSpec.rowTop(index, model.scroll) - WorldListSpec.ROW_INSET
            val entry = model.click(index, x in 0 until WorldListSpec.ICON && y in 0 until WorldListSpec.ICON, count >= 2)
            changed()
            if (entry != null) {
                WidgetSound.playClick(guiRenderer)
                open(entry)
            }
            return true
        }

        override fun onMouseActionOutside(position: Vec2f, button: MouseButtons, action: MouseActions): Boolean {
            if (grab == null) return false
            if (button == MouseButtons.LEFT && action == MouseActions.RELEASE) {
                updateMouse(position)
                grab = null
                bar.release()
                refreshHover()
                updateCursor(position)
                cacheUpToDate = false
            }
            return true
        }

        override fun onMouseMoveOutside(position: Vec2f): Boolean {
            if (grab == null) return false
            updateMouse(position)
            drag(position.y)
            updateCursor(position)
            return true
        }

        private fun updateMouse(position: Vec2f) {
            mouse = mouse?.let { (old, absolute) -> Pair(position, absolute + (position - old)) }
        }

        private fun drag(y: Float) {
            val last = grab ?: return
            if (guiRenderer.widgetInput.releaseMissed) {
                grab = null
                return bar.release()
            }
            grab = y
            if (!guiRenderer.pointerDrags) return
            val bar = syncBar()
            bar.drag(y.toDouble(), (y - last).toDouble())
            model.scroll = bar.amount
            changed()
        }

        override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
            model.scroll -= scrollOffset.y * (WorldListSpec.ROW_HEIGHT / 2)
            changed()
            return true
        }

        override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
            if (type == KeyChangeTypes.RELEASE) return false
            when (key) {
                KeyCodes.KEY_ENTER, KeyCodes.KEY_KP_ENTER, KeyCodes.KEY_SPACE -> {
                    val entry = model.selected?.takeIf { it.primaryAction } ?: return false
                    WidgetSound.playClick(guiRenderer)
                    open(entry)
                }

                KeyCodes.KEY_UP, KeyCodes.KEY_DOWN, KeyCodes.KEY_LEFT, KeyCodes.KEY_RIGHT -> {
                    val moved = model.arrow(if (key == KeyCodes.KEY_UP) -1 else if (key == KeyCodes.KEY_DOWN) 1 else 0)
                    changed()
                    return moved
                }

                else -> return false
            }
            changed()
            return true
        }

        override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
            mouse = Pair(position, absolute)
            updateHover(position, absolute)
            updateCursor()
            cacheUpToDate = false
            return true
        }

        override fun onMouseEnter(position: Vec2f, absolute: Vec2f) = onMouseMove(position, absolute)

        override fun onMouseLeave(): Boolean {
            mouse = null
            setTooltip(null, Vec2f.EMPTY, Vec2f.EMPTY)
            hand = false
            if (grab == null) updateCursor()
            cacheUpToDate = false
            return true
        }

        /** The pointer stays still while the content under it moves: hover, tooltips and the cursor follow the content. */
        fun refreshHover() {
            val (position, absolute) = mouse ?: return
            updateHover(position, absolute)
            updateCursor()
        }

        private fun updateCursor(position: Vec2f? = mouse?.first) {
            val barShape = position?.let { syncBar().cursor(it.x.toDouble(), it.y.toDouble()) }
            val shape = when {
                barShape != null -> barShape
                hand && grab == null -> CursorShapes.HAND
                else -> null
            }
            if (shape == null) guiRenderer.releaseCursor(this) else guiRenderer.requestCursor(this, shape)
        }

        private fun setTooltip(text: ChatComponent?, position: Vec2f, absolute: Vec2f, maxWidth: Int = -1, besideCursor: Boolean = false) {
            if (text?.message == shownTooltip?.message) return
            shownTooltip = text
            if (text == null) tooltip.hide() else tooltip.show(text, this, position, absolute, maxWidth, besideCursor)
        }

        /** Statement 25 tooltips and cursor; statement 23: the whole line as a tooltip over a clamped line, in mouse mode. */
        private fun updateHover(position: Vec2f, absolute: Vec2f) {
            val index = model.rowAt(position.x.toInt(), position.y.toInt(), rowLeft)
            val summary = index?.takeIf { !model.loading }?.let { model.entries[it] }
            if (summary == null) {
                setTooltip(null, position, absolute)
                hand = false
                return
            }
            val x = position.x.toInt() - rowLeft - WorldListSpec.ROW_INSET
            val y = position.y.toInt() - WorldListSpec.rowTop(index, model.scroll) - WorldListSpec.ROW_INSET
            val overIcon = x in 0 until WorldListSpec.ICON && y in 0 until WorldListSpec.ICON
            val decoration = WorldListSpec.decoration(summary, overIcon)
            hand = decoration.hand
            if (decoration.tooltip.isNotEmpty()) {
                val lines = decoration.tooltip.map { colored(tr(it), decoration.tooltipColor) }
                val text = BaseComponent(lines.flatMapIndexed { i, line -> if (i == 0) listOf(line) else listOf(TextComponent("\n"), line) }.toMutableList())
                return if (decoration.wrapped) setTooltip(text, position, absolute, WorldListSpec.TOOLTIP_WRAP, true) else setTooltip(text, position, absolute, Int.MAX_VALUE)
            }
            if (guiRenderer.widgetInput.inputType.isKeyboard || x < WorldListSpec.TEXT_LEFT) return setTooltip(null, position, absolute)
            val line = WorldListSpec.LINE_TOPS.indexOfFirst { y >= it && y < it + ScreenSpec.FONT_HEIGHT }
            val text = when (line) {
                0 -> TextComponent(summary.displayName)
                1 -> details(summary)
                2 -> info(summary)
                else -> null
            }
            setTooltip(text?.takeIf { TextLayout.width(it, context.font) > WorldListSpec.CLAMP && x < WorldListSpec.TEXT_LEFT + WorldListSpec.CLAMP }, position, absolute)
        }

        override fun onClose() {
            mouse = null
            grab = null
            bar.release()
            tooltip.hide()
            hand = false
            updateCursor()
        }

        override fun forceSilentApply() {
            cacheUpToDate = false
        }

        override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
            val width = size.x.toInt()
            val height = size.y.toInt()
            val inWorld = context.session != null
            val clipped = HudCanvas(guiRenderer, offset, consumer.scissor(offset.x, offset.y, offset.x + width, offset.y + height), options)
            ScreenBackground.tile(clipped, if (inWorld) LanguageSettingsMenu.LIST_IN_WORLD else LanguageSettingsMenu.LIST, 0, 0, width, height, ScreenSpec.MENU_TILE, 0, -(model.scroll.toInt() % ScreenSpec.MENU_TILE))
            val keyboard = guiRenderer.widgetInput.inputType.isKeyboard
            val mouse = mouse?.first
            val hovered = mouse?.let { model.rowAt(it.x.toInt(), it.y.toInt(), rowLeft) }
            for (index in 0 until model.rows) {
                val top = WorldListSpec.rowTop(index, model.scroll)
                if (top + WorldListSpec.ROW_HEIGHT < 0 || top > height) continue
                val selected = if (model.loading) model.loadingSelected else model.selectedIndex == index
                val outline = when {
                    selected -> if (focused) HudCanvas.WHITE else SelectionList.OUTLINE_GREY
                    index == hovered && !keyboard -> SelectionList.OUTLINE_GREY
                    else -> null
                }
                if (outline != null) {
                    clipped.fill(rowLeft, top, rowLeft + WorldListSpec.ROW_WIDTH, top + WorldListSpec.ROW_HEIGHT, outline)
                    clipped.fill(rowLeft + 1, top + 1, rowLeft + WorldListSpec.ROW_WIDTH - 1, top + WorldListSpec.ROW_HEIGHT - 1, 0xFF000000.toInt())
                }
                if (model.loading) {
                    val (label, dots) = WorldListSpec.loading(top)
                    val text = tr("selectWorld.loading_list")
                    clipped.text(text, width / 2 - clipped.width(text) / 2, label)
                    val frame = TextComponent(WorldListSpec.frame(System.currentTimeMillis()))
                    clipped.text(frame, width / 2 - clipped.width(frame) / 2, dots, WorldListSpec.SECONDARY)
                    continue
                }
                val summary = model.entries[index]
                val x = rowLeft + WorldListSpec.ROW_INSET
                val y = top + WorldListSpec.ROW_INSET
                icon(summary)?.let { clipped.element(it, x.toFloat(), y.toFloat()) }
                clipped.text(clamped(TextComponent(summary.displayName)), x + WorldListSpec.TEXT_LEFT, y + WorldListSpec.LINE_TOPS[0])
                clipped.text(clamped(details(summary)), x + WorldListSpec.TEXT_LEFT, y + WorldListSpec.LINE_TOPS[1], WorldListSpec.SECONDARY)
                clipped.text(clamped(info(summary)), x + WorldListSpec.TEXT_LEFT, y + WorldListSpec.LINE_TOPS[2], WorldListSpec.SECONDARY)
                if (index != hovered || mouse == null) continue
                val px = mouse.x.toInt() - x
                val py = mouse.y.toInt() - y
                val decoration = WorldListSpec.decoration(summary, px in 0 until WorldListSpec.ICON && py in 0 until WorldListSpec.ICON)
                clipped.fill(x, y, x + WorldListSpec.ICON, y + WorldListSpec.ICON, WorldListSpec.HOVER_FILL)
                for (sprite in decoration.sprites) clipped.sprite(ScreenSprites[guiRenderer, sprite], x.toFloat(), y.toFloat(), WorldListSpec.ICON.toFloat(), WorldListSpec.ICON.toFloat())
            }
            val canvas = HudCanvas(guiRenderer, offset, consumer, options)
            ScreenBackground.tile(canvas, if (inWorld) LanguageSettingsMenu.HEADER_IN_WORLD else ScreenSprites.HEADER_SEPARATOR, 0, -2, width, 2, ScreenSpec.MENU_TILE)
            ScreenBackground.tile(canvas, if (inWorld) LanguageSettingsMenu.FOOTER_IN_WORLD else ScreenSprites.FOOTER_SEPARATOR, 0, height, width, 2, ScreenSpec.MENU_TILE)
            val bar = syncBar()
            if (!bar.canScroll) return
            ListScrollBar.draw(canvas, bar)
        }
    }

    companion object {
        const val STOPPING = "singleplayer.stopping"

        /** Statement 12: each press of Singleplayer creates a new screen. */
        fun open(guiRenderer: GUIRenderer) = guiRenderer.gui.push(SelectWorldScreen(guiRenderer))
    }
}

/** A button whose tooltip can change; inactive buttons still show it (statement 27). */
class WorldButton(guiRenderer: GUIRenderer, text: Any, width: Int, onSubmit: () -> Unit) : ButtonElement(guiRenderer, text, onSubmit = onSubmit) {
    private val popper = DialogTooltip(guiRenderer)
    private var hover: Pair<Vec2f, Vec2f>? = null
    var tooltip: ChatComponent? = null
        set(value) {
            if (field?.message == value?.message) return
            field = value
            hover?.let { (position, absolute) -> popper.show(value, this, position, absolute) }
        }

    init {
        size = Vec2f(width, ScreenSpec.BUTTON_HEIGHT)
        tooltipNarration = { tooltip?.plain }
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        hover = Pair(position, absolute)
        popper.show(tooltip, this, position, absolute)
        return super.onMouseEnter(position, absolute)
    }

    override fun onMouseLeave(): Boolean {
        hover = null
        popper.hide()
        return super.onMouseLeave()
    }

    override fun onClose() {
        popper.hide()
    }
}
