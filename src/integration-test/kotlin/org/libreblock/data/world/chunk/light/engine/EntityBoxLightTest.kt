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

package org.libreblock.data.world.chunk.light.engine

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.entities.animal.Strider
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.World
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.GLASS
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.STONE
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.state
import org.libreblock.data.world.chunk.light.engine.LightEngineTestUtil.w
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.entities.model.code.EntityLight
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.*
import kotlin.random.Random

/** The light of a strider while the glass and lava around it go away, and in a solid block. */
@Test(groups = ["light"])
class EntityBoxLightTest {
    private val lava get() = state("lava")

    private fun cells(sky: Int) = (7..11).flatMap { x -> (sky..sky + 4).flatMap { y -> (7..11).map { z -> BlockPosition(x, y, z) } } }

    private fun shell(position: BlockPosition, base: Int) = position.x == 7 || position.x == 11 || position.z == 7 || position.z == 11 || position.y == base || position.y == base + 4

    private fun build(world: World, base: Int) {
        for (cell in cells(base)) world[cell] = if (shell(cell, base)) GLASS else lava
        world.lightTasks.frame()
    }

    private fun strider(world: World, y: Double): Strider {
        val type = world.session.registries.entityType[minecraft("strider")]!!.copy(height = 1.7f, eyeHeight = 1.445f)
        val strider = type.build(world.session, Vec3d(9.5, y, 9.5), EntityRotation.EMPTY, null, UUID.randomUUID())!! as Strider
        strider.init()
        return strider
    }

    private fun Strider.light() = EntityLight.light(this, 1.0f, session.world::getLight)

    fun `a strider in a box is lit by the lava, then by the sky, in any order of removal`() {
        for (base in listOf(1, 13)) for (seed in 0 until 12) {
            val world = w()
            build(world, base)
            val strider = strider(world, base + 1.0)
            assertEquals(strider.light().block, 15, "base $base")
            strider.handleEvent(3)
            val random = Random(seed)
            val cells = cells(base).shuffled(random)
            for (cell in cells) {
                world[cell] = null
                if (random.nextInt(4) != 0) continue
                world.lightTasks.frame()
                val light = strider.light()
                assertTrue(light.block > 0 || light.sky > 0, "base $base, seed $seed: dark at $cell")
            }
            world.lightTasks.frame()
            assertEquals(strider.light(), LightLevel(0, 15), "base $base, seed $seed")
            for (cell in cells) assertEquals(world.getLight(cell), LightLevel(0, 15), "base $base, seed $seed, $cell")
        }
    }

    fun `a dying strider keeps its eye height, so its probe does not sink into the floor`() {
        val world = w()
        val strider = strider(world, 1.0)
        val eye = strider.eyeHeight
        strider.handleEvent(3)
        assertEquals(strider.pose, Poses.DYING)
        assertEquals(strider.eyeHeight, eye)
        assertEquals(EntityLight.cell(strider, 1.0f, world::getLight), BlockPosition(9, 2, 9))
        assertEquals(strider.light(), LightLevel(0, 15))
    }

    fun `a strider whose eyes are in an opaque block is dark, and lit again once the block is gone`() {
        val world = w()
        val strider = strider(world, 1.0)
        strider.handleEvent(3)
        world[BlockPosition(9, 2, 9)] = STONE
        world.lightTasks.frame()
        assertEquals(strider.light(), LightLevel(0, 0))
        world[BlockPosition(9, 2, 9)] = null
        world.lightTasks.frame()
        assertEquals(strider.light(), LightLevel(0, 15))
    }
}
