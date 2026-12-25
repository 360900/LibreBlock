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
import org.libreblock.data.Tickable
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.vehicle.boat.Boat
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.fluid.Fluid
import org.libreblock.data.registries.fluid.fluids.LavaFluid
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.registries.fluid.handler.FluidCollisionHandler
import org.libreblock.data.registries.fluid.handler.FluidEnterHandler
import org.libreblock.data.registries.fluid.handler.FluidLeaveHandler
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.iterator.WorldIterator
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPosition.Companion.clampX
import org.libreblock.data.world.positions.BlockPosition.Companion.clampY
import org.libreblock.data.world.positions.BlockPosition.Companion.clampZ
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil
import org.libreblock.physics.VanillaMath.vanillaNormalizeAssign
import org.libreblock.physics.entities.EntityPhysics
import org.libreblock.physics.properties.SwimmingVehicle
import org.libreblock.tags.MinecraftTagTypes
import it.unimi.dsi.fastutil.objects.Object2DoubleOpenHashMap
import kotlin.math.abs

class SubmersionState(private val physics: EntityPhysics<*>) : Tickable {
    private val world = physics.entity.session.world
    var eye: Fluid? = null
        private set
    val heights: Object2DoubleOpenHashMap<Fluid> = Object2DoubleOpenHashMap(0, 0.1f)

    var primaryFluid: Fluid? = null
        private set

    /** Surface of the last counted water cell of the latest update; null without water contact (entity/mob-tick-gaps 8.5). */
    var waterSurface: Double? = null
        private set

    /** Height of the splash particles; the fluid at the block position when the water tag lacks water. */
    val splashSurface: Double?
        get() {
            val surface = waterSurface ?: return null
            val fluids = physics.entity.session.registries.fluid
            val water = fluids.water ?: return surface
            val tag = physics.entity.session.tags[MinecraftTagTypes.FLUID]?.get(WaterFluid.identifier) ?: return surface
            if (water in tag) return surface
            val position = physics.positionInfo.position
            val state = world[position]
            val fluid = if (water.matches(state)) water else fluids.lava?.takeIf { it.matches(state) }
            val height = if (state == null || fluid == null) 0.0f else fluid.cellHeight(state, world[position + Directions.UP])
            return (position.y + height).toDouble()
        }

    val inSwimmable get() = heights.object2DoubleEntrySet().any { it.doubleValue > 0.0 && isSwimmable(it.key) }
    val eyeInSwimmable get() = isSwimmable(eye)

    /** Servers of versions without the tag only allow swimming in water. */
    private fun isSwimmable(fluid: Fluid?): Boolean {
        if (fluid == null) return false
        val tag = physics.entity.session.tags[MinecraftTagTypes.FLUID]?.get(SWIMMABLE) ?: return fluid is WaterFluid
        return fluid in tag
    }

    fun isSwimmable(state: BlockState?): Boolean {
        val fluids = physics.entity.session.registries.fluid
        return isSwimmable(fluids.water?.takeIf { it.matches(state) } ?: fluids.lava?.takeIf { it.matches(state) })
    }

    private fun hasFluid(aabb: AABB) = world.hasFluid(AABB(aabb.min.x - 1, aabb.min.y, aabb.min.z - 1, aabb.max.x + 1, aabb.max.y, aabb.max.z + 1))

