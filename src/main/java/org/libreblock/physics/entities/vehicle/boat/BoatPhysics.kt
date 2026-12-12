/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.physics.entities.vehicle.boat

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.math.simple.DoubleMath.ceil
import de.bixilon.kutil.math.simple.DoubleMath.floor
import org.libreblock.data.SoundCategories
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityEffects
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.vehicle.boat.Boat
import org.libreblock.data.registries.blocks.shapes.collision.context.EntityCollisionContext
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.types.fluid.FluidBlock
import org.libreblock.data.registries.blocks.types.fluid.FluidFilled
import org.libreblock.data.registries.blocks.types.fluid.water.WaterFluidBlock
import org.libreblock.data.registries.blocks.types.properties.shape.collision.CollidableBlock
import org.libreblock.data.registries.fluid.fluids.WaterFluid.Companion.isWaterlogged
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.physics.VanillaMath
import org.libreblock.physics.entities.EntityPhysics
import org.libreblock.physics.parts.InsideBlocksPhysics.applyInsideBlocks
import org.libreblock.physics.parts.InsideBlocksPhysics.applyInsideBlocksSegment
import org.libreblock.physics.properties.SwimmingVehicle
import org.libreblock.protocol.packets.c2s.play.entity.move.vehicle.SteerBoatC2SP
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

class BoatPhysics(entity: Boat) : EntityPhysics<Boat>(entity), SwimmingVehicle {
    var location: Boat.BoatLocations = Boat.BoatLocations.AIR
    var oldLocation: Boat.BoatLocations = Boat.BoatLocations.AIR

    var waterLevel = 0.0
    var landFriction = 0.0f
    var deltaRotation = 0.0f
    var lastYd = 0.0

    var paddleSoundCount = 0
        private set
    var lastPaddleSound: ResourceLocation? = null
        private set
    var bubbleSplashChecks = 0
        private set

    override val deferInsideBlocks: Boolean get() = true

    val isUnderwater: Boolean
        get() = location == Boat.BoatLocations.SUBMERGED || location == Boat.BoatLocations.SUBMERGED_FLOWING

    override val inWater: Boolean get() = isUnderwater

    override fun canUpdatePassengerFluidMovement(fluid: Identified): Boolean = isUnderwater

    override fun getGravity(vertical: Double): Double = if (entity.hasGravity) GRAVITY else 0.0

    override fun getVerticalDrag(): Double = 1.0

    private fun isPaddleActive(side: Int): Boolean {
        if (entity.primaryPassenger == null) return false
        return if (side == 0) entity.isLeftPaddleTurning else entity.isRightPaddleTurning
    }

    private fun isWaterSource(state: BlockState): Boolean {
        if (state.block is FluidFilled) return true
        if (state.isWaterlogged()) return true
        if (state.block is WaterFluidBlock) return state[FluidBlock.LEVEL] == 0
        return false
    }

    private fun getWaterHeight(pos: BlockPosition, state: BlockState): Float {
        val water = entity.session.registries.fluid.water ?: return 0.0f
        if (!water.matches(state)) return 0.0f
        val above = entity.session.world[pos + Directions.UP]
        return if (water.matches(above)) 1.0f else water.getHeight(state)
    }

    private fun checkUnderwater(): Boat.BoatLocations? {
        val aabb = aabb ?: return null
        val world = entity.session.world
        val water = entity.session.registries.fluid.water ?: return null
        val top = aabb.max.y + 0.001
        val minX = aabb.min.x.floor
        val maxX = aabb.max.x.ceil
        val minY = aabb.max.y.floor
        val maxY = top.ceil
        val minZ = aabb.min.z.floor
        val maxZ = aabb.max.z.ceil
        var underwater = false
        for (x in minX until maxX) {
            for (y in minY until maxY) {
                for (z in minZ until maxZ) {
                    val pos = BlockPosition(x, y, z)
                    val state = world[pos] ?: continue
                    if (!water.matches(state)) continue
                    val surface = y + getWaterHeight(pos, state).toDouble()
                    if (top < surface) {
                        if (!isWaterSource(state)) {
                            waterLevel = aabb.max.y
                            return Boat.BoatLocations.SUBMERGED_FLOWING
                        }
                        underwater = true
                    }
                }
            }
        }
        return if (underwater) {
            waterLevel = aabb.max.y
            Boat.BoatLocations.SUBMERGED
        } else null
    }

