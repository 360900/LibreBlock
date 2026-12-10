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

package org.libreblock.data.registries.fluid.fluids

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.cast.CastUtil.unsafeNull
import de.bixilon.kutil.random.RandomUtil.chance
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.fluid.Fluid
import org.libreblock.data.registries.fluid.FluidFactory
import org.libreblock.data.registries.fluid.handler.FluidCollisionHandler
import org.libreblock.data.registries.identified.AliasedIdentified
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.World
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.camera.fog.FogOptions
import org.libreblock.gui.rendering.camera.fog.FoggedFluid
import org.libreblock.gui.rendering.models.fluid.fluids.LavaFluidModel
import org.libreblock.gui.rendering.particle.types.render.texture.simple.lava.LavaParticle
import org.libreblock.physics.EntityPositionInfo
import org.libreblock.physics.entities.EntityPhysics
import org.libreblock.physics.entities.living.LivingEntityPhysics
import org.libreblock.physics.input.MovementInput
import org.libreblock.physics.parts.input.InputPhysics.applyMovementInput
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.*

open class LavaFluid(identifier: ResourceLocation = Companion.identifier) : Fluid(identifier), FluidCollisionHandler, FoggedFluid {
    private val lavaParticleType: ParticleType = unsafeNull()
    override val priority: Int get() = 1

    init {
        this::lavaParticleType.inject(LavaParticle)
    }

    override fun getVelocityMultiplier(session: PlaySession): Double {
        return if (session.world.dimension.ultraWarm) 0.007 else 0.0023333333333333335
    }

    override fun travel(physics: LivingEntityPhysics<*>, input: MovementInput, gravity: Double, falling: Boolean) {
        val y = physics.position.y

        physics.applyMovementInput(input, 0.02f)
        physics.move(physics.velocity.unsafe)

        if (physics.submersion[LavaFluid] > physics.swimHeight) {
            physics.applyFriction(FRICTION, FRICTION)
        } else {
            physics.applyFriction(FRICTION)
            physics.applyFluidMovingSpeed(gravity, falling, physics.velocity.unsafe)
        }

        if (gravity != 0.0) {
            physics.velocity.y += -gravity / 4.0
        }

        physics.applyBouncing(y)
    }

    override fun matches(other: Fluid): Boolean {
        return other is LavaFluid
    }

    override fun randomTick(session: PlaySession, blockState: BlockState, blockPosition: BlockPosition, random: Random) {
        super.randomTick(session, blockState, blockPosition, random)
        val particle = session.world.particle ?: return
        val above = session.world[blockPosition + Directions.UP]

        if (above != null) { // ToDo: Or is not a full block
            return
        }
        if (lavaParticleType != null && random.chance(1)) {
            val position = Vec3d(
                blockPosition.x + random.nextDouble(),
                blockPosition.y + 1.0,
                blockPosition.z + random.nextDouble(),
            )

            particle += LavaParticle(session, position, lavaParticleType.default())
        }
    }

    override fun onCollision(physics: EntityPhysics<*>, height: Double) {
        // fire ticks
        if (physics.deferInsideBlocks) return
        physics.fallDistance *= 0.5f
    }

    override fun createModel(): LavaFluidModel {
        return LavaFluidModel()
    }

    override fun getFogOptions(world: World, position: EntityPositionInfo) = FOG_OPTIONS // TODO: check for fire resistance

    companion object : FluidFactory<LavaFluid>, AliasedIdentified {
        override val identifier = minecraft("lava")
        override val identifiers = setOf(minecraft("flowing_lava"))
        private val FOG_OPTIONS = FogOptions(start = 0.2f, end = 1.0f, color = RGBColor(0.6f, 0.1f, 0.0f))
        const val FRICTION = 0.5

        override fun build(identifier: ResourceLocation, registries: Registries) = LavaFluid()
    }
}
