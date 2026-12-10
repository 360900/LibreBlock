/*
 * LibreBlock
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

package org.libreblock.data.physics.input

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.Poses
import org.libreblock.data.physics.PhysicsTestUtil.assertGround
import org.libreblock.data.physics.PhysicsTestUtil.assertPosition
import org.libreblock.data.physics.PhysicsTestUtil.assertVelocity
import org.libreblock.data.physics.PhysicsTestUtil.createPlayer
import org.libreblock.data.physics.PhysicsTestUtil.runTicks
import org.libreblock.data.registries.blocks.MinecraftBlocks
import org.libreblock.data.registries.blocks.SlabTest0
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.test.IT
import org.testng.Assert
import org.testng.annotations.Test

@Test(groups = ["physics"], dependsOnGroups = ["block"])
class SneakIT {

    fun sneak1() {
        val player = createPlayer(createSession(3))
        player.forceTeleport(Vec3d(17.0, 9.0, 8.0))
        player.session.world[BlockPosition(17, 8, 8)] = IT.BLOCK_1
        player.input = PlayerMovementInput(forward = true, sneak = true)
        player.runTicks(1)
        player.assertPosition(17.0, 9.0, 8.019599999943376)
        player.assertVelocity(0.0, -0.0784000015258789, 0.017836000462502232)
        player.assertGround(false)
    }

    fun sneak2() {
        val player = createPlayer(createSession(3))
        player.forceTeleport(Vec3d(17.0, 9.0, 8.0))
        player.session.world[BlockPosition(17, 8, 8)] = IT.BLOCK_1
        player.input = PlayerMovementInput(forward = true, sneak = true)
        player.runTicks(2)
        player.assertPosition(17.0, 9.0, 8.043316000865728)
        player.assertVelocity(0.0, -0.0784000015258789, 0.021581561461317244)
        player.assertGround()
    }

    fun sneak4() {
        val player = createPlayer(createSession(3))
        player.forceTeleport(Vec3d(17.0, 9.0, 8.0))
        player.session.world[BlockPosition(17, 8, 8)] = IT.BLOCK_1
        player.input = PlayerMovementInput(forward = true, sneak = true)
        player.runTicks(4)
        player.assertPosition(17.0, 9.0, 8.151533506760499)
        player.assertVelocity(0.0, -0.0784000015258789, 0.03125082743714315)
        player.assertGround()
    }

    fun sneak8() {
        val player = createPlayer(createSession(3))
        player.forceTeleport(Vec3d(17.0, 9.0, 8.0))
        player.session.world[BlockPosition(17, 8, 8)] = IT.BLOCK_1
        player.input = PlayerMovementInput(forward = true, sneak = true)
        player.runTicks(8)
        player.assertPosition(17.0, 9.0, 8.402322333628472)
        player.assertVelocity(0.0, -0.0784000015258789, 0.03499272952188412)
        player.assertGround()
    }

    fun sneak20() {
        val player = createPlayer(createSession(3))
        player.forceTeleport(Vec3d(17.0, 9.0, 8.0))
        player.session.world[BlockPosition(17, 8, 8)] = IT.BLOCK_1
        player.input = PlayerMovementInput(forward = true, sneak = true)
        player.runTicks(20)
        player.assertPosition(17.0, 9.0, 9.178611658118212)
        player.assertVelocity(0.0, -0.0784000015258789, 0.035357466169115136)
        player.assertGround()
    }

    fun sneak23() {
        val player = createPlayer(createSession(3))
        player.forceTeleport(Vec3d(17.0, 9.0, 8.0))
        player.session.world[BlockPosition(17, 8, 8)] = IT.BLOCK_1
        player.input = PlayerMovementInput(forward = true, sneak = true)
        player.runTicks(23)
        player.assertPosition(17.0, 9.0, 9.272884362958429)
        player.assertVelocity(0.0, -0.0784000015258789, 0.03535768067575657)
        player.assertGround()
    }

    fun sneak24() {
        val player = createPlayer(createSession(3))
        player.forceTeleport(Vec3d(17.0, 9.0, 8.0))
        player.session.world[BlockPosition(17, 8, 8)] = IT.BLOCK_1
        player.input = PlayerMovementInput(forward = true, sneak = true)
        player.runTicks(24)
        player.assertPosition(17.0, 9.0, 9.28764204702867)
        player.assertVelocity(0.0, -0.0784000015258789, 0.03535769960924137)
        player.assertGround()
    }

    fun sneak300() {
        val player = createPlayer(createSession(3))
        player.forceTeleport(Vec3d(17.0, 9.0, 8.0))
        player.session.world[BlockPosition(17, 8, 8)] = IT.BLOCK_1
        player.input = PlayerMovementInput(forward = true, sneak = true)
        player.runTicks(300)
        player.assertPosition(17.0, 9.0, 9.28764204702867)
        player.assertVelocity(0.0, -0.0784000015258789, 0.03535772237947341)
        player.assertGround()
    }

    fun sneakStepping30() {
        val player = createPlayer(createSession(3))
        player.forceTeleport(Vec3d(17.0, 9.0, 8.0))
        player.session.world[BlockPosition(17, 8, 8)] = IT.BLOCK_1
        player.session.world[BlockPosition(17, 8, 9)] = SlabTest0.state
        player.input = PlayerMovementInput(forward = true, sneak = true)
        player.runTicks(30)
        player.assertPosition(17.0, 8.5, 9.77385552257477)
        player.assertVelocity(0.0, -0.0784000015258789, 0.03588543629124006)
        player.assertGround()
    }

    fun sneakSteppingSnow4() {
        val player = createPlayer(createSession(3))
        player.forceTeleport(Vec3d(17.0, 9.0, 8.8))
        player.session.world[BlockPosition(17, 8, 8)] = IT.BLOCK_1
        player.session.world[BlockPosition(17, 8, 9)] = player.session.registries.block[MinecraftBlocks.SNOW]!!.states.withProperties(BlockProperties.SNOW_LAYERS to 4)
        player.input = PlayerMovementInput(forward = true, sneak = true)
        player.runTicks(20)

        player.assertPosition(17.0, 9.0, 9.295922421733355)
        player.assertVelocity(0.0, -0.0784000015258789, 0.035357466169115136)
        player.assertGround()
    }

    fun sneakSteppingSnow5() {
        val player = createPlayer(createSession(3))
        player.forceTeleport(Vec3d(17.0, 9.0, 8.8))
        player.session.world[BlockPosition(17, 8, 8)] = IT.BLOCK_1
        player.session.world[BlockPosition(17, 8, 9)] = player.session.registries.block[MinecraftBlocks.SNOW]!!.states.withProperties(BlockProperties.SNOW_LAYERS to 5)
        player.input = PlayerMovementInput(forward = true, sneak = true)
        player.runTicks(15)

        player.assertPosition(17.0, 8.5, 9.596434380970818)
        player.assertVelocity(0.0, -0.0784000015258789, 0.038575350779898966)
        player.assertGround()
    }

    fun sneakStepping70() {
        val player = createPlayer(createSession(3))
        player.forceTeleport(Vec3d(17.0, 9.0, 8.0))
        player.session.world[BlockPosition(17, 8, 8)] = IT.BLOCK_1
        player.session.world[BlockPosition(17, 8, 9)] = SlabTest0.state
        player.input = PlayerMovementInput(forward = true, sneak = true)
        player.runTicks(70)
        player.assertPosition(17.0, 8.5, 10.293070513493536)
        player.assertVelocity(0.0, -0.0784000015258789, 0.03535772237948964)
        player.assertGround()
    }

    fun sneakStepping100() {
        val player = createPlayer(createSession(3))
        player.forceTeleport(Vec3d(17.0, 9.0, 8.0))
        player.session.world[BlockPosition(17, 8, 8)] = IT.BLOCK_1
        player.session.world[BlockPosition(17, 8, 9)] = SlabTest0.state
        player.session.world[BlockPosition(17, 8, 10)] = IT.BLOCK_1
        player.input = PlayerMovementInput(forward = true, sneak = true)
        player.runTicks(100)
        player.assertPosition(17.0, 9.0, 11.29396103221779)
        player.assertVelocity(0.0, -0.0784000015258789, 0.035357722379473426)
        player.assertGround()
    }

    fun sneakCollision100() {
        val player = createPlayer(createSession(3))
        player.forceTeleport(Vec3d(17.0, 9.0, 8.0))
        player.session.world[BlockPosition(17, 8, 8)] = IT.BLOCK_1
        player.session.world[BlockPosition(17, 8, 9)] = SlabTest0.state
        player.session.world[BlockPosition(17, 8, 10)] = IT.BLOCK_1
        player.session.world[BlockPosition(17, 9, 10)] = IT.BLOCK_1
        player.input = PlayerMovementInput(forward = true, sneak = true)
        player.runTicks(100)
        player.assertPosition(17.0, 8.5, 9.699999988079071)
        player.assertVelocity(0.0, -0.0784000015258789, 0.0)
        player.assertGround()
    }

    fun sneakSlab() {
        val player = createPlayer(createSession(3))
        player.forceTeleport(Vec3d(17.0, 9.0, 8.0))
        player.session.world[BlockPosition(17, 8, 8)] = IT.BLOCK_1
        player.session.world[BlockPosition(17, 8, 9)] = IT.BLOCK_1
        player.session.world[BlockPosition(17, 10, 9)] = SlabTest0.top
        player.input = PlayerMovementInput(forward = true, sneak = true)
        player.runTicks(25)
        player.assertPosition(17.0, 9.0, 9.502399750032398)
        player.assertVelocity(0.0, -0.0784000015258789, 0.035357709946925275)
        player.assertGround()
    }

    fun unsneakSlab() {
        val player = createPlayer(createSession(3))
        player.forceTeleport(Vec3d(17.0, 9.0, 8.0))
        player.session.world[BlockPosition(17, 8, 8)] = IT.BLOCK_1
        player.session.world[BlockPosition(17, 8, 9)] = IT.BLOCK_1
        player.session.world[BlockPosition(17, 10, 9)] = SlabTest0.top
        player.input = PlayerMovementInput(forward = true, sneak = true)
        player.runTicks(25)
        player.input = PlayerMovementInput()
        player.runTicks(10)
        player.assertPosition(17.0, 9.0, 9.576501049551823)
        player.assertVelocity(0.0, -0.0784000015258789, 0.0)
        player.assertGround()
        Assert.assertEquals(player.pose, Poses.SNEAKING)
    }
}
