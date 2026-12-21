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

package org.libreblock.gui.rendering.gui.gui.screen.spec

import org.libreblock.config.profile.profiles.gui.chat.NarratorModes
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec.Point
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.floor

/** Option labels, slider mapping and options screen layouts. */
object OptionsSpec {
    const val HEADER = 61
    const val ROW_WIDTH = 310
    const val ROW_HEIGHT = 25
    const val WHEEL_STEP = 12
    const val SLIDER_DELAY_MS = 600L
    const val KEY_ROW_WIDTH = 340
    const val KEY_ROW_HEIGHT = 20
    const val KEY_BUTTON = 75
    const val RESET_BUTTON = 50
    private const val SLIDER_CAP = 0.99999f

    /** The translations option labels are built from (the keys are looked up), the en_us texts by default */
    fun interface Labels {
        fun tr(key: String, vararg data: Any): String

        companion object {
            private val ENGLISH = mapOf(
                "options.generic_value" to "%s: %s", "options.percent_value" to "%s: %s%%", "options.pixel_value" to "%s: %spx", "options.on" to "On", "options.off" to "Off",
                "options.gamma" to "Brightness", "options.gamma.min" to "Moody", "options.gamma.default" to "Default", "options.gamma.max" to "Bright",
                "options.chunkFade.none" to "Off", "options.chunkFade.seconds" to "%1${'$'}s s", "options.fov" to "FOV", "options.fov.min" to "Default", "options.fov.max" to "110", "options.multiplier" to "%1${'$'}sx",
            )
            val ENGLISH_LABELS = Labels { key, data -> (ENGLISH[key] ?: key).format(*data) }
        }
    }

    fun generic(caption: String, value: Any, labels: Labels = Labels.ENGLISH_LABELS) = labels.tr("options.generic_value", caption, value)
    fun percent(caption: String, value: Double, labels: Labels = Labels.ENGLISH_LABELS) = labels.tr("options.percent_value", caption, (value * 100.0).toInt())
    fun pixels(caption: String, pixels: Int, labels: Labels = Labels.ENGLISH_LABELS) = labels.tr("options.pixel_value", caption, pixels)
    fun off(caption: String, labels: Labels = Labels.ENGLISH_LABELS) = generic(caption, labels.tr("options.off"), labels)
    fun onOff(caption: String, on: Boolean, labels: Labels = Labels.ENGLISH_LABELS) = generic(caption, labels.tr(if (on) "options.on" else "options.off"), labels)

    /** The narrator value: the mode's name, but `options.off` like every value that reads off, or not available without a narrator */
    fun narrator(mode: NarratorModes, active: Boolean, translate: (String) -> String) = when {
        !active -> translate("options.narrator.notavailable")
        mode == NarratorModes.OFF -> translate("options.off")
        else -> translate(mode.key)
    }

    /** A 0..1 option that reads off at 0 and as a percentage otherwise. */
    fun percentOrOff(caption: String, value: Double, labels: Labels = Labels.ENGLISH_LABELS) = if (value == 0.0) off(caption, labels) else percent(caption, value, labels)

    /** A quadratic slider's stored value (slider squared) label. */
    fun quadraticPercentOrOff(caption: String, slider: Double, labels: Labels = Labels.ENGLISH_LABELS): String {
        val value = (slider * slider).coerceIn(0.0, 1.0)
        return percentOrOff(caption, value, labels)
    }

    fun fov(value: Int, labels: Labels = Labels.ENGLISH_LABELS) = generic(labels.tr("options.fov"), when (value) {
        70 -> labels.tr("options.fov.min")
        110 -> labels.tr("options.fov.max")
        else -> value
    }, labels)

    fun chunks(caption: String, value: Int) = generic(caption, "$value Chunks")
    fun maxFramerate(value: Int) = generic("Max Framerate", if (value >= 260) "Unlimited" else "$value FPS")
    fun chatWidth(value: Double) = floor(280.0 * value + 40.0).toInt()
    fun chatHeight(value: Double) = floor(160.0 * value + 20.0).toInt()
    fun biomeBlendKey(value: Int) = "options.biomeBlendRadius.${2 * value + 1}"

