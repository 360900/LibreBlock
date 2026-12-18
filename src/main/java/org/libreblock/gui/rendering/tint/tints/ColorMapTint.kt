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

package org.libreblock.gui.rendering.tint.tints

import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import org.libreblock.assets.AssetsManager
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.textures.TextureUtil.readTexture
import org.libreblock.gui.rendering.tint.TintProvider

abstract class ColorMapTint(
    private val file: ResourceLocation,
    val fallbackArgb: Int,
) : TintProvider {
    var pixels: IntArray? = null

    fun read(assets: AssetsManager): IntArray? = ignoreAll { assets[file].readTexture() }?.toColorMap()

    fun init(assets: AssetsManager) {
        this.pixels = read(assets)
    }

    fun lookup(temperature: Double, downfall: Double): Int = lookup(pixels, temperature, downfall, fallbackArgb)

    fun lookupClamped(temperature: Float, downfall: Float) = lookup(temperature.coerceIn(0.0f, 1.0f).toDouble(), downfall.coerceIn(0.0f, 1.0f).toDouble())

    private fun TextureBuffer.toColorMap(): IntArray {
        val array = IntArray(size.x * size.y)
        var index = 0
        for (y in 0 until size.y) {
            for (x in 0 until size.x) {
                val color = getRGBA(x, y)
                array[index++] = (color.alpha shl 24) or (color.red shl 16) or (color.green shl 8) or color.blue
            }
        }
        return array
    }

    companion object {
        const val SIZE = 256

        fun index(temperature: Double, downfall: Double): Int {
            val x = ((1.0 - temperature) * 255.0).toInt()
            val y = ((1.0 - downfall * temperature) * 255.0).toInt()
            return (y shl 8) or x
        }

        fun lookup(pixels: IntArray?, temperature: Double, downfall: Double, fallback: Int): Int {
            return pixels?.getOrNull(index(temperature, downfall)) ?: fallback
        }

        fun getIndex(value: Float): Int {
            if (value <= 0.0f) return SIZE - 1
            if (value >= 1.0f) return 0

            val delta = 1.0f - value
            return (delta * (SIZE - 1)).toInt()
        }
    }
}
