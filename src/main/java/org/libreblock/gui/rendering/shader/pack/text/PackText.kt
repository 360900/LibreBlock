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
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.camera.arm.HandFog
import org.libreblock.gui.rendering.shader.pack.*
import org.lwjgl.BufferUtils
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/** Draws text with the text shader of a resource pack. It exists while the selected packs supply a file of that shader, everything draws with the client's own shaders otherwise. */
class PackText(private val context: RenderContext, private val backend: PackShaderBackend, private val programs: (PackShaderVariant) -> PackProgram?) {
    private var globals: ByteBuffer? = null
    private var fog: ByteBuffer? = null
    private var worldProjection: ByteBuffer? = null
    private var worldView: ByteBuffer? = null
    private var interfaceProjection: ByteBuffer? = null
    private var interfaceSize = Vec2f.EMPTY
    private var light = false
    private val scratch = PackTextVertices(256)
    private val lightmap = BufferUtils.createByteBuffer(LightLevel.LEVELS * LightLevel.LEVELS * 4)
    private var lit: ByteArray? = null

    /** A new frame starts: its camera, fog, time and light are other ones */
    fun frame() {
        globals = null
        fog = null
        worldProjection = null
        worldView = null
        light = false
    }

    private fun texture(page: Int) = PackTexture(page, context.textures.font.intensity(page))

    private fun globals() {
        val session = context.session != null && context.cameraOrNull != null
        backend.set(PackBlock.GLOBALS, globals ?: context.framebuffer.post.globals(session).also { globals = it })
    }

    /** Draws [quads] quads of [vertices], which are in GUI pixels, on an interface of [size] GUI pixels; false if they can not be drawn this way */
    fun draw(vertices: IntArray, first: Int, quads: Int, page: Int, size: Vec2f, scissor: PackScissor?): Boolean {
        val texture = texture(page)
        val program = programs(if (texture.intensity) INTERFACE_INTENSITY else INTERFACE) ?: return false
        globals()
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
        if (stage != 0 && (seeThrough || WORLD.any { programs(it.transparent[stage - 1]) == null })) return false
        val camera = context.camera.matrix
        globals()
        val rotation = HandFog.rotation(camera.viewMatrix)
        backend.set(PackBlock.PROJECTION, if (hand != null) PackShaderBlocks.projection(hand * rotation.transpose()) else worldProjection ?: PackShaderBlocks.projection(camera.projectionMatrix).also { worldProjection = it })
        backend.set(PackBlock.TRANSFORMS, worldView ?: PackShaderBlocks.transforms(rotation).also { worldView = it })
        if (!seeThrough) {
            backend.set(PackBlock.FOG, fog ?: PackShaderBlocks.fog(context.camera.fog.state).also { fog = it })
            lightmap()
        }
        val origin = if (hand != null) Vec3f.EMPTY else camera.position
        var drawn = true
        var current = -1
        scratch.clear()
        for (text in texts) for (run in text.runs) {
            if (page != null && run.page != page) continue
            if (run.page != current && scratch.quads > 0) drawn = flush(current, stage, seeThrough) && drawn
            current = run.page
            pose(text.data, run, matrix, origin, light, tint)
        }
        return (scratch.quads == 0 || flush(current, stage, seeThrough)) && drawn
    }

    /** Draws the quads that are posed, which are on [page] */
    private fun flush(page: Int, stage: Int, seeThrough: Boolean): Boolean {
        val texture = texture(page)
        val variant = if (seeThrough) if (texture.intensity) INTERFACE_INTENSITY else INTERFACE else WORLD[if (texture.intensity) 1 else 0].let { if (stage == 0) it.solid else it.transparent[stage - 1] }
        val drawn = programs(variant)?.let { backend.draw(it, texture, scratch.data, 0, scratch.quads) } == true
        scratch.clear()
        return drawn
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

    private fun lightmap() {
        if (light) return
        light = true
        val source = context.light.map.buffer.buffer.data
        val pixels = ByteArray(LightLevel.LEVELS * LightLevel.LEVELS * 4) { if (it % 4 == 3) -1 else (source.get(it).coerceIn(0.0f, 1.0f) * 255.0f).roundToInt().toByte() }
        if (lit?.contentEquals(pixels) == true) return
        lit = pixels
        backend.lightmap(lightmap.clear().put(pixels).flip())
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
        val INTERFACE = PackShaderVariant("interface", emptyMap(), INPUTS, BLOCKS, listOf("Sampler0"))
        val INTERFACE_INTENSITY = PackShaderVariant("interface, intensity", INTENSITY, INPUTS, BLOCKS, listOf("Sampler0"))

        /** Text in the world, colour then intensity */
        val WORLD = listOf("world" to AFFECTED, "world, intensity" to AFFECTED + INTENSITY).map { (name, defines) ->
            WorldVariant(PackShaderVariant(name, defines, INPUTS + PackTextVertices.LIGHT, BLOCKS + PackBlock.FOG, listOf("Sampler0", "Sampler2")))
        }

        val FAMILY = PackShaderFamily(
            "text",
            minecraft("shaders/core/text.vsh"),
            minecraft("shaders/core/text.fsh"),
            PackTextVertices.STRIDE,
            listOf(INTERFACE, INTERFACE_INTENSITY) + WORLD.map { it.solid } + WORLD.flatMap { it.transparent },
        )

        /** The `UV2` of [light] */
        fun light(light: LightLevel) = (light.block shl 4) or (light.sky shl 20)
    }
}