    fun brightness(value: Double, labels: Labels = Labels.ENGLISH_LABELS): String {
        val n = (value * 100.0).toInt()
        return generic(labels.tr("options.gamma"), when (n) {
            0 -> labels.tr("options.gamma.min")
            50 -> labels.tr("options.gamma.default")
            100 -> labels.tr("options.gamma.max")
            else -> n
        }, labels)
    }

    fun sensitivity(value: Double) = when (value) {
        0.0 -> generic("Sensitivity", "*yawn*")
        1.0 -> generic("Sensitivity", "HYPERSPEED!!!")
        else -> percent("Sensitivity", 2.0 * value)
    }

    fun chatOpacity(value: Double) = percent("Chat Text Opacity", 0.9 * value + 0.1)
    fun chatDelay(seconds: Double) = if (seconds == 0.0) "Chat Delay: None" else "Chat Delay: ${decimals(seconds, 1)} second(s)"
    fun chunkFade(caption: String, seconds: Double, labels: Labels = Labels.ENGLISH_LABELS) = generic(caption, if (seconds == 0.0) labels.tr("options.chunkFade.none") else labels.tr("options.chunkFade.seconds", decimals(seconds, 2)), labels)
    private fun multiplier(value: Any, labels: Labels = Labels.ENGLISH_LABELS) = labels.tr("options.multiplier", value)
    fun notificationTime(caption: String, value: Double, labels: Labels = Labels.ENGLISH_LABELS) = generic(caption, multiplier(decimals(value, 1), labels), labels)
    fun anisotropic(value: Int, labels: Labels = Labels.ENGLISH_LABELS) = multiplier(1 shl value, labels)
    fun guiScale(value: Int) = generic("GUI Scale", if (value == 0) "Auto" else value)
    fun scrollSensitivity(value: Double) = generic("Scroll Sensitivity", decimals(value, 2))

    fun decimals(value: Double, places: Int): String = BigDecimal(value.toString()).setScale(places, RoundingMode.HALF_UP).toPlainString()

    /** Integer slider position of [value] in [min]..[max]. */
    fun toSlider(value: Int, min: Int, max: Int) = when {
        value <= min -> 0.0f
        value >= max -> 1.0f
        else -> (value + 0.5f - min) / (max + 1 - min)
    }

    fun fromSlider(position: Float, min: Int, max: Int): Int {
        val v = if (position >= 1.0f) SLIDER_CAP else position
        return floor(min + v * (max + 1 - min)).toInt()
    }

    fun toEnumSlider(index: Int, count: Int) = when (index) {
        0 -> 0.0f
        count - 1 -> 1.0f
        else -> index.toFloat() / (count - 1)
    }

    fun fromEnumSlider(position: Float, count: Int): Int {
        val v = if (position >= 1.0f) SLIDER_CAP else position
        return floor(v * count).toInt().coerceIn(0, count - 1)
    }

    /** Previous or next discrete integer of an integer-mapped slider over [min]..[max], expressed as its raw range value. */
    fun stepInteger(raw: Double, min: Int, max: Int, forward: Boolean): Double {
        val current = fromSlider(((raw - min) / (max - min)).coerceIn(0.0, 1.0).toFloat(), min, max)
        val next = (current + if (forward) 1 else -1).coerceIn(min, max)
        return min + toSlider(next, min, max).toDouble() * (max - min)
    }

    /** Previous or next discrete enum index of an enum slider, expressed as its 0..1 slider value. */
    fun stepEnum(raw: Double, count: Int, forward: Boolean): Double {
        val current = fromEnumSlider(raw.coerceIn(0.0, 1.0).toFloat(), count)
        return toEnumSlider((current + if (forward) 1 else -1).coerceIn(0, count - 1), count).toDouble()
    }

    /** The value [delta] steps from [value] in [values], wrapping; an absent value starts before the first. */
    fun <T> cycleValue(values: List<T>, value: T, delta: Int): T {
        val index = values.indexOf(value).let { if (it < 0) -1 else it }
        return values[Math.floorMod(index + delta, values.size)]
    }

    /** Options screen corners: FOV, Online, the ten grid buttons in order, Done. */
    data class Options(val fov: Point, val online: Point, val grid: Point, val buttons: List<Point>, val done: Point)

