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

package org.libreblock.gui.rendering.gui.gui.screen.menu.debug

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.world.environment.EnvironmentAttribute
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.gui.narrator.NarratableEntry
import org.libreblock.gui.narrator.NarratableWidget
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.NarrationSelector
import org.libreblock.gui.narrator.RowNarration
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.LanguageSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.spec.BarScrolled
import org.libreblock.gui.rendering.gui.gui.screen.spec.ListScrollBar
import org.libreblock.gui.rendering.gui.gui.screen.spec.MenuTabButton
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenBackground
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenRelayout
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSprites
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.ClippedGuiVertexConsumer.Companion.scissor
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.FocusNavigationEvent
import org.libreblock.gui.rendering.gui.widgets.Rect
import org.libreblock.gui.rendering.gui.widgets.ScrollArea
import org.libreblock.gui.rendering.gui.widgets.SelectionList
import org.libreblock.gui.rendering.gui.widgets.WidgetSound
import org.libreblock.gui.rendering.system.window.KeyChangeTypes

/** The environment attribute screen (F3+5): chooses the attribute shown by the HUD entry and the world visualizer, and switches its layers. */
class EnvironmentAttributeOptionsScreen(guiRenderer: GUIRenderer) : SpecScreen(guiRenderer) {
    enum class Tab(val key: String) {
        ATTRIBUTES("debug.environment.attributes"),
        LAYERS("debug.environment.layers"),
    }

    private val debug = guiRenderer.context.debug
    var tab = Tab.ATTRIBUTES
        private set
    val tabs = Tab.entries.map { add(TabButton(it)) }
    private val searchHint = ScreenText.styled(tr("debug.environment.search")) { it.setFallbackColor(ChatColors.GRAY).italic() }
    val search = add(TextBoxElement(guiRenderer, hint = searchHint, onChangeCallback = { filter() }))
    val list = add(AttributeList())
    private val done = trButton("gui.done") { guiRenderer.gui.pop() }

    var layers: List<ButtonElement> = emptyList()
        private set
    private var layerScroll = 0.0
    private val layerSelector = NarrationSelector<Element>()

    override val keepsState get() = true
    override val narrationTitle get() = tr("debug.environment.title").plain

    private val rowWidth get() = rowWidth(width)
    private val rowLeft get() = (width - rowWidth) / 2
    private val bottom get() = height - ScreenSpec.FOOTER

    override val drawsBehindBlur get() = true

    /** The screen and the HUD pass both draw the debug overlay, the screen's copy behind its menu blur. */
    override fun drawBehindBlur() {
        guiRenderer.hud?.drawDebugPreview()
    }

    override fun drawAfterBlur() {
        guiRenderer.hud?.drawDebugCharts()
    }

    fun selectTab(tab: Tab, sound: Boolean) {
        if (tab == this.tab) return
        this.tab = tab
        if (tab == Tab.LAYERS) {
            remove(search)
            remove(list)
            layerScroll = 0.0
            createLayers()
        } else {
            for (button in layers) remove(button)
            layers = emptyList()
            add(search)
            add(list)
        }
        if (sound) WidgetSound.playClick(guiRenderer)
        forceSilentApply()
        if (tab == Tab.ATTRIBUTES) list.resize()
    }

    private fun createLayers() {
        val focused = layers.indexOfFirst { it === focusedElement }
        for (button in layers) remove(button)
        val environment = context.session?.world?.environment
        val attribute = debug.selectedEnvironmentAttribute
        layers = if (environment == null || attribute == null) emptyList() else environment.layers(attribute).mapIndexed { index, kind ->
            fun text() = OptionsSpec.onOff("$index. ${tr(kind.key).message}", environment.isLayerEnabled(attribute, index), optionLabels)
            lateinit var button: ButtonElement
            button = ButtonElement(guiRenderer, text()) {
                environment.setLayer(attribute, index, !environment.isLayerEnabled(attribute, index))
                button.textElement.text = text()
            }
            add(button)
        }
        layers.getOrNull(focused)?.let { focus(it) }
    }

    private fun filter() {
        list.filter(search.value)
        cacheUpToDate = false
    }

