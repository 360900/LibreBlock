/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui.screen.advancements

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.advancements.AdvancementFrames
import org.libreblock.advancements.AdvancementHover
import org.libreblock.advancements.AdvancementTab
import org.libreblock.advancements.AdvancementTabs
import org.libreblock.advancements.AdvancementWidget
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.narrator.NarratableEntry
import org.libreblock.gui.narrator.NarratableScreen
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.items.RawItemElement
import org.libreblock.gui.rendering.gui.gui.AbstractLayout
import org.libreblock.gui.rendering.gui.gui.TickDrawn
import org.libreblock.gui.rendering.gui.gui.popper.text.TextPopper
import org.libreblock.gui.rendering.gui.gui.screen.Screen
import org.libreblock.gui.rendering.gui.gui.screen.ScreenCanvas
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSprites
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.GuiMeshCache
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureState
import org.libreblock.gui.rendering.system.base.texture.loader.file.PNGTextureLoader
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.protocol.packets.c2s.play.advancement.tab.AdvancementCloseTabC2SP
import kotlin.math.ceil

/** A rebuild can replace the display of an existing id (ui/advancements-stats 2f, 9, 22). */
internal class AdvancementWidgetViews<T>(private val create: (AdvancementWidget) -> T) {
    private val views = HashMap<AdvancementWidget, T>()

    fun rebuild(tabs: List<AdvancementTab>) {
        views.clear()
        for (tab in tabs) for (widget in tab.widgets.values) views[widget] = create(widget)
    }

    operator fun get(widget: AdvancementWidget) = views.getValue(widget)
}

/** The advancements screen (spec ui/advancements-stats statements 6 to 26). */
class AdvancementsScreen(guiRenderer: GUIRenderer) : Screen(guiRenderer), AbstractLayout<Element>, NarratableScreen, TickDrawn {
    private val session = context.requireSession()
    private val advancements = session.advancements
    private val done = ButtonElement(guiRenderer, ScreenText.tr(context, "gui.done")) { guiRenderer.gui.pop() }
    override var activeElement: Element? = null
    override var activeDragElement: Element? = null

    private val views = AdvancementWidgetViews(this::view)
    private val state = AdvancementTabs(advancements, views::rebuild)
    private var language = session.language
    private val tabs get() = state.tabs
    private val active get() = state.active
    private val backgrounds: MutableMap<ResourceLocation, DynamicTexture> = HashMap()
    private var mouse = Vec2f.EMPTY
    private var hovered = false
    private val pressed: MutableSet<MouseButtons> = mutableSetOf()
    private var tooltipTab: AdvancementTab? = null
    private var tooltip: TextPopper? = null

    private class WidgetView(val icon: RawItemElement?, val title: List<ScreenCanvas.WrappedLine>, val description: List<ScreenCanvas.WrappedLine>, val width: Int)

    init {
        done.parent = this
        done.size = Vec2f(200, 20)
    }

    /** Whether Done, the screen's only focusable widget, holds keyboard focus: Tab, Shift+Tab and the arrow keys focus it, the selection keys then activate it. */
    private var doneFocused = false
        set(value) {
            if (field == value) return
            field = value
            done.onFocusChange(value)
            cacheUpToDate = false
        }

    override val narrationTitle get() = translate("gui.advancements").plain
    override fun narratables() = listOf(NarratableEntry.widget(done, doneFocused, activeElement === done && !guiRenderer.widgetInput.inputType.isKeyboard))

    private fun translate(key: String, vararg data: Any?) = session.language.forceTranslate(minecraft(key), *data)

    private val wl get() = AdvancementTab.windowLeft(guiRenderer.scaledSize.x.toInt())
    private val wt get() = AdvancementTab.windowTop(guiRenderer.scaledSize.y.toInt())
    private val doneX get() = ScreenSpec.frameX(guiRenderer.scaledSize.x.toInt(), 200)
    private val doneY get() = ScreenSpec.HeaderFooter(guiRenderer.scaledSize.x.toInt(), guiRenderer.scaledSize.y.toInt()).footerButtonY

    private fun applyInitialFocus() {
        doneFocused = guiRenderer.widgetInput.inputType.isKeyboard
    }

    override fun onOpen() {
        super.onOpen()
        state.open()
        applyInitialFocus()
    }

    override fun onGuiResize() = applyInitialFocus()

