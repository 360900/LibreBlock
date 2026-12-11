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


package org.libreblock.gui.rendering.entities.renderer.decoration

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.direction.Directions
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.Lcg48
import org.libreblock.gui.rendering.entities.renderer.decoration.SpriteEntityLogic.ExperienceOrb
import org.libreblock.gui.rendering.entities.renderer.decoration.SpriteEntityLogic.Lightning
import org.libreblock.gui.rendering.entities.renderer.decoration.SpriteEntityLogic.Painting
import kotlin.test.Test
import kotlin.test.assertEquals

/** Experience orb, painting and lightning bolt geometry of rendering/entity-models behaviors 84 and 85. */
class SpriteEntityTest {

    @Test
    fun experienceOrb() {
        assertEquals(10, ExperienceOrb.icon(2477))
        assertEquals(9, ExperienceOrb.icon(2476))
        assertEquals(8, ExperienceOrb.icon(617))
        assertEquals(1, ExperienceOrb.icon(3))
        assertEquals(0, ExperienceOrb.icon(2))
        assertEquals(Pair(0.5f, 0.5f), ExperienceOrb.uv(10))
        assertEquals(Pair(0.75f, 0.0f), ExperienceOrb.uv(3))
        assertEquals(Triple(127, 255, 3), ExperienceOrb.colour(0.0f))
        assertEquals(15, ExperienceOrb.blockLight(10))
        assertEquals(10, ExperienceOrb.blockLight(3))
        assertEquals(0.15f, ExperienceOrb.SHADOW)
        assertEquals(0.75f, ExperienceOrb.SHADOW_STRENGTH)
    }

    @Test
    fun painting() {
        assertEquals(0.0f, Painting.yaw(Directions.EAST) + 90.0f)
        assertEquals(180.0f, Painting.yaw(Directions.SOUTH))
        assertEquals(0.0f, Painting.yaw(Directions.NORTH))
        assertEquals(Painting.Cell(-1.0f, 0.0f, -0.5f, 0.5f, 1.0f, 0.5f, 1.0f, 0.0f), Painting.cell(0, 0, 2, 1))
        assertEquals(Painting.Cell(0.0f, 1.0f, 0.0f, 1.0f, 0.5f, 0.0f, 0.5f, 0.0f), Painting.cell(1, 1, 2, 2))
        val position = Vec3d(10.5, 64.5, 20.03125)
        assertEquals(BlockPosition(10, 64, 20), Painting.light(position, Directions.NORTH, 0, 0, 2, 1))
        assertEquals(BlockPosition(11, 64, 20), Painting.light(position, Directions.NORTH, 1, 0, 2, 1))
        assertEquals(BlockPosition(10, 64, 20), Painting.light(position, Directions.SOUTH, 1, 0, 2, 1))
        assertEquals(BlockPosition(11, 64, 20), Painting.light(position, Directions.SOUTH, 0, 0, 2, 1))
        assertEquals(BlockPosition(10, 65, 19), Painting.light(position, Directions.WEST, 1, 1, 2, 2))
    }

    @Test
    fun generatorSeeded1660() {
        val random = Lcg48(1660L)
        assertEquals(25214902289L, random.state)
        assertEquals(1256555755, random.next(31))
        assertEquals(164699275963720L, random.state)
        assertEquals(0, Lcg48(1660L).nextInt(7))
    }

    @Test
    fun lightningLayer2() {
        val segments = Lightning.segments(1660L)
        assertEquals(4 * (8 + 3 + 3), segments.size)
        val trunk = segments.single { it.layer == 2 && it.branch == 0 && it.index == 7 }
        assertEquals(0.85f, trunk.upperRadius, 1e-6f)
        assertEquals(0.8f, trunk.lowerRadius, 1e-6f)
        for (side in segments.filter { it.layer == 2 && it.branch != 0 }) {
            assertEquals(0.5f, side.upperRadius, 1e-6f)
            assertEquals(0.5f, side.lowerRadius, 1e-6f)
        }
        assertEquals(listOf(6, 5, 4), segments.filter { it.layer == 0 && it.branch == 1 }.map { it.index })
        assertEquals(listOf(5, 4, 3), segments.filter { it.layer == 0 && it.branch == 2 }.map { it.index })
        val quads = Lightning.quads(trunk)
        assertEquals(4, quads.size)
        for (quad in quads) {
            assertEquals(112.0f, quad[0].y); assertEquals(128.0f, quad[1].y); assertEquals(128.0f, quad[2].y); assertEquals(112.0f, quad[3].y)
        }
        assertEquals(trunk.lowerX - 0.8f, quads[0][0].x, 1e-5f)
        assertEquals(trunk.upperZ - 0.85f, quads[0][1].z, 1e-5f)
    }

    @Test
    fun lightningTrunkStartsAtMinusTheFinalOffset() {
        for (seed in listOf(0L, 1660L, -42L, 123456789L)) {
            val (offsets, final) = Lightning.offsets(seed)
            assertEquals(0.0f, offsets[7][0]); assertEquals(0.0f, offsets[7][1])
            for (segment in Lightning.segments(seed).filter { it.branch == 0 && it.index == 7 }) {
                assertEquals(-final[0], segment.upperX)
                assertEquals(-final[1], segment.upperZ)
            }
        }
    }
}
