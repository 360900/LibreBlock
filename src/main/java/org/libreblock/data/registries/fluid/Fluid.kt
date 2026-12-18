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
package org.libreblock.data.registries.fluid

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.flags.FluidKind
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.types.fluid.FluidBlock
import org.libreblock.data.registries.blocks.types.fluid.FluidFilled
import org.libreblock.data.registries.blocks.types.fluid.FluidHolder
import org.libreblock.data.registries.fluid.FluidStates.fluidContent
import org.libreblock.data.registries.fluid.FluidStates.height
import org.libreblock.data.registries.fluid.FluidStates.kind
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.world.chunk.chunk.Chunk
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.models.fluid.FluidModel
import org.libreblock.gui.rendering.models.fluid.fluids.MissingFluidModel
import org.libreblock.physics.entities.living.LivingEntityPhysics
import org.libreblock.physics.entities.living.player.local.LocalPlayerPhysics
import org.libreblock.physics.input.MovementInput
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.tags.block.MinecraftBlockTags.isIn
import kotlin.math.abs

abstract class Fluid(override val identifier: ResourceLocation) : RegistryItem() {
    open var model: FluidModel? = null
    open val priority: Int get() = Int.MAX_VALUE

    abstract fun getVelocityMultiplier(session: PlaySession): Double

    fun getVelocity(session: PlaySession, state: BlockState, position: BlockPosition): MVec3d? {
        val chunk = session.world.chunks[position.chunkPosition] ?: return null
        return getVelocity(state, position, chunk)
    }

    open fun getVelocity(state: BlockState, position: BlockPosition, chunk: Chunk): MVec3d? {
        if (!this.matches(state)) return null

        val velocity = MVec3d.EMPTY
        updateVelocity(state, position, chunk, velocity)
        if (velocity.isEmpty()) return null

        return velocity
    }

    open fun updateVelocity(state: BlockState, position: BlockPosition, chunk: Chunk, velocity: MVec3d) {
        velocity.clear()
        if (!this.matches(state)) return
        val neighbours = chunk.neighbours
        val tags = chunk.world.session.tags
        FluidFlow.flow(state.fluidContent, { x, y, z -> neighbours.traceBlock(BlockPosition(position.x + x, position.y + y, position.z + z)) }, { it.isIn(tags, FluidFlow.BLOCKS_FLUID_FLOW) }, velocity)
    }


    open fun travel(physics: LivingEntityPhysics<*>, input: MovementInput, gravity: Double, falling: Boolean) = Unit

    fun LivingEntityPhysics<*>.applyFluidMovingSpeed(gravity: Double, falling: Boolean, motion: Vec3d) {
        if (gravity == 0.0 || entity.isSprinting) {
            return
        }

        val up = if (falling && abs(motion.y - 0.005) >= 0.003 && abs(motion.y - gravity / 16.0) < 0.003) {
            -0.003
        } else {
            motion.y - gravity / 16.0
        }

        this.velocity.x = motion.x
        this.velocity.y = up
        this.velocity.z = motion.z
    }


    protected fun LivingEntityPhysics<*>.applyBouncing(y: Double) {
        if (skipsFluidStepOut) return
        val velocity = this.velocity
        if (!input.jumping && !entity.isSwimming && entity.primaryPassenger == null) return
        if (!horizontalCollision || !doesNotCollide(Vec3d(velocity.x, velocity.y + 0.6f - position.y + y, velocity.z))) return
        this.velocity.y = 0.3f.toDouble()
    }

    protected fun LivingEntityPhysics<*>.applyFriction(horizontal: Double, vertical: Double = 0.8f.toDouble()) {
        this.velocity *= Vec3d(horizontal, vertical, horizontal)
    }

    open fun matches(other: Fluid): Boolean {
        return other == this
    }

    open fun matches(other: BlockState?): Boolean {
        if (other == null) return false
        if (BlockStateFlags.FLUID !in other.flags) return false
        if (other.block !is FluidHolder) return other.fluidContent.kind.let { it != FluidKind.NONE && it == kind }

        return matches(other.block.fluid)
    }

    open fun getHeight(state: BlockState?): Float {
        if (state == null || !matches(state)) return 0.0f

        if (state.block is FluidFilled && state.block.fluid == this) {
            return MAX_LEVEL
        }
        if (state.block !is FluidBlock) return state.fluidContent.height
        val level = state[FluidBlock.LEVEL]
        if (level <= 0 || level >= 8) {
            return MAX_LEVEL
        }
        return (LEVELS - level) / DIVIDER
    }

    /** Height of the fluid cell top in the block of [state] with [above] above it. */
    fun cellHeight(state: BlockState, above: BlockState?): Float = if (matches(above)) 1.0f else getHeight(state)

    /** Surface height the camera and eye tests use for a fluid cell. */
    fun cameraHeight(state: BlockState, above: BlockState?): Float {
        if (state.fluidContent.source && above?.stateFlags?.isFaceSturdy(Directions.DOWN) == true) return 1.0f
        return cellHeight(state, above)
    }

    open fun createModel(): FluidModel {
        return MissingFluidModel()
    }

    companion object {
        const val LEVELS = 8
        const val DIVIDER = 9.0f
        const val MAX_LEVEL = LEVELS / DIVIDER
        const val MIN_LEVEL = 1 / DIVIDER
    }
}
