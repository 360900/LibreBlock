/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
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
import org.libreblock.client.resourcepack.PackService
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.LanguageUtil.languages
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.narrator.NarratableWidget
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.RowNarration
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.BarScrolled
import org.libreblock.gui.rendering.gui.gui.screen.spec.ListScrollBar
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenBackground
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenRelayout
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSprites
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.ClippedGuiVertexConsumer.Companion.scissor
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.FocusNavigationEvent
import org.libreblock.gui.rendering.gui.widgets.ScrollArea
import org.libreblock.gui.rendering.gui.widgets.SelectionList
import org.libreblock.gui.rendering.system.window.KeyChangeTypes

/**
 * The language screen (spec ui/screens statement 50): search box, a list of the languages of every pack and a footer with Font Settings and Done.
 * Keep class; the search box takes initial focus and the list opens centred on the current language (spec ui/gaps A4, A7).
 */
class LanguageSettingsMenu(guiRenderer: GUIRenderer) : SpecScreen(guiRenderer) {
    private val profile = guiRenderer.context.environment.profiles.eros.general
    private val languages = guiRenderer.context.environment.assets.languages().entries.sortedBy { it.key }.map { (code, info) -> Language(code, info.name, info.region) }
    val search = add(relabelledHint(TextBoxElement(guiRenderer, hint = searchHint(), onChangeCallback = { filter() }), ::searchHint).apply { size = Vec2f(SEARCH_WIDTH, SEARCH_HEIGHT) })
    val list = add(LanguageList())
    private val font = relabelled(button(fontLabel()) { guiRenderer.gui.push(FontSettingsMenu(guiRenderer)) }, ::fontLabel)
    private val done = trButton("gui.done") {
        choose()
        guiRenderer.gui.pop()
    }
    private var built = false
    override val keepsState get() = true
    override val narrationTitle get() = tr("options.language.title").plain

    private fun fontLabel() = tr("options.font")
    private fun searchHint() = TextComponent(tr("gui.language.search").message, color = ChatColors.GRAY).italic()

    class Language(val code: String, val name: String, val region: String) {
        val text = "$name ($region)"
        fun matches(query: String) = name.contains(query, ignoreCase = true) || region.contains(query, ignoreCase = true)
    }

    init {
        list.chosen = languages.find { it.code.equals(profile.language, ignoreCase = true) }
        list.entries = languages
        list.scroll = list.chosen?.let { ScreenRelayout.languageCentre(height, languages.indexOf(it), languages.size) } ?: 0.0
    }

    private fun filter() {
        val query = search.value
        list.entries = languages.filter { it.matches(query) }
        list.scroll = list.scroll
        cacheUpToDate = false
    }

    private fun choose(language: Language? = list.chosen) {
        val code = language?.code ?: return
        val changed = profile.language != code
        profile.language = code
        IntegratedLanguage.load(code)
        cacheUpToDate = false
        if (!changed) return
        GameOptionsManager.save()
        PackService.reload()
    }

    override fun layout(width: Int, height: Int) {
        val stack = ScreenSpec.FONT_HEIGHT + STACK_SPACING + SEARCH_HEIGHT
        val headerTop = (ScreenRelayout.LANGUAGE_HEADER - stack) / 2
        move(search, ScreenSpec.frameX(width, SEARCH_WIDTH), headerTop + ScreenSpec.FONT_HEIGHT + STACK_SPACING)
        list.size = Vec2f(width, ScreenRelayout.languageListHeight(height))
        move(list, 0, ScreenRelayout.LANGUAGE_HEADER)
        val buttons = footerTop(height) + ScreenSpec.FONT_HEIGHT + STACK_SPACING
        val left = ScreenSpec.frameX(width, 2 * ScreenSpec.BUTTON_WIDTH + BUTTON_GAP)
        move(font, left, buttons)
        move(done, left + ScreenSpec.BUTTON_WIDTH + BUTTON_GAP, buttons)
    }

    private fun footerTop(height: Int) = height - ScreenRelayout.LANGUAGE_FOOTER + (ScreenRelayout.LANGUAGE_FOOTER - ScreenSpec.FONT_HEIGHT - STACK_SPACING - ScreenSpec.BUTTON_HEIGHT) / 2