    override fun layout(width: Int, height: Int) {
        val bar = MenuTabButton.bar(width, tabs.size)
        for ((index, button) in tabs.withIndex()) {
            button.size = Vec2f(bar.second, MenuTabButton.HEIGHT)
            move(button, bar.first + index * bar.second, 0)
        }
        search.size = Vec2f(rowWidth, SEARCH_HEIGHT)
        move(search, rowLeft, HEADER)
        list.size = Vec2f(width, bottom - LIST_TOP)
        move(list, 0, LIST_TOP)
        val clip = Rect(0, HEADER, width, bottom - HEADER)
        for ((index, button) in layers.withIndex()) {
            button.size = Vec2f(rowWidth - 4, ScreenSpec.BUTTON_HEIGHT)
            val top = HEADER + ScreenRelayout.FIRST_OFFSET - layerScroll.toInt() + index * LAYER_ROW
            move(button, rowLeft + 2, top + 2, top + LAYER_ROW >= HEADER && top <= bottom, clip)
        }
        val footer = ScreenSpec.HeaderFooter(width, height, HEADER)
        move(done, footer.centerX(ScreenSpec.BUTTON_WIDTH), footer.footerButtonY)
    }

    override fun drawBackground(canvas: HudCanvas) {
        super.drawBackground(canvas)
        if (tab == Tab.LAYERS) drawListBackground(canvas, HEADER, bottom - HEADER, layerScroll)
    }

    private fun drawListBackground(canvas: HudCanvas, top: Int, height: Int, scroll: Double) =
        ScreenBackground.tile(canvas, if (context.session != null) LanguageSettingsMenu.LIST_IN_WORLD else LanguageSettingsMenu.LIST, 0, top, width, height, ScreenSpec.MENU_TILE, 0, -(scroll.toInt() % ScreenSpec.MENU_TILE))

    private fun drawSeparators(canvas: HudCanvas, top: Int, bottom: Int) {
        val inWorld = context.session != null
        ScreenBackground.tile(canvas, if (inWorld) LanguageSettingsMenu.HEADER_IN_WORLD else ScreenSprites.HEADER_SEPARATOR, 0, top - 2, width, 2, ScreenSpec.MENU_TILE)
        ScreenBackground.tile(canvas, if (inWorld) LanguageSettingsMenu.FOOTER_IN_WORLD else ScreenSprites.FOOTER_SEPARATOR, 0, bottom, width, 2, ScreenSpec.MENU_TILE)
    }

    override fun drawForeground(canvas: HudCanvas) {
        val bar = MenuTabButton.bar(width, tabs.size)
        val right = bar.first + tabs.size * bar.second
        ScreenBackground.tile(canvas, ScreenSprites.HEADER_SEPARATOR, 0, MenuTabButton.HEIGHT - 2, bar.first, 2, ScreenSpec.MENU_TILE)
        ScreenBackground.tile(canvas, ScreenSprites.HEADER_SEPARATOR, right, MenuTabButton.HEIGHT - 2, width - right, 2, ScreenSpec.MENU_TILE)
        if (tab != Tab.LAYERS) return
        drawSeparators(canvas, HEADER, bottom)
        listBar.draw(canvas)
    }

    override val listBar = ListScrollBar(guiRenderer, ::layerArea, ::scrollLayers)
    private fun layerArea() = if (tab != Tab.LAYERS) null else ScrollArea(0, HEADER, width, bottom - HEADER, layers.size * LAYER_ROW + ScreenRelayout.PADDING, barX = rowLeft + rowWidth + BAR_GAP).also { it.amount = layerScroll }

    private fun maxLayerScroll() = ScreenRelayout.maxScroll(layers.size * LAYER_ROW, bottom - HEADER)

    private fun scrollLayers(value: Double) {
        layerScroll = value.coerceIn(0.0, maxLayerScroll().toDouble())
        forceSilentApply()
        refreshHover()
    }

