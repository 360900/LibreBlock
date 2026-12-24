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

package org.libreblock.data.physics.spec

import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.physics.spec.MovementSpecUtil.position
import org.libreblock.data.physics.spec.MovementSpecUtil.set
import org.libreblock.data.physics.spec.MovementSpecUtil.spawn
import org.libreblock.data.physics.spec.MovementSpecUtil.tick
import org.libreblock.data.physics.spec.MovementSpecUtil.world
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.survival.BlockSurvival.with
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.physics.parts.climbing.ClimbingPhysics.isClimbing
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.annotations.Test

/** Movement rules of single blocks, with the blocks of the built-in 26.4 table a real server connection uses. */
@Test(groups = ["physics"], dependsOnGroups = ["block"])
class BuiltinBlockMovementIT {

    private fun state(name: String, vararg properties: Pair<String, String>): BlockState = properties.fold(CreativeTestUtil.vanilla.block[minecraft(name)]!!.states.default) { state, (key, value) -> state.with(key, value)!! }

    fun `a sweet berry bush slows the player`() {
        val session = world()
        for (z in -1..3) session[0, 64, z] = state("sweet_berry_bush")
        val player = session.spawn(onGround = true)
        player.tick(2)
        player.input = PlayerMovementInput(forward = true)
        val before = player.physics.position.z
        player.tick(10)
        // each move is the fresh input 0.098 times 0.8, the velocity is cleared
        player.position(0.5, 64.0, before + 10 * 0.098 * 0.8, 1.0E-4)
    }

    private fun climbs(facing: String, open: String, below: String = "ladder"): Boolean {
        val session = world()
        session[0, 64, 0] = state(below, "facing" to "north")
        session[0, 65, 0] = state("oak_trapdoor", "facing" to facing, "open" to open)
        return session.spawn(y = 65.0).physics().isClimbing()
    }

    fun `an open trapdoor over a ladder of the same facing climbs`() {
        assertEquals(climbs("north", "true"), true)
        assertEquals(climbs("south", "true"), false)
        assertEquals(climbs("north", "false"), false)
        assertEquals(climbs("north", "true", "oak_stairs"), false)
    }

    fun `the block table names no class`() {
        // the rules above must not depend on data a real connection does not have
        assertNull(org.libreblock.data.builtin.BlockStateTable.entries()["minecraft:ladder"]!!["class"])
    }
}