    private fun getFluidUpdate(fluid: Fluid, aabb: AABB, pushable: Boolean): FluidUpdate? {
        var totalHeight = 0.0
        val totalVelocity = MVec3d()
        var count = 0

        val velocity = MVec3d()
        var last: BlockPosition? = null
        var surface = 0.0f
        for ((position, state, chunk) in WorldIterator(aabb, world, physics.positionInfo.chunk)) {
            if (!fluid.matches(state)) continue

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

    private fun update(fluid: Fluid?, aabb: AABB, pushable: Boolean, previousHeight: Double, near: Boolean = hasFluid(aabb)) {
        if (fluid == null) return
        val update = if (near) getFluidUpdate(fluid, aabb, pushable) else null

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
        eye = null
        if (heights.isEmpty()) return
        val eyeHeight = physics.eyeY
        val position = physics.position
        val eyePosition = BlockPosition(position.x.floor.clampX(), eyeHeight.floor.clampY(), position.z.floor.clampZ())

        val block = world[eyePosition] ?: return
        val fluids = physics.entity.session.registries.fluid
        val fluid = when {
            fluids.water?.matches(block) == true -> fluids.water
            fluids.lava?.matches(block) == true -> fluids.lava
            else -> return
        } ?: return
        if (!heights.containsKey(fluid) || eyeHeight < eyePosition.y) return
        val above = world[eyePosition + Directions.UP]
        if (eyeHeight <= eyePosition.y + fluid.cameraHeight(block, above).toDouble()) {
            eye = fluid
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
        if (hadWater || physics.firstTick) return
        val surface = splashSurface ?: return
        physics.entity.waterSplash(velocity, surface)
    }

    private fun clipFluidBox(box: AABB): AABB? {
        val vehicle = physics.entity.attachment.vehicle
        if (vehicle is Boat && vehicle.physics.submersion.eye !is WaterFluid) {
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

        val near = hasFluid(aabb)
        update(physics.entity.session.registries.fluid.water, aabb, pushable, previousWater, near)
        update(physics.entity.session.registries.fluid.lava, aabb, pushable, previousLava, near)
        splash(hadWater, velocity)
    }

    private class Contact {
        var height = 0.0
        val flow = MVec3d()
        var count = 0
        var surface = 0.0f
    }

    private fun updateLocal() {
        val previousWater = heights.getDouble(WaterFluid)
        val previousLava = heights.getDouble(LavaFluid)
        val hadWater = waterSurface != null || eye is WaterFluid
        val velocity = Vec3d(physics.velocity.x, physics.velocity.y, physics.velocity.z)
        clear()
        eye = null
        val aabb = physics.aabb ?: return
        val box = clipFluidBox(aabb.shrink(0.001)) ?: return
        val minX = box.min.x.floor.clampX()
        val minY = box.min.y.floor.clampY()
        val minZ = box.min.z.floor.clampZ()
        val maxX = box.max.x.ceil.clampX() - 1
        val maxY = box.max.y.ceil.clampY() - 1
        val maxZ = box.max.z.ceil.clampZ() - 1
        if (!world.hasFluid(AABB(minX - 1.0, minY.toDouble(), minZ - 1.0, maxX + 2.0, maxY + 1.0, maxZ + 2.0))) return

        val water = physics.entity.session.registries.fluid.water
        val lava = physics.entity.session.registries.fluid.lava
        val contacts = arrayOf(Contact(), Contact())
        val fluids = arrayOf<Fluid?>(water, lava)
        val pushable = physics.fluidPushable
        val eyeX = physics.position.x.floor.clampX()
        val eyeZ = physics.position.z.floor.clampZ()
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
            val fluidHeight = fluid.cellHeight(state, above)
            val surface = y + fluidHeight.toDouble()
            if (surface < box.min.y) continue
            val contact = contacts[index]
            if (index == 0) contact.surface = y + fluidHeight
            contact.count++
            contact.height = maxOf(contact.height, surface - aabb.min.y)
            if (x == eyeX && z == eyeZ) {
                val camera = fluid.cameraHeight(state, above).toDouble()
                if (eyeY >= y && eyeY <= y + camera) if (index == 0) eyeWater = true else eyeLava = true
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
        if (physics.localFluids) return updateLocal()
        update()
        updateWaterSubmersion()
    }

    operator fun get(fluid: Fluid?) = this.heights.getDouble(fluid)
    operator fun get(fluid: ResourceLocation) = this.heights.getDouble(fluid) // that works because the fluid is using the identifier as hashCode and equals
    operator fun get(fluid: Identified) = this[fluid.identifier]

    companion object {
        private val SWIMMABLE = minecraft("swimmable")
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