    override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
        if (tab != Tab.LAYERS || position.y < HEADER || position.y >= bottom) return super.onScroll(position, scrollOffset)
        scrollLayers(layerScroll - scrollOffset.y * (LAYER_ROW / 2))
        return true
    }

    override fun relayoutKeep() {
        if (tab == Tab.LAYERS) createLayers()
        super.relayoutKeep()
        if (tab == Tab.LAYERS) {
            val focused = layers.indexOfFirst { it === focusedElement }.takeIf { it >= 0 }
            layerScroll = ScreenRelayout.resize(layerScroll, HEADER, bottom - HEADER, List(layers.size) { LAYER_ROW }, focused)
            forceSilentApply()
        } else {
            list.resize()
        }
    }

    private var built = false

    override fun onOpen() {
        val first = !built
        built = true
        super.onOpen()
        if (first) list.resize()
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (type != KeyChangeTypes.RELEASE && tabKey(key)) return true
        val focusedTab = tabs.find { it === focusedElement }
        if (type != KeyChangeTypes.RELEASE && focusedTab != null && (key == KeyCodes.KEY_LEFT || key == KeyCodes.KEY_RIGHT)) {
            val next = tabs.getOrNull(focusedTab.tab.ordinal + if (key == KeyCodes.KEY_LEFT) -1 else 1) ?: return true
            focus(next)
            selectTab(next.tab, true)
            return true
        }
        return super.onKey(key, type)
    }

    /** Control with a digit selects that tab, Control with Tab the next or, with Shift, the previous one. */
    private fun tabKey(key: KeyCodes): Boolean {
        if (!guiRenderer.isKeyDown(ModifierKeys.shortcut())) return false
        selectTab(MenuTabButton.shortcut(key, tab.ordinal, tabs.size, guiRenderer.isKeyDown(ModifierKeys.SHIFT))?.let { Tab.entries[it] } ?: return false, true)
        return true
    }

    override val focusRows get() = layers.map { listOf(it) }

    /** The current tab's button, its widgets, then the footer. */
    override fun focusOrder(): List<Placed> {
        val widgets = if (tab == Tab.LAYERS) layers else listOf(search, list)
        return placed.filter { it.element === tabs[tab.ordinal] } + widgets.mapNotNull { widget -> placed.find { it.element === widget } } + placed.filter { it.element === done }
    }

    override fun onNavigated(element: Element) {
        (element as? TabButton)?.let { return selectTab(it.tab, true) }
        val index = layers.indexOfFirst { it === element }
        if (index < 0) return
        layerScroll = ScreenRelayout.scrollIntoView(layerScroll, HEADER, bottom, index * LAYER_ROW, LAYER_ROW, maxLayerScroll())
        forceSilentApply()
    }

    override fun narratables(): List<NarratableEntry> {
        val focusedTab = tabs.find { it === focusedElement }
        val hoveredTab = tabs.find { hovered(it) }
        val bar = NarratableEntry(tabs, focusedTab != null, hoveredTab != null) { output ->
            val button = WidgetNarration.narratedRow(output.trigger, hoveredTab, tabs[tab.ordinal])!!
            WidgetNarration.tab(output, tr(button.tab.key).plain, "", null, button.tab.ordinal, tabs.size, null, focusedTab != null)
        }
        val entries = arrayListOf(bar)
        if (layers.isNotEmpty()) entries += widgetRowList(layers, focusRows, layers.indexOfFirst { hovered(it) }.takeIf { it >= 0 }, layerSelector)
        return entries + super.narratables().filter { it.element !is TabButton && it.element !in layers }
    }

    inner class TabButton(val tab: Tab) : MenuTabButton(guiRenderer, { tr(tab.key) }, { tab == this@EnvironmentAttributeOptionsScreen.tab }, { selectTab(tab, true) })

    /** The attributes under a first row that stands for none; the selected row is the choice. */
    inner class AttributeList : Element(guiRenderer), BarScrolled, NarratableWidget {
        private var pointer: Vec2f? = null
        private var focused = false
        private var hovered: Int? = null
        var entries: List<EnvironmentAttribute<*>?> = rows("")
            private set
        var selected: Int? = entries.indexOf(debug.selectedEnvironmentAttribute).takeIf { it >= 0 }
            private set
        var scroll = 0.0
            private set(value) {
                field = value.coerceIn(0.0, max().toDouble())
                hovered = pointer?.let { indexAt(it) }
                cacheUpToDate = false
            }
        override val canFocus get() = true
        override val dropsFocusOnArrowExit get() = true
        override val narratable get() = true
        override val bar = ListScrollBar(guiRenderer, ::area) { scroll = it }

        private val height get() = size.y.toInt()
        private fun area() = ScrollArea(0, 0, size.x.toInt(), height, ROW_HEIGHT * entries.size + ScreenRelayout.PADDING, barX = rowLeft + rowWidth + BAR_GAP).also { it.amount = scroll }
        private fun max() = ScreenRelayout.maxScroll(ROW_HEIGHT * entries.size, height)
        private fun entryTop(index: Int) = ScreenRelayout.FIRST_OFFSET - scroll.toInt() + ROW_HEIGHT * index

        private fun label(index: Int) = entries[index]?.identifier?.let { TextComponent(it.toString()) } ?: tr("debug.environment.none")

        fun text(index: Int): ChatComponent {
            val text = label(index)
            val limit = rowWidth - 2 * TEXT_OFFSET
            return if (TextLayout.width(text, context.font) <= limit) text else TextLayout.ellipsis(text, limit.toFloat(), context.font)
        }

        /** Shows the hits of [query] without a selected row, the choice stays. */
        fun filter(query: String) {
            entries = rows(query)
            selected = null
            scroll = scroll
        }

        fun resize() {
            scroll = ScreenRelayout.resize(scroll, 0, height, List(entries.size) { ROW_HEIGHT }, selected)
        }

        private fun select(index: Int, keyboard: Boolean) {
            selected = index
            debug.selectedEnvironmentAttribute = entries[index]
            guiRenderer.gui.narration.changed(this@EnvironmentAttributeOptionsScreen)
            cacheUpToDate = false
            val top = entryTop(index)
            if (!keyboard && top + 2 >= 0 && top + ROW_HEIGHT - 2 <= height) return
            scroll = ScreenRelayout.scrollIntoView(scroll, 0, height, ROW_HEIGHT * index, ROW_HEIGHT, max())
        }

        override fun narrate(output: NarrationOutput, focused: Boolean) {
            val index = WidgetNarration.narratedRow(output.trigger, hovered?.takeIf { !guiRenderer.widgetInput.inputType.isKeyboard }, selected) ?: return
            WidgetNarration.selectionList(output, RowNarration.select(output, label(index).plain), index, entries.size, focused)
        }

        override fun onFocusChange(focused: Boolean) {
            this.focused = focused
            cacheUpToDate = false
        }

        override fun onFocusNavigation(event: FocusNavigationEvent) = select(selected ?: SelectionList.entered(event, entries.size), true)

        private fun indexAt(position: Vec2f): Int? {
            val x = position.x.toInt()
            val y = position.y.toInt()
            if (x < rowLeft || x >= rowLeft + rowWidth || y < 0 || y >= height) return null
            return entries.indices.firstOrNull { y >= entryTop(it) && y < entryTop(it) + ROW_HEIGHT }
        }

        override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
            if (button != MouseButtons.LEFT || action != MouseActions.PRESS) return true
            if (bar.press(position, button)) return true
            select(indexAt(position) ?: return false, false)
            return true
        }

        override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
            pointer = position
            bar.move(position)
            val index = indexAt(position)
            if (index != hovered) cacheUpToDate = false
            hovered = index
            return true
        }

        override fun onMouseEnter(position: Vec2f, absolute: Vec2f) = onMouseMove(position, absolute)

        override fun onMouseLeave(): Boolean {
            pointer = null
            bar.leave()
            if (hovered != null) cacheUpToDate = false
            hovered = null
            return true
        }

        override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
            scroll -= scrollOffset.y * (ROW_HEIGHT / 2)
            return true
        }

        /** Past either end and on Left or Right the selected row drops, the choice stays, and the screen moves focus on. */
        override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
            if (type == KeyChangeTypes.RELEASE) return false
            val next = when (key) {
                KeyCodes.KEY_UP -> (selected ?: entries.size) - 1
                KeyCodes.KEY_DOWN -> (selected ?: -1) + 1
                KeyCodes.KEY_LEFT, KeyCodes.KEY_RIGHT -> -1
                else -> return false
            }
            if (next in entries.indices) {
                select(next, true)
                return true
            }
            selected = null
            cacheUpToDate = false
            return false
        }

        override fun forceSilentApply() {
            cacheUpToDate = false
        }

        override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
            val clipped = HudCanvas(guiRenderer, offset, consumer.scissor(offset.x, offset.y, offset.x + size.x, offset.y + height), options)
            drawListBackground(clipped, 0, height, scroll)
            val left = rowLeft
            val right = left + rowWidth
            val keyboard = guiRenderer.widgetInput.inputType.isKeyboard
            for (index in entries.indices) {
                val top = entryTop(index)
                if (top + ROW_HEIGHT < 0 || top > height) continue
                val outline = when {
                    index == selected -> if (focused) HudCanvas.WHITE else SelectionList.OUTLINE_GREY
                    index == hovered && !keyboard -> SelectionList.OUTLINE_GREY
                    else -> null
                }
                if (outline != null) {
                    clipped.fill(left, top, right, top + ROW_HEIGHT, outline)
                    clipped.fill(left + 1, top + 1, right - 1, top + ROW_HEIGHT - 1, 0xFF000000.toInt())
                }
                clipped.text(text(index), left + TEXT_OFFSET, top + TEXT_TOP)
            }
            val canvas = HudCanvas(guiRenderer, offset, consumer, options)
            drawSeparators(canvas, 0, height)
            bar.draw(canvas)
        }
    }

    companion object {
        const val HEADER = MenuTabButton.HEIGHT + 3
        const val LIST_TOP = HEADER + 18
        const val ROW_HEIGHT = 15
        const val LAYER_ROW = 25
        private const val SEARCH_HEIGHT = 15
        private const val TEXT_OFFSET = 7
        private const val TEXT_TOP = 4
        private const val BAR_GAP = 8

        fun rowWidth(width: Int) = minOf(width - 20, 310)

        /** The rows of a search for [query], null standing for no attribute. */
        fun rows(query: String): List<EnvironmentAttribute<*>?> =
            listOf(null) + EnvironmentAttributes.ATTRIBUTES.filter { it.identifier.toString().contains(query, ignoreCase = true) }.sortedBy { it.identifier.toString() }
    }
}
