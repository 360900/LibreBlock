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
package org.libreblock.data.entities.entities.vehicle

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.npc.villager.Villager
import org.libreblock.data.entities.entities.npc.villager.WanderingTrader
import org.libreblock.data.entities.interpolation.EntityAngles
import org.libreblock.data.entities.interpolation.EntityInterpolator
import org.libreblock.data.entities.interpolation.LinearInterpolator
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.fluid.fluids.LavaFluid
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.physics.entities.vehicle.minecart.MinecartPhysics
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.math.SineTable

abstract class AbstractMinecart(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Entity(session, entityType, data, position, rotation) {
    override val hasBaseTick: Boolean get() = false
    var lastMotion = Vec3d.EMPTY
        private set

    override fun setVelocityFromPacket(velocity: Vec3d) {
        lastMotion = velocity
        super.setVelocityFromPacket(velocity)
    }

    /** entity/interpolation-tracking 38b. */
    override fun passengerAttachment(passenger: Entity): Vec3d = if (passenger is Villager || passenger is WanderingTrader) Vec3d.EMPTY else super.passengerAttachment(passenger)

    override fun spawnVelocity(velocity: Vec3d) = setVelocityFromPacket(velocity)

    /** `minecraft:minecart_improvements` movement (entity/interpolation-tracking 16 and 27). */
    val experimental: Boolean get() = MINECART_IMPROVEMENTS in session.features

    class TrackStep(val position: Vec3d, val velocity: Vec3d, val yaw: Float, val pitch: Float, val weight: Float)

    private val pending: MutableList<TrackStep> = ArrayList()
    var track: List<TrackStep> = emptyList()
        private set
    var trackWeight = 0.0
        private set
    private var old = TrackStep(Vec3d.EMPTY, Vec3d.EMPTY, 0.0f, 0.0f, 0.0f)
    var lerpDelay = 0
        private set
    private var memo: Triple<Float, Int, TrackStep>? = null

    fun addTrack(steps: List<TrackStep>) {
        if (experimental) synchronized(pending) { pending += steps }
    }

    private fun tickTrack() {
        val physics = physics
        if (--lerpDelay <= 0) {
            old = TrackStep(physics.position, Vec3d(physics.velocity), physics.rotation.yaw, physics.rotation.pitch, 0.0f)
            track = emptyList()
            synchronized(pending) {
                if (pending.isEmpty()) return@synchronized
                track = pending.toList()
                pending.clear()
                trackWeight = track.fold(0.0) { sum, step -> sum + step.weight }
                lerpDelay = if (trackWeight == 0.0) 0 else TRACK_TICKS
            }
        }
        val step = trackStep(1.0f) ?: return
        physics.forceTeleport(step.position)
        setVelocity(step.velocity)
        applyRotation(step.yaw, step.pitch)
    }

    private fun applyRotation(yaw: Float, pitch: Float) {
        val current = physics.rotation
        physics.forceSetRotation(EntityRotation(
            if (yaw.isFinite()) yaw else current.yaw,
            if (pitch.isFinite()) pitch else current.pitch,
        ))
    }

    /** The track curve at [partial] while steps are running, else null (entity/interpolation-tracking 27b and 27d, rendering/entity-models 126). */
    fun trackStep(partial: Float): TrackStep? = track.let { if (it.isEmpty()) null else trackLerp(partial, it) }

    /** Track curve at [partial] (entity/interpolation-tracking 27c), with the memo of edge case 10. */
    fun trackLerp(partial: Float, track: List<TrackStep> = this.track): TrackStep {
        memo?.let { if (it.first == partial && it.second == lerpDelay) return it.third }
        val alpha = ((TRACK_TICKS - lerpDelay).toFloat() + partial) / TRACK_TICKS.toFloat()
        var accumulated = 0.0f
        var index = track.lastIndex
        var delta = 1.0f
        for ((i, step) in track.withIndex()) {
            if (step.weight <= 0.0f) continue
            accumulated += step.weight
            if (!(accumulated.toDouble() >= trackWeight * alpha.toDouble())) continue // a not-a-number weight selects no step
            delta = ((alpha.toDouble() * trackWeight - (accumulated - step.weight).toDouble()) / step.weight.toDouble()).toFloat()
            index = i
            break
        }
        val to = track[index]
        val from = if (index > 0) track[index - 1] else old
        val d = delta.toDouble()
        val step = TrackStep(EntityAngles.lerp(d, from.position, to.position), EntityAngles.lerp(d, from.velocity, to.velocity), EntityAngles.lerpAngle(delta, from.yaw, to.yaw), EntityAngles.lerpAngle(delta, from.pitch, to.pitch), 0.0f)
        memo = Triple(partial, lerpDelay, step)
        return step
    }

    /** Minecart client tick (entity/client-entities 48). */
    override fun tick() {
        if (shakingPower > 0) data[SHAKING_POWER_DATA] = shakingPower - 1
        if (shakingMultiplier > 0.0f) data[SHAKING_MULTIPLIER_DATA] = shakingMultiplier - 1.0f
        if (experimental) {
            tickTrack()
        } else if (interpolator?.interpolating != true) {
            physics.forceTeleport(physics.position)
            applyRotation(physics.rotation.yaw % 360.0f, physics.rotation.pitch % 360.0f)
        }
        super.tick()
        if (physics.submersion[LavaFluid] > 0.0 && !isFireImmune) ignite(Entity.LAVA_IGNITION)
    }

    override fun createInterpolator(): EntityInterpolator? = if (experimental) null else object : LinearInterpolator(this@AbstractMinecart) {
        override fun onStart() = physics.velocity.put(lastMotion)
    }

    override val knownMovement: Vec3d
        get() {
            val movement = super.knownMovement
            if (experimental) return movement
            if (movement.x.isNaN() || movement.y.isNaN() || movement.z.isNaN()) return Vec3d.EMPTY
            return Vec3d(movement.x.coerceIn(-MAX_KNOWN_SPEED, MAX_KNOWN_SPEED), movement.y, movement.z.coerceIn(-MAX_KNOWN_SPEED, MAX_KNOWN_SPEED))
        }

    override val isLocallyAuthoritative: Boolean get() = false

    override val primaryPassenger: Entity? get() = null
    override val clientControlled: Boolean get() = false

    override val canRaycast: Boolean get() = true

    override fun createPhysics() = MinecartPhysics(this)

    override fun physics(): MinecartPhysics = super.physics().unsafeCast()

    @get:SynchronizedEntityData
    var shakingPower: Int
        get() = data.get(SHAKING_POWER_DATA, 0)
        set(value) { data[SHAKING_POWER_DATA] = value }

    @get:SynchronizedEntityData
    var shakingDirection: Int
        get() = data.get(SHAKING_DIRECTION_DATA, 1)
        set(value) { data[SHAKING_DIRECTION_DATA] = value }

    @get:SynchronizedEntityData
    var shakingMultiplier: Float
        get() = data.get(SHAKING_MULTIPLIER_DATA, 0.0f)
        set(value) { data[SHAKING_MULTIPLIER_DATA] = value }

    override fun animateHurt(yaw: Float) {
        shakingDirection = -shakingDirection
        shakingPower = 10
        shakingMultiplier += shakingMultiplier * 10.0f
    }

    fun wobbleRotation(partial: Float): Float {
        val t = shakingPower - partial
        if (t <= 0.0f) return 0.0f
        val d = maxOf(shakingMultiplier - partial, 0.0f)
        return SineTable.sin(t.toDouble()) * t * d / 10.0f * shakingDirection
    }

    @get:SynchronizedEntityData
    val blockId: BlockState?
        get() = data.get<BlockState?>(BLOCK_DATA, null) ?: defaultBlock

    @get:SynchronizedEntityData
    open val blockYOffset: Int
        get() = data.get(BLOCK_Y_OFFSET_DATA, 6)

    @get:SynchronizedEntityData
    val isShowingBlock: Boolean
        get() = data.getBoolean(IS_SHOWING_BLOCK_DATA, false)

    protected open val defaultBlock: BlockState? get() = null

    companion object {
        val MINECART_IMPROVEMENTS = minecraft("minecart_improvements")
        const val TRACK_TICKS = 3
        const val MAX_KNOWN_SPEED = 0.4
        private val SHAKING_POWER_DATA = EntityDataField("MINECART_HURT")
        private val SHAKING_DIRECTION_DATA = EntityDataField("MINECART_HURT_DIRECTION")
        private val SHAKING_MULTIPLIER_DATA = EntityDataField("MINECART_DAMAGE_TAKEN")
        private val BLOCK_DATA = EntityDataField("MINECART_BLOCK_ID")
        val BLOCK_Y_OFFSET_DATA = EntityDataField("MINECART_BLOCK_Y_OFFSET")
        private val IS_SHOWING_BLOCK_DATA = EntityDataField("MINECART_SHOW_BLOCK")
    }
}
