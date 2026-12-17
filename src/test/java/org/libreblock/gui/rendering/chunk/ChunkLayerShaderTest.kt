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

package org.libreblock.gui.rendering.chunk

import org.junit.jupiter.api.Test
import org.libreblock.config.profile.profiles.rendering.textures.TextureFiltering
import org.libreblock.gui.rendering.chunk.mesh.types.ChunkMeshTypes
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ChunkLayerShaderTest {
    private val source = ChunkRenderer::class.java.getResourceAsStream("/assets/libreblock/rendering/shader/terrain/terrain.fsh")!!.use { it.readAllBytes().decodeToString() }

    @Test
    fun `solid and cutout layers are opaque, translucent keeps its alpha`() {
        assertTrue("OPAQUE_LAYER" in ChunkRenderer.layerDefines(ChunkMeshTypes.OPAQUE))
        assertTrue("OPAQUE_LAYER" in ChunkRenderer.layerDefines(ChunkMeshTypes.CUTOUT))
        assertFalse("OPAQUE_LAYER" in ChunkRenderer.layerDefines(ChunkMeshTypes.TRANSLUCENT))
        assertFalse("OPAQUE_LAYER" in ChunkRenderer.layerDefines(ChunkMeshTypes.TEXT))
    }

    @Test
    fun `cutoff thresholds`() {
        assertEquals("0.5f", ChunkRenderer.layerDefines(ChunkMeshTypes.CUTOUT)["ALPHA_CUTOFF"])
        assertEquals("0.1f", ChunkRenderer.layerDefines(ChunkMeshTypes.TRANSLUCENT)["ALPHA_CUTOFF"])
        assertFalse("ALPHA_CUTOFF" in ChunkRenderer.layerDefines(ChunkMeshTypes.OPAQUE))
    }

    @Test
    fun `terrain layers sample through the terrain sampler, text keeps its own`() {
        for (type in listOf(ChunkMeshTypes.OPAQUE, ChunkMeshTypes.CUTOUT, ChunkMeshTypes.TRANSLUCENT)) assertTrue("TERRAIN_SAMPLING" in ChunkRenderer.layerDefines(type))
        assertFalse("TERRAIN_SAMPLING" in ChunkRenderer.layerDefines(ChunkMeshTypes.TEXT))
    }

    @Test
    fun `anisotropy only with anisotropic filtering, capped by the device`() {
        assertEquals(1.0f, ChunkRenderer.anisotropy(TextureFiltering.NONE, 2, 16.0f))
        assertEquals(1.0f, ChunkRenderer.anisotropy(TextureFiltering.RGSS, 3, 16.0f))
        assertEquals(4.0f, ChunkRenderer.anisotropy(TextureFiltering.ANISOTROPIC, 2, 16.0f))
        assertEquals(8.0f, ChunkRenderer.anisotropy(TextureFiltering.ANISOTROPIC, 3, 16.0f))
        assertEquals(2.0f, ChunkRenderer.anisotropy(TextureFiltering.ANISOTROPIC, 3, 2.0f))
    }

    @Test
    fun `only translucent terrain discards fragments behind the water mask`() {
        assertTrue("WATER_MASK" in ChunkRenderer.layerDefines(ChunkMeshTypes.TRANSLUCENT))
        assertFalse("WATER_MASK" in ChunkRenderer.layerDefines(ChunkMeshTypes.OPAQUE))
        assertFalse("WATER_MASK" in ChunkRenderer.layerDefines(ChunkMeshTypes.CUTOUT))
        assertTrue("uWaterMask" in source && "gl_FragCoord.z <= mask" in source)
    }

    @Test
    fun `opaque layers write alpha 1 after the cutoff test`() {
        val cutoff = source.indexOf("discard", source.indexOf("#ifdef ALPHA_CUTOFF"))
        val opaque = source.indexOf("#ifdef OPAQUE_LAYER")
        assertTrue(cutoff >= 0 && opaque > cutoff, "alpha must be forced after the cutoff discard")
        assertEquals(listOf("foutColor.a = 1.0f;", "#endif"), source.substring(opaque).lines().drop(1).take(2).map { it.trim() })
    }
}
