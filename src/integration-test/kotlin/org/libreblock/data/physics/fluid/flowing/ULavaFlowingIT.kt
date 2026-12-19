/*
 * LibreBlock
 * Copyright (C) 2020-2024 Moritz Zwerger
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
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.physics.PhysicsTestUtil.assertGround
import org.libreblock.data.physics.PhysicsTestUtil.assertPosition
import org.libreblock.data.physics.PhysicsTestUtil.assertVelocity
import org.libreblock.data.registries.fluid.fluids.LavaFluid
import org.libreblock.data.world.environment.AttributeModifier
import org.libreblock.data.world.environment.DimensionEnvironment
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.test.IT
import org.testng.annotations.Test

@Test(groups = ["physics"], dependsOnGroups = ["block"])
class ULavaFlowingIT : FlowingFluidIT() {

    @Test(priority = -1)
    fun getLava() {
        this.block = IT.REGISTRIES.block[LavaFluid].unsafeCast()
    }

    override fun create(): LocalPlayerEntity {
        val player = super.create()
        val world = player.session.world
        world.dimension = world.dimension.copy(environment = DimensionEnvironment(attributes = mapOf(EnvironmentAttributes.FAST_LAVA to AttributeModifier.Override(true))))
        return player
    }

    fun ulavaStarMiddle() {
        val player = super.starMiddle()
        player.assertPosition(4.5, 4.0, 4.5)
        player.assertVelocity(0.0, -0.02, 0.0)
        player.assertGround(true)
    }

    fun ulavaStarOffset() {
        val player = super.starOffset()
        player.assertPosition(3.3946378095668663, 4.0, 3.3946378095668663)
        player.assertVelocity(-0.0049481074501365775, -0.02, -0.0049481074501365775)
        player.assertGround(true)
    }

    fun ulavaStarOffset2() {
        val player = super.starOffset2()
        player.assertPosition(3.3055456287673795, 4.0, 3.3055456287673795)
        player.assertVelocity(-0.004949744265145347, -0.02, -0.004949744265145347)
        player.assertGround(true)
    }

    fun ulavaStarOffset3() {
        val player = super.starOffset3()
        player.assertPosition(3.456237950454315, 4.0, 9.543762049545684)
        player.assertVelocity(-0.001099945763234197, -0.025, 0.001099945763234197)
        player.assertGround(true)
    }

    fun ulavaStartJumping() {
        val player = super.startJumping()

        player.assertPosition(3.362892379028689, 4.371999989703298, 3.362892379028689)
        player.assertVelocity(-0.002555204736048347, 0.01259999965429304, -0.002555204736048347)
        player.assertGround(false)
    }

    fun ulavaLowJumping() {
        val player = super.lowJumping()
        player.assertPosition(3.3055456287673795, 4.164999994412065, 3.3055456287673795)
        player.assertVelocity(-0.004949744265145347, -4.470348362317633E-10, -0.004949744265145347)
        player.assertGround(false)
    }

    fun ulavaLowJumping2() {
        val player = super.lowJumping2()
        player.assertPosition(3.4430386200859746, 5.163015737295476, 10.056961379914023)
        player.assertVelocity(0.0, -0.017460312423412366, 0.0)
        player.assertGround(false)
    }
}
