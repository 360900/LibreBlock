/*
 * OpenBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.openblock.data.physics.blocks.climbing

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.openblock.data.entities.entities.player.local.LocalPlayerEntity
import org.openblock.data.physics.PhysicsTestUtil.createPlayer
import org.openblock.data.physics.PhysicsTestUtil.runTicks
import org.openblock.data.registries.blocks.MinecraftBlocks
import org.openblock.data.registries.blocks.properties.BlockProperties
import org.openblock.data.registries.blocks.state.BlockState
import org.openblock.data.world.WorldTestUtil.fill
import org.openblock.data.world.positions.BlockPosition
import org.openblock.input.camera.PlayerMovementInput
import org.openblock.physics.parts.climbing.ClimbingPhysics
import org.openblock.protocol.network.session.play.PlaySession
import org.openblock.protocol.network.session.play.SessionTestUtil
import org.openblock.tags.MinecraftTagTypes
import org.openblock.tags.Tag
import org.openblock.tags.TagList
import org.openblock.tags.TagManager
import org.openblock.test.IT
import org.testng.SkipException

abstract class ClimbingIT {

    protected var block: BlockState? = null
        get() {
            return field ?: throw SkipException("block == null")
        }

    protected fun createSession(): PlaySession {
        val session = SessionTestUtil.createSession(3)
        session.tags = TagManager(mapOf(MinecraftTagTypes.BLOCK to TagList(mapOf(ClimbingPhysics.TAG to Tag(setOf(block!!.block))))))

        return session
    }


    protected fun fallingInto1(): LocalPlayerEntity {
        val player = createPlayer(createSession())
        player.session.world.fill(BlockPosition(5, 0, 5), BlockPosition(5, 10, 5), block)
        player.forceTeleport(Vec3d(5.0, 15.0, 5.0))

        player.runTicks(20)

        return player
    }

    protected fun fallingInto2(): LocalPlayerEntity {
        val player = createPlayer(createSession())
        player.session.world.fill(BlockPosition(5, 0, 5), BlockPosition(5, 10, 5), block)
        player.forceTeleport(Vec3d(5.0, 15.0, 5.0))
        player.input = PlayerMovementInput(sneak = true)

        player.runTicks(20)

        return player
    }

    protected fun fallingInto3(): LocalPlayerEntity {
        val player = createPlayer(createSession())
        player.session.world.fill(BlockPosition(5, 0, 5), BlockPosition(5, 10, 5), block)
        player.forceTeleport(Vec3d(5.0, 15.0, 5.0))
        player.input = PlayerMovementInput(jump = true)

        player.runTicks(20)

        return player
    }

    protected fun walkingForwards1(): LocalPlayerEntity {
        val player = createPlayer(createSession())
        player.session.world.fill(BlockPosition(5, 0, 5), BlockPosition(5, 10, 5), block)
        player.forceTeleport(Vec3d(5.0, 8.0, 5.0))
        player.input = PlayerMovementInput(forward = true)

        player.runTicks(20)

        return player
    }

    protected fun walkingForwards2(): LocalPlayerEntity {
        val player = createPlayer(createSession())
        player.session.world.fill(BlockPosition(5, 0, 5), BlockPosition(5, 10, 5), block)
        player.forceTeleport(Vec3d(5.0, 4.0, 5.0))
        player.input = PlayerMovementInput(forward = true)

        player.runTicks(29)

        return player
    }

    protected fun walkingSideways1(): LocalPlayerEntity {
        val player = createPlayer(createSession())
        player.session.world.fill(BlockPosition(5, 0, 5), BlockPosition(5, 10, 5), block)
        player.forceTeleport(Vec3d(5.0, 8.0, 5.0))
        player.input = PlayerMovementInput(left = true)

        player.runTicks(20)

        return player
    }

    protected fun walkingCombined1(): LocalPlayerEntity {
        val player = createPlayer(createSession())
        player.session.world.fill(BlockPosition(5, 0, 5), BlockPosition(5, 10, 5), block)
        player.forceTeleport(Vec3d(5.0, 8.0, 5.0))
        player.input = PlayerMovementInput(forward = true, left = true)

        player.runTicks(20)

        return player
    }

    protected fun sneaking1(): LocalPlayerEntity {
        val player = createPlayer(createSession())
        player.session.world.fill(BlockPosition(5, 0, 5), BlockPosition(5, 10, 5), block)
        player.forceTeleport(Vec3d(5.0, 8.0, 5.0))
        player.input = PlayerMovementInput(sneak = true)

        player.runTicks(20)

        return player
    }

    protected fun sneaking2(): LocalPlayerEntity {
        val player = createPlayer(createSession())
        player.session.world.fill(BlockPosition(5, 0, 5), BlockPosition(5, 10, 5), block)
        player.forceTeleport(Vec3d(5.0, 8.0, 5.0))
        player.input = PlayerMovementInput(sneak = true)

        player.runTicks(26)

        return player
    }

    protected fun jumping1(): LocalPlayerEntity {
        val player = createPlayer(createSession())
        player.session.world.fill(BlockPosition(5, 0, 5), BlockPosition(5, 10, 5), block)
        player.forceTeleport(Vec3d(5.0, 8.0, 5.0))
        player.input = PlayerMovementInput(jump = true)

        player.runTicks(20)

        return player
    }

    protected fun jumping2(): LocalPlayerEntity {
        val player = createPlayer(createSession())
        player.session.world.fill(BlockPosition(5, 0, 5), BlockPosition(5, 10, 5), block)
        player.forceTeleport(Vec3d(5.0, 8.0, 5.0))
        player.input = PlayerMovementInput(jump = true)

        player.runTicks(29)

        return player
    }

    protected fun jumpingForwards1(): LocalPlayerEntity {
        val player = createPlayer(createSession())
        player.session.world.fill(BlockPosition(5, 0, 5), BlockPosition(5, 10, 5), block)
        player.forceTeleport(Vec3d(5.0, 8.0, 5.0))
        player.input = PlayerMovementInput(forward = true, jump = true)

        player.runTicks(20)

        return player
    }

    protected fun jumpingForwards2(): LocalPlayerEntity {
        val player = createPlayer(createSession())
        player.session.world.fill(BlockPosition(5, 0, 5), BlockPosition(5, 10, 5), block)
        player.forceTeleport(Vec3d(5.0, 8.0, 5.0))
        player.input = PlayerMovementInput(forward = true, jump = true)

        player.runTicks(25)

        return player
    }

    protected fun climbingDown1(): LocalPlayerEntity {
        val player = createPlayer(createSession())
        player.session.world.fill(BlockPosition(5, 0, 5), BlockPosition(5, 10, 5), block)
        player.forceTeleport(Vec3d(5.0, 8.0, 5.0))

        player.runTicks(20)

        return player
    }

    protected fun climbingDown2(): LocalPlayerEntity {
        val player = createPlayer(createSession())
        player.session.world.fill(BlockPosition(5, 0, 5), BlockPosition(5, 10, 5), block)
        player.forceTeleport(Vec3d(5.0, 8.0, 5.0))

        player.runTicks(27)

        return player
    }

    protected fun climbingUpCollision(): LocalPlayerEntity {
        val player = createPlayer(createSession())
        player.session.world.fill(BlockPosition(5, 0, 5), BlockPosition(5, 10, 5), block)
        player.session.world[BlockPosition(5, 10, 5)] = IT.BLOCK_1
        player.forceTeleport(Vec3d(5.0, 8.0, 5.0))
        player.input = PlayerMovementInput(jump = true)

        player.runTicks(27)

        return player
    }

    protected fun climbingUpTrapdoor(): LocalPlayerEntity {
        val player = createPlayer(createSession())
        player.session.world.fill(BlockPosition(5, 0, 5), BlockPosition(5, 10, 5), block)
        player.session.world[BlockPosition(5, 10, 5)] = player.session.registries.block[MinecraftBlocks.OAK_TRAPDOOR]?.states?.default?.withProperties(BlockProperties.DOOR_OPEN to true) ?: throw SkipException("Can not get oak trapdoor!")
        player.forceTeleport(Vec3d(5.0, 8.0, 5.0))
        player.input = PlayerMovementInput(jump = true)

        player.runTicks(27)

        return player
    }
}