    override fun onClose() {
        super.onClose()
        hideTooltip()
        guiRenderer.releaseCursor(this)
        state.close()
        if (session.connection.active) session.connection.send(AdvancementCloseTabC2SP())
    }

    private fun wrap(text: ChatComponent, width: Int) = ScreenCanvas.wrap(guiRenderer, text, width)

    private fun view(widget: AdvancementWidget): WidgetView {
        val display = widget.display
        val title = wrap(display.title, AdvancementHover.TITLE_WRAP)
        val groups = widget.node.advancement.requirements.size
        val progress = AdvancementHover.progressWidth(groups) { HudCanvas.width(guiRenderer, translate("advancements.progress", groups, groups)) }
        val preferred = AdvancementHover.preferredWidth(AdvancementHover.titleWidth(title.map { ceil(it.width).toInt() }), progress)
        val description = AdvancementHover.splitDescription(preferred, { wrap(display.description, it) }, { it.width })
        return WidgetView(ScreenCanvas.item(guiRenderer, display.icon), title, description, AdvancementHover.boxWidth(preferred, description.map { ceil(it.width).toInt() }))
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        super.forceRender(offset, consumer, options)
        (consumer as? GuiMeshCache)?.framebuffer = Vec2f(context.window.size)
        val canvas = ScreenCanvas(guiRenderer, offset, consumer, options)
        val title = translate("gui.advancements")
        canvas.text(title, (canvas.width - canvas.width(title)) / 2, (33 - 9) / 2)
        done.render(offset + Vec2f(doneX, doneY), consumer, options)
        synchronized(advancements) {
            val language = session.language
            if (language !== this.language) {
                this.language = language
                views.rebuild(tabs) // they hold wrapped text
            }
            draw(canvas)
        }
    }

    private fun draw(canvas: ScreenCanvas) {
        val wl = wl
        val wt = wt
        val active = active
        if (active == null) {
            canvas.fill(wl + 9, wt + 18, wl + 9 + AdvancementTab.WIDTH, wt + 18 + AdvancementTab.HEIGHT, BLACK)
            centered(canvas, translate("advancements.empty"), wl + 126, wt + 70)
            centered(canvas, translate("advancements.sad_label"), wl + 126, wt + 122)
        } else {
            drawContents(canvas.clip(wl + 9, wt + 18, AdvancementTab.WIDTH, AdvancementTab.HEIGHT).translate(wl + 9, wt + 18), active)
        }
        canvas.texture(ScreenSprites.ADVANCEMENT_WINDOW, wl, wt, AdvancementTab.WINDOW_WIDTH, AdvancementTab.WINDOW_HEIGHT)
        if (tabs.size > 1) {
            for (tab in tabs) {
                val box = AdvancementTab.box(tab.index, wl, wt, tab === active)
                canvas.sprite(box.sprite, box.x, box.y, box.width, box.height)
            }
            for (tab in tabs) {
                val box = AdvancementTab.box(tab.index, wl, wt, tab === active)
                canvas.item(views[tab.rootWidget].icon, box.x + box.iconX, box.y + box.iconY)
            }
        }
        canvas.text(active?.display?.title ?: translate("gui.advancements"), wl + 8, wt + 6, WINDOW_TITLE, shadow = false)
        if (active != null) {
            val inside = canvas.translate(wl + 9, wt + 18)
            inside.fill(0, 0, AdvancementTab.WIDTH, AdvancementTab.HEIGHT, active.fadeAlpha shl 24)
            active.hovered?.let { drawHover(inside, active, it) }
        }
    }

    private fun centered(canvas: ScreenCanvas, text: ChatComponent, x: Int, y: Int) = canvas.text(text, x - canvas.width(text) / 2, y)

    private fun progress(widget: AdvancementWidget) = advancements.progress[widget.node.id]

    private fun frame(widget: AdvancementWidget, obtained: Boolean) = "advancements/${widget.display.frame.name.lowercase()}_frame_${if (obtained) "obtained" else "unobtained"}"

    private fun drawContents(canvas: ScreenCanvas, tab: AdvancementTab) {
        val sx = tab.sx
        val sy = tab.sy
        background(tab)?.takeIf { it.state == DynamicTextureState.LOADED }?.let { texture ->
            val size = texture.data?.buffer?.let { context.textures.dynamic.covered(it) }
            val u = (size?.x ?: 16) / DYNAMIC_RESOLUTION
            val v = (size?.y ?: 16) / DYNAMIC_RESOLUTION
            for ((x, y) in AdvancementTab.tiles(sx, sy)) canvas.hud.texture(texture, x, y, 16, 16, u, v)
        }
        lines(canvas, tab.rootWidget, sx, sy, true)
        lines(canvas, tab.rootWidget, sx, sy, false)
        widgets(canvas, tab.rootWidget, sx, sy)
    }

