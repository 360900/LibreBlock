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
class StoneWalkIT : WalkIT() {

    @Test(priority = -1)
    fun getStone() {
        this.block = IT.REGISTRIES.block[MinecraftBlocks.STONE]?.states?.default ?: throw SkipException("Can not find stone!")
    }

    fun stoneLanding() {
        val player = super.landing()

        player.assertPosition(6.0, 1.0, 6.0)
        player.assertVelocity(0.0, -0.0784000015258789, 0.0)
    }

    fun stoneWalking1() {
        val player = super.walking1()

        player.assertPosition(6.0, 1.0, 6.057036000349253, 2)
        player.assertVelocity(0.0, -0.0784000015258789, 0.034066761351146994, 2)
    }

    fun stoneWalking2() {
        val player = super.walking2()

        player.assertPosition(6.0, 1.0, 7.600801749198814, 10)
        player.assertVelocity(0.0, -0.0784000015258789, 0.11719723621935406, 10)
    }

    fun stoneWalking3() {
        val player = super.walking3()

        player.assertPosition(6.0, 1.0, 16.233706712587654)
        player.assertVelocity(0.0, -0.0784000015258789, 0.1178590650404726)
    }

    fun stoneWalking4() {
        val player = super.walking4()

        player.assertPosition(-6.0, 1.0, -4.399198250801186, 10)
        player.assertVelocity(0.0, -0.0784000015258789, 0.11719723621935406, 10)
    }

    fun stoneWalking5() {
        val player = super.walking5()

        player.assertPosition(-6.0, 1.0, 4.233706712587652)
        player.assertVelocity(0.0, -0.0784000015258789, 0.1178590650404726)
    }

    fun stoneWalking6() {
        val player = super.walking6()

        player.assertPosition(-6.0, 1.0, -7.600801749198814, 10)
        player.assertVelocity(-1.435252264677124E-17, -0.0784000015258789, -0.11719723621935406, 10)
    }

    fun stoneWalking7() {
        val player = super.walking7()

        player.assertPosition(-6.0, 1.0, -16.233706712587654)
        player.assertVelocity(-1.4433573305044536E-17, -0.0784000015258789, -0.1178590650404726)
    }

    fun stoneWalking8() {
        val player = super.walking8()

        player.assertPosition(-6.258988793691164, 1.0, -5.700964622064529)
        player.assertVelocity(0.11758089591088926, -0.0784000015258789, 0.000276862224725537)
    }

    fun stoneWalking9() {
        val player = super.walking9()

        player.assertPosition(-21.1089751119758, -0.14510670065164383, 2.291132490995561)
        player.assertVelocity(-0.12416867450808453, -0.44749789698341763, -0.07076574759856138)
    }

    fun stoneSprintJump1() {
        val player = super.sprintJump1()

        player.assertPosition(-6.0, 1.0, -5.925853201670727)
        player.assertVelocity(0.0, -0.0784000015258789, 0.044286788487405304)
    }

    fun stoneSprintJump2() {
        val player = super.sprintJump2()

        player.assertPosition(-6.0, 2.0013359791121474, -5.09240224882751)
        player.assertVelocity(0.0, 0.16477328182606651, 0.21234225558493097)
    }

    fun stoneSlabWalk() {
        val player = super.slabWalk()

        player.assertPosition(-6.0, 1.5, -5.231489194289152)
        player.assertVelocity(0.0, -0.0784000015258789, 0.0050572549412335206)
        player.assertGround()
    }
}
