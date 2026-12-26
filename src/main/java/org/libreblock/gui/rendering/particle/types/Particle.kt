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

package org.libreblock.gui.rendering.particle.types

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.Axes
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.data.registries.particle.data.ParticleData
import org.libreblock.data.registries.blocks.shapes.collision.context.ParticleCollisionContext
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.registries.shapes.collision.CollisionShape
import org.libreblock.data.registries.shapes.collision.NearShapes
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPosition.Companion.clampX
import org.libreblock.data.world.positions.BlockPosition.Companion.clampY
import org.libreblock.data.world.positions.BlockPosition.Companion.clampZ
import org.libreblock.gui.rendering.particle.ParticleGroups
import org.libreblock.gui.rendering.particle.ParticleRandom
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.*
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sqrt

/** A client particle of spec `rendering/particles`, rules 9 to 14. */
abstract class Particle(
    val session: PlaySession,
    x: Double, y: Double, z: Double,
    velocity: Vec3d? = null,
    val random: Random = ParticleRandom(),
) {
    var x = x
    var y = y
    var z = z
    var previousX = x
    var previousY = y
    var previousZ = z
    var velocityX = 0.0
    var velocityY = 0.0
    var velocityZ = 0.0

    var minX = 0.0; private set
    var minY = 0.0; private set
    var minZ = 0.0; private set
    var maxX = 0.0; private set
    var maxY = 0.0; private set
    var maxZ = 0.0; private set
    var width = 0.6f; private set
    var height = 1.8f; private set

    var age = 0
    var lifetime = 0
    var gravity = 0.0f
    var friction = 0.98f
    var physics = true
    var speedUp = false
    var onGround = false
    var stopped = false
    var removed = false
        private set
    var counted = false

    open val group get() = ParticleGroups.BILLBOARD

    val position get() = Vec3d(x, y, z)
    val velocity get() = Vec3d(velocityX, velocityY, velocityZ)
    val aabb get() = AABB(minX, minY, minZ, maxX, maxY, maxZ)

    init {
        setSize(0.2f, 0.2f)
        setPosition(x, y, z)
        lifetime = (4.0f / (random.nextFloat() * 0.9f + 0.1f)).toInt()
        if (velocity != null) {
            val px = velocity.x + (random.nextFloat() * 2.0f - 1.0f) * JITTER
            val py = velocity.y + (random.nextFloat() * 2.0f - 1.0f) * JITTER
            val pz = velocity.z + (random.nextFloat() * 2.0f - 1.0f) * JITTER
            val speed = (random.nextFloat() + random.nextFloat() + 1.0f) * 0.15f
            val length = sqrt(px * px + py * py + pz * pz)
            velocityX = px / length * speed * JITTER
            velocityY = py / length * speed * JITTER + 0.1
            velocityZ = pz / length * speed * JITTER
        }
    }

    fun setVelocity(x: Double, y: Double, z: Double) {
        velocityX = x; velocityY = y; velocityZ = z
    }

    fun setPosition(x: Double, y: Double, z: Double) {
        this.x = x; this.y = y; this.z = z
        val half = width / 2.0f
        setBox(x - half, y, z - half, x + half, y + height, z + half)
    }

    fun setSize(width: Float, height: Float) {
        if (width == this.width && height == this.height) return
        this.width = width
        this.height = height
        val centerX = (minX + maxX) / 2.0
        val centerZ = (minZ + maxZ) / 2.0
        val half = width / 2.0f
        setBox(centerX - half, minY, centerZ - half, centerX + half, minY + height, centerZ + half)
    }

    private fun setBox(minX: Double, minY: Double, minZ: Double, maxX: Double, maxY: Double, maxZ: Double) {
        this.minX = minX; this.minY = minY; this.minZ = minZ
        this.maxX = maxX; this.maxY = maxY; this.maxZ = maxZ
    }

    protected fun moveBox(x: Double, y: Double, z: Double) {
        setBox(minX + x, minY + y, minZ + z, maxX + x, maxY + y, maxZ + z)
        this.x = (minX + maxX) / 2.0
        this.y = minY
        this.z = (minZ + maxZ) / 2.0
    }

    /** Applies the per-axis power of a seven-value spawn: x and z scaled, y scaled around 0.1. */
    fun power(power: Float) {
        velocityX *= power
        velocityY = (velocityY - SINGLE_0_1) * power + SINGLE_0_1
        velocityZ *= power
    }

    fun scale(scale: Float) {
        setSize(0.2f * scale, 0.2f * scale)
    }

    fun remove() {
        if (removed) return
        removed = true
        if (counted) {
            session.world.particle?.release(this)
            counted = false
        }
    }

    protected fun savePrevious() {
        previousX = x; previousY = y; previousZ = z
    }

    /** Rule 12 lifetime step: removes on a tick that begins at or past the lifetime, otherwise ages by one. */
    protected fun ageOrRemove(): Boolean {
        if (age >= lifetime) {
            remove()
            return false
        }
        age++
        return true
    }

    /** The counter-style lifetime step: removes when no life is left, otherwise decrements it. */
    protected fun countDownOrRemove(): Boolean {
        if (lifetime <= 0) {
            remove()
            return false
        }
        lifetime--
        return true
    }

    open fun tick() {
        savePrevious()
        if (!ageOrRemove()) return
        velocityY -= 0.04 * gravity
        move(velocityX, velocityY, velocityZ)
        if (speedUp && y == previousY) {
            velocityX *= 1.1
            velocityZ *= 1.1
        }
        velocityX *= friction
        velocityY *= friction
        velocityZ *= friction
        if (onGround) {
            velocityX *= 0.7
            velocityZ *= 0.7
        }
    }

    open fun move(x: Double, y: Double, z: Double) {
        if (stopped) return
        var dx = x
        var dy = y
        var dz = z
        if (physics && (x != 0.0 || y != 0.0 || z != 0.0) && x * x + y * y + z * z < MAX_COLLISION_SPEED && !CollisionShape.isFree(session.world, aabb, x, y, z, NEAR.get())) {
            val collided = collide(x, y, z)
            dx = collided[0]; dy = collided[1]; dz = collided[2]
        }
        if (dx != 0.0 || dy != 0.0 || dz != 0.0) moveBox(dx, dy, dz)
        if (!physics) return
        if (abs(y) >= STOP_THRESHOLD && abs(dy) < STOP_THRESHOLD) stopped = true
        onGround = y != dy && y < 0.0
        if (x != dx) velocityX = 0.0
        if (z != dz) velocityZ = 0.0
    }

    protected open fun collide(x: Double, y: Double, z: Double): DoubleArray {
        val box = aabb
        val near = NEAR.get()
        if (near.complete) return stopped(x, y, z) { axis, offset, distance -> near.calculateMaxDistance(box, offset, distance, axis) }
        val movement = Vec3d(x, y, z)
        val context = ParticleCollisionContext(this, box)
        // the box around a long movement has very many blocks, those along each axis are few
        val shape = if (movement.length2() < LONG_MOVEMENT) CollisionShape(session.world, context, box, movement, null) else null

        fun distance(axis: Axes, offset: Vec3d, distance: Double): Double {
            if (shape != null) return shape.calculateMaxDistance(box, offset, distance, axis)
            val way = when (axis) {
                Axes.X -> Vec3d(distance, 0.0, 0.0)
                Axes.Y -> Vec3d(0.0, distance, 0.0)
                Axes.Z -> Vec3d(0.0, 0.0, distance)
            }
            val along = CollisionShape(session.world, context, box, movement, null, path = (box + Vec3d(offset.x, offset.y, offset.z)).extend(way))
            try {
                return along.calculateMaxDistance(box, offset, distance, axis)
            } finally {
                along.free()
            }
        }

        try {
            return stopped(x, y, z, ::distance)
        } finally {
            shape?.free()
        }
    }

    /** The movement one axis after the other, each as far as [distance] says from the offset so far. */
    private inline fun stopped(x: Double, y: Double, z: Double, distance: (Axes, Vec3d, Double) -> Double): DoubleArray {
        val offset = MVec3d()
        if (y != 0.0) offset.y = distance(Axes.Y, offset.unsafe, y)
        val zFirst = abs(x) < abs(z)
        if (zFirst && z != 0.0) offset.z = distance(Axes.Z, offset.unsafe, z)
        if (x != 0.0) offset.x = distance(Axes.X, offset.unsafe, x)
        if (!zFirst && z != 0.0) offset.z = distance(Axes.Z, offset.unsafe, z)
        return doubleArrayOf(offset.x, offset.y, offset.z)
    }

    /** Inserts a child particle through the world insertion routine of rule 3. */
    fun insert(id: ResourceLocation, x: Double, y: Double, z: Double, velocityX: Double = 0.0, velocityY: Double = 0.0, velocityZ: Double = 0.0, alwaysVisible: Boolean = false, override: Boolean? = null, data: ((ParticleType) -> ParticleData)? = null): Particle? {
        val renderer = session.world.particle ?: return null
        val type = session.registries.particleType[id] ?: return null
        return renderer.insert(session, type, Vec3d(x, y, z), MVec3d(velocityX, velocityY, velocityZ), data?.invoke(type) ?: type.default(), alwaysVisible, override)
    }

    val blockPosition get() = BlockPosition(floor(x).toInt().clampX(), floor(y).toInt().clampY(), floor(z).toInt().clampZ())

    companion object {
        private val NEAR = ThreadLocal.withInitial { NearShapes() }
        const val JITTER = 0.4f
        const val SINGLE_0_1 = 0.1f
        const val MAX_COLLISION_SPEED = 10000.0
        const val LONG_MOVEMENT = 16.0
        const val STOP_THRESHOLD = 1.0E-5
    }
}
