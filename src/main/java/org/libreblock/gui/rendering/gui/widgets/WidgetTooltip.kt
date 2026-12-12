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

package org.libreblock.gui.rendering.gui.widgets

import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.identified.Namespaces.minecraft
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class TooltipComponent(val width: Int, val height: Int)

class TooltipLayout(textWidths: List<Int>, titleCount: Int = 0, image: TooltipComponent? = null) {
    val components: List<TooltipComponent>
    val offsets: List<Int>
    val width: Int
    val height: Int
    val empty = textWidths.isEmpty() && image == null

    init {
        val list = textWidths.map { TooltipComponent(it, LINE_HEIGHT) }.toMutableList()
        if (image != null) list.add(if (list.isEmpty()) 0 else titleCount.coerceIn(1, list.size), image)
        components = list
        val extra = titleCount > 0 && titleCount < list.size
        var y = 0
        offsets = list.mapIndexed { index, component ->
            val offset = y + if (extra && index >= titleCount) EXTRA_SPACE else 0
            y += component.height
            offset
        }
        width = list.maxOfOrNull { it.width } ?: 0
        height = list.sumOf { it.height } - if (extra) 0 else EXTRA_SPACE
    }

    companion object {
        const val LINE_HEIGHT = 10
        const val EXTRA_SPACE = 2
        const val WRAP = 170
        const val MOUSE_OFFSET = 12
        const val FRAME_MARGIN = 12
        val BACKGROUND = minecraft("tooltip/background")
        val FRAME = minecraft("tooltip/frame")

        fun hoverWrap(guiWidth: Int) = max(guiWidth / 2, 200)

        fun sprites(style: ResourceLocation?): Pair<ResourceLocation, ResourceLocation> {
            if (style == null) return Pair(BACKGROUND, FRAME)
            return Pair(ResourceLocation(style.namespace, "tooltip/${style.path}_background"), ResourceLocation(style.namespace, "tooltip/${style.path}_frame"))
        }

        fun frame(x: Int, y: Int, width: Int, height: Int) = Rect(x - FRAME_MARGIN, y - FRAME_MARGIN, width + 2 * FRAME_MARGIN, height + 2 * FRAME_MARGIN)
    }
}

object TooltipPlacement {

    fun besideCursor(mouseX: Int, mouseY: Int, width: Int, height: Int, screenWidth: Int, screenHeight: Int): Pair<Int, Int> {
        var x = mouseX + 12
        var y = mouseY - 12
        if (x + width > screenWidth) x = max(mouseX - 12 - width, 4)
        if (y + height + 3 > screenHeight) y = screenHeight - height - 3
        return Pair(x, y)
    }

    fun menuOffset(a: Int, b: Int, widgetHeight: Int): Int {
        val t = min(abs(a - b), widgetHeight).toFloat() / widgetHeight
        return Math.round((widgetHeight - 3).toFloat() + t * (5.0f - (widgetHeight - 3).toFloat()))
    }

    fun menu(mouseX: Int, mouseY: Int, width: Int, height: Int, screenWidth: Int, screenHeight: Int, widget: Rect): Pair<Int, Int> {
        var x = mouseX + 12
        if (x + width > screenWidth - 5) x = max(mouseX - 12 - width, 9)
        val y0 = mouseY + 3
        val padded = height + 6
        val y = if (widget.bottom + widget.height + padded <= screenHeight - 5) y0 + menuOffset(y0, widget.top, widget.height) else y0 - padded - menuOffset(y0, widget.bottom, widget.height)
        return Pair(x, y)
    }

    /** Hover placement: menu placement for a widget's plain tooltip, beside the cursor without a [widget]. */
    fun hover(mouseX: Int, mouseY: Int, width: Int, height: Int, screenWidth: Int, screenHeight: Int, widget: Rect?): Pair<Int, Int> {
        if (widget == null) return besideCursor(mouseX, mouseY, width, height, screenWidth, screenHeight)
        return menu(mouseX, mouseY, width, height, screenWidth, screenHeight, widget)
    }

