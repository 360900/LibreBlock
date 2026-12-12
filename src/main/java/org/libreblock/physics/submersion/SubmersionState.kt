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

package org.libreblock.physics.submersion

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.math.simple.DoubleMath.ceil
import de.bixilon.kutil.math.simple.DoubleMath.floor
import de.bixilon.kutil.math.simple.IntMath.clamp
import org.libreblock.data.Tickable
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.vehicle.boat.Boat
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.types.fluid.FluidHolder
import org.libreblock.data.registries.fluid.Fluid
import org.libreblock.data.registries.fluid.fluids.LavaFluid
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.registries.fluid.handler.FluidCollisionHandler
import org.libreblock.data.registries.fluid.handler.FluidEnterHandler
import org.libreblock.data.registries.fluid.handler.FluidLeaveHandler
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.iterator.WorldIterator
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil
import org.libreblock.physics.VanillaMath.vanillaNormalizeAssign
import org.libreblock.physics.entities.EntityPhysics
import org.libreblock.physics.properties.SwimmingVehicle
import it.unimi.dsi.fastutil.objects.Object2DoubleOpenHashMap
import kotlin.math.abs

class SubmersionState(private val physics: EntityPhysics<*>) : Tickable {
    private val world = physics.entity.session.world
    var eye: Fluid? = null
        private set
    val heights: Object2DoubleOpenHashMap<Fluid> = Object2DoubleOpenHashMap(0, 0.1f)

    @Deprecated("eye is WaterFluid")
    var waterSubmersionState: Boolean = false
        private set

    var primaryFluid: Fluid? = null
        private set

    /** Surface of the last counted water cell of the latest update; null without water contact (entity/mob-tick-gaps 8.5). */
    var waterSurface: Double? = null
        private set


    private fun getFluidHeight(position: BlockPosition, state: BlockState, fluid: Fluid): Float {
        val top = world[position + Directions.UP]
        if (fluid.matches(top)) {
            return 1.0f
        }
        return fluid.getHeight(state)
    }

    private fun getFluidUpdate(fluid: Fluid, aabb: AABB, pushable: Boolean): FluidUpdate? {
        val wide = AABB(aabb.min.x - 1, aabb.min.y, aabb.min.z - 1, aabb.max.x + 1, aabb.max.y, aabb.max.z + 1)
        if (!world.hasFluid(wide)) return null

        var totalHeight = 0.0
        val totalVelocity = MVec3d()
        var count = 0

        val velocity = MVec3d()
        var last: BlockPosition? = null
        var surface = 0.0f
        for ((position, state, chunk) in WorldIterator(aabb, world, physics.positionInfo.chunk)) {
            if (!fluid.matches(state)) continue // TODO: tags?

            val height = position.y + if (fluid.matches(chunk[position.inChunkPosition + Directions.UP])) 1.0f else fluid.getHeight(state)
            if (height < aabb.min.y) continue

            val previous = last
            if (previous == null || position.x > previous.x || position.x == previous.x && (position.y > previous.y || position.y == previous.y && position.z > previous.z)) {
                last = position
                surface = height
            }
            count++
            totalHeight = maxOf(totalHeight, height - aabb.min.y)
            if (!pushable) continue

            fluid.updateVelocity(state, position, chunk, velocity)
            if (velocity.isEmpty()) continue
            if (totalHeight < 0.4) {
                velocity *= totalHeight
            }
            totalVelocity += velocity
        }
        if (count == 0) return null

        return FluidUpdate(totalHeight, totalVelocity.unsafe, count, surface)
    }

    private fun updateVelocity(fluid: Fluid, update: FluidUpdate, normalize: Boolean) {
        if (update.velocity.length2() <= 0.0) return
        val speed = fluid.getVelocityMultiplier(physics.entity.session)
        val velocity = update.velocity.unsafe
        velocity *= 1.0 / update.count
        if (normalize) {
            velocity.vanillaNormalizeAssign()
        }
        velocity *= speed

        if (abs(physics.velocity.x) < Vec3dUtil.MARGIN && abs(physics.velocity.z) < Vec3dUtil.MARGIN && velocity.length2() < (FLUID_SPEED * FLUID_SPEED)) {
            velocity.vanillaNormalizeAssign()
            velocity *= FLUID_SPEED
        }
        physics.velocity += velocity
    }

