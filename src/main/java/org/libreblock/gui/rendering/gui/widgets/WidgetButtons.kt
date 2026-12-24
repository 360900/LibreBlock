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

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation

data class WidgetSprites(val enabled: ResourceLocation, val disabled: ResourceLocation, val enabledHighlighted: ResourceLocation, val disabledHighlighted: ResourceLocation) {

    operator fun get(active: Boolean, highlighted: Boolean) = when {
        active && highlighted -> enabledHighlighted
        active -> enabled
        highlighted -> disabledHighlighted
        else -> disabled
    }

    companion object {
        fun of(normal: ResourceLocation, highlighted: ResourceLocation) = WidgetSprites(normal, normal, highlighted, highlighted)
        fun of(enabled: ResourceLocation, disabled: ResourceLocation, enabledHighlighted: ResourceLocation) = WidgetSprites(enabled, disabled, enabledHighlighted, disabled)
    }
}

object ButtonWidgets {
    const val WIDTH = 150
    const val SMALL_WIDTH = 120
    const val BIG_WIDTH = 200
    const val HEIGHT = 20
    const val SPACING = 8

    val BUTTON = WidgetSprites(minecraft("widget/button"), minecraft("widget/button_disabled"), minecraft("widget/button_highlighted"), minecraft("widget/button_disabled"))
    val REALMS = WidgetSprites(minecraft("widget/realms_button"), minecraft("widget/realms_button_disabled"), minecraft("widget/realms_button_highlighted"), minecraft("widget/realms_button_disabled"))
    val LOADING = minecraft("widget/loading")
    val FRIENDS = minecraft("friends/friends")

    fun background(enabled: Boolean, highlighted: Boolean) = BUTTON[enabled, highlighted]

    fun lock(locked: Boolean, enabled: Boolean, highlighted: Boolean): ResourceLocation {
        val base = if (locked) "widget/locked_button" else "widget/unlocked_button"
        return minecraft(base + when {
            !enabled -> "_disabled"
            highlighted -> "_highlighted"
            else -> ""
        })
    }

    fun loadingIcon(x: Int, y: Int, width: Int, height: Int) = Pair(x + (width - 5) / 2, y + (height - 2) / 2)

    fun iconOnly(x: Int, y: Int, width: Int, height: Int, iconWidth: Int, iconHeight: Int) =
        Pair(x + width / 2 - iconWidth / 2, y + height / 2 - iconHeight / 2)

    /** Label box (left, right) and icon position of a text-with-icon button */
    fun textWithIcon(x: Int, y: Int, width: Int, height: Int, iconWidth: Int, iconHeight: Int, textWidth: Int, offsetIcon: Boolean): Triple<Int, Int, Pair<Int, Int>> {
        val left = x + 2
        val right = x + width - iconWidth - 4
        val iconY = y + height / 2 - iconHeight / 2
        val iconX = if (!offsetIcon && textWidth < right - left + 2) x + width / 2 + textWidth / 2 + 4 else x + width - iconWidth - 2
        return Triple(left, right, Pair(iconX, iconY))
    }

    fun friendsBadge(active: Boolean, requests: Int): ResourceLocation? = when {
        !active || requests <= 0 -> null
        requests >= 6 -> minecraft("notification/more")
        else -> minecraft("notification/$requests")
    }

    fun friendsBadgePosition(x: Int, y: Int, width: Int) = Pair(x + width - 5, y - 3)
}

class CheckboxLayout(label: String, glyphs: GlyphWidths, maxWidth: Int? = null, tooltip: Any? = null) {
    val width: Int
    val height: Int
    val lines: List<String>
    val tooltip: Any?

    init {
        val natural = width(glyphs.width(label))
        width = minOf(natural, maxWidth ?: natural)
        val wrapped = TextWrap.wrap(label, width, glyphs).map { label.substring(it.begin, it.end) }
        lines = if (wrapped.size > MAX_LINES) listOf(wrapped[0], glyphs.ellipsize(wrapped[1], glyphs.width(wrapped[1]))) else wrapped
        height = height(lines.size)
        this.tooltip = if (wrapped.size > MAX_LINES) tooltip else null
    }

    fun labelPosition(x: Int, y: Int) = Pair(x + BOX + GAP, y + labelTop(lines.size))

    companion object {
        const val BOX = 17
        const val GAP = 4
        const val MAX_LINES = 2

        /** Natural width for a label [labelWidth] wide. */
        fun width(labelWidth: Int) = BOX + GAP + labelWidth

        fun height(lines: Int) = maxOf(BOX, GlyphWidths.LINE_HEIGHT * lines)

        /** Label top below the checkbox top: 8 less half the label height, truncated. */
        fun labelTop(lines: Int) = 8 - GlyphWidths.LINE_HEIGHT * lines / 2

        fun sprite(checked: Boolean, highlighted: Boolean) =
            minecraft((if (checked) "widget/checkbox_selected" else "widget/checkbox") + if (highlighted) "_highlighted" else "")
    }
}