    override fun drawForeground(canvas: HudCanvas) {
        val title = tr("options.language.title")
        val stack = ScreenSpec.FONT_HEIGHT + STACK_SPACING + SEARCH_HEIGHT
        canvas.text(title, ScreenSpec.stackX(width, SEARCH_WIDTH, canvas.width(title)), (ScreenRelayout.LANGUAGE_HEADER - stack) / 2)
        val warning = tr("options.languageAccuracyWarning")
        canvas.text(warning, ScreenSpec.centeredLeft(width / 2, canvas.width(warning)), footerTop(height), WARNING_COLOR)
    }

    /** First open: the list resize step with the first layout's size, then the search box takes focus in either input mode (spec ui/gaps A7). */
    override fun onOpen() {
        val first = !built
        built = true
        super.onOpen()
        if (!first) return
        list.resize()
        focus(search, editing = true)
    }

    override fun relayoutKeep() {
        super.relayoutKeep()
        list.resize()
    }

    /** Leaving the screen, also for Font Settings, saves the options file (ui/options-video, Persistence 4; spec ui/gaps A1). */
    override fun onHide() {
        super.onHide()
        GameOptionsManager.save()
    }

    override fun onClose() {
        super.onClose()
        GameOptionsManager.save()
    }

    /** The language list: rows 270 wide and 18 high, the selected entry being the chosen language (spec ui/gaps A5, ui/widgets statements 73 to 76). */
    inner class LanguageList : Element(guiRenderer), BarScrolled, NarratableWidget {
        private var pointer: Vec2f? = null
        var entries: List<Language> = emptyList()
            set(value) {
                field = value
                cacheUpToDate = false
            }
        var chosen: Language? = null
            set(value) {
                field = value
                cacheUpToDate = false
            }
        var scroll = 0.0
            set(value) {
                field = value.coerceIn(0.0, max().toDouble())
                hovered = pointer?.let { indexAt(it) }
                cacheUpToDate = false
            }
        private var focused = false
        private var hovered: Int? = null
        override val canFocus get() = entries.isNotEmpty()
        override val dropsFocusOnArrowExit get() = true
        override val narratable get() = true
        override val bar = ListScrollBar(guiRenderer, ::area) { scroll = it }
        private fun area() = ScrollArea(0, 0, size.x.toInt(), height, ScreenRelayout.LANGUAGE_ROW * entries.size + ScreenRelayout.PADDING, barX = rowLeft + ROW_WIDTH + 8).also { it.amount = scroll }

        private val height get() = size.y.toInt()
        private val rowLeft get() = size.x.toInt() / 2 - ROW_WIDTH / 2
        private fun max() = ScreenRelayout.maxScroll(ScreenRelayout.LANGUAGE_ROW * entries.size, height)
        private fun entryTop(index: Int) = ScreenRelayout.FIRST_OFFSET - scroll.toInt() + ScreenRelayout.LANGUAGE_ROW * index
        private val selected get() = chosen?.let { entries.indexOf(it) }?.takeIf { it >= 0 }

        /** A selection list: the hovered row unless the trigger is keyboard, else the chosen one (ui/narration 21, 42). */
        override fun narrate(output: NarrationOutput, focused: Boolean) {
            val index = WidgetNarration.narratedRow(output.trigger, hovered?.takeIf { !guiRenderer.widgetInput.inputType.isKeyboard }, selected) ?: return
            WidgetNarration.selectionList(output, RowNarration.select(output, entries[index].text), index, entries.size, focused)
        }

        /** The list resize step (spec ui/gaps A5). */
        fun resize() {
            scroll = ScreenRelayout.resize(scroll, 0, height, List(entries.size) { ScreenRelayout.LANGUAGE_ROW }, selected)
        }

        private fun select(index: Int, keyboard: Boolean) {
            chosen = entries[index]
            val top = entryTop(index)
            if (!keyboard && top + 2 >= 0 && top + ScreenRelayout.LANGUAGE_ROW - 2 <= height) return
            scroll = ScreenRelayout.scrollIntoView(scroll, 0, height, ScreenRelayout.LANGUAGE_ROW * index, ScreenRelayout.LANGUAGE_ROW, max())
        }

        override fun onFocusChange(focused: Boolean) {
            this.focused = focused
            cacheUpToDate = false
        }

        /** Entering with no selection picks the first row, or the last when moving up or back; a kept selection scrolls into view. */
        override fun onFocusNavigation(event: FocusNavigationEvent) {
            if (entries.isNotEmpty()) select(selected ?: SelectionList.entered(event, entries.size), true)
        }

        private fun indexAt(position: Vec2f): Int? {
            val x = position.x.toInt()
            val y = position.y.toInt()
            if (x < rowLeft || x >= rowLeft + ROW_WIDTH || y < 0 || y >= height) return null
            return entries.indices.firstOrNull { y >= entryTop(it) && y < entryTop(it) + ScreenRelayout.LANGUAGE_ROW }
        }

        override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
            if (button != MouseButtons.LEFT || action != MouseActions.PRESS) return true
            if (bar.press(position, button)) return true
            val index = indexAt(position) ?: return false
            select(index, false)
            if (count >= 2) choose(entries[index])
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
            scroll -= scrollOffset.y * (ScreenRelayout.LANGUAGE_ROW / 2)
            return true
        }

