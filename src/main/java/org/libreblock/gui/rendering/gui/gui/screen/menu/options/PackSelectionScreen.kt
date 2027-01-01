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


package org.libreblock.gui.rendering.gui.gui.screen.menu.options

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.assets.pack.Pack
import org.libreblock.assets.pack.PackDrop
import org.libreblock.assets.pack.PackRepository
import org.libreblock.assets.pack.PackSelectionModel
import org.libreblock.assets.pack.PackSources
import org.libreblock.assets.pack.PackText
import org.libreblock.client.Client
import org.libreblock.client.resourcepack.PackFolderWatcher
import org.libreblock.client.resourcepack.PackService
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.narrator.NarratableWidget
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.RowNarration
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.elements.primitive.DynamicImageElement
import org.libreblock.gui.rendering.gui.gui.EscapeHandler
import org.libreblock.gui.rendering.gui.gui.FileDropTarget
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogButtonElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.ConfirmScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ListScrollBar
import org.libreblock.gui.rendering.gui.gui.screen.spec.PackList
import org.libreblock.gui.rendering.gui.gui.screen.spec.PackScreenModel
import org.libreblock.gui.rendering.gui.gui.screen.spec.PackScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenBackground
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSprites
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.title.mods.PackTexts
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.ClippedGuiVertexConsumer.Companion.scissor
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.CursorRequestTracker
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.singleplayer.creation.CreationPacks
import org.libreblock.util.system.SystemUtil
import java.io.ByteArrayInputStream
import java.nio.file.Path
import javax.imageio.ImageIO

/**
 * The resource pack selection screen (spec ui/pack-selection): title, drop hint and search box, the Available and the Selected list, Open Pack Folder and Done.
 * Keep class; a new object on every opening from Options. Done and Escape commit the selection. With [DataPacks] it selects the data packs of
 * world creation (spec ui/world-create statements 56 to 58).
 */
class PackSelectionScreen(guiRenderer: GUIRenderer, private val target: Target = Resources) : SpecScreen(guiRenderer), EscapeHandler, FileDropTarget {
    /** What the screen selects packs for. */
    abstract class Target(val title: String) {
        abstract val repository: PackRepository
        abstract val folder: Path
        abstract fun openFolder()
        abstract fun commit()
        open fun closed(client: Client?) = Unit
        open fun toggled(pack: Pack, selected: Boolean) = Unit
    }

    object Resources : Target("resourcePack.title") {
        override val repository get() = PackService.repository
        override val folder: Path get() = PackService.folder
        override fun openFolder() = PackService.openFolder()
        override fun commit() = PackService.commit()

        /** Without another selection nothing reloads, but the packs themselves can be others now. */
        override fun closed(client: Client?) {
            client?.prepareJoin()
        }

        override fun toggled(pack: Pack, selected: Boolean) {
            if (pack.id == PackSources.HIGH_CONTRAST) PackService.highContrast = selected
        }
    }

    /** The temporary pack folder of world creation; leaving hands the selection to [leave], writing no options and reloading nothing. */
    class DataPacks(packs: CreationPacks, private val leave: () -> Unit) : Target("dataPack.title") {
        override val repository = packs.repository
        override val folder: Path = packs.folder!!
        override fun openFolder() {
            SystemUtil.api?.openFile(folder.toFile())
        }

        override fun commit() = leave()
    }

    private val title = tr(target.title)
    private val hint get() = TextComponent(tr("pack.dropInfo").message, color = ChatColors.GRAY)
    private fun searchHint() = TextComponent(tr("gui.packSelection.search").message, color = ChatColors.GRAY).italic()
    val model = PackScreenModel(PackSelectionModel(target.repository)) { Pair(name(it).plain, description(it).plain) }
    val search = add(relabelledHint(TextBoxElement(guiRenderer, maxLength = PackScreenSpec.SEARCH_LENGTH, onChangeCallback = { searched() }, hint = searchHint()), ::searchHint).apply { size = Vec2f(PackScreenSpec.SEARCH_WIDTH, PackScreenSpec.SEARCH_HEIGHT) })
    val available = add(ListElement(model.available, "pack.available.title"))
    val selected = add(ListElement(model.selected, "pack.selected.title"))
    val folder = add(DialogButtonElement(guiRenderer, tr("pack.openFolder"), ScreenSpec.BUTTON_WIDTH, tr("pack.folderInfo")) { target.openFolder() })
    val done = trButton("gui.done") { leave() }
    private val watcher = PackFolderWatcher(target.folder)
    val countdown = PackScreenSpec.Countdown()
    private val icons = HashMap<String, DynamicTexture?>()
    private var built = false
    private var navigation: Pair<KeyCodes, Boolean>? = null
    private var listCursor = false
    private var lastY = 0.0f
    private var leaving = false
    override val keepsState get() = true
    override val narrationTitle get() = title.message