    private fun update(fluid: Fluid?, aabb: AABB, pushable: Boolean, previousHeight: Double) {
        if (fluid == null) return
        val update = getFluidUpdate(fluid, aabb, pushable)

        if (update == null) {
            if (fluid is FluidLeaveHandler) fluid.onLeave(physics)
            return
        }
        updateVelocity(fluid, update, physics.entity !is PlayerEntity)

        heights[fluid] = update.height
        if (fluid is WaterFluid) waterSurface = update.surface.toDouble()
        val primary = this.primaryFluid
        if (primary == null || fluid.priority < primary.priority) {
            this.primaryFluid = fluid
        }

        if (previousHeight > 0.0) {
            // already in
            if (fluid is FluidCollisionHandler) fluid.onCollision(physics, update.height)
        } else {
            if (fluid is FluidEnterHandler) fluid.onEnter(physics, update.height)
        }
    }

    @Deprecated("performance")
    private fun update(type: ResourceLocation, aabb: AABB, pushable: Boolean, previousHeight: Double) {
        val fluid = physics.entity.session.registries.fluid[type] // TODO: remove this and stream fluids: waterlogged makes problems
        update(fluid, aabb, pushable, previousHeight)
    }

    private fun update(type: Identified, aabb: AABB, pushable: Boolean, previous: Double) = update(type.identifier, aabb, pushable, previous)

    private fun updateWaterSubmersion() {
        waterSubmersionState = eye is WaterFluid
        eye = null
        val eyeHeight = physics.eyeY - Fluid.MIN_LEVEL

        val vehicle = physics.entity.attachment.vehicle
        if (vehicle is Boat) {
            // TODO
        }
        val position = physics.position
        val eyePosition = BlockPosition(position.x.floor, eyeHeight.floor.clamp(BlockPosition.MIN_Y, BlockPosition.MAX_Y), position.z.floor)

        val block = physics.positionInfo.chunk?.get(eyePosition.inChunkPosition) ?: return
        if (BlockStateFlags.FLUID !in block.flags || block.block !is FluidHolder) {
            return
        }

        val fluidHeight = eyePosition.y + getFluidHeight(eyePosition, block, block.block.fluid)
        if (fluidHeight > eyeHeight) {
            eye = block.block.fluid
        }
    }


    fun updateWater(aabb: AABB? = physics.aabb?.shrink(0.001), pushable: Boolean = physics.fluidPushable, previous: Double = heights.getDouble(WaterFluid)) {
        if (aabb == null) return
        val vehicle = physics.entity.attachment.vehicle
        if (vehicle is SwimmingVehicle && !vehicle.canUpdatePassengerFluidMovement(WaterFluid)) {
            return
        }
        val hadWater = waterSurface != null || eye is WaterFluid
        val velocity = Vec3d(physics.velocity.x, physics.velocity.y, physics.velocity.z)
        update(physics.entity.session.registries.fluid.water, aabb, pushable, previous)
        splash(hadWater, velocity)
    }

    private fun clear() {
        this.heights.clear()
        primaryFluid = null
        waterSurface = null
    }

    /** Runs the water splash when this update entered water (entity/mob-tick-gaps 6). */
    private fun splash(hadWater: Boolean, velocity: Vec3d) {
        val surface = waterSurface ?: return
        if (hadWater || physics.firstTick) return
        physics.entity.waterSplash(velocity, surface)
    }

    private fun clipFluidBox(box: AABB): AABB? {
        val vehicle = physics.entity.attachment.vehicle
        if (vehicle is Boat && !vehicle.physics().isUnderwater) {
            val boatBox = vehicle.physics.aabb ?: return box
            if (boatBox.max.y >= box.max.y) return null
            if (boatBox.max.y > box.min.y) {
                return AABB(box.min.x, boatBox.max.y, box.min.z, box.max.x, box.max.y, box.max.z)
            }
        }
        return box
    }

    private fun update() {
        val previousWater = this.heights.getDouble(WaterFluid)
        val previousLava = this.heights.getDouble(LavaFluid)
        val hadWater = waterSurface != null || eye is WaterFluid
        val velocity = Vec3d(physics.velocity.x, physics.velocity.y, physics.velocity.z)

        clear()

        val raw = physics.aabb?.shrink(0.001) ?: return
        val aabb = clipFluidBox(raw) ?: return
        val pushable = physics.fluidPushable

        update(physics.entity.session.registries.fluid.water, aabb, pushable, previousWater)
        update(physics.entity.session.registries.fluid.lava, aabb, pushable, previousLava)
        splash(hadWater, velocity)
    }

    private class Contact {
        var height = 0.0
        val flow = MVec3d()
        var count = 0
        var surface = 0.0f
    }

