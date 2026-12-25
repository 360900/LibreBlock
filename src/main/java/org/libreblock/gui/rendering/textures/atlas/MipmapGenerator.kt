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

package org.libreblock.gui.rendering.textures.atlas

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.pow

object MipmapGenerator {
    private val SAMPLE_OFFSETS = floatArrayOf(0.125f, 0.375f, 0.625f, 0.875f)
    private const val ALPHA_BIAS_CONSTANT = 0.025f

    /** sRGB [0..255] -> linear [0..1023] lookup table (Constants and formulas). */
    val T: IntArray = IntArray(256) { i ->
        val x = i.toFloat() / 255.0f
        val f = if (x >= 0.04045f) ((x.toDouble() + 0.055) / 1.055).pow(2.4).toFloat() else x / 12.92f
        Math.round(f * 1023.0f)
    }

    /** Linear [0..1023] -> sRGB [0..255] lookup table (Constants and formulas). */
    val S: IntArray = IntArray(1024) { j ->
        val x = j.toFloat() / 1023.0f
        val g = if (x >= 0.0031308f) (1.055 * x.toDouble().pow(1.0 / 2.4) - 0.055).toFloat() else 12.92f * x
        Math.round(g * 255.0f)
    }

    /** [requested] lowered to the trailing zero bits of [width] and [height] (rules 22 and 55). */
    fun level(width: Int, height: Int, requested: Int) = minOf(requested, Integer.numberOfTrailingZeros(width), Integer.numberOfTrailingZeros(height))

    fun resolveStrategy(sheet: RGBA8Buffer, strategy: MipmapStrategy): MipmapStrategy {
        if (strategy != MipmapStrategy.AUTO) return strategy
        val w = sheet.size.x
        val h = sheet.size.y
        for (y in 0 until h) {
            for (x in 0 until w) {
                if (sheet.getA(x, y) == 0) return MipmapStrategy.CUTOUT
            }
        }
        return MipmapStrategy.MEAN
    }

    /** Generates mip chain [0..levels] for [sheet]. Level 0 is [sheet] itself if it is [owned] or its texels do not change. */
    fun generate(
        spriteId: ResourceLocation,
        sheet: RGBA8Buffer,
        levels: Int,
        requestedStrategy: MipmapStrategy = MipmapStrategy.AUTO,
        alphaCutoffBias: Float = 0.0f,
        owned: Boolean = false,
    ): Array<RGBA8Buffer> {
        val strategy = resolveStrategy(sheet, requestedStrategy)
        // Rule 45: runs even when L = 0 unless id path starts with "item/"
        val level0 = when {
            spriteId.path.startsWith("item/") -> sheet
            strategy == MipmapStrategy.CUTOUT || strategy == MipmapStrategy.STRICT_CUTOUT -> (if (owned) sheet else sheet.copy()).also(::solidify)
            strategy == MipmapStrategy.DARK_CUTOUT -> (if (owned) sheet else sheet.copy()).also(::darkFill)
            else -> sheet
        }

        val chain = ArrayList<RGBA8Buffer>(levels + 1)
        chain += level0
        if (levels <= 0) return chain.toTypedArray()

        val scalesAlpha = strategy == MipmapStrategy.CUTOUT || strategy == MipmapStrategy.STRICT_CUTOUT || strategy == MipmapStrategy.DARK_CUTOUT
        val cutoffRef = if (strategy == MipmapStrategy.STRICT_CUTOUT) 0.3f else 0.5f
        val targetCoverage = if (scalesAlpha) coverage(level0, 1.0f, cutoffRef) else Float.NaN

        var prev = level0
        for (k in 1..levels) {
            val nextW = prev.size.x shr 1
            val nextH = prev.size.y shr 1
            if (nextW <= 0 || nextH <= 0) break
            val next = if (strategy == MipmapStrategy.DARK_CUTOUT) downsampleDarkCutout(prev, nextW, nextH) else downsampleMean(prev, nextW, nextH)
            if (scalesAlpha) {
                scaleAlpha(next, targetCoverage, cutoffRef, alphaCutoffBias)
            }
            chain += next
            prev = next
        }
        return chain.toTypedArray()
    }

