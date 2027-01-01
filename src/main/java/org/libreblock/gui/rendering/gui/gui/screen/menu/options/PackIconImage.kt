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

package org.libreblock.gui.rendering.gui.gui.screen.menu.options

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.textures.TextureUtil.rgba
import org.libreblock.gui.rendering.textures.atlas.TextureAssetAccess
import org.libreblock.gui.rendering.textures.atlas.TextureMemory
import java.awt.Point
import java.awt.image.BufferedImage
import java.awt.image.ComponentSampleModel
import java.awt.image.DataBuffer
import java.awt.image.MultiPixelPackedSampleModel
import java.awt.image.WritableRaster
import java.io.ByteArrayInputStream
import java.io.IOException
import javax.imageio.ImageIO
import javax.imageio.stream.MemoryCacheImageInputStream

internal object PackIconImage {
    private const val WHOLE_IMAGE_PIXELS = 1 shl 20

    private fun centres(source: Int, side: Int) = IntArray(side) { ((2L * it + 1) * source / (2L * side)).toInt() }

    fun decode(bytes: ByteArray, side: Int, memory: TextureMemory = TextureMemory()): RGBA8Buffer? = try {
        require(side > 0)
        val size = TextureAssetAccess.pngSize(bytes)
        val columns = centres(size.x, side)
        val rows = centres(size.y, side)
        memory.require(side, side)
        val result = RGBA8Buffer(Vec2i(side))
        if (size.x.toLong() * size.y <= WHOLE_IMAGE_PIXELS) {
            val image = TextureAssetAccess.decodePngRgba(bytes, memory)
            for ((y, row) in rows.withIndex()) for ((x, column) in columns.withIndex()) result.setRGBA(x, y, image.getRGBA(column, row))
        } else {
            readLarge(bytes, size, columns, rows, memory) { image ->
                for ((y, row) in rows.withIndex()) for ((x, column) in columns.withIndex()) result.setRGBA(x, y, image.rgba(column, row))
            }
        }
        result
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }

    /** Inflate once, scanline by scanline. The destination accepts writes at source coordinates but stores only the sampled texels. */
    private fun readLarge(bytes: ByteArray, size: Vec2i, columns: IntArray, rows: IntArray, memory: TextureMemory, sample: (BufferedImage) -> Unit) {
        MemoryCacheImageInputStream(ByteArrayInputStream(bytes)).use { input ->
            val reader = ImageIO.getImageReaders(input).asSequence().firstOrNull() ?: throw IOException("No PNG reader")
            try {
                reader.setInput(input, true, true)
                val type = reader.getRawImageType(0)
                val model = type.getSampleModel(size.x, size.y)
                val offsets: IntArray
                val stride: Int
                when (model) {
                    is ComponentSampleModel -> {
                        stride = model.scanlineStride
                        offsets = columns.flatMap { x -> model.bandOffsets.map { x * model.pixelStride + it } }.distinct().toIntArray()
                    }
                    is MultiPixelPackedSampleModel -> {
                        stride = model.scanlineStride
                        offsets = columns.map { model.getOffset(it, 0) }.distinct().toIntArray()
                    }
                    else -> throw IOException("Unsupported PNG sample model: $model")
                }
                val sampledRows = rows.distinct()
                memory.require(4L * (stride.toLong() * 4 + size.y + offsets.size.toLong() * sampledRows.size))
                val columnIndex = IntArray(stride) { -1 }
                for ((index, column) in offsets.withIndex()) columnIndex[column] = index
                val rowIndex = IntArray(size.y) { -1 }
                for ((index, row) in sampledRows.withIndex()) rowIndex[row] = index * offsets.size
                val data = IntArray(offsets.size * sampledRows.size)
                val buffer = object : DataBuffer(model.dataType, Math.multiplyExact(stride, size.y)) {
                    override fun getElem(bank: Int, index: Int): Int {
                        val row = rowIndex[index / stride]
                        val column = columnIndex[index % stride]
                        return if (row < 0 || column < 0) 0 else data[row + column]
                    }

                    override fun setElem(bank: Int, index: Int, value: Int) {
                        val row = rowIndex[index / stride]
                        if (row < 0) return
                        val column = columnIndex[index % stride]
                        if (column >= 0) data[row + column] = value
                    }
                }
                val raster = object : WritableRaster(model, buffer, Point()) {}
                val image = BufferedImage(type.colorModel, raster, false, null)
                sample(reader.read(0, reader.defaultReadParam.apply { destination = image }))
            } finally {
                reader.dispose()
            }
        }
    }
}
