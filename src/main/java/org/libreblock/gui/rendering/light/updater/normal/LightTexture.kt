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

package org.libreblock.gui.rendering.light.updater.normal

import org.libreblock.data.world.environment.EnvColor
import org.libreblock.util.math.SineTable
import kotlin.math.PI
import kotlin.math.roundToInt

/** The 16×16 light texture (rendering/sky, rules 59 to 66). */
object LightTexture {
    const val BLOCK_FACTOR = 1.4f

    data class Inputs(
        val skyFactor: Float,
        val skyColor: EnvColor = EnvColor.WHITE,
        val blockTint: EnvColor = EnvColor.rgb(0xffd88c),
        val ambient: EnvColor = EnvColor.BLACK,
        val nightVisionColor: EnvColor = EnvColor.rgb(0x999999),
        val nightVision: Float = 0.0f,
        val bossDarkening: Float = 0.0f,
        val darknessScale: Float = 0.0f,
        val brightness: Float = 0.5f,
        val blockFactor: Float = BLOCK_FACTOR,
    )

    private fun curve(level: Int): Float {
        val x = level / 15.0f
        return x / (4.0f - 3.0f * x)
    }

    /** The texel color for block level [block] and sky level [sky], each channel 0 to 1. */
    fun texel(inputs: Inputs, block: Int, sky: Int): FloatArray {
        val x = block / 15.0f
        val blockBrightness = curve(block) * inputs.blockFactor
        val skyBrightness = curve(sky) * inputs.skyFactor
        val pulse = 0.9f * (2.0f * x - 1.0f) * (2.0f * x - 1.0f)
        val base = floatArrayOf(inputs.ambient.r, inputs.ambient.g, inputs.ambient.b)
        val vision = floatArrayOf(inputs.nightVisionColor.r, inputs.nightVisionColor.g, inputs.nightVisionColor.b)
        val sky = floatArrayOf(inputs.skyColor.r, inputs.skyColor.g, inputs.skyColor.b)
        val tint = floatArrayOf(inputs.blockTint.r, inputs.blockTint.g, inputs.blockTint.b)
        val color = FloatArray(3)
        for (channel in 0 until 3) {
            var value = maxOf(base[channel], vision[channel] * inputs.nightVision)
            value += sky[channel] * skyBrightness
            value += (tint[channel] + (1.0f - tint[channel]) * pulse) * blockBrightness
            color[channel] = value
        }
        for ((channel, factor) in floatArrayOf(0.7f, 0.6f, 0.6f).withIndex()) {
            color[channel] += (color[channel] * factor - color[channel]) * inputs.bossDarkening
            color[channel] = (color[channel] - inputs.darknessScale).coerceIn(0.0f, 1.0f)
        }
        return brighten(color, inputs.brightness)
    }

    /** The nonlinear brightness curve of ui/options-video: blends [color] towards `c × S / M` by [brightness]. */
    fun brighten(color: FloatArray, brightness: Float): FloatArray {
        val max = maxOf(color[0], color[1], color[2])
        if (max <= 0.0f) return color
        val inverse = 1.0f - max
        val lift = (1.0f - inverse * inverse * inverse * inverse) / max
        for (channel in 0 until 3) color[channel] += (color[channel] * lift - color[channel]) * brightness
        return color
    }

    fun quantize(value: Float) = (value.coerceIn(0.0f, 1.0f) * 255.0f).roundToInt()

    fun flicker(flicker: Float, u1: Float, u2: Float, u3: Float, u4: Float) = (flicker + (u1 - u2) * u3 * u4 * 0.1f) * 0.9f

    fun brightness(gamma: Float, darkness: Float, option: Float) = maxOf(0.0f, gamma - darkness * option)

    fun darknessScale(tickCount: Int, darkness: Float, option: Float): Float {
        val pulse = SineTable.cos((tickCount - 1) * PI * 0.025)
        return maxOf(0.0f, pulse * 0.45f * darkness * option) * option
    }

    /** The stored darkness effect scale option is the square of its slider position. */
    fun darknessOption(slider: Float) = slider * slider

    /** The sky factor with the current tick's end flash [intensity] added, never the frame's interpolated one (rules 59a and 65). */
    fun skyFactor(base: Float, intensity: Float, hide: Boolean, bossFog: Boolean): Float {
        if (hide) return base
        return base + if (bossFog) intensity / 3.0f else intensity
    }
}

/** Rebuilds the light texture on the first frame after each client tick (rule 59a). */
class LightTextureClock {
    var stale = false
        private set
    var ticked = false
        private set

    fun tick() {
        stale = true
        ticked = true
    }

    /** Whether this frame rebuilds the texture. */
    fun frame(): Boolean {
        if (!stale) return false
        stale = false
        return true
    }
}