    private fun background(tab: AdvancementTab): DynamicTexture? {
        val background = tab.display.background ?: return null
        return backgrounds.getOrPut(background) {
            val path = background.texture()
            context.textures.dynamic.pushStandalone("advancement_background:$path" to context.environment.assets, PNGTextureLoader(path))
        }
    }

    private fun lines(canvas: ScreenCanvas, widget: AdvancementWidget, sx: Int, sy: Int, outline: Boolean) {
        widget.parent?.let { parent ->
            for (fill in AdvancementTab.lines(parent.x, parent.y, widget.x, widget.y, sx, sy, outline)) canvas.fill(fill.x0, fill.y0, fill.x1, fill.y1, if (outline) BLACK else WHITE)
        }
        for (child in widget.children) lines(canvas, child, sx, sy, outline)
    }

    private fun widgets(canvas: ScreenCanvas, widget: AdvancementWidget, sx: Int, sy: Int) {
        val progress = progress(widget)
        if (widget.visible(progress)) {
            canvas.sprite(frame(widget, (progress?.fraction ?: 0.0f) >= 1.0f), sx + widget.x + 3, sy + widget.y, 26, 26)
            canvas.item(views[widget].icon, sx + widget.x + 8, sy + widget.y + 5)
        }
        for (child in widget.children) widgets(canvas, child, sx, sy)
    }

    private fun drawHover(canvas: ScreenCanvas, tab: AdvancementTab, widget: AdvancementWidget) {
        val hover = views[widget]
        val box = AdvancementHover.Box(canvas.width, wl, tab.sx, tab.sy, widget.x, widget.y, hover.width, hover.title.size, hover.description.size)
        val progress = progress(widget)
        val bar = AdvancementHover.bar(progress?.fraction ?: 0.0f, hover.width)
        if (hover.description.isNotEmpty()) canvas.sprite("advancements/title_box", box.boxLeft, box.titleBoxTop, hover.width, box.titleBoxHeight)
        if (bar.left != bar.right) {
            val second = hover.width - bar.first
            canvas.clip(box.boxLeft, box.barTop, bar.first, box.barHeight).sprite(BOX_OBTAINED, box.boxLeft, box.barTop, 200, box.barHeight)
            canvas.clip(box.boxLeft + bar.first, box.barTop, second, box.barHeight).sprite(BOX_UNOBTAINED, box.boxLeft + bar.first - (200 - second), box.barTop, 200, box.barHeight)
        } else {
            canvas.sprite(if (bar.left) BOX_OBTAINED else BOX_UNOBTAINED, box.boxLeft, box.barTop, hover.width, box.barHeight)
        }
        canvas.sprite(frame(widget, bar.frame), box.sx + widget.x + 3, box.sy + widget.y)
        for ((index, line) in hover.title.withIndex()) canvas.text(line.text, box.titleX, box.textY + 9 * index)
        progress?.text?.let { (obtained, total) ->
            val text = translate("advancements.progress", obtained, total)
            canvas.text(text, box.progressX(canvas.width(text)), box.textY)
        }
        val color = if (widget.display.frame == AdvancementFrames.CHALLENGE) CHALLENGE_COLOR else TASK_COLOR
        for ((index, line) in hover.description.withIndex()) canvas.text(line.text, box.descriptionX, box.descriptionY + 9 * index, color)
        canvas.item(hover.icon, box.sx + widget.x + 8, box.sy + widget.y + 5)
    }

    private fun ScreenCanvas.sprite(path: String, x: Int, y: Int) = sprite(path, x, y, 26, 26)

    /** An update can change the tabs below a resting pointer. */
    override fun drawAsync() {
        super.drawAsync()
        if (hovered) updateHover(mouse, mouse)
    }

    override fun tick() {
        super.tick()
        synchronized(advancements) {
            active?.tick(mouse.x.toInt() - wl - 9, mouse.y.toInt() - wt - 18) { advancements.progress[it.id] }
        }
    }

    override fun getAt(position: Vec2f): Pair<Element, Vec2f>? {
        val x = position.x - doneX
        val y = position.y - doneY
        if (x < 0 || y < 0 || x >= done.size.x || y >= done.size.y) return null
        return Pair(done, Vec2f(x, y))
    }

