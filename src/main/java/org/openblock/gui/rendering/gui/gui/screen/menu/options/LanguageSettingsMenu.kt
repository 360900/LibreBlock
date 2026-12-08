/*
 * OpenBlock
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

package org.openblock.gui.rendering.gui.gui.screen.menu.options

import de.bixilon.kmath.vec.vec2.f.MVec2f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.openblock.config.key.KeyCodes
import org.openblock.data.language.IntegratedLanguage
import org.openblock.data.language.LanguageUtil
import org.openblock.data.language.LanguageUtil.i18n
import org.openblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.openblock.data.language.LanguageUtil.languages
import org.openblock.gui.rendering.gui.GUIRenderer
import org.openblock.data.text.formatting.color.RGBAColor
import org.openblock.gui.rendering.gui.elements.Element
import org.openblock.gui.rendering.gui.elements.HorizontalAlignments
import org.openblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.openblock.gui.rendering.gui.elements.primitive.ColorElement
import org.openblock.gui.rendering.gui.elements.text.TextElement
import org.openblock.gui.rendering.gui.gui.AbstractLayout
import org.openblock.gui.rendering.gui.gui.GUIBuilder
import org.openblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.openblock.gui.rendering.gui.gui.screen.Screen
import org.openblock.gui.rendering.gui.input.mouse.MouseActions
import org.openblock.gui.rendering.gui.input.mouse.MouseButtons
import org.openblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.openblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.openblock.gui.rendering.system.window.KeyChangeTypes

class LanguageSettingsMenu(guiRenderer: GUIRenderer) : Screen(guiRenderer), AbstractLayout<Element> {
    private val erosProfile = guiRenderer.context.session.profiles.eros.general
    private val currentLanguage: String get() = erosProfile.language

    private val titleElement = TextElement(guiRenderer, "menu.options.language.title".i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 2.0f))
    private val doneButton = ButtonElement(guiRenderer, "menu.options.done".i18n()) { guiRenderer.gui.pop() }.apply { parent = this@LanguageSettingsMenu }

    private val languageButtons: MutableList<LanguageButtonElement> = mutableListOf()
    private var scrollOffset = 0
    private val maxVisibleLanguages = 6

    private var isDraggingScrollbar = false
    private var dragStartY = 0f
    private var dragStartScrollOffset = 0

    override var activeElement: Element? = null
    override var activeDragElement: Element? = null

    init {
        for ((language, name) in guiRenderer.context.session.assets.languages().entries.sortedBy { it.value }) {
            val button = LanguageButtonElement(guiRenderer, language, name, language == currentLanguage) {
                selectLanguage(language)
            }
            button.parent = this
            languageButtons += button
        }
        forceSilentApply()
    }

    private fun selectLanguage(language: String) {
        erosProfile.language = language
        IntegratedLanguage.load(language)
        
        // Update all button states
        for (button in languageButtons) {
            button.isSelected = button.languageCode == language
        }
        
        // Update title and done button text
        titleElement.text = "menu.options.language.title".i18n()
        doneButton.textElement.text = "menu.options.done".i18n()
    }

    private fun calculateElementWidth(): Float {
        return maxOf(size.x * WIDTH_PERCENTAGE, MIN_BUTTON_WIDTH)
    }

    override fun forceSilentApply() {
        titleElement.silentApply() // Ensure title size is calculated first
        val elementWidth = calculateElementWidth()
        
        titleElement.prefMaxSize = Vec2f(elementWidth, -1f)
        doneButton.size = Vec2f(elementWidth, doneButton.size.y)
        
        for (button in languageButtons) {
            button.size = Vec2f(elementWidth, button.size.y)
        }
        
        super.forceSilentApply()
        cacheUpToDate = false
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        super.forceRender(offset, consumer, options)

        val screenSize = size
        val elementWidth = calculateElementWidth()
        val currentOffset = MVec2f(offset)

        val visibleCount = minOf(maxVisibleLanguages, languageButtons.size)
        val listHeight = visibleCount * (BUTTON_HEIGHT + BUTTON_Y_MARGIN) - BUTTON_Y_MARGIN
        val totalHeight = titleElement.size.y + SPACING + 
                         listHeight + BUTTON_Y_MARGIN +
                         SPACING + doneButton.size.y
        
        currentOffset.y += (screenSize.y - totalHeight) / 2
        currentOffset.x += (screenSize.x - elementWidth - SCROLLBAR_WIDTH - SCROLLBAR_MARGIN) / 2

        titleElement.render(currentOffset.unsafe + Vec2f((elementWidth - titleElement.size.x) / 2, 0f), consumer, options)
        currentOffset.y += titleElement.size.y + SPACING

        val listStartY = currentOffset.y

        val startIndex = scrollOffset
        val endIndex = minOf(startIndex + maxVisibleLanguages, languageButtons.size)
        
        for (i in startIndex until endIndex) {
            val button = languageButtons[i]
            button.render(currentOffset.unsafe + Vec2f((elementWidth - button.size.x) / 2, 0f), consumer, options)
            currentOffset.y += BUTTON_HEIGHT + BUTTON_Y_MARGIN
        }

        if (languageButtons.size > maxVisibleLanguages) {
            val scrollbarX = offset.x + (screenSize.x - elementWidth - SCROLLBAR_WIDTH - SCROLLBAR_MARGIN) / 2 + elementWidth + SCROLLBAR_MARGIN
            val trackElement = ColorElement(guiRenderer, Vec2f(SCROLLBAR_WIDTH, listHeight + BUTTON_Y_MARGIN), SCROLLBAR_TRACK_COLOR)
            trackElement.render(Vec2f(scrollbarX, listStartY), consumer, options)
            val maxScroll = languageButtons.size - maxVisibleLanguages
            val thumbHeight = maxOf(SCROLLBAR_MIN_THUMB_HEIGHT, (listHeight + BUTTON_Y_MARGIN) * maxVisibleLanguages / languageButtons.size)
            val thumbTravel = listHeight + BUTTON_Y_MARGIN - thumbHeight
            val thumbY = listStartY + (thumbTravel * scrollOffset / maxScroll)
            
            val thumbElement = ColorElement(guiRenderer, Vec2f(SCROLLBAR_WIDTH, thumbHeight), SCROLLBAR_THUMB_COLOR)
            thumbElement.render(Vec2f(scrollbarX, thumbY), consumer, options)
        }

        currentOffset.y += SPACING - BUTTON_Y_MARGIN

        doneButton.render(currentOffset.unsafe + Vec2f((elementWidth - doneButton.size.x) / 2, 0f), consumer, options)
    }

    override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
        val maxScroll = maxOf(0, languageButtons.size - maxVisibleLanguages)
        this.scrollOffset = (this.scrollOffset - scrollOffset.y.toInt()).coerceIn(0, maxScroll)
        cacheUpToDate = false
        return true
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (button == MouseButtons.LEFT && languageButtons.size > maxVisibleLanguages) {
            val scrollbarHit = getScrollbarHitArea(position)
            if (scrollbarHit != null) {
                if (action == MouseActions.PRESS) {
                    isDraggingScrollbar = true
                    dragStartY = position.y
                    dragStartScrollOffset = scrollOffset
                    return true
                }
            }
        }
        
        if (action == MouseActions.RELEASE && isDraggingScrollbar) {
            isDraggingScrollbar = false
            return true
        }
        
        val (element, delta) = getAt(position) ?: return true
        element.onMouseAction(delta, button, action, count)
        return true
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        val (element, delta) = getAt(position) ?: return true
        element.onMouseEnter(delta, absolute)
        activeElement = element
        return true
    }

    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        if (isDraggingScrollbar) {
            val screenSize = size
            val elementWidth = calculateElementWidth()
            val visibleCount = minOf(maxVisibleLanguages, languageButtons.size)
            val listHeight = visibleCount * (BUTTON_HEIGHT + BUTTON_Y_MARGIN) - BUTTON_Y_MARGIN
            
            val maxScroll = languageButtons.size - maxVisibleLanguages
            val thumbHeight = maxOf(SCROLLBAR_MIN_THUMB_HEIGHT, (listHeight + BUTTON_Y_MARGIN) * maxVisibleLanguages / languageButtons.size)
            val thumbTravel = listHeight + BUTTON_Y_MARGIN - thumbHeight
            
            val deltaY = position.y - dragStartY
            val scrollDelta = (deltaY / thumbTravel * maxScroll).toInt()
            scrollOffset = (dragStartScrollOffset + scrollDelta).coerceIn(0, maxScroll)
            cacheUpToDate = false
            return true
        }
        
        val (element, delta) = getAt(position) ?: run {
            activeElement?.onMouseLeave()
            activeElement = null
            return true
        }
        
        if (element != activeElement) {
            activeElement?.onMouseLeave()
            element.onMouseEnter(delta, absolute)
            activeElement = element
        }
        return true
    }

    override fun onMouseLeave(): Boolean {
        activeElement?.onMouseLeave()
        activeElement = null
        isDraggingScrollbar = false
        return true
    }

    /**
     * Check if position is within the scrollbar thumb area
     * Returns the relative position within the scrollbar if hit, null otherwise
     * Couldn't find a better way for this.
     */
    private fun getScrollbarHitArea(position: Vec2f): Vec2f? {
        if (languageButtons.size <= maxVisibleLanguages) return null
        
        val screenSize = size
        val elementWidth = calculateElementWidth()
        val visibleCount = minOf(maxVisibleLanguages, languageButtons.size)
        val listHeight = visibleCount * (BUTTON_HEIGHT + BUTTON_Y_MARGIN) - BUTTON_Y_MARGIN
        val totalHeight = titleElement.size.y + SPACING + 
                         listHeight + BUTTON_Y_MARGIN +
                         SPACING + doneButton.size.y
        
        val startY = (screenSize.y - totalHeight) / 2
        val startX = (screenSize.x - elementWidth - SCROLLBAR_WIDTH - SCROLLBAR_MARGIN) / 2
        val listStartY = startY + titleElement.size.y + SPACING
        
        val scrollbarX = startX + elementWidth + SCROLLBAR_MARGIN
        val trackHeight = listHeight + BUTTON_Y_MARGIN
        
        if (position.x < scrollbarX || position.x >= scrollbarX + SCROLLBAR_WIDTH) return null
        if (position.y < listStartY || position.y >= listStartY + trackHeight) return null
        val maxScroll = languageButtons.size - maxVisibleLanguages
        val thumbHeight = maxOf(SCROLLBAR_MIN_THUMB_HEIGHT, trackHeight * maxVisibleLanguages / languageButtons.size)
        val thumbTravel = trackHeight - thumbHeight
        val thumbY = listStartY + (thumbTravel * scrollOffset / maxScroll)
        return Vec2f(position.x - scrollbarX, position.y - thumbY)
    }

    override fun getAt(position: Vec2f): Pair<Element, Vec2f>? {
        val screenSize = size
        val elementWidth = calculateElementWidth()
        
        val visibleCount = minOf(maxVisibleLanguages, languageButtons.size)
        val listHeight = visibleCount * (BUTTON_HEIGHT + BUTTON_Y_MARGIN) - BUTTON_Y_MARGIN
        val totalHeight = titleElement.size.y + SPACING + 
                         listHeight + BUTTON_Y_MARGIN +
                         SPACING + doneButton.size.y
        
        val startY = (screenSize.y - totalHeight) / 2
        val startX = (screenSize.x - elementWidth - SCROLLBAR_WIDTH - SCROLLBAR_MARGIN) / 2
        
        if (position.x < startX || position.x >= startX + elementWidth) {
            return null
        }
        
        var currentY = startY + titleElement.size.y + SPACING
        
        val startIndex = scrollOffset
        val endIndex = minOf(startIndex + maxVisibleLanguages, languageButtons.size)
        
        for (i in startIndex until endIndex) {
            if (position.y >= currentY && position.y < currentY + BUTTON_HEIGHT) {
                val button = languageButtons[i]
                val delta = Vec2f(position.x - startX - (elementWidth - button.size.x) / 2, position.y - currentY)
                if (delta.x >= 0 && delta.x < button.size.x) {
                    return Pair(button, delta)
                }
            }
            currentY += BUTTON_HEIGHT + BUTTON_Y_MARGIN
        }
        
        currentY += SPACING - BUTTON_Y_MARGIN
        
        if (position.y >= currentY && position.y < currentY + doneButton.size.y) {
            val delta = Vec2f(position.x - startX - (elementWidth - doneButton.size.x) / 2, position.y - currentY)
            if (delta.x >= 0 && delta.x < doneButton.size.x) {
                return Pair(doneButton, delta)
            }
        }
        
        return null
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (type != KeyChangeTypes.RELEASE) {
            when (key) {
                KeyCodes.KEY_UP -> {
                    if (scrollOffset > 0) {
                        scrollOffset--
                        cacheUpToDate = false
                    }
                    return true
                }
                KeyCodes.KEY_DOWN -> {
                    val maxScroll = maxOf(0, languageButtons.size - maxVisibleLanguages)
                    if (scrollOffset < maxScroll) {
                        scrollOffset++
                        cacheUpToDate = false
                    }
                    return true
                }
                else -> {}
            }
        }
        activeElement?.onKey(key, type)
        return true
    }

    override fun onChildChange(child: Element) {
        cacheUpToDate = false
    }

    override fun tick() {
        super.tick()
        titleElement.tick()
        doneButton.tick()
        for (button in languageButtons) {
            button.tick()
        }
    }

    private class LanguageButtonElement(
        guiRenderer: GUIRenderer,
        val languageCode: String,
        val displayName: String,
        isSelected: Boolean,
        onSubmit: () -> Unit,
    ) : ButtonElement(guiRenderer, displayName, false, onSubmit) {
        
        var isSelected: Boolean = isSelected
            set(value) {
                if (field != value) {
                    field = value
                    updateText()
                }
            }
        
        init {
            updateText()
        }
        
        private fun updateText() {
            textElement.text = if (isSelected) {
                "» $displayName «"
            } else {
                displayName
            }
        }
        
        override var size: Vec2f
            get() = Vec2f(super.size.x, BUTTON_HEIGHT)
            set(value) { super.size = value }

    }

    companion object : GUIBuilder<LayoutedGUIElement<LanguageSettingsMenu>> {
        private const val WIDTH_PERCENTAGE = 0.25f  // 25% of window width
        private const val MIN_BUTTON_WIDTH = 150.0f
        private const val BUTTON_Y_MARGIN = 5.0f
        private const val BUTTON_HEIGHT = 20.0f
        private const val SPACING = 10.0f
        
        private const val SCROLLBAR_WIDTH = 6.0f
        private const val SCROLLBAR_MARGIN = 4.0f
        private const val SCROLLBAR_MIN_THUMB_HEIGHT = 20.0f
        private val SCROLLBAR_TRACK_COLOR = RGBAColor(40, 40, 40, 180)
        private val SCROLLBAR_THUMB_COLOR = RGBAColor(120, 120, 120, 220)

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<LanguageSettingsMenu> {
            return LayoutedGUIElement(LanguageSettingsMenu(guiRenderer))
        }
    }
}