    private fun checkInWater(): Boolean {
        val aabb = aabb ?: return false
        val world = entity.session.world
        val water = entity.session.registries.fluid.water ?: return false
        val minX = aabb.min.x.floor
        val maxX = aabb.max.x.ceil
        val minY = aabb.min.y.floor
        val maxY = (aabb.min.y + 0.001).ceil
        val minZ = aabb.min.z.floor
        val maxZ = aabb.max.z.ceil
        var found = false
        var maxSurface = Double.MIN_VALUE
        for (x in minX until maxX) {
            for (y in minY until maxY) {
                for (z in minZ until maxZ) {
                    val pos = BlockPosition(x, y, z)
                    val state = world[pos] ?: continue
                    if (!water.matches(state)) continue
                    val surface = y + getWaterHeight(pos, state).toDouble()
                    maxSurface = max(maxSurface, surface)
                    if (aabb.min.y < surface) found = true
                }
            }
        }
        if (found) waterLevel = maxSurface
        return found
    }

    fun getGroundFriction(): Float {
        val aabb = aabb ?: return Float.NaN
        val slab = AABB(aabb.min.x, aabb.min.y - 0.001, aabb.min.z, aabb.max.x, aabb.min.y, aabb.max.z)
        val minX = slab.min.x.floor - 1
        val maxX = slab.max.x.ceil
        val minY = slab.min.y.floor - 1
        val maxY = slab.max.y.ceil
        val minZ = slab.min.z.floor - 1
        val maxZ = slab.max.z.ceil
        val world = entity.session.world
        val context = EntityCollisionContext(entity, this, aabb)
        var sum = 0.0f
        var count = 0
        for (x in minX..maxX) {
            val endX = x == minX || x == maxX
            for (z in minZ..maxZ) {
                val endZ = z == minZ || z == maxZ
                if (endX && endZ) continue
                val edge = if (endX || endZ) 1 else 0
                for (y in (minY + edge)..(maxY - edge)) {
                    val pos = BlockPosition(x, y, z)
                    val state = world[pos] ?: continue
                    val block = state.block
                    if (block.identifier == LILY_PAD) continue
                    if (BlockStateFlags.COLLISIONS !in state.flags || block !is CollidableBlock) continue
                    val shape = when {
                        BlockStateFlags.FULL_COLLISION in state.flags -> Shape.FULL
                        else -> block.collisionShape ?: block.getCollisionShape(state) ?: block.getCollisionShape(entity.session, context, pos, state)
                    } ?: continue
                    if (shape.intersects(slab, -pos)) {
                        sum += block.friction
                        count++
                    }
                }
            }
        }
        return sum / count.toFloat()
    }

    fun getStatus(): Boat.BoatLocations {
        checkUnderwater()?.let { return it }
        if (checkInWater()) return Boat.BoatLocations.WATER
        val friction = getGroundFriction()
        if (friction > 0.0f) {
            landFriction = friction
            return Boat.BoatLocations.LAND
        }
        return Boat.BoatLocations.AIR
    }

    private fun getWaterLevelAbove(): Double {
        val aabb = aabb ?: return position.y
        val world = entity.session.world
        val water = entity.session.registries.fluid.water ?: return aabb.max.y
        val minX = aabb.min.x.floor
        val maxX = aabb.max.x.ceil
        val minY = aabb.max.y.floor
        val maxY = (aabb.max.y - lastYd).ceil
        val minZ = aabb.min.z.floor
        val maxZ = aabb.max.z.ceil
        for (y in minY until maxY) {
            var maxH = 0.0f
            for (x in minX until maxX) {
                for (z in minZ until maxZ) {
                    val pos = BlockPosition(x, y, z)
                    val state = world[pos] ?: continue
                    if (water.matches(state)) {
                        maxH = max(maxH, getWaterHeight(pos, state))
                    }
                }
            }
            if (maxH < 1.0f) return y + maxH.toDouble()
        }
        return (maxY + 1).toDouble()
    }

