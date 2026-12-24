/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.post

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import java.nio.ByteBuffer
import kotlin.math.*

/**
 * Software post backend for tests: 8 bit targets that round to nearest, clamp to edge sampling and the shipped post shaders written out in Kotlin.
 */
class CpuPostBackend : PostBackend {
    val created = ArrayList<Image>()
    val drawn = ArrayList<PostPass>()
    val failing = HashSet<ResourceLocation>()
    val unsupported = HashSet<Vec2i>()
    var clears = 0
    val started = ArrayList<PostPass>()
    val compiled = ArrayList<PostPass>()

    class Image(override val size: Vec2i, override val depth: Boolean = true) : PostRenderTarget {
        val data = FloatArray(size.x * size.y * 4)
        val depthData = FloatArray(size.x * size.y)
        var deleted = false

        operator fun get(x: Int, y: Int) = FloatArray(4) { data[(y * size.x + x) * 4 + it] }

        operator fun set(x: Int, y: Int, color: FloatArray) {
            for (i in 0 until 4) data[(y * size.x + x) * 4 + i] = (color[i].coerceIn(0.0f, 1.0f) * 255.0f).roundToInt() / 255.0f
        }

        fun fill(color: FloatArray) {
            for (y in 0 until size.y) for (x in 0 until size.x) this[x, y] = color
        }

        fun bytes(x: Int, y: Int) = this[x, y].map { (it * 255.0f).roundToInt() }

        fun sample(u: Float, v: Float, bilinear: Boolean, depth: Boolean = false): FloatArray {
            if (depth) {
                val x = floor(u * size.x).toInt().coerceIn(0, size.x - 1)
                val y = floor(v * size.y).toInt().coerceIn(0, size.y - 1)
                return floatArrayOf(depthData[y * size.x + x], 0.0f, 0.0f, 1.0f)
            }
            if (!bilinear) return this[floor(u * size.x).toInt().coerceIn(0, size.x - 1), floor(v * size.y).toInt().coerceIn(0, size.y - 1)]
            val fx = u * size.x - 0.5f
            val fy = v * size.y - 0.5f
            val x0 = floor(fx).toInt()
            val y0 = floor(fy).toInt()
            val tx = fx - x0
            val ty = fy - y0
            fun texel(x: Int, y: Int) = this[x.coerceIn(0, size.x - 1), y.coerceIn(0, size.y - 1)]
            val a = texel(x0, y0)
            val b = texel(x0 + 1, y0)
            val c = texel(x0, y0 + 1)
            val d = texel(x0 + 1, y0 + 1)
            return FloatArray(4) { (a[it] * (1 - tx) + b[it] * tx) * (1 - ty) + (c[it] * (1 - tx) + d[it] * tx) * ty }
        }

        override fun delete() {
            deleted = true
        }
    }

    class Program(val pass: PostPass) : PostProgram

    override fun createTarget(size: Vec2i, depth: Boolean): Image {
        check(size !in unsupported) { "Can not create a $size target" }
        return Image(size, depth).also { created += it }
    }

    override fun clear(target: PostRenderTarget, color: FloatArray) {
        clears++
        (target as Image).fill(color)
    }

    override fun loadTexture(location: ResourceLocation) = Image(Vec2i(16, 16), false)

    override fun start(passes: List<PostPass>) {
        started += passes
    }

    override fun compile(pass: PostPass): PostProgram {
        compiled += pass
        if (pass.vertex in failing || pass.fragment in failing) throw PostShaderException("Shader declares a Projection block")
        return Program(pass)
    }

    class Fragment(val u: Float, val v: Float, val samplers: List<PostSampler>, val blocks: Map<String, ByteBuffer>) {
        fun sample(index: Int, u: Float = this.u, v: Float = this.v): FloatArray {
            val sampler = samplers[index]
            return (sampler.source as Image).sample(u, v, sampler.bilinear, sampler.depth)
        }

        fun float(block: String, offset: Int) = blocks[block]!!.getFloat(offset)
        fun int(block: String, offset: Int) = blocks[block]!!.getInt(offset)
        val inSize get() = Vec2i(float(PostChain.SAMPLER_INFO, 8).toInt(), float(PostChain.SAMPLER_INFO, 12).toInt())
    }

    override fun draw(program: PostProgram, output: PostRenderTarget, samplers: List<PostSampler>, blocks: Map<String, ByteBuffer>, blend: PostBlend) {
        val pass = (program as Program).pass
        drawn += pass
        output as Image
        val shader = SHADERS[pass.fragment] ?: throw IllegalArgumentException("No shader ${pass.fragment}")
        val results = Array(output.size.x * output.size.y) { index ->
            val x = index % output.size.x
            val y = index / output.size.x
            shader(Fragment((x + 0.5f) / output.size.x, (y + 0.5f) / output.size.y, samplers, blocks))
        }
        for ((index, color) in results.withIndex()) {
            val x = index % output.size.x
            val y = index / output.size.x
            if (blend == PostBlend.NONE) {
                output[x, y] = color
                continue
            }
            check(blend == PostBlend.OUTLINE)
            val main = output[x, y]
            output[x, y] = floatArrayOf(color[0] * color[3] + main[0] * (1 - color[3]), color[1] * color[3] + main[1] * (1 - color[3]), color[2] * color[3] + main[2] * (1 - color[3]), main[3])
        }
    }