    private fun tabAt(position: Vec2f) = tabs.firstOrNull { AdvancementTab.box(it.index, wl, wt, false).contains(position.x, position.y) }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        mouse = position
        hovered = true
        updateHover(position, absolute)
        return super<AbstractLayout>.onMouseEnter(position, absolute)
    }

    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        val previous = mouse
        mouse = position
        if (guiRenderer.widgetInput.releaseMissed && pressed.isNotEmpty()) {
            pressed.clear()
            state.release()
        }
        if (pressed.isNotEmpty() && guiRenderer.pointerDrags) state.drag(MouseButtons.LEFT in pressed, (position.x - previous.x).toDouble(), (position.y - previous.y).toDouble())
        updateHover(position, absolute)
        return super<AbstractLayout>.onMouseMove(position, absolute)
    }

    override fun onMouseLeave(): Boolean {
        hovered = false
        hideTooltip()
        guiRenderer.releaseCursor(this)
        return super<AbstractLayout>.onMouseLeave()
    }

    private fun updateHover(position: Vec2f, absolute: Vec2f) {
        val tab = synchronized(advancements) { if (tabs.size > 1) tabAt(position) else null }
        if (tab !== tooltipTab) {
            hideTooltip()
            if (tab != null) tooltip = TextPopper(guiRenderer, absolute, tab.display.title).apply { show() }
            tooltipTab = tab
        }
        updateCursor(tab)
    }

    private fun updateCursor(hoveredTab: AdvancementTab?) {
        val scrolling = state.cursor()
        guiRenderer.requestCursor(this, when {
            scrolling == AdvancementTab.Cursor.RESIZE_ALL -> CursorShapes.RESIZE_ALL
            scrolling == AdvancementTab.Cursor.RESIZE_HORIZONTAL -> CursorShapes.HORIZONTAL_RESIZE
            scrolling == AdvancementTab.Cursor.RESIZE_VERTICAL -> CursorShapes.VERTICAL_RESIZE
            hoveredTab != null && hoveredTab !== active -> CursorShapes.HAND
            else -> null
        })
    }

    private fun hideTooltip() {
        tooltip?.hide()
        tooltip = null
        tooltipTab = null
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (action == MouseActions.RELEASE) {
            pressed -= button
            state.release()
            updateCursor(tooltipTab)
        } else if (action == MouseActions.PRESS) {
            pressed += button
            if (button == MouseButtons.LEFT) {
                val tab = synchronized(advancements) { tabAt(position) }
                if (tab != null) {
                    state.select(tab)
                    return true
                }
            }
        }
        return super<AbstractLayout>.onMouseAction(position, button, action, count)
    }

    override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
        synchronized(advancements) { active?.wheel(scrollOffset.x.toDouble(), scrollOffset.y.toDouble()) }
        return true
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (type != KeyChangeTypes.RELEASE && context.environment.profiles.controls.bindings[KEY_BINDING]?.action?.values?.any { key in it } == true) {
            guiRenderer.gui.pop()
            return true
        }
        if (type != KeyChangeTypes.RELEASE && context.window.layoutKey(key).let { it == KeyCodes.KEY_TAB || it == KeyCodes.KEY_UP || it == KeyCodes.KEY_DOWN || it == KeyCodes.KEY_LEFT || it == KeyCodes.KEY_RIGHT }) {
            doneFocused = true
            return true
        }
        if (doneFocused && done.onKey(key, type)) return true
        return super<AbstractLayout>.onKey(key, type)
    }

    companion object {
        val KEY_BINDING = libreblock("advancements")
        private const val BLACK = 0xFF000000.toInt()
        private const val WHITE = 0xFFFFFFFF.toInt()
        private const val WINDOW_TITLE = 0xFF404040.toInt()
        private const val TASK_COLOR = 0xFF55FF55.toInt()
        private const val CHALLENGE_COLOR = 0xFFAA00AA.toInt()
        private const val BOX_OBTAINED = "advancements/box_obtained"
        private const val BOX_UNOBTAINED = "advancements/box_unobtained"
        private const val DYNAMIC_RESOLUTION = 64.0f

        fun open(guiRenderer: GUIRenderer) = guiRenderer.gui.push(AdvancementsScreen(guiRenderer))

        fun register(guiRenderer: GUIRenderer) {
            guiRenderer.context.input.bindings.registerCheck(KEY_BINDING to KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_L)))
        }
    }
}