    init {
        model.keyboard = { guiRenderer.widgetInput.inputType.isKeyboard }
        model.onFocus = { list -> element(list).let { if (focusedElement !== it) focus(it) } }
        model.onIncompatible = { confirmIncompatible(it) }
        model.onToggle = { pack, selected -> target.toggled(pack, selected) }
    }

    private fun element(list: PackList) = if (list === model.selected) selected else available

    private fun changed() {
        available.cacheUpToDate = false
        selected.cacheUpToDate = false
        done.disabled = model.selected.rows.isEmpty()
        cacheUpToDate = false
        updateCursor()
    }

    private fun searched() {
        model.search = search.value
        changed()
    }

    fun name(pack: Pack): ChatComponent = (pack.title as? PackText)?.let { tr(it.key) } ?: TextComponent(pack.title.toString())

    /** The description as the text component its `pack.mcmeta` holds: a string is literal text, never JSON read again, and translations use the screen's language. */
    fun description(pack: Pack, parent: TextComponent? = null): ChatComponent = (pack.description as? PackText)?.let { PackTexts.own(it.key, parent = parent) ?: ScreenText.tr(context, it.key, parent = parent) } ?: ChatComponent.ofTree(pack.description, ScreenText.translator(context), parent, false)

    /** Puts the description inside its source label; the description keeps its own formatting */
    fun decorated(pack: Pack): ChatComponent {
        val source = pack.source.key ?: return description(pack)
        val gray = TextComponent("", color = ChatColors.GRAY)
        return ScreenText.tr(context, "pack.nameAndSource", description(pack, gray), ScreenText.tr(context, source, parent = gray), parent = gray)
    }

    /** Statement 37: rereads the folder, rebuilds both lists with the current filter and releases the icons. */
    fun refresh() {
        model.refresh()
        countdown.value = 0
        releaseIcons()
        changed()
    }

    private fun releaseIcons() {
        icons.clear()
        available.images.clear()
        selected.images.clear()
    }

    private fun icon(pack: Pack): DynamicTexture? {
        if (pack.id in icons) return icons[pack.id]
        val icon = try {
            pack.open().use { it.root("pack.png") }?.let { bytes -> fit(bytes)?.let { Pair(bytes.contentHashCode(), it) } }
        } catch (_: Throwable) {
            null
        }
        val texture = if (icon == null) unknownIcon() else context.textures.dynamic.push("pack-icon:${pack.id}:${icon.first}") { icon.second }
        icons[pack.id] = texture
        return texture
    }

    private fun unknownIcon(): DynamicTexture? {
        val data = try {
            context.environment.assets.getOrNull(minecraft("misc/unknown_pack").texture())?.use { it.readBytes() }?.let { fit(it) }
        } catch (_: Throwable) {
            null
        } ?: return null
        return context.textures.dynamic.push("pack-icon:unknown", async = false) { data }
    }

    override fun layout(width: Int, height: Int) {
        val header = PackScreenSpec.header(width, HudCanvas.width(guiRenderer, title), HudCanvas.width(guiRenderer, hint))
        move(search, header.search.x, header.search.y)
        for (list in arrayOf(available, selected)) {
            list.state.left = if (list === available) PackScreenSpec.availableLeft(width) else PackScreenSpec.selectedLeft(width)
            list.state.height = PackScreenSpec.listHeight(height)
            list.size = Vec2f(PackScreenSpec.LIST_WIDTH, list.state.height)
            move(list, list.state.left, PackScreenSpec.LIST_TOP)
        }
        PackScreenSpec.folder(width, height).let { move(folder, it.x, it.y) }
        PackScreenSpec.done(width, height).let { move(done, it.x, it.y) }
    }

