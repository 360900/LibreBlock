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

package org.libreblock.gui.rendering.shader.pack.text

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.shader.pack.*
import java.nio.ByteBuffer

/** Draws text with the text shader of a resource pack. It exists while the selected packs supply a file of that shader, everything draws with the client's own shaders otherwise. */
class PackText(private val context: RenderContext, private val backend: PackShaderBackend, private val frame: PackFrame, private val programs: (PackShaderVariant) -> PackProgram?) {
    private var interfaceProjection: ByteBuffer? = null
    private var interfaceSize = Vec2f.EMPTY
    private val scratch = PackTextVertices(256)

    private fun texture(page: Int) = PackTexture(page, context.textures.font.intensity(page))

    /** Draws [quads] quads of [vertices], which are in GUI pixels, on an interface of [size] GUI pixels; false if they can not be drawn this way */
    fun draw(vertices: IntArray, first: Int, quads: Int, page: Int, size: Vec2f, scissor: PackScissor?): Boolean {
        val texture = texture(page)
        val program = programs(if (texture.intensity) INTERFACE_INTENSITY else INTERFACE) ?: return false
        frame.globals()
        backend.batch = PackBatch.INTERFACE
        var projection = interfaceProjection
        if (projection == null || size != interfaceSize) {
            projection = PackShaderBlocks.projection(PackShaderBlocks.ortho(size, context.system.zeroToOneDepth))
            interfaceProjection = projection
            interfaceSize = size
        }
        backend.set(PackBlock.PROJECTION, projection)
        backend.set(PackBlock.TRANSFORMS, INTERFACE_VIEW)
        return backend.draw(program, texture, vertices, first, quads, scissor)
    }

    /**
     * Draws [texts] one after the other, only their quads on [page] if it is set, under [matrix] relative to the camera offset, with [light] as in `UV2` and all colours multiplied by [tint].
     * With [hand], the view and projection of the first-person pass, [matrix] is relative to the camera. False if they can not be drawn this way.
     */
    fun draw(texts: List<PackTextQuads>, page: Int?, matrix: Mat4f, light: Int, seeThrough: Boolean, tint: RGBColor? = null, hand: Mat4f? = null): Boolean {
        val stage = backend.stage
        if (stage != 0 && seeThrough) return false
        val runs = texts.flatMap { text -> text.runs.filter { page == null || it.page == page }.map { Pair(text.data, it) } }
        if (runs.isEmpty()) return true
        val origin = frame.world(hand)
        if (!seeThrough) {
            frame.fog()
            frame.lightmap()
        }
        val textures = runs.map { (_, run) -> run.page }.distinct().associateWith(::texture)
        val programs = textures.values.map { it.intensity }.distinct().associateWith { programs(variant(it, stage, seeThrough)) }
        if (textures.values.any { texture -> programs[texture.intensity].let { it == null || !backend.ready(it, texture) } }) {
            backend.skip(runs.sumOf { (_, run) -> run.quads } * 4, PackTextVertices.STRIDE)
            return false
        }
        val pages = ArrayList<MutableList<Pair<FloatArray, PackTextQuads.Run>>>() // neighbours on one page are one draw
        for (run in runs) if (pages.lastOrNull()?.last()?.second?.page == run.second.page) pages.last() += run else pages += arrayListOf(run)
        return pages.drawn { page ->
            scratch.clear()
            for ((data, run) in page) pose(data, run, matrix, origin, light, tint)
            val texture = textures.getValue(page.first().second.page)
            backend.draw(programs[texture.intensity]!!, texture, scratch.data, 0, scratch.quads)
        }
    }

    private fun variant(intensity: Boolean, stage: Int, seeThrough: Boolean): PackShaderVariant {
        if (seeThrough) return if (intensity) INTERFACE_INTENSITY else INTERFACE
        return WORLD[if (intensity) 1 else 0].let { if (stage == 0) it.solid else it.transparent[stage - 1] }
    }

    private fun pose(data: FloatArray, run: PackTextQuads.Run, matrix: Mat4f, origin: Vec3f, light: Int, tint: RGBColor?) {
        val start = run.first * 4 * PackTextQuads.FLOATS
        for (vertex in start until start + run.quads * 4 * PackTextQuads.FLOATS step PackTextQuads.FLOATS) {
            val x = data[vertex]
            val y = data[vertex + 1]
            val z = data[vertex + 2]
            var color = data[vertex + PackTextQuads.COLOR].toRawBits()
            if (tint != null) color = RGBAColor(color).let { RGBAColor(it.red * tint.red / 0xFF, it.green * tint.green / 0xFF, it.blue * tint.blue / 0xFF, it.alpha).rgba }
            scratch.add(
                matrix[0, 0] * x + matrix[0, 1] * y + matrix[0, 2] * z + matrix[0, 3] - origin.x,
                matrix[1, 0] * x + matrix[1, 1] * y + matrix[1, 2] * z + matrix[1, 3] - origin.y,
                matrix[2, 0] * x + matrix[2, 1] * y + matrix[2, 2] * z + matrix[2, 3] - origin.z,
                data[vertex + 3], data[vertex + 4], color, light,
            )
        }
    }

    /** A variant in the world and what it is in the three stages of the improved transparency pass */
    class WorldVariant(val solid: PackShaderVariant) {
        val transparent = List(TRANSPARENCY_STAGES) { solid.transparent(it + 1) }
    }

    companion object {
        private const val TRANSPARENCY_STAGES = 3
        private val INPUTS = listOf(PackTextVertices.POSITION, PackTextVertices.COLOR, PackTextVertices.UV)
        private val BLOCKS = listOf(PackBlock.GLOBALS, PackBlock.PROJECTION, PackBlock.TRANSFORMS)
        private val INTENSITY = mapOf("IS_GRAYSCALE" to "")
        private val AFFECTED = mapOf("AFFECTED_BY_FOG_AND_LIGHT" to "")
        private val INTERFACE_VIEW = PackShaderBlocks.transforms(Mat4f().translate(0.0f, 0.0f, PackShaderBlocks.INTERFACE_DEPTH))

        /** The interface and text seen through blocks */
        val INTERFACE = PackShaderVariant("text_interface", emptyMap(), INPUTS, BLOCKS, listOf("Sampler0"), pipelines = 2)
        val INTERFACE_INTENSITY = PackShaderVariant("text_interface_intensity", INTENSITY, INPUTS, BLOCKS, listOf("Sampler0"), pipelines = 2)

        /** What menus draw without a world */
        val MENU = setOf(INTERFACE, INTERFACE_INTENSITY)

        /** Text in the world, colour then intensity */
        val WORLD = listOf("text_world" to AFFECTED, "text_world_intensity" to AFFECTED + INTENSITY).map { (name, defines) ->
            WorldVariant(PackShaderVariant(name, defines, INPUTS + PackTextVertices.LIGHT, BLOCKS + PackBlock.FOG, listOf("Sampler0", "Sampler2"), pipelines = 2))
        }

        val FAMILY = PackShaderFamily(
            "text",
            PackTextVertices.STRIDE,
            listOf(INTERFACE, INTERFACE_INTENSITY) + WORLD.map { it.solid } + WORLD.flatMap { it.transparent },
        )
    }
}
