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
import org.libreblock.data.registries.fluid.fluids.LavaFluid
import org.libreblock.test.IT
import org.testng.annotations.Test

@Test(groups = ["physics"], dependsOnGroups = ["block"])
class LavaFlowingIT : FlowingFluidIT() {

    @Test(priority = -1)
    fun getLava() {
        this.block = IT.REGISTRIES.block[LavaFluid].unsafeCast()
    }

    fun lavaStarMiddle() {
        val player = super.starMiddle()
        player.assertPosition(4.5, 4.0, 4.5)
        player.assertVelocity(0.0, -0.02, 0.0)
        player.assertGround(true)
    }

    fun lavaStarOffset() {
        val player = super.starOffset()
        player.assertPosition(3.460637664969453, 4.0, 3.460637664969453)
        player.assertVelocity(-0.0016498870505200277, -0.02, -0.0016498870505200277)
        player.assertGround(true)
    }

    fun lavaStarOffset2() {
        val player = super.starOffset2()
        player.assertPosition(3.4309392375917245, 4.0, 3.4309392375917245)
        player.assertVelocity(-0.001649915766572813, -0.02, -0.001649915766572813)
        player.assertGround(true)
    }

    fun lavaStarOffset3() {
        val player = super.starOffset3()
        player.assertPosition(3.4323709128288846, 4.0, 9.567629087171117)
        player.assertVelocity(-0.0013050932379592192, -0.025, 0.0013050932379592192)
        player.assertGround(true)
    }

    fun lavaStartJumping() {
        val player = super.startJumping()

        player.assertPosition(3.4474366244986787, 4.371999989703298, 3.4474366244986787)
        player.assertVelocity(-0.002160896894792001, 0.01259999965429304, -0.002160896894792001)
        player.assertGround(false)
    }

    fun lavaLowJumping() {
        val player = super.lowJumping()
        player.assertPosition(3.4309392375917245, 4.164999994412065, 3.4309392375917245)
        player.assertVelocity(-0.001649915766572813, -4.470348362317633E-10, -0.001649915766572813)
        player.assertGround(false)
    }

    fun lavaLowJumping2() {
        val player = super.lowJumping2()
        player.assertPosition(3.411079139809618, 5.163015737295476, 10.088920860190381)
        player.assertVelocity(0.0, -0.017460312423412366, 0.0)
        player.assertGround(false)
    }
}