    override fun drawForeground(canvas: HudCanvas) {
        val header = PackScreenSpec.header(width, canvas.width(title), canvas.width(hint))
        canvas.text(title, header.title.x, header.title.y)
        canvas.text(hint, header.hint.x, header.hint.y)
    }

    /** First layout: one refresh, then the search box takes focus in edit mode in either input mode (statement 2). */
    override fun onOpen() {
        val first = !built
        built = true
        super.onOpen()
        if (!first) return
        refresh()
        focus(search, editing = true)
    }

    /** Statement 40: the lists get their rectangles again and run the list resize step (ui/gaps A5). */
    override fun relayoutKeep() {
        super.relayoutKeep()
        for (list in arrayOf(model.available, model.selected)) {
            list.selected?.let { list.reveal(it) }
            list.clamp()
        }
        changed()
    }

    override fun tick() {
        super.tick()
        if (countdown.tick(watcher.poll())) refresh()
    }

    /** Statement 39: Done and Escape commit the selection and return to the screen that opened this one. */
    fun leave() {
        releaseIcons()
        model.columns.apply()
        target.commit()
        leaving = true
        close()
        watcher.close()
    }

    override fun onEscape() = leave()

    override fun onClose() {
        super.onClose()
        if (!leaving) watcher.close()
        target.closed(context.rendering.client)
        releaseIcons()
        if (listCursor) guiRenderer.releaseCursor(this)
    }

    private fun listAt(position: Vec2f) = arrayOf(selected, available).firstOrNull { it.state.contains(position.x.toInt(), position.y.toInt()) }