    private fun floatBoat() {
        if (oldLocation == Boat.BoatLocations.AIR && location != Boat.BoatLocations.AIR && location != Boat.BoatLocations.LAND) {
            val targetY = getWaterLevelAbove() - entity.dimensions.y + 0.101
            val aabb = aabb
            if (aabb != null && entity.session.world.isSpaceEmpty(entity, aabb.offset(Vec3d(0.0, targetY - position.y, 0.0)), positionInfo.chunk)) {
                forceTeleport(Vec3d(position.x, targetY, position.z))
                velocity.y = 0.0
            }
            lastYd = 0.0
            location = Boat.BoatLocations.WATER
            return
        }

        var gravity = if (entity.hasGravity) -GRAVITY else 0.0
        var buoyancy = 0.0
        var invFriction = 0.05f

        when (location) {
            Boat.BoatLocations.WATER -> {
                buoyancy = (waterLevel - position.y) / entity.dimensions.y.toDouble()
                invFriction = 0.9f
            }
            Boat.BoatLocations.SUBMERGED_FLOWING -> {
                gravity = -7.0E-4
                invFriction = 0.9f
            }
            Boat.BoatLocations.SUBMERGED -> {
                buoyancy = 0.01f.toDouble()
                invFriction = 0.45f
            }
            Boat.BoatLocations.AIR -> {
                invFriction = 0.9f
            }
            Boat.BoatLocations.LAND -> {
                invFriction = landFriction
                if (entity.primaryPassenger is PlayerEntity) {
                    landFriction /= 2.0f
                }
            }
        }

        velocity.x *= invFriction.toDouble()
        velocity.z *= invFriction.toDouble()
        velocity.y += gravity
        deltaRotation *= invFriction

        if (buoyancy > 0.0) {
            velocity.y = (velocity.y + buoyancy * (GRAVITY / 0.65)) * 0.75
        }
    }

    private fun controlBoat() {
        val input = entity.input
        var accel = 0.0f
        if (input.left) deltaRotation -= 1.0f
        if (input.right) deltaRotation += 1.0f
        if (input.right != input.left && !input.forward && !input.backward) accel += 0.005f

        val newYaw = rotation.yaw + deltaRotation
        forceSetRotation(EntityRotation(newYaw, rotation.pitch))

        if (input.forward) accel += 0.04f
        if (input.backward) accel -= 0.005f

        val theta = -newYaw * VanillaMath.DEGREES_TO_RADIANS
        velocity.x += (VanillaMath.sin(theta) * accel).toDouble()
        velocity.z += (VanillaMath.cos(theta) * accel).toDouble()

        val leftPaddle = (input.right && !input.left) || input.forward
        val rightPaddle = (input.left && !input.right) || input.forward
        entity.setPaddleState(leftPaddle, rightPaddle)
        entity.session.connection.send(SteerBoatC2SP(leftPaddle, rightPaddle))
    }

