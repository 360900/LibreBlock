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

package org.libreblock.gui.rendering

import com.sun.management.ThreadMXBean
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.registries.blocks.flags.StateFlags
import org.libreblock.data.registries.blocks.shapes.FULL_SHAPE
import org.libreblock.data.registries.blocks.shapes.shape
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.container.palette.PalettedArray
import org.libreblock.data.world.environment.AttributeMap
import org.libreblock.data.world.environment.Environment
import org.libreblock.data.world.environment.WeatherSheets
import org.libreblock.gui.rendering.chunk.sections.SectionGraph
import org.libreblock.gui.rendering.entities.model.code.EntityShadowPieces
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerModelMeshBuilder
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.AllocationRate
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import java.lang.management.ManagementFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** What runs every frame, every tick or for every section allocates its result, not its intermediate steps. */
class HotPathAllocationTest {
    private val threads = ManagementFactory.getThreadMXBean() as ThreadMXBean
    private var sink: Any? = null

    private fun assertAllocates(limit: Long, runs: Int = 1000, action: () -> Any?) {
        check(threads.currentThreadAllocatedBytes >= 0L)
        fun allocated(): Long {
            val before = threads.currentThreadAllocatedBytes
            repeat(runs) { sink = action() }
            return (threads.currentThreadAllocatedBytes - before) / runs
        }
        allocated()
        val bytes = allocated()
        assertTrue(bytes <= limit, "$bytes bytes per call, not $limit")
    }

    @Test
    fun `biome lookups do not box their coordinates`() {
        val maps = Array<AttributeMap>(3) { emptyMap() }
        assertAllocates(2048) { Environment.sampleSources(Vec3d(1000.0, 2000.0, 3000.0)) { x, _, _ -> maps[Math.floorMod(x shr 2, 3)] } }
    }

    @Test
    fun `packing a uniform section`() {
        val values = arrayOfNulls<Any>(4096).also { it.fill("stone") }
        val biomes = arrayOfNulls<Any>(64).also { it.fill("plains") }
        assertAllocates(1024) { PalettedArray.of(values); PalettedArray.of(biomes) }
    }

    @Test
    fun `light of a weather column`() {
        val color = floatArrayOf(0.1f, 0.2f, 0.3f)
        val texel = { _: Int, _: Int -> color }
        assertAllocates(32) { WeatherSheets.light(7, 11, texel) }
    }

    @Test
    fun `corners of a shadow piece`() {
        val piece = EntityShadowPieces.pieces(0.5, 64.0, 0.5, 0.0, 0.5f, 1.0f, 0.0f, { if (it.y == 63) AABB.BLOCK else null }, { if (it.y == 63) 0 else 15 }).first()
        assertAllocates(96) { EntityShadowPieces.quad(piece, 0.5, 64.0, 0.5, 0.5f) }
    }

    @Test
    fun `render part of a model part`() {
        assertAllocates(0) { PlayerModelMeshBuilder.part("body.right_arm.right_sleeve") }
    }

    @Test
    fun `parsing an identifier`() {
        assertAllocates(160) { ResourceLocation.of("minecraft:custom_name") }
    }

    @Test
    fun `name of a texture file`() {
        val sprite = ResourceLocation("minecraft", "entity/pig/temperate_pig")
        assertEquals(ResourceLocation("minecraft", "textures/entity/pig/temperate_pig.png"), sprite.texture())
        val file = sprite.texture()
        assertAllocates(0) { file.texture() }
        assertAllocates(360) { sprite.texture() }
    }

    @Test
    fun `outline bounds of a full block`() {
        assertEquals(AABB.BLOCK, FULL_SHAPE.shape())
        assertAllocates(112) { StateFlags.bounds(FULL_SHAPE.shape()) }
    }

    @Test
    fun `allocation rate between two samples`() {
        val rate = AllocationRate()
        rate.sample(Long.MAX_VALUE, 0L, 0L) // the next one is never due
        assertAllocates(16, runs = 100) { rate.sample() }
    }

    @Test
    fun `the section search gets the visibility unboxed`() {
        val visibility = SectionGraph.Source::class.java.methods.single { it.name.startsWith("visibility") }
        assertEquals(Long::class.javaPrimitiveType, visibility.returnType)
    }
}