    /** A left press on a row or on the scroll bar is handled by its list, which then takes the focus; any other press inside a list changes nothing (statements 19 and 20). */
    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (action == MouseActions.RELEASE) {
            model.available.dragging = false
            model.selected.dragging = false
        }
        val list = listAt(position)
        if (list == null || action != MouseActions.PRESS) return super.onMouseAction(position, button, action, count)
        if (button == MouseButtons.LEFT) model.press(list.state, position.x.toInt(), position.y.toInt())
        lastY = position.y
        changed()
        return true
    }

    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        for (list in arrayOf(model.available, model.selected)) {
            if (list.dragging && !guiRenderer.isKeyDown(KeyCodes.MOUSE_BUTTON_LEFT)) list.dragging = false
            if (guiRenderer.pointerDrags) list.drag(position.y.toDouble(), (position.y - lastY).toDouble())
        }
        lastY = position.y
        changed()
        return super.onMouseMove(position, absolute)
    }

    private fun updateCursor() {
        val position = guiRenderer.currentMousePosition
        val shape = listAt(position)?.cursor(position)
        if (shape != null || listCursor) guiRenderer.requestCursor(this, shape)
        listCursor = shape != null
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        navigation = Pair(key, context.input.isKeyDown(ModifierKeys.SHIFT))
        val result = super.onKey(key, type)
        changed()
        return result
    }

    /** A list entered by keyboard returns to its selected row, else takes its title row, or its last row for Up and Shift + Tab (statement 26). */
    override fun onNavigated(element: Element) {
        val (key, shift) = navigation ?: return
        if (element is ListElement) model.enter(element.state, key == KeyCodes.KEY_UP || (key == KeyCodes.KEY_TAB && shift))
    }

    /** Statement 27. */
    private fun confirmIncompatible(pack: Pack) {
        val key = pack.compatibility.key
        lateinit var confirm: ConfirmScreen
        confirm = ConfirmScreen(guiRenderer, tr("pack.incompatible.confirm.title"), tr("pack.incompatible.confirm.$key"), tr("gui.yes"), tr("gui.no")) { yes ->
            confirm.close()
            if (yes) model.select(pack)
            changed()
        }
        guiRenderer.gui.push(confirm)
    }

    /** Statements 29 to 32. */
    override fun onFileDrop(paths: List<Path>) {
        lateinit var confirm: ConfirmScreen
        confirm = ConfirmScreen(guiRenderer, tr("pack.dropConfirm"), TextComponent(PackDrop.names(paths)), tr("gui.yes"), tr("gui.no")) { yes ->
            confirm.close()
            if (yes) drop(paths)
        }
        guiRenderer.gui.push(confirm)
    }

    private fun drop(paths: List<Path>) {
        val result = PackDrop.test(paths, PackService.detector) ?: return guiRenderer.gui.push(SymlinkWarningScreen(guiRenderer))
        if (result.candidates.isNotEmpty()) {
            if (PackDrop.copy(result.candidates, target.folder)) guiRenderer.systemToast(tr("pack.copyFailure"), TextComponent(target.folder.toString()))
            refresh()
        }
        if (result.rejected.isNotEmpty()) guiRenderer.gui.push(PackAlertScreen(guiRenderer, tr("pack.dropRejected.title"), tr("pack.dropRejected.message", PackDrop.names(result.rejected))))
    }

    /** One of the two lists (statements 8 to 12 and 15 to 18); its geometry is in GUI pixels in [state]. */
    inner class ListElement(val state: PackList, titleKey: String) : Element(guiRenderer), NarratableWidget {
        private val title = tr(titleKey).bold().underline()
        val images = HashMap<String, DynamicImageElement>()
        override val canFocus get() = true

        /** A selection list of pack rows and its header row (ui/narration 21, 42). */
        override fun narrate(output: NarrationOutput, focused: Boolean) {
            val origin = position(this) ?: return
            val pointer = guiRenderer.currentMousePosition - origin
            val hovered = if (guiRenderer.widgetInput.inputType.isKeyboard) null else hovered(pointer.x.toInt(), pointer.y.toInt())
            val row = WidgetNarration.narratedRow(output.trigger, hovered, state.selected ?: state.focused) ?: return
            WidgetNarration.selectionList(output, row.pack?.let { RowNarration.select(output, name(it).plain) } ?: title.plain, state.rows.indexOf(row), state.rows.size, focused)
        }

        override fun onFocusChange(focused: Boolean) {
            if (focused) model.gained(state) else model.lost(state)
            cacheUpToDate = false
        }

        override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
            state.wheel(scrollOffset.y.toDouble())
            cacheUpToDate = false
            updateCursor()
            return true
        }

        override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
            if (type == KeyChangeTypes.RELEASE) return false
            val mapped = when (key) {
                KeyCodes.KEY_ENTER, KeyCodes.KEY_KP_ENTER -> PackScreenModel.Keys.ENTER
                KeyCodes.KEY_UP -> PackScreenModel.Keys.UP
                KeyCodes.KEY_DOWN -> PackScreenModel.Keys.DOWN
                KeyCodes.KEY_LEFT -> PackScreenModel.Keys.LEFT
                KeyCodes.KEY_RIGHT -> PackScreenModel.Keys.RIGHT
                else -> return false
            }
            if (model.key(state, mapped, context.input.isKeyDown(ModifierKeys.SHIFT))) return true
            return mapped != PackScreenModel.Keys.ENTER && model.arrow(state, mapped)
        }

        private fun hovered(x: Int, y: Int) = if (guiRenderer.overlay == null) model.hovered(state, x, y) else null

        /** The pointing hand over a highlighted control and over the bar of a scrolling list (ui/widgets statements 20 and 21). */
        fun cursor(position: Vec2f): CursorShapes? {
            CursorRequestTracker.scrollBarCursor(state.bar.isOverBar(position.x.toDouble(), position.y.toDouble()), state.canScroll, state.dragging)?.let { return it }
            if (guiRenderer.widgetInput.inputType.isKeyboard) return null
            val x = position.x.toInt()
            val y = position.y.toInt()
            val row = hovered(x, y) ?: return null
            val pack = row.pack ?: return null
            if (!model.showsControls(state, row, row)) return null
            return if (model.controls(state, pack).any { it.inZone(x - state.iconLeft, y - state.top(row) - PackScreenSpec.ROW_INSET) }) CursorShapes.HAND else null
        }

        /** One line, clamped with an unstyled `...` (ui/widgets statement 84). */
        fun clamped(text: ChatComponent, width: Int): ChatComponent = if (TextLayout.width(text, context.font) <= width) text else TextLayout.ellipsis(text, width.toFloat(), context.font)

        /** At most two wrapped lines, the last one shortened for a `...` in the style of the text (ui/widgets statement 85). */
        fun lines(text: ChatComponent, width: Int): List<ChatComponent> = TextLayout.clampLines(text, width.toFloat(), PackScreenSpec.DESCRIPTION_LINES, context.font)

        private fun image(pack: Pack): DynamicImageElement? {
            val texture = icon(pack) ?: return null
            return images.getOrPut(pack.id) { DynamicImageElement(guiRenderer, texture, size = ICON_SIZE, parent = this) }
        }

        private fun drawPack(canvas: HudCanvas, row: PackList.Row, pack: Pack, top: Int, hovered: PackList.Row?, x: Int, y: Int) {
            val left = state.iconLeft
            val iconTop = top + PackScreenSpec.ROW_INSET
            val incompatible = !pack.compatibility.compatible
            if (incompatible) canvas.fill(state.rowLeft + 1, top + 1, state.rowLeft + state.rowWidth - 1, top + PackScreenSpec.PACK_ROW - 1, PackScreenSpec.INCOMPATIBLE_FILL)
            image(pack)?.let { canvas.element(it, left.toFloat(), iconTop.toFloat()) }
            val controls = model.showsControls(state, row, hovered)
            if (controls) {
                canvas.fill(left, iconTop, left + PackScreenSpec.ICON, iconTop + PackScreenSpec.ICON, PackScreenSpec.CONTROLS_DIM)
                for (control in model.controls(state, pack)) canvas.sprite(ScreenSprites[guiRenderer, control.sprite(x - left, y - iconTop)], left.toFloat(), iconTop.toFloat(), PackScreenSpec.ICON.toFloat(), PackScreenSpec.ICON.toFloat())
            }
            val replaced = controls && incompatible
            val name = if (replaced) tr("pack.incompatible") else name(pack)
            val description = if (replaced) TextComponent(tr("pack.incompatible.${pack.compatibility.key}").message, color = ChatColors.GRAY) else decorated(pack)
            val textLeft = left + PackScreenSpec.TEXT_LEFT
            canvas.text(clamped(name, state.textWidth), textLeft, iconTop + PackScreenSpec.NAME_TOP)
            for ((index, line) in lines(description, state.textWidth).withIndex()) {
                canvas.text(line, textLeft, iconTop + PackScreenSpec.DESCRIPTION_TOP + index * ScreenSpec.FONT_HEIGHT, PackScreenSpec.DESCRIPTION_COLOR)
            }
        }

        override fun forceSilentApply() {
            cacheUpToDate = false
        }

        override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
            val origin = Vec2f(offset.x - state.left, offset.y - PackScreenSpec.LIST_TOP)
            val inWorld = context.session != null
            val clipped = HudCanvas(guiRenderer, origin, consumer.scissor(offset.x, offset.y, offset.x + PackScreenSpec.LIST_WIDTH, offset.y + state.height), options)
            ScreenBackground.tile(clipped, if (inWorld) LanguageSettingsMenu.LIST_IN_WORLD else LanguageSettingsMenu.LIST, state.left, PackScreenSpec.LIST_TOP, PackScreenSpec.LIST_WIDTH, state.height, ScreenSpec.MENU_TILE, 0, -(state.scroll.toInt() % ScreenSpec.MENU_TILE))
            val x = guiRenderer.shownPointer.x.toInt()
            val y = guiRenderer.shownPointer.y.toInt()
            val hovered = hovered(x, y)
            val mouse = !guiRenderer.widgetInput.inputType.isKeyboard
            for ((index, row) in state.rows.withIndex()) {
                val top = state.top(index)
                val height = state.rowHeight(index)
                if (top + height < PackScreenSpec.LIST_TOP || top > state.bottom) continue
                model.outline(state, row, hovered, mouse)?.let {
                    clipped.fill(state.rowLeft, top, state.rowLeft + state.rowWidth, top + height, it)
                    clipped.fill(state.rowLeft + 1, top + 1, state.rowLeft + state.rowWidth - 1, top + height - 1, BLACK)
                }
                val pack = row.pack
                if (pack == null) clipped.text(title, state.rowLeft + state.rowWidth / 2 - clipped.width(title) / 2, top + PackScreenSpec.ROW_INSET) else drawPack(clipped, row, pack, top, hovered, x, y)
            }
            val canvas = HudCanvas(guiRenderer, origin, consumer, options)
            ScreenBackground.tile(canvas, if (inWorld) LanguageSettingsMenu.HEADER_IN_WORLD else ScreenSprites.HEADER_SEPARATOR, state.left, PackScreenSpec.LIST_TOP - 2, PackScreenSpec.LIST_WIDTH, 2, ScreenSpec.MENU_TILE)
            ScreenBackground.tile(canvas, if (inWorld) LanguageSettingsMenu.FOOTER_IN_WORLD else ScreenSprites.FOOTER_SEPARATOR, state.left, state.bottom, PackScreenSpec.LIST_WIDTH, 2, ScreenSpec.MENU_TILE)
            if (!state.canScroll) return
            ListScrollBar.draw(canvas, state.bar)
        }
    }

    companion object {
        private const val BLACK = 0xFF000000.toInt()
        private const val ICON_PIXELS = 64
        private val ICON_SIZE = Vec2f(PackScreenSpec.ICON, PackScreenSpec.ICON)

        /** Icons up to this many pixels decode whole, so their sampling is exact; larger ones decode subsampled to keep the memory bounded. */
        const val EXACT_PIXELS = 1024 * 1024

        /**
         * The whole image stretched to [ICON_PIXELS] squared with nearest sampling (ui/pack-selection), in one pass over the decoded rows;
         * null when it does not decode. Output texel i samples source texel floor((i + 0.5) * size / [ICON_PIXELS]), as the GPU would.
         * An image above [EXACT_PIXELS] of any size is read with ImageIO subsampling: every step-th texel from half a step in, which is the same texel
         * when its sides are whole multiples of [ICON_PIXELS] and else at most half a step away, so the decoded image stays below twice the icon size.
         */
        fun fit(bytes: ByteArray): TextureBuffer? = ImageIO.createImageInputStream(ByteArrayInputStream(bytes))?.use { input ->
            val reader = ImageIO.getImageReaders(input).takeIf { it.hasNext() }?.next() ?: return null
            try {
                reader.input = input
                val width = reader.getWidth(0)
                val height = reader.getHeight(0)
                if (width <= 0 || height <= 0) return null
                val param = reader.defaultReadParam
                val exact = width.toLong() * height <= EXACT_PIXELS
                val stepX = if (exact) 1 else maxOf(1, width / ICON_PIXELS)
                val stepY = if (exact) 1 else maxOf(1, height / ICON_PIXELS)
                param.setSourceSubsampling(stepX, stepY, stepX / 2, stepY / 2)
                val image = reader.read(0, param)
                fun index(output: Int, size: Int, step: Int, decoded: Int): Int {
                    val source = ((2L * output + 1) * size / (2L * ICON_PIXELS)).toInt()
                    return Math.round((source - step / 2).toDouble() / step).toInt().coerceIn(0, decoded - 1)
                }
                val columns = IntArray(ICON_PIXELS) { index(it, width, stepX, image.width) }
                val buffer = RGBA8Buffer(Vec2i(ICON_PIXELS, ICON_PIXELS))
                for (y in 0 until ICON_PIXELS) {
                    val row = index(y, height, stepY, image.height)
                    for (x in 0 until ICON_PIXELS) {
                        val argb = image.getRGB(columns[x], row)
                        buffer.setRGBA(x, y, (argb shr 16) and 0xFF, (argb shr 8) and 0xFF, argb and 0xFF, (argb ushr 24) and 0xFF)
                    }
                }
                buffer
            } finally {
                reader.dispose()
            }
        }
    }
}
