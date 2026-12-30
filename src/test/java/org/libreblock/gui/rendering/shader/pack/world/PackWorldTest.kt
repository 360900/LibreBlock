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

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.junit.jupiter.api.Test
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.environment.EnvColor
import org.libreblock.gui.rendering.chunk.mesh.types.ChunkMeshTypes
import org.libreblock.gui.rendering.light.updater.normal.LightTexture
import org.libreblock.gui.rendering.shader.pack.PackShaderFamilies
import org.libreblock.gui.rendering.shader.pack.PackVertices
import org.libreblock.gui.rendering.sky.clouds.CloudGrid
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PackWorldTest {
    /** The corner that `clouds.vsh` reads for [id] from the three bytes at the start of [face] */
    private fun corner(face: ByteArray, id: Int): Vec3f {
        val table = PackWorldTest::class.java.getResourceAsStream("/assets/minecraft/shaders/core/clouds.vsh")!!.reader().readText().substringAfter("vec3[24](").substringBefore(");")
        val corners = Regex("""vec3\(([\d.]+), ([\d.]+), ([\d.]+)\)""").findAll(table).map { match -> match.groupValues.drop(1).map { it.toFloat() } }.toList()
        assertEquals(24, corners.size)
        val flags = face[2].toInt()
        val corner = if (flags and (1 shl 4) != 0) 3 - (id and 3) else id and 3
        val (x, y, z) = corners[(flags and 7) * 4 + corner]
        return Vec3f(x, y, z)
    }

    @Test
    fun `the first corner of a cloud's top, seen from outside and inside`() {
        assertEquals(Vec3f(0.0f, 1.0f, 0.0f), corner(PackSky.face(0, 0, CloudGrid.Face.TOP, inside = false, top = false), 0))
        assertEquals(Vec3f(1.0f, 1.0f, 0.0f), corner(PackSky.face(0, 0, CloudGrid.Face.TOP, inside = true, top = false), 0))
    }

    @Test
    fun `all cloud corners are those of the client's own mesh`() {
        for (face in CloudGrid.Face.entries) for (id in 0 until 4) {
            val (x, y, z) = face.corners[id].toList()
            assertEquals(Vec3f(x, y, z), corner(PackSky.face(0, 0, face, inside = false, top = false), id), "$face $id")
        }
    }

    @Test
    fun `the place of a cloud cell`() {
        for (cell in listOf(0, 1, 2, 171, 255, -1, -2, -3, -171, -255)) {
            val (x, z, flags) = PackSky.face(cell, -cell, CloudGrid.Face.EAST, inside = false, top = false).map { it.toInt() }
            assertEquals(cell, (x shl 1) or ((flags shr 7) and 1))
            assertEquals(-cell, (z shl 1) or ((flags shr 6) and 1))
            assertEquals(5, flags and 7)
        }
        assertContentEquals(byteArrayOf(0, 0, 0x20), PackSky.face(0, 0, CloudGrid.Face.BOTTOM, inside = false, top = true))
    }

    @Test
    fun `flat clouds have one face a cell, fancy ones those the mesh has`() {
        val texture = CloudGrid.CloudTexture(8, 8) { x, z -> if (x == 3 && z == 3) 0xFF else 0 }
        assertEquals(3, PackSky.faces(texture, 3, 3, 2, CloudGrid.Relation.BELOW, fancy = false).data.size)
        // bottom, no sides at the middle, six from inside
        assertEquals(7 * 3, PackSky.faces(texture, 3, 3, 2, CloudGrid.Relation.BELOW, fancy = true).data.size)
        assertEquals(0, PackSky.faces(texture, 6, 6, 1, CloudGrid.Relation.BELOW, fancy = true).data.size)
    }

    @Test
    fun `the lightmap block`() {
        val inputs = LightTexture.Inputs(0.1f, EnvColor(0.5f, 0.6f, 0.7f), EnvColor(0.8f, 0.9f, 1.0f), EnvColor(0.15f, 0.25f, 0.35f), EnvColor(0.45f, 0.55f, 0.65f), 0.2f, 0.3f, 0.4f, 0.05f, 1.4f)
        val data = PackSky.lightmapInfo(inputs)
        val floats = List(data.limit() / 4) { data.getFloat(it * 4) }
        assertEquals(listOf(0.1f, 1.4f, 0.2f, 0.4f, 0.3f, 0.05f), floats.subList(0, 6))
        assertEquals(listOf(0.8f, 0.9f, 1.0f), floats.subList(8, 11))
        assertEquals(listOf(0.5f, 0.6f, 0.7f), floats.subList(12, 15))
        assertEquals(listOf(0.15f, 0.25f, 0.35f), floats.subList(16, 19))
        assertEquals(listOf(0.45f, 0.55f, 0.65f), floats.subList(20, 23))
    }

    @Test
    fun `the terrain variant`() {
        fun name(type: ChunkMeshTypes, mask: Boolean = false, sky: Boolean = false, clouds: Boolean = false, stage: Int = 0) = PackTerrain.variant(type, mask, sky, clouds, stage)?.name
        assertEquals("terrain_solid", name(ChunkMeshTypes.OPAQUE))
        assertEquals("terrain_solid_improved_fog", name(ChunkMeshTypes.OPAQUE, sky = true))
        assertEquals("terrain_cutout_improved_fog_with_clouds", name(ChunkMeshTypes.CUTOUT, sky = true, clouds = true))
        assertNull(name(ChunkMeshTypes.CUTOUT, stage = 1))
        assertNull(name(ChunkMeshTypes.TEXT))
        for (mask in listOf(false, true)) for (sky in listOf(false, true)) for (clouds in listOf(false, true)) for (stage in 0..3) {
            val variant = PackTerrain.variant(ChunkMeshTypes.TRANSLUCENT, mask, sky, clouds, stage)!!
            assertTrue(variant in PackShaderFamilies.TERRAIN.variants)
            assertEquals(stage, variant.stage)
            assertEquals(mask, "CHECK_WATER_MASK" in variant.defines)
            val color = stage == 0 || stage == 3
            assertEquals(sky && color, "IMPROVED_FOG" in variant.defines)
            assertEquals(clouds && color, "CLOUDS_IN_FOG" in variant.defines)
            assertEquals("0.1", variant.defines["ALPHA_CUTOUT"])
        }
        for ((type, layer) in listOf(ChunkMeshTypes.OPAQUE to "solid", ChunkMeshTypes.CUTOUT to "cutout", ChunkMeshTypes.TRANSLUCENT to "translucent")) for (sky in listOf(false, true)) for (clouds in listOf(false, true)) for (mask in listOf(false, true)) {
            val variant = PackTerrain.variant(type, mask, sky, clouds, stage = 0)!!
            assertEquals("terrain_$layer${if (sky) "_improved_fog" else ""}${if (clouds) "_with_clouds" else ""}", variant.name)
            assertEquals(mask && layer == "translucent", "CHECK_WATER_MASK" in variant.defines)
        }
    }

    @Test
    fun `an outline line is a quad with both sides of the start, then of the end`() {
        val vertices = PackVertices(PackShaderFamilies.LINE.stride)
        PackLines.add(vertices, floatArrayOf(10.0f, 5.0f, 3.0f, 10.0f, 7.0f, 3.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f), Vec3f(8.0f, 5.0f, 4.0f), RGBAColor(0x11, 0x22, 0x33, 0x66), 2.5f)
        assertEquals(1, vertices.quads) // a line without a length has no direction
        for (vertex in 0 until 4) {
            val (x, y, z, color, normal) = vertices.data.slice(vertex * 6 until vertex * 6 + 5)
            assertEquals(Vec3f(2.0f, if (vertex < 2) 0.0f else 2.0f, -1.0f), Vec3f(Float.fromBits(x), Float.fromBits(y), Float.fromBits(z)))
            assertEquals(0x66332211, color)
            assertEquals(0x007F00, normal)
            assertEquals(2.5f, Float.fromBits(vertices.data[vertex * 6 + 5]))
        }
    }
}
