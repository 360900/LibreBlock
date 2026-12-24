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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.vehicle.boat.Boat
import org.libreblock.data.physics.spec.MovementSpecUtil.FLOOR
import org.libreblock.data.physics.spec.MovementSpecUtil.set
import org.libreblock.data.physics.spec.MovementSpecUtil.spawn
import org.libreblock.data.physics.spec.MovementSpecUtil.state
import org.libreblock.data.physics.spec.MovementSpecUtil.tick
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.wawla.BlockWawlaProvider
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.WorldTestUtil.fill
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.physics.parts.climbing.ClimbingPhysics.isClimbing
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Movement and display rules of blocks from the built-in 26.4 table, which names no class. */
@Test(groups = ["physics"], dependsOnGroups = ["block"])
class BuiltinBlockMovementIT {

    private fun world(): PlaySession {
        val session = createSession(2)
        session.registries.parent = CreativeTestUtil.vanilla
        session.world.fill(BlockPosition(-16, 63, -16), BlockPosition(15, 63, 15), session.state("stone"))
        return session
    }

    fun `a berry bush slows a falling player`() {
        val session = world()
        session[0, 64, 0] = session.state("sweet_berry_bush")
        val player = session.spawn(y = 64.5)
        player.tick(2)
        assertEquals(player.physics.position.y, 64.5 - 0.0784000015258789 * 0.75, 1.0E-9)
    }

    fun `an open trapdoor above a ladder climbs`() {
        val session = world()
        val trapdoors = session.registries.block.filter { it.identifier.path.endsWith("_trapdoor") }
        assertEquals(trapdoors.size, 22)
        session[0, 64, 0] = session.state("ladder").withProperties(BlockProperties.FACING to Directions.NORTH)
        for (trapdoor in trapdoors) {
            val open = trapdoor.states.default.withProperties(BlockProperties.FACING to Directions.NORTH, BlockProperties.DOOR_OPEN to true)
            fun climbs(state: BlockState): Boolean {
                session[0, 65, 0] = state
                return session.spawn(y = 65.0).physics().isClimbing()
            }
            assertTrue(climbs(open), trapdoor.identifier.toString())
            assertFalse(climbs(open.withProperties(BlockProperties.DOOR_OPEN to false)), trapdoor.identifier.toString())
            assertFalse(climbs(open.withProperties(BlockProperties.FACING to Directions.EAST)), trapdoor.identifier.toString())
        }
    }

    fun `a boat below plants that hold a water source is in still water`() {
        for (plant in listOf("water", "seagrass", "tall_seagrass", "kelp", "kelp_plant", "bubble_column")) {
            val session = world()
            session.world.fill(BlockPosition(-3, 64, -3), BlockPosition(3, 67, 3), session.state(plant))
            val boat = session.registries.entityType[minecraft("oak_boat")]!!.build(session, Vec3d(0.5, 64.5, 0.5), EntityRotation(0.0f, 0.0f), EntityData(session), null) as Boat
            boat.init()
            boat.physics().location = Boat.BoatLocations.SUBMERGED
            session.world.entities.add(100, null, boat)
            val player = session.spawn(y = 64.5)
            player.attachment.vehicle = boat
            boat.forceTick()
            assertEquals(boat.physics().location, Boat.BoatLocations.SUBMERGED, plant)
        }
    }

    fun `every fence supports the player at the friction offset`() {
        val session = world()
        val fences = session.registries.block.filter { it.identifier.path.endsWith("_fence") }
        assertEquals(fences.size, 14)
        for (fence in fences) {
            session[0, 64, 0] = fence.states.default
            val player = session.spawn(y = 65.6)
            player.tick(5)
            assertEquals(player.physics.position.y, 65.5, 1.0E-9, fence.identifier.toString())
            assertEquals(player.physics().getOnPosition(0.5f), BlockPosition(0, 64, 0), fence.identifier.toString())
        }
    }

    fun `small blocks keep their level of detail`() {
        val registry = CreativeTestUtil.vanilla.block
        for (name in listOf(
            "ladder", "lever", "oak_button", "pale_oak_button", "poplar_button", "stone_button", "bell", "spawner", "kelp", "kelp_plant", "seagrass", "tall_seagrass", "sweet_berry_bush", "wheat",
            "short_grass", "poppy", "torch", "copper_torch", "copper_wall_torch", "open_eyeblossom", "closed_eyeblossom", "short_dry_grass", "bush",
        )) {
            assertTrue(BlockStateFlags.MINOR_VISUAL_IMPACT in registry[minecraft(name)]!!.states.default.flags, name)
        }
        for (name in listOf("stone", "piston_head", "oak_door", "oak_trapdoor")) assertFalse(BlockStateFlags.MINOR_VISUAL_IMPACT in registry[minecraft(name)]!!.states.default.flags, name)
    }

    fun `wheat shows its light`() {
        val session = world()
        val state = session.state("wheat")
        val block = state.block
        assertTrue(block is BlockWawlaProvider)
        val text = (block as BlockWawlaProvider).getWawlaInformation(session, BlockTarget(Vec3d(0.5, FLOOR, 0.5), 1.0, Directions.UP, state, null, BlockPosition(0, 64, 0)))
        assertTrue(text.message.startsWith("Light: "), text.message)
    }
}
