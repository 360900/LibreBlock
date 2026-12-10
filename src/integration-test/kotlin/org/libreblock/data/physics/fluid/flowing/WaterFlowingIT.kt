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

package org.libreblock.data.physics.fluid.flowing

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.physics.PhysicsTestUtil.assertGround
import org.libreblock.data.physics.PhysicsTestUtil.assertPosition
import org.libreblock.data.physics.PhysicsTestUtil.assertVelocity
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.test.IT
import org.testng.annotations.Test

@Test(groups = ["physics"], dependsOnGroups = ["block"])
class WaterFlowingIT : FlowingFluidIT() {

    @Test(priority = -1)
    fun getWater() {
        this.block = IT.REGISTRIES.block[WaterFluid].unsafeCast()
    }

    fun waterStarMiddle() {
        val player = super.starMiddle()
        player.assertPosition(4.5, 4.0, 4.5)
        player.assertVelocity(0.0, -0.005, 0.0)
        player.assertGround(true)
    }

    fun waterStarOffset() {
        val player = super.starOffset()
        player.assertPosition(3.121693880365283, 4.0, 3.121693880365283)
        player.assertVelocity(-0.03641520540088479, -0.005, -0.03641520540088479)
        player.assertGround(true)
    }

    fun waterStarOffset2() {
        val player = super.starOffset2()
        player.assertPosition(2.6899945429923404, 4.0, 2.6899945429923404)
        player.assertVelocity(-0.039170797502058416, -0.005, -0.039170797502058416)
        player.assertGround(true)
    }

    fun waterStarOffset3() {
        val player = super.starOffset3()

        player.assertPosition(3.3343743351907777, 4.0, 9.665625664809223)
        player.assertVelocity(-0.008672736834123913, -0.005, 0.008672736834123913)
        player.assertGround(true)
    }

    fun waterStartJumping() {
        val player = super.startJumping()

        player.assertPosition(3.0883016035676296, 4.748792123451086, 3.0883016035676296)
        player.assertVelocity(-0.0135374214438606, -0.13109995848408168, -0.0135374214438606)
        player.assertGround(false)
    }

    fun waterLowJumping() {
        val player = super.lowJumping()
        player.assertPosition(2.71006500957066, 4.404375995798588, 2.71006500957066)
        player.assertVelocity(-0.02939277164383775, 0.08912480119047161, -0.02939277164383775)
        player.assertGround(false)
    }

    fun waterLowJumping2() {
        val player = super.lowJumping2()

        player.assertPosition(3.241106611729456, 5.240647579523717, 10.258893388270547)
        player.assertVelocity(-0.005649435608523315, 0.0009870522127327233, 0.005649435608523315)
        player.assertGround(false)
    }
}