open class SliderModel(
    var x: Int,
    var width: Int,
    value: Double,
    private val playClick: () -> Unit = {},
) {
    var value: Double = value.coerceIn(0.0, 1.0)
        private set
    var dragging = false
        private set
    var adjustMode = false
        private set
    var focused = false
        private set
    var enabled = true

    val track get() = width - HANDLE
    val handleX get() = x + (value * track).toInt()

    fun valueAt(mouseX: Double) = ((mouseX - (x + HANDLE / 2)) / track).coerceIn(0.0, 1.0)

    fun press(mouseX: Double) {
        if (enabled) dragging = true
        setValue(valueAt(mouseX))
    }

    fun drag(mouseX: Double) = setValue(valueAt(mouseX))

    /** Ends the drag whose release was missed. */
    fun drop() {
        dragging = false
    }

    open fun release() {
        dragging = false
        playClick()
    }

    fun setValue(value: Double) {
        val clamped = value.coerceIn(0.0, 1.0)
        if (clamped != this.value) {
            this.value = clamped
            applyValue()
        }
        updateMessage()
    }

    protected open fun applyValue() = Unit
    protected open fun updateMessage() = Unit

    fun setFocused(focused: Boolean, inputType: InputType) {
        if (focused) {
            if (inputType == InputType.MOUSE || inputType == InputType.KEYBOARD_TAB) adjustMode = true
        } else {
            adjustMode = false
        }
        this.focused = focused
    }

    protected open fun step(forward: Boolean) = setValue(value + (if (forward) 1.0 else -1.0) / track)

    fun onKey(physical: Int): Boolean {
        if (WidgetKeys.isSelection(physical)) {
            adjustMode = !adjustMode
            return true
        }
        if (!adjustMode) return false
        when (physical) {
            WidgetKeys.SC_LEFT -> step(false)
            WidgetKeys.SC_RIGHT -> step(true)
            else -> return false
        }
        return true
    }

    fun trackSprite(active: Boolean, inputType: InputType) =
        if (active && focused && !adjustMode && inputType.isKeyboard) TRACK_HIGHLIGHTED else TRACK

    fun handleSprite(active: Boolean, hovered: Boolean, inputType: InputType) =
        if (active && (hovered || (adjustMode && inputType.isKeyboard))) HANDLE_HIGHLIGHTED_SPRITE else HANDLE_SPRITE

    companion object {
        const val HANDLE = 8
        val TRACK = minecraft("widget/slider")
        val TRACK_HIGHLIGHTED = minecraft("widget/slider_highlighted")
        val HANDLE_SPRITE = minecraft("widget/slider_handle")
        val HANDLE_HIGHLIGHTED_SPRITE = minecraft("widget/slider_handle_highlighted")
    }
}

class OptionSliderModel(
    x: Int,
    width: Int,
    value: Double,
    playClick: () -> Unit = {},
    private val applyImmediately: Boolean,
    private val clock: () -> Long,
    private val discreteStep: (value: Double, forward: Boolean) -> Double? = { _, _ -> null },
    private val write: (Double) -> Unit,
    private val stored: () -> Double,
) : SliderModel(x, width, value, playClick) {
    var pendingWrite: Long? = null
        private set

    override fun applyValue() {
        if (applyImmediately) return write(value)
        pendingWrite = clock() + DELAY_MS
    }

    override fun step(forward: Boolean) {
        discreteStep(value, forward)?.let { return setValue(it) }
        super.step(forward)
    }

    override fun release() {
        super.release()
        if (applyImmediately) setValue(stored())
    }

    fun frame() {
        val time = pendingWrite ?: return
        if (clock() < time) return
        pendingWrite = null
        write(value)
        setValue(stored())
    }

    companion object {
        const val DELAY_MS = 600L
    }
}

class CycleModel<T>(
    private val values: List<T>,
    initial: T,
    private val alternate: List<T>? = null,
    private val playClick: () -> Unit = {},
    private val onChange: (T) -> Unit = {},
) {
    var index = values.indexOf(initial)
        private set
    var value: T = initial
        private set

    fun press(shift: Boolean, alt: Boolean) {
        playClick()
        cycle(if (shift) -1 else 1, alt)
    }

    fun wheel(vertical: Double, alt: Boolean = false): Boolean {
        if (vertical > 0) cycle(-1, alt) else if (vertical < 0) cycle(1, alt)
        return true
    }

    /** The value a forward press would select, from the list in force for [alt]. */
    fun next(alt: Boolean): T {
        val list = list(alt)
        return list[Math.floorMod(index + 1, list.size)]
    }

    /** Takes [value] from outside, at its position in the default list or −1 when absent, as on creation; reports no change. */
    fun select(value: T) {
        if (value == this.value) return
        index = values.indexOf(value)
        this.value = value
    }

    private fun list(alt: Boolean) = if (alt && alternate != null) alternate else values

    private fun cycle(delta: Int, alt: Boolean) {
        val list = list(alt)
        index = Math.floorMod(index + delta, list.size)
        value = list[index]
        onChange(value)
    }

    enum class LabelMode { NAME_AND_VALUE, VALUE, HIDDEN }

    companion object {
        const val GENERIC_VALUE = "options.generic_value"
    }
}