    /** Below or above a [widget] focused in a [keyboard] input mode, else the hover placement at the mouse. */
    fun place(mouseX: Int, mouseY: Int, width: Int, height: Int, screenWidth: Int, screenHeight: Int, widget: Rect?, keyboard: Boolean): Pair<Int, Int> {
        if (keyboard && widget != null) return keyboard(width, height, screenWidth, screenHeight, widget)
        return hover(mouseX, mouseY, width, height, screenWidth, screenHeight, widget)
    }

    fun keyboard(width: Int, height: Int, screenWidth: Int, screenHeight: Int, widget: Rect): Pair<Int, Int> {
        var x = widget.left + 3
        var y = widget.bottom + 4
        if (y + height + 3 > screenHeight) y = widget.top - height - 4
        if (x + width > screenWidth) x = max(widget.right - width - 3, 4)
        return Pair(x, y)
    }
}

class TooltipState(var clock: () -> Long = System::currentTimeMillis, val delay: Long = 0) {
    private var since: Long? = null

    /** Whether the tooltip is offered this frame */
    fun update(hovered: Boolean, focused: Boolean, inputType: InputType): Boolean {
        if (!(hovered || (focused && inputType.isKeyboard))) {
            since = null
            return false
        }
        val since = since ?: clock().also { since = it }
        return clock() - since >= delay
    }

    fun reset() {
        since = null
    }
}

class TooltipFrame<T> {
    var offered: T? = null
        private set
    private var fromFocused = false

    fun offer(tooltip: T, focused: Boolean) {
        if (offered != null && (!focused || fromFocused)) return
        offered = tooltip
        fromFocused = focused
    }

    fun offerHoverText(tooltip: T) {
        if (offered == null) offered = tooltip
    }

    fun clear() {
        offered = null
        fromFocused = false
    }
}

object TextWidgets {
    const val LOADING_DOTS_HEIGHT = 28
    const val LOADING_DOTS_COLOR = 0xFF808080.toInt()
    val LOADING_FRAMES = arrayOf("O o o", "o O o", "o o O", "o O o")

    fun stringTop(y: Int, height: Int) = y + (height - GlyphWidths.LINE_HEIGHT) / 2

    fun clamped(text: String, width: Int, glyphs: GlyphWidths) = if (glyphs.width(text) <= width) text else glyphs.ellipsize(text, width)

    fun stringWidth(textWidth: Int, maxWidth: Int?) = maxWidth?.let { min(it, textWidth) } ?: textWidth

    fun multiLine(text: String, glyphs: GlyphWidths, maxWidth: Int = Int.MAX_VALUE, maxRows: Int? = null): List<String> {
        val lines = TextWrap.wrap(text, maxWidth, glyphs).map { text.substring(it.begin, it.end) }
        if (maxRows == null || lines.size <= maxRows) return lines
        val last = lines[maxRows - 1]
        return lines.subList(0, maxRows - 1) + glyphs.ellipsize(last, glyphs.width(last))
    }

    fun loadingFrame(timeMs: Long) = LOADING_FRAMES[((timeMs / 300) % 4).toInt()]

    fun focusableSize(lines: List<Int>, padding: Int = 4, fixedWidth: Int? = null) =
        Pair(fixedWidth ?: ((lines.maxOrNull() ?: 0) + 2 * padding), GlyphWidths.LINE_HEIGHT * lines.size + 2 * padding)

    fun focusableBorder(focused: Boolean, alwaysBorder: Boolean = true) = when {
        !focused && !alwaysBorder -> null
        alwaysBorder && !focused -> 0xA0A0A0
        else -> 0xFFFFFF
    }
}

object PopupLayout {
    const val WIDTH = 250
    const val MARGIN = 18
    const val SPACING = 12
    const val BUTTON_SPACING = 6
    const val MAX_BUTTON = 150
    val BACKGROUND = minecraft("popup/background")

    fun contentWidth(width: Int = WIDTH) = width - 2 * MARGIN

    fun buttonWidth(count: Int, contentWidth: Int = contentWidth()) = min((contentWidth - BUTTON_SPACING * (count - 1)) / count, MAX_BUTTON)
}