    private fun tickPaddleAnimation() {
        for (i in 0..1) {
            if (isPaddleActive(i)) {
                val angle = entity.paddlePhases[i]
                if (!entity.isSilent && (angle % VanillaMath.TWO_PI) <= VanillaMath.QUARTER_PI && ((angle + VanillaMath.EIGHTH_PI) % VanillaMath.TWO_PI) >= VanillaMath.QUARTER_PI) {
                    val postStatus = getStatus()
                    val sound = when (postStatus) {
                        Boat.BoatLocations.WATER, Boat.BoatLocations.SUBMERGED, Boat.BoatLocations.SUBMERGED_FLOWING -> PADDLE_WATER_SOUND
                        Boat.BoatLocations.LAND -> PADDLE_LAND_SOUND
                        Boat.BoatLocations.AIR -> null
                    }
                    if (sound != null) {
                        val view = EntityEffects.viewVector(rotation.pitch, rotation.yaw)
                        val dx = if (i == 1) -view.z else view.z
                        val dz = if (i == 1) view.x else -view.x
                        val u = entity.random.nextFloat()
                        val pitch = 0.8f + 0.4f * u
                        lastPaddleSound = sound
                        paddleSoundCount++
                        // Level sound call on client plays no local audio (sound/engine), but draws u above
                        onPaddleSoundTrigger?.invoke(sound, Vec3d(position.x + dx, position.y, position.z + dz), pitch)
                    }
                }
                entity.paddlePhases[i] = angle + VanillaMath.EIGHTH_PI
            } else {
                entity.paddlePhases[i] = 0.0f
            }
        }
    }

    var onPaddleSoundTrigger: ((ResourceLocation, Vec3d, Float) -> Unit)? = null

    fun onAboveBubbleColumn(drag: Boolean) {
        bubbleSplashChecks++
        if (isUnderwater) return
        if (entity.random.nextInt(100) == 0) {
            val pitch = 0.8f + 0.4f * entity.random.nextFloat()
            val seed = entity.session.world.random.nextLong()
            entity.session.world.audio?.play(SWIM_SPLASH_SOUND, position, 1.0f, pitch, SoundCategories.NEUTRAL, seed)
            val dx = entity.random.nextFloat().toDouble()
            val dz = entity.random.nextFloat().toDouble()
            entity.session.world.particle?.let { particles ->
                entity.session.registries.particleType[SPLASH_PARTICLE]?.let { type ->
                    particles.spawn(entity.session, type, Vec3d(position.x + dx, position.y + 0.7, position.z + dz))
                }
            }
        }
    }

    private fun pushOtherEntities() {
        val box = aabb ?: return
        val expanded = AABB(box.min.x - 0.2f, box.min.y + 0.01f, box.min.z - 0.2f, box.max.x + 0.2f, box.max.y - 0.01f, box.max.z + 0.2f)
        for (other in entity.session.world.entities) {
            if (other === entity || other is org.libreblock.data.entities.entities.player.local.LocalPlayerEntity) continue
            if (other.attachment.vehicle != null) continue
            val otherBox = other.physics.aabb ?: continue
            if (!expanded.intersects(otherBox)) continue
            val canPush = if (other is Boat) otherBox.min.y < box.max.y else otherBox.min.y <= box.min.y
            if (!canPush) continue
            val dx = other.physics.position.x - position.x
            val dz = other.physics.position.z - position.z
            val sep = max(abs(dx), abs(dz))
            if (sep < 0.01f) continue
            val scale = 0.05f / if (sep >= 1.0) sep else sqrt(sep)
            other.physics.velocity.x += dx * scale
            other.physics.velocity.z += dz * scale
        }
    }

    override fun tick() {
        oldLocation = location
        location = getStatus()

        super.tick()
        entity.baseTickFire()

        if (!entity.clientControlled) {
            velocity.clear()
            deltaRotation = 0.0f
        } else {
            if (entity.attachment.firstPassenger !is PlayerEntity) {
                entity.setPaddleState(false, false)
            }
            floatBoat()
            controlBoat()
            move(velocity.unsafe)
        }

        tickPaddleAnimation()

        applyInsideBlocks()
        if (entity.clientControlled) {
            lastYd = velocity.y
        }
        applyInsideBlocksSegment(oldPosition, position)

        pushOtherEntities()
    }

    companion object {
        const val GRAVITY = 0.04
        private val LILY_PAD = minecraft("lily_pad")
        val PADDLE_WATER_SOUND = minecraft("entity.boat.paddle_water")
        val PADDLE_LAND_SOUND = minecraft("entity.boat.paddle_land")
        private val SWIM_SPLASH_SOUND = minecraft("entity.generic.splash")
        private val SPLASH_PARTICLE = minecraft("splash")
    }
}