    fun options(width: Int, height: Int): Options {
        val layout = ScreenSpec.HeaderFooter(width, height, header = HEADER)
        val stack = ScreenSpec.FONT_HEIGHT + 8 + ScreenSpec.BUTTON_HEIGHT
        val rowY = layout.headerY(stack) + ScreenSpec.FONT_HEIGHT + 8
        val rowX = ScreenSpec.alignX(width, 2 * ScreenSpec.BUTTON_WIDTH + 8)
        val gridWidth = 2 * (ScreenSpec.BUTTON_WIDTH + 8)
        val gridHeight = 5 * (ScreenSpec.BUTTON_HEIGHT + 4)
        val grid = Point(ScreenSpec.alignX(width, gridWidth), layout.contentTop(gridHeight))
        val buttons = List(10) { Point(grid.x + 4 + (it % 2) * (ScreenSpec.BUTTON_WIDTH + 8), grid.y + (it / 2) * (ScreenSpec.BUTTON_HEIGHT + 4)) }
        return Options(Point(rowX, rowY), Point(rowX + ScreenSpec.BUTTON_WIDTH + 8, rowY), grid, buttons, Point(layout.centerX(200), layout.footerButtonY))
    }

    fun optionsTitleY(height: Int) = ScreenSpec.HeaderFooter(0, height, header = HEADER).headerY(ScreenSpec.FONT_HEIGHT + 8 + ScreenSpec.BUTTON_HEIGHT)

    /** Options list. */
    fun rowLeft(width: Int) = width / 2 - ROW_WIDTH / 2
    fun rightColumn(width: Int) = width / 2 + 5
    fun firstRowTop(listTop: Int) = listTop + 2
    fun headerHeight(first: Boolean) = if (first) 18 else 36

    /** An entry is drawn, clipped to the list, when its bottom is at or below the list top and its top at or above the list bottom. */
    fun entryDrawn(entryTop: Int, entryHeight: Int, listTop: Int, listBottom: Int) = entryTop + entryHeight >= listTop && entryTop <= listBottom
    fun listHeight(height: Int) = height - 2 * ScreenSpec.HEADER

    /** A list's scroll bar column starts 8 right of the row's right edge. */
    fun scrollBarX(width: Int) = rowLeft(width) + ROW_WIDTH + 8

    /** Key binds list. */
    fun keyRowLeft(width: Int) = width / 2 - KEY_ROW_WIDTH / 2
    fun keyButtonX(width: Int) = width / 2 + 38
    fun resetButtonX(width: Int) = width / 2 + 118
    fun keyNameX(width: Int) = keyRowLeft(width) + 2
    fun keyNameY(rowTop: Int) = rowTop + 6
    fun keyConflictStripeX(width: Int) = keyButtonX(width) - 6

    /** Whether two mappings on the same key conflict. */
    fun conflicts(key: Any?, otherKey: Any?, unbound: Any?, defaultKey: Boolean, otherDefault: Boolean) = key != null && key != unbound && key == otherKey && !(defaultKey && otherDefault)

    enum class Preset { FAST, FANCY, FABULOUS, CUSTOM }

    data class PresetValues(
        val biomeBlend: Int, val renderDistance: Int, val chunkBuilder: String, val simulationDistance: Int, val smoothLighting: Boolean,
        val clouds: String, val particles: String, val mipmaps: Int, val entityShadows: Boolean, val entityDistance: Double, val blur: Int,
        val cloudDistance: Int, val cutoutLeaves: Boolean, val improvedFog: Boolean, val improvedTransparency: Boolean, val weatherRadius: Int,
        val anisotropic: Int, val textureFiltering: String,
    )

    /** Values the Fast, Fancy and Fabulous presets set; Custom changes nothing. */
    fun preset(preset: Preset, badAnisotropic: Boolean = false): PresetValues? = when (preset) {
        Preset.FAST -> PresetValues(1, 8, "Threaded", 6, false, "Fast", "Decreased", 2, false, 0.75, 2, 32, false, false, false, 5, 1, "None")
        Preset.FANCY -> PresetValues(2, 16, "Semi Blocking", 12, true, "Fancy", "All", 4, true, 1.0, 5, 64, true, true, false, 10, 1, "RGSS")
        Preset.FABULOUS -> PresetValues(2, 32, "Semi Blocking", 12, true, "Fancy", "All", 4, true, 1.25, 5, 128, true, true, true, 10, 2, if (badAnisotropic) "RGSS" else "Anisotropic")
        Preset.CUSTOM -> null
    }
}
