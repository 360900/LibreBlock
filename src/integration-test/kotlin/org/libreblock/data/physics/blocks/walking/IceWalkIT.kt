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

package org.libreblock.data.physics.blocks.walking

import org.libreblock.data.physics.PhysicsTestUtil.assertGround
import org.libreblock.data.physics.PhysicsTestUtil.assertPosition
import org.libreblock.data.physics.PhysicsTestUtil.assertVelocity
import org.libreblock.data.physics.parkour.ParkourUtil
import org.libreblock.data.physics.parkour.ParkourUtil.run
import org.libreblock.data.registries.blocks.MinecraftBlocks
import org.libreblock.data.world.WorldTestUtil.fill
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.test.IT
import org.testng.SkipException
import org.testng.annotations.Test

@Test(groups = ["physics"], dependsOnGroups = ["block"])
class IceWalkIT : WalkIT() {

    @Test(priority = -1)
    fun getIce() {
        this.block = IT.REGISTRIES.block[MinecraftBlocks.ICE]?.states?.default ?: throw SkipException("Can not find ice!")
    }

    fun iceLanding() {
        val player = super.landing()

        player.assertPosition(6.0, 1.0, 6.0)
        player.assertVelocity(0.0, -0.0784000015258789, 0.0)
    }

    fun iceWalking1() {
        val player = super.walking1()

        player.assertPosition(6.0, 1.0, 6.057036000349253)
        player.assertVelocity(0.0, -0.0784000015258789, 0.034066761351146994)
    }

    fun iceWalking2() {
        val player = super.walking2()

        player.assertPosition(6.0, 1.0, 6.8810065172563935)
        player.assertVelocity(0.0, -0.0784000015258789, 0.124838222076967)
    }

    fun iceWalking3() {
        val player = super.walking3()

        player.assertPosition(6.0, 1.0, 14.641755815396055)
        player.assertVelocity(0.0, -0.0784000015258789, 0.18475066865558915)
    }

    fun iceWalking4() {
        val player = super.walking4()

        player.assertPosition(-6.0, 1.0, -5.1189934827436065)
        player.assertVelocity(0.0, -0.0784000015258789, 0.124838222076967)
    }

    fun iceWalking5() {
        val player = super.walking5()

        player.assertPosition(-6.0, 1.0, 2.641755815396057)
        player.assertVelocity(0.0, -0.0784000015258789, 0.18475066865558915)
    }

    fun iceWalking6() {
        val player = super.walking6()

        player.assertPosition(-6.0, 1.0, -6.8810065172563935)
        player.assertVelocity(-1.528827357488859E-17, -0.0784000015258789, -0.124838222076967)
    }

    fun iceWalking7() {
        val player = super.walking7()

        player.assertPosition(-6.0, 1.0, -14.641755815396055)
        player.assertVelocity(-2.2625432488207257E-17, -0.0784000015258789, -0.18475066865558915)
    }

    fun iceWalking8() {
        val player = super.walking8()

        player.assertPosition(-7.04985115382941, 1.0, -6.290667622047385)
        player.assertVelocity(0.11359384658572699, -0.0784000015258789, 0.036193427572131315)
    }

    fun iceWalking9() {
        val player = super.walking9()

        player.assertPosition(-19.43860242543009, 1.0, 2.630546442040754)
        player.assertVelocity(-0.166403172628862, -0.0784000015258789, -0.07422872296705459)
    }

    fun iceSprintJump1() {
        val player = super.sprintJump1()

        player.assertPosition(-6.0, 1.0, -5.925853201670727)
        player.assertVelocity(0.0, -0.0784000015258789, 0.044286788487405304)
    }

    fun iceSprintJump2() {
        val player = super.sprintJump2()

        player.assertPosition(-6.0, 2.0013359791121474, -5.112276898741237)
        player.assertVelocity(0.0, 0.16477328182606651, 0.24628462070426924)
    }

    fun iceSlabWalk() {
        val player = super.slabWalk()

        player.assertPosition(-6.0, 1.5, -5.411464909381884)
        player.assertVelocity(0.0, -0.0784000015258789, 0.04403047150789242)
        player.assertGround()
    }

    fun iceStoneWalk1() {
        val player = super.stoneBlockWalk1()

        player.assertPosition(-15.647282034806485, 4.0, 7.396484707393364)
        player.assertVelocity(0.0008506402868802745, -0.0784000015258789, -0.16430408375534813)
        player.assertGround()
    }

    fun iceStoneWalk2() {
        val player = super.stoneBlockWalk2()

        player.assertPosition(-15.651441608348339, 4.0, 8.199920578169662)
        player.assertVelocity(0.0005438613001950806, -0.0784000015258789, -0.10504867215526327)
        player.assertGround()
    }


    @Test(enabled = false)
    fun iceParkour1() {
        val player = createPlayer(createSession())
        player.session.world.fill(BlockPosition(-18, 3, 2), BlockPosition(-10, 3, 10), IT.BLOCK_1)
        player.session.world.fill(BlockPosition(-16, 3, 4), BlockPosition(-12, 3, 8), block!!)

        val ticks = ParkourUtil.read("ice_parkour_1")
        player.run(ticks)
    }

    @Test(enabled = false)
    fun iceParkourWalk1() {
        val player = createPlayer(createSession())
        player.session.world.fill(BlockPosition(-18, 3, 2), BlockPosition(-10, 3, 10), IT.BLOCK_1)
        player.session.world.fill(BlockPosition(-16, 3, 4), BlockPosition(-12, 3, 8), block!!)

        val ticks = ParkourUtil.read("ice_walk_1")
        player.run(ticks)
    }
}