        /** Up and Down select the neighbouring row; past either end and on Left or Right the selection drops and the screen moves focus on. */
        override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
            if (type == KeyChangeTypes.RELEASE || entries.isEmpty()) return false
            val next = when (key) {
                KeyCodes.KEY_ENTER, KeyCodes.KEY_KP_ENTER, KeyCodes.KEY_SPACE -> {
                    choose()
                    return true
                }
                KeyCodes.KEY_UP -> (selected ?: entries.size) - 1
                KeyCodes.KEY_DOWN -> (selected ?: -1) + 1
                KeyCodes.KEY_LEFT, KeyCodes.KEY_RIGHT -> -1
                else -> return false
            }
            if (next in entries.indices) {
                select(next, true)
                return true
            }
            chosen = null
            return false
        }

        override fun forceSilentApply() {
            cacheUpToDate = false
        }

        override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
            val width = size.x.toInt()
            val inWorld = context.session != null
            val clipped = HudCanvas(guiRenderer, offset, consumer.scissor(offset.x, offset.y, offset.x + width, offset.y + height), options)
            ScreenBackground.tile(clipped, if (inWorld) LIST_IN_WORLD else LIST, 0, 0, width, height, ScreenSpec.MENU_TILE, 0, -(scroll.toInt() % ScreenSpec.MENU_TILE))
            val keyboard = guiRenderer.widgetInput.inputType.isKeyboard
            for ((index, language) in entries.withIndex()) {
                val top = entryTop(index)
                if (top + ScreenRelayout.LANGUAGE_ROW < 0 || top > height) continue
                val outline = when {
                    language === chosen -> if (focused) HudCanvas.WHITE else SelectionList.OUTLINE_GREY
                    index == hovered && !keyboard -> SelectionList.OUTLINE_GREY
                    else -> null
                }
                if (outline != null) {
                    clipped.fill(rowLeft, top, rowLeft + ROW_WIDTH, top + ScreenRelayout.LANGUAGE_ROW, outline)
                    clipped.fill(rowLeft + 1, top + 1, rowLeft + ROW_WIDTH - 1, top + ScreenRelayout.LANGUAGE_ROW - 1, 0xFF000000.toInt())
                }
                val text = TextComponent(language.text)
                clipped.text(text, width / 2 - clipped.width(text) / 2, top + (ScreenRelayout.LANGUAGE_ROW - ScreenSpec.FONT_HEIGHT) / 2 + 1)
            }
            val canvas = HudCanvas(guiRenderer, offset, consumer, options)
            ScreenBackground.tile(canvas, if (inWorld) HEADER_IN_WORLD else ScreenSprites.HEADER_SEPARATOR, 0, -2, width, 2, ScreenSpec.MENU_TILE)
            ScreenBackground.tile(canvas, if (inWorld) FOOTER_IN_WORLD else ScreenSprites.FOOTER_SEPARATOR, 0, height, width, 2, ScreenSpec.MENU_TILE)
            bar.draw(canvas)
        }
    }

    companion object {
        const val ROW_WIDTH = 270
        private const val SEARCH_WIDTH = 200
        private const val SEARCH_HEIGHT = 15
        private const val STACK_SPACING = 4
        private const val BUTTON_GAP = 8
        private const val WARNING_COLOR = 0xFFBABABA.toInt()
        const val LIST = "textures/gui/menu_list_background"
        const val LIST_IN_WORLD = "textures/gui/inworld_menu_list_background"
        const val HEADER_IN_WORLD = "textures/gui/inworld_header_separator"
        const val FOOTER_IN_WORLD = "textures/gui/inworld_footer_separator"
    }
}
