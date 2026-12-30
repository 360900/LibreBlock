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

package org.libreblock.gui.rendering.shader.pack.world

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.particle.mesh.ParticleMeshBuilder
import org.libreblock.gui.rendering.shader.pack.*
import org.libreblock.gui.rendering.shader.pack.PackShaderFamilies.staged
import org.libreblock.gui.rendering.shader.pack.model.PackPlaces
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.util.mesh.uv.PackedUV
import de.bixilon.kutil.collections.primitive.floats.FloatList

/** Draws particles and weather with the shaders of a resource pack. The render state is set by whoever draws. */
class PackParticles(context: RenderContext, private val backend: PackShaderBackend, private val frame: PackFrame, private val programs: (PackShaderVariant) -> PackProgram?) {
    private val vertices = PackVertices(PackShaderFamilies.PARTICLE.stride, 1024)
    private val places = PackPlaces(context)

    private fun program(variants: List<PackShaderVariant>) = variants.getOrNull(backend.stage)?.let(programs)

    private fun world() = frame.world().also {
        frame.fog()
        frame.lightmap()
    }

    /** The quads of [texture] from [start] on */
    private class Run(val texture: PackSampled, val start: Int) {
        var quads = 0
    }

    /** Draws the billboards that [data] holds in the layout of [ParticleMeshBuilder]; all their sprites are in one atlas. Nothing is drawn if one of them can not be. */
    fun draw(data: FloatList, translucent: Boolean): Boolean {
        val program = program(if (translucent) TRANSLUCENT else OPAQUE) ?: return false
        val places = places.get()
        val origin = world()
        val floats = ParticleMeshBuilder.ParticleMeshStruct.floats
        val runs = ArrayList<Run>(1)
        vertices.clear()
        vertices.ensure(data.size / (4 * floats))
        for (offset in 0 until data.size step floats) {
            val place = places[data[offset + 4].toRawBits()] ?: return false
            if (offset % (4 * floats) == 0) {
                if (runs.lastOrNull()?.texture != place.texture) runs += Run(place.texture, vertices.quads)
                runs.last().quads++
            }
            val uv = PackedUV(data[offset + 3])
            vertices.add(data[offset] - origin.x, data[offset + 1] - origin.y, data[offset + 2] - origin.z)
            vertices.add(place.u(uv.u))
            vertices.add(place.v(uv.v))
            vertices.add(PackVertices.color(data[offset + 5].toRawBits()))
            vertices.add(data[offset + 6].toRawBits())
        }
        if (runs.isEmpty()) return true
        if (runs.any { !backend.ready(program, it.texture) }) return false
        val part = backend.upload(listOf(vertices)).single()
        return runs.drawn { backend.draw(program, it.texture, part, null, it.start, it.quads) }
    }

    /** Draws the [rain], then the [snow]; nothing is drawn if one of them can not be */
    fun draw(rain: Sheets?, snow: Sheets?): Boolean {
        val program = program(WEATHER) ?: return false
        val origin = world()
        val sheets = listOfNotNull(rain, snow).filter { it.quads > 0 }.map { sheets ->
            val end = sheets.texture.transformUV(Vec2f(1.0f, 1.0f))
            Pair(sheets, PackTexture(sheets.texture.shaderId, width = end.x, height = end.y, repeat = true))
        }
        if (sheets.any { (_, texture) -> !backend.ready(program, texture) }) return false
        return sheets.drawn { (sheets, texture) ->
            vertices.clear()
            sheets.write(vertices, origin.x, origin.y, origin.z)
            backend.shape(program, texture, vertices.data, sheets.quads * 4, PackShape.QUADS)
        }
    }

    /** The corners of weather sheets with one [texture] */
    class Sheets(val texture: Texture) {
        private var data = FloatArray(64 * 4 * FLOATS)
        private var size = 0
        val quads get() = size / (4 * FLOATS)

        fun add(x: Float, y: Float, z: Float, u: Float, v: Float, alpha: Float, block: Int, sky: Int) {
            if (size + FLOATS > data.size) data = data.copyOf(data.size * 2)
            data[size++] = x
            data[size++] = y
            data[size++] = z
            data[size++] = u
            data[size++] = v
            data[size++] = Float.fromBits(PackVertices.color(-0x100 or (alpha * 255.0f).toInt().coerceIn(0, 0xFF)))
            data[size++] = Float.fromBits((block shl 4) or (sky shl 20))
        }

        fun write(vertices: PackVertices, x: Float, y: Float, z: Float) {
            vertices.ensure(quads)
            for (offset in 0 until size step FLOATS) {
                vertices.add(data[offset] - x, data[offset + 1] - y, data[offset + 2] - z)
                for (index in 3 until FLOATS) vertices.add(data[offset + index])
            }
        }
    }

    companion object {
        private const val FLOATS = 7
        private val OPAQUE = PackShaderFamilies.PARTICLES.staged("particles_opaque")
        private val TRANSLUCENT = PackShaderFamilies.PARTICLES.staged("particles_translucent")
        private val WEATHER = PackShaderFamilies.PARTICLES.staged("particles_weather")
    }
}