    private fun updateLocal() {
        waterSubmersionState = eye is WaterFluid
        val previousWater = heights.getDouble(WaterFluid)
        val previousLava = heights.getDouble(LavaFluid)
        val hadWater = waterSurface != null || eye is WaterFluid
        val velocity = Vec3d(physics.velocity.x, physics.velocity.y, physics.velocity.z)
        clear()
        eye = null
        val aabb = physics.aabb ?: return
        val box = clipFluidBox(aabb.shrink(0.001)) ?: return
        val minX = box.min.x.floor
        val minY = box.min.y.floor
        val minZ = box.min.z.floor
        val maxX = box.max.x.ceil - 1
        val maxY = box.max.y.ceil - 1
        val maxZ = box.max.z.ceil - 1
        if (!world.hasFluid(AABB(minX - 1.0, minY.toDouble(), minZ - 1.0, maxX + 2.0, maxY + 1.0, maxZ + 2.0))) return

        val water = physics.entity.session.registries.fluid.water
        val lava = physics.entity.session.registries.fluid.lava
        val contacts = arrayOf(Contact(), Contact())
        val fluids = arrayOf<Fluid?>(water, lava)
        val pushable = physics.fluidPushable
        val eyeX = physics.position.x.floor
        val eyeZ = physics.position.z.floor
        val eyeY = physics.eyeY
        val flow = MVec3d()
        var eyeWater = false
        var eyeLava = false

        for (x in minX..maxX) for (y in minY..maxY) for (z in minZ..maxZ) {
            val position = BlockPosition(x, y, z)
            val state = world[position] ?: continue
            val index = when {
                water != null && water.matches(state) -> 0
                lava != null && lava.matches(state) -> 1
                else -> continue
            }
            val fluid = fluids[index]!!
            val above = world[position + Directions.UP]
            val fluidHeight = if (fluid.matches(above)) 1.0f else fluid.getHeight(state)
            val surface = y + fluidHeight.toDouble()
            if (surface < box.min.y) continue
            val contact = contacts[index]
            if (index == 0) contact.surface = y + fluidHeight
            contact.count++
            contact.height = maxOf(contact.height, surface - aabb.min.y)
            if (x == eyeX && z == eyeZ) {
                val camera = if (fluid.getHeight(state) == Fluid.MAX_LEVEL && above != null && BlockStateFlags.FULL_COLLISION in above.flags) 1.0f else fluidHeight
                if (eyeY >= y && eyeY <= y + camera.toDouble()) if (index == 0) eyeWater = true else eyeLava = true
            }
            if (!pushable) continue
            val chunk = world.chunks[position.chunkPosition] ?: continue
            fluid.updateVelocity(state, position, chunk, flow)
            if (flow.isEmpty()) continue
            if (contact.height < 0.4) flow *= contact.height
            contact.flow += flow
        }
        eye = if (eyeWater) water else if (eyeLava) lava else null

        physics.velocity += impulse(physics.velocity.unsafe, contacts.mapIndexed { index, contact -> Triple(contact.flow.unsafe, contact.count, fluids[index]?.getVelocityMultiplier(physics.entity.session) ?: 0.0) })

        for ((index, contact) in contacts.withIndex()) {
            val fluid = fluids[index] ?: continue
            val previous = if (index == 0) previousWater else previousLava
            if (contact.count == 0) {
                if (fluid is FluidLeaveHandler) fluid.onLeave(physics)
                continue
            }
            heights[fluid] = contact.height
            if (index == 0) waterSurface = contact.surface.toDouble()
            if (primaryFluid == null) primaryFluid = fluid
            if (previous > 0.0) {
                if (fluid is FluidCollisionHandler) fluid.onCollision(physics, contact.height)
            } else if (fluid is FluidEnterHandler) fluid.onEnter(physics, contact.height)
        }
        splash(hadWater, velocity)
    }

    override fun tick() {
        if (physics.deferInsideBlocks) return updateLocal()
        update()
        updateWaterSubmersion()
    }

    operator fun get(fluid: Fluid?) = this.heights.getDouble(fluid)
    operator fun get(fluid: ResourceLocation) = this.heights.getDouble(fluid) // that works because the fluid is using the identifier as hashCode and equals
    operator fun get(fluid: Identified) = this[fluid.identifier]

    companion object {
        private const val FLUID_SPEED = 0.0045000000000000005

        fun impulse(velocity: Vec3d, contacts: List<Triple<Vec3d, Int, Double>>): Vec3d {
            val impulse = MVec3d()
            for ((flow, count, scale) in contacts) {
                if (count == 0 || flow.length2() < 1.0E-5) continue
                impulse += flow * (scale / count)
            }
            val length = impulse.length()
            val x = velocity.x + impulse.x
            val z = velocity.z + impulse.z
            if (x * x + z * z < 9.0E-6 && length > 1.0E-5 && length < FLUID_SPEED) {
                impulse *= FLUID_SPEED / length
            }
            return impulse.unsafe
        }
    }
}
