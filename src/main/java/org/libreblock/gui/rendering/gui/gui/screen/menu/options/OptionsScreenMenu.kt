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

package org.libreblock.gui.rendering.gui.gui.screen.menu.options

import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.options.OptionsSpec
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.slider.SliderElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu

/** An options screen: delayed sliders apply 600 ms after the last change, and removing the screen flushes them and saves `options.txt`. */
abstract class OptionsScreenMenu(guiRenderer: GUIRenderer, preferredWidth: Float) : Menu(guiRenderer, preferredWidth) {
    private val pending = LinkedHashMap<String, Pair<Long, () -> Unit>>()
    override val keepsState get() = true

    /** A slider over the integers `[min, max]` using the integer slider mapping of ui/options-video. */
    protected fun intSlider(label: String, min: Int, max: Int, initial: Int, apply: (Int) -> Unit): SliderElement {
        fun value(position: Float) = OptionsSpec.sliderValue(((position - min) / (max - min)).toDouble(), min, max)
        val start = min + OptionsSpec.sliderPosition(initial.coerceIn(min, max), min, max).toFloat() * (max - min)
        return SliderElement(guiRenderer, label, min.toFloat(), max.toFloat(), start, { "$label: ${value(it)}" }) { apply(value(it)) }
    }

    protected fun delayed(key: String, apply: () -> Unit) {
        pending[key] = Pair(System.currentTimeMillis(), apply)
    }

    private fun flush(now: Long = Long.MAX_VALUE) {
        val iterator = pending.values.iterator()
        while (iterator.hasNext()) {
            val (time, apply) = iterator.next()
            if (now - time < OptionsSpec.SLIDER_DELAY_MS) continue
            iterator.remove()
            apply()
        }
    }

    override fun tick() {
        super.tick()
        flush(System.currentTimeMillis())
    }

    override fun onHide() {
        super.onHide()
        GameOptionsManager.save()
    }

    override fun onClose() {
        super.onClose()
        flush()
        GameOptionsManager.save()
    }
}