    /** Rule 47: BFS solidify in column order, neighbor order (+x, -x, +y, -y). */
    fun solidify(image: RGBA8Buffer) {
        val w = image.size.x
        val h = image.size.y
        val n = w * h
        val dist = IntArray(n) { Int.MAX_VALUE }
        val seedR = ByteArray(n)
        val seedG = ByteArray(n)
        val seedB = ByteArray(n)
        val queue = IntArray(n)
        var head = 0
        var tail = 0

        for (x in 0 until w) {
            for (y in 0 until h) {
                if (image.getA(x, y) != 0) {
                    val idx = y * w + x
                    dist[idx] = 0
                    seedR[idx] = image.getR(x, y).toByte()
                    seedG[idx] = image.getG(x, y).toByte()
                    seedB[idx] = image.getB(x, y).toByte()
                    queue[tail++] = idx
                }
            }
        }

        if (tail == 0) {
            for (y in 0 until h) {
                for (x in 0 until w) {
                    if (image.getA(x, y) == 0) image.setRGBA(x, y, 0, 0, 0, 0)
                }
            }
            return
        }

        val dx = intArrayOf(1, -1, 0, 0)
        val dy = intArrayOf(0, 0, 1, -1)
        while (head < tail) {
            val cur = queue[head++]
            val cx = cur % w
            val cy = cur / w
            val nd = dist[cur] + 1
            for (d in 0 until 4) {
                val nx = cx + dx[d]
                val ny = cy + dy[d]
                if (nx < 0 || nx >= w || ny < 0 || ny >= h) continue
                val nIdx = ny * w + nx
                if (dist[nIdx] > nd) {
                    dist[nIdx] = nd
                    seedR[nIdx] = seedR[cur]
                    seedG[nIdx] = seedG[cur]
                    seedB[nIdx] = seedB[cur]
                    queue[tail++] = nIdx
                }
            }
        }

        for (y in 0 until h) {
            for (x in 0 until w) {
                if (image.getA(x, y) == 0) {
                    val idx = y * w + x
                    image.setRGBA(x, y, seedR[idx].toInt() and 0xFF, seedG[idx].toInt() and 0xFF, seedB[idx].toInt() and 0xFF, 0)
                }
            }
        }
    }

    /** Rule 48: fill alpha-0 texels with 3/4 of the darkest non-zero-alpha texel (column order). */
    fun darkFill(image: RGBA8Buffer) {
        val w = image.size.x
        val h = image.size.y
        var minSum = Int.MAX_VALUE
        var bestR = 255
        var bestG = 255
        var bestB = 255
        for (x in 0 until w) {
            for (y in 0 until h) {
                if (image.getA(x, y) != 0) {
                    val r = image.getR(x, y)
                    val g = image.getG(x, y)
                    val b = image.getB(x, y)
                    val sum = r + g + b
                    if (sum < minSum) {
                        minSum = sum
                        bestR = r
                        bestG = g
                        bestB = b
                    }
                }
            }
        }
        val fillR = (3 * bestR) / 4
        val fillG = (3 * bestG) / 4
        val fillB = (3 * bestB) / 4
        for (y in 0 until h) {
            for (x in 0 until w) {
                if (image.getA(x, y) == 0) {
                    image.setRGBA(x, y, fillR, fillG, fillB, 0)
                }
            }
        }
    }

    private fun downsampleMean(src: RGBA8Buffer, dstW: Int, dstH: Int): RGBA8Buffer {
        val out = RGBA8Buffer(Vec2i(dstW, dstH))
        for (y in 0 until dstH) {
            val sy = y * 2
            for (x in 0 until dstW) {
                val sx = x * 2
                val a = (src.getA(sx, sy) + src.getA(sx + 1, sy) + src.getA(sx, sy + 1) + src.getA(sx + 1, sy + 1)) / 4
                val r = S[(T[src.getR(sx, sy)] + T[src.getR(sx + 1, sy)] + T[src.getR(sx, sy + 1)] + T[src.getR(sx + 1, sy + 1)]) / 4]
                val g = S[(T[src.getG(sx, sy)] + T[src.getG(sx + 1, sy)] + T[src.getG(sx, sy + 1)] + T[src.getG(sx + 1, sy + 1)]) / 4]
                val b = S[(T[src.getB(sx, sy)] + T[src.getB(sx + 1, sy)] + T[src.getB(sx, sy + 1)] + T[src.getB(sx + 1, sy + 1)]) / 4]
                out.setRGBA(x, y, r, g, b, a)
            }
        }
        return out
    }

