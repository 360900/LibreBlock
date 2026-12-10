/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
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
import org.libreblock.data.registries.blocks.MinecraftBlocks
import org.libreblock.test.IT
import org.testng.SkipException
import org.testng.annotations.Test

@Test(groups = ["physics"], dependsOnGroups = ["block"])
class SlimeWalkIT : WalkIT() {

    @Test(priority = -1)
    fun getSlime() {
        this.block = IT.REGISTRIES.block[MinecraftBlocks.SLIME_BLOCK]?.states?.default ?: throw SkipException("Can not find slime!")
    }

    fun slimeLanding1() {
        val player = super.landing()

        player.assertPosition(6.0, 3.181887751949184, 6.0)
        player.assertVelocity(0.0, 0.3244534656771019, 0.0)
    }

    fun slimeWalking1() {
        val player = super.walking1()

        player.assertPosition(6.0, 1.0, 6.057036000349253)
        player.assertVelocity(0.0, -0.0784000015258789, 0.014160871368841135)
    }

    fun slimeWalking2() {
        val player = super.walking2()

        player.assertPosition(6.0, 1.0, 6.525888902290344)
        player.assertVelocity(0.0, -0.0784000015258789, 0.017939959427386548)
    }

    fun slimeWalking3() {
        val player = super.walking3()

        player.assertPosition(6.0, 1.0, 8.897247737361816)
        player.assertVelocity(0.0, -0.0784000015258789, 0.017940225219347766)
    }

    fun slimeWalking4() {
        val player = super.walking4()

        player.assertPosition(-6.0, 1.0, -5.474111097709656)
        player.assertVelocity(0.0, -0.0784000015258789, 0.017939959427386548)
    }

    fun slimeWalking5() {
        val player = super.walking5()

        player.assertPosition(-6.0, 1.0, -3.102752262638191)
        player.assertVelocity(0.0, -0.0784000015258789, 0.017940225219347766)
    }

    fun slimeWalking6() {
        val player = super.walking6()

        player.assertPosition(-6.0, 1.0, -6.525888902290344)
        player.assertVelocity(-2.197011484825454E-18, -0.0784000015258789, -0.017939959427386548)
    }

    fun slimeWalking7() {
        val player = super.walking7()

        player.assertPosition(-6.0, 1.0, -8.897247737361816)
        player.assertVelocity(-2.1970440349543297E-18, -0.0784000015258789, -0.017940225219347766)
    }

    fun slimeWalking8() {
        val player = super.walking8()

        player.assertPosition(-6.025724830893091, 1.0, -5.95877387936013)
        player.assertVelocity(0.01794010967836815, -0.0784000015258789, 1.155394913973799E-7)
    }

    fun slimeWalking9() {
        val player = super.walking9()

        player.assertPosition(-10.249974514802494, 1.0, -3.748701265521955)
        player.assertVelocity(-0.014966817725729206, -0.0784000015258789, -0.009887183746909665)
    }

    fun slimeSprintJump1() {
        val player = super.sprintJump1()

        player.assertPosition(-6.0, 1.0, -5.925853201670727)
        player.assertVelocity(0.0, -0.0784000015258789, 0.018409132251959896)
    }

    fun slimeSprintJump2() {
        val player = super.sprintJump2()

        player.assertPosition(-6.0, 2.0013359791121474, -5.2011228559000475)
        player.assertVelocity(0.0, 0.16477328182606651, 0.20835791441994253)
    }

    fun slimeSlabWalk() {
        val player = super.slabWalk()

        player.assertPosition(-6.0, 1.5, -5.422694145343175)
        player.assertVelocity(0.0, -0.0784000015258789, 0.016584649856195698)
        player.assertGround()
    }
}