    companion object {
        private val LUMA = floatArrayOf(0.3f, 0.59f, 0.11f)

        private fun saturate(color: FloatArray, saturation: Float): FloatArray {
            val luma = color[0] * LUMA[0] + color[1] * LUMA[1] + color[2] * LUMA[2]
            return floatArrayOf(luma + (color[0] - luma) * saturation, luma + (color[1] - luma) * saturation, luma + (color[2] - luma) * saturation, 1.0f)
        }

        fun scaled(u: Float, v: Float, scale: FloatArray, offset: FloatArray, rotation: Float): FloatArray {
            val angle = rotation * 0.0174532925f
            return floatArrayOf((u * cos(angle) - v * sin(angle)) * scale[0] + offset[0], (v * cos(angle) + u * sin(angle)) * scale[1] + offset[1])
        }

        fun spiderclip(e: FloatArray, input: FloatArray, blur: FloatArray, scissor: FloatArray, vignette: FloatArray): FloatArray {
            fun mix(a: FloatArray, b: FloatArray, f: Float) = FloatArray(4) { a[it] + (b[it] - a[it]) * f }
            var color = input
            if (e[0] < scissor[0] || e[1] < scissor[1] || e[0] > scissor[2] || e[1] > scissor[3]) color = blur
            if (e[0] < vignette[0]) color = mix(blur, color, (scissor[0] - e[0]) / (scissor[0] - vignette[0]))
            if (e[1] < vignette[1]) color = mix(blur, color, (scissor[1] - e[1]) / (scissor[1] - vignette[1]))
            if (e[0] > vignette[2]) color = mix(blur, color, (scissor[2] - e[0]) / (scissor[2] - vignette[2]))
            if (e[1] > vignette[3]) color = mix(blur, color, (scissor[3] - e[1]) / (scissor[3] - vignette[3]))
            return floatArrayOf(color[0], color[1], color[2], 1.0f)
        }

        private fun blur(fragment: Fragment, radius: Float): FloatArray {
            val size = fragment.inSize
            val dx = fragment.float("BlurConfig", 0) / size.x
            val dy = fragment.float("BlurConfig", 4) / size.y
            val sum = FloatArray(4)
            var offset = 0.5f - radius
            while (offset <= radius) {
                val sample = fragment.sample(0, fragment.u + dx * offset, fragment.v + dy * offset)
                for (i in 0 until 4) sum[i] += sample[i]
                offset += 2.0f
            }
            val last = fragment.sample(0, fragment.u + dx * radius, fragment.v + dy * radius)
            for (i in 0 until 4) sum[i] += last[i] * 0.5f
            return sum
        }

        val SHADERS: Map<ResourceLocation, (Fragment) -> FloatArray> = mapOf(
            minecraft("post/box_blur") to { fragment ->
                val configured = fragment.float("BlurConfig", 8)
                val radius = if (configured >= 0.5f) configured.roundToInt().toFloat() else fragment.int(PostChain.GLOBALS, 40).toFloat()
                blur(fragment, radius).map { it / (radius + 0.5f) }.toFloatArray()
            },
            minecraft("post/entity_outline_box_blur") to { fragment ->
                val sum = blur(fragment, 2.0f)
                floatArrayOf(sum[0] / 2.5f, sum[1] / 2.5f, sum[2] / 2.5f, sum[3])
            },
            minecraft("post/entity_sobel") to { fragment ->
                val size = fragment.inSize
                val c = fragment.sample(0)
                val n = listOf(fragment.sample(0, fragment.u - 1.0f / size.x), fragment.sample(0, fragment.u + 1.0f / size.x), fragment.sample(0, v = fragment.v - 1.0f / size.y), fragment.sample(0, v = fragment.v + 1.0f / size.y))
                val alpha = min(1.0f, n.sumOf { abs(c[3] - it[3]).toDouble() }.toFloat())
                FloatArray(4) { if (it == 3) alpha else 0.2f * (c[it] * c[3] + n.sumOf { s -> (s[it] * s[3]).toDouble() }.toFloat()) }
            },
            minecraft("post/blit") to { fragment ->
                val color = fragment.sample(0)
                FloatArray(4) { color[it] * fragment.float("BlitConfig", it * 4) }
            },
            minecraft("post/color_convolve") to { fragment ->
                val color = fragment.sample(0)
                val rows = (0 until 3).map { row -> (0 until 3).sumOf { (color[it] * fragment.float("ColorConfig", row * 16 + it * 4)).toDouble() }.toFloat() }
                saturate(rows.toFloatArray(), 1.8f)
            },
            minecraft("post/bits") to { fragment ->
                val size = fragment.inSize
                val resolution = fragment.float("BitsConfig", 0)
                val mosaic = fragment.float("BitsConfig", 4)
                val cellsX = size.x / mosaic
                val cellsY = size.y / mosaic
                val color = fragment.sample(0, floor(fragment.u * cellsX) / cellsX, floor(fragment.v * cellsY) / cellsY)
                saturate(FloatArray(3) { floor(color[it] * resolution) / resolution }, 1.5f)
            },
            minecraft("post/invert") to { fragment ->
                val color = fragment.sample(0)
                val amount = fragment.float("InvertConfig", 0)
                FloatArray(4) { if (it == 3) 1.0f else color[it] + amount * ((1.0f - color[it]) - color[it]) }
            },
            minecraft("post/spiderclip") to { fragment ->
                val block = "RotScaleConfig"
                val e = scaled(fragment.u, fragment.v, floatArrayOf(fragment.float(block, 0), fragment.float(block, 4)), floatArrayOf(fragment.float(block, 8), fragment.float(block, 12)), fragment.float(block, 16))
                spiderclip(e, fragment.sample(0, e[0], e[1]), fragment.sample(1), FloatArray(4) { fragment.float("SpiderConfig", it * 4) }, FloatArray(4) { fragment.float("SpiderConfig", 16 + it * 4) })
            },
        )
    }
}