    private fun downsampleDarkCutout(src: RGBA8Buffer, dstW: Int, dstH: Int): RGBA8Buffer {
        val out = RGBA8Buffer(Vec2i(dstW, dstH))
        for (y in 0 until dstH) {
            val sy = y * 2
            for (x in 0 until dstW) {
                val sx = x * 2
                var sumA = 0.0f
                var sumR = 0.0f
                var sumG = 0.0f
                var sumB = 0.0f
                for (oy in 0..1) {
                    for (ox in 0..1) {
                        val a = src.getA(sx + ox, sy + oy)
                        if (a != 0) {
                            sumA += T[a].toFloat() / 1023.0f
                            sumR += T[src.getR(sx + ox, sy + oy)].toFloat() / 1023.0f
                            sumG += T[src.getG(sx + ox, sy + oy)].toFloat() / 1023.0f
                            sumB += T[src.getB(sx + ox, sy + oy)].toFloat() / 1023.0f
                        }
                    }
                }
                val a = S[floor((sumA / 4.0f) * 1023.0f).toInt().coerceIn(0, 1023)]
                val r = S[floor((sumR / 4.0f) * 1023.0f).toInt().coerceIn(0, 1023)]
                val g = S[floor((sumG / 4.0f) * 1023.0f).toInt().coerceIn(0, 1023)]
                val b = S[floor((sumB / 4.0f) * 1023.0f).toInt().coerceIn(0, 1023)]
                out.setRGBA(x, y, r, g, b, a)
            }
        }
        return out
    }

    /** Rule 49: bilinear coverage of [image] with alpha multiplier [f] and cutoff [ref]. */
    fun coverage(image: RGBA8Buffer, f: Float, ref: Float): Float {
        val w = image.size.x
        val h = image.size.y
        if (w <= 1 || h <= 1) return Float.NaN
        var sum = 0.0f
        for (y in 0 until h - 1) {
            for (x in 0 until w - 1) {
                val a00 = (image.getA(x, y).toFloat() / 255.0f * f).coerceIn(0.0f, 1.0f)
                val a10 = (image.getA(x + 1, y).toFloat() / 255.0f * f).coerceIn(0.0f, 1.0f)
                val a01 = (image.getA(x, y + 1).toFloat() / 255.0f * f).coerceIn(0.0f, 1.0f)
                val a11 = (image.getA(x + 1, y + 1).toFloat() / 255.0f * f).coerceIn(0.0f, 1.0f)
                var count = 0
                for (fy in SAMPLE_OFFSETS) {
                    val invFy = 1.0f - fy
                    for (fx in SAMPLE_OFFSETS) {
                        val invFx = 1.0f - fx
                        val sample = a00 * invFx * invFy + a10 * fx * invFy + a01 * invFx * fy + a11 * fx * fy
                        if (sample > ref) count++
                    }
                }
                sum += count.toFloat() / 16.0f
            }
        }
        return sum / ((w - 1) * (h - 1)).toFloat()
    }

    /** Rule 49: 5-step binary search alpha scaling + bias + 0.025. */
    fun scaleAlpha(level: RGBA8Buffer, targetCoverage: Float, ref: Float, bias: Float) {
        var low = 0.0f
        var high = 4.0f
        var f = 1.0f
        var best = 1.0f
        var bestErr = Float.MAX_VALUE
        for (iter in 0 until 5) {
            val c = coverage(level, f, ref)
            val err = abs(c - targetCoverage)
            if (err < bestErr) {
                bestErr = err
                best = f
            }
            if (c < targetCoverage) {
                low = f
            } else if (c > targetCoverage) {
                high = f
            } else {
                break
            }
            f = (low + high) / 2.0f
        }
        val w = level.size.x
        val h = level.size.y
        for (y in 0 until h) {
            for (x in 0 until w) {
                val a = level.getA(x, y)
                val scaled = ((a.toFloat() / 255.0f) * best + bias + ALPHA_BIAS_CONSTANT).coerceIn(0.0f, 1.0f)
                val newA = floor(scaled * 255.0f).toInt()
                level.setRGBA(x, y, level.getR(x, y), level.getG(x, y), level.getB(x, y), newA)
            }
        }
    }
}
