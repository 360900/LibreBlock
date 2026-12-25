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
package org.libreblock.data.entities.entities.boss.enderdragon

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.enums.EnumUtil
import de.bixilon.kutil.enums.ValuesEnum
import org.libreblock.data.SoundCategories
import org.libreblock.data.entities.EntityEffects
import org.libreblock.data.entities.EntityEffects.localSound
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Mob
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.interpolation.EntityAngles
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.particle.data.CodecParticleData
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil
import org.libreblock.physics.VanillaMath
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.KUtil.startInit
import kotlin.math.pow
import kotlin.math.sqrt

class EnderDragon(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Mob(session, entityType, data, position, rotation) {
    override val soundSource: SoundCategories get() = SoundCategories.HOSTILE
    override val simulatedEverywhere: Boolean get() = isDeadOrDying

    var dragonDeathTime = 0

    override val redOverlay: Boolean get() = hurtTime > 0

    override fun tickDeath() {
        dragonDeathTime++
        if (dragonDeathTime in 180..200) {
            val position = physics.position
            val x = (random.nextFloat() - 0.5f) * 8.0f
            val y = (random.nextFloat() - 0.5f) * 4.0f
            val z = (random.nextFloat() - 0.5f) * 8.0f
            particle(EXPLOSION_EMITTER, Vec3d(position.x + x, position.y + 2.0 + y, position.z + z))
        }
        val lift = Vec3d(0.0, 0.1f.toDouble(), 0.0)
        forceTeleport(physics.position + lift)
        for (part in parts) part.position += lift
    }

    @get:SynchronizedEntityData
    val phase: DragonPhases
        get() = DragonPhases.VALUES.getOrNull(data.get(PHASE_DATA, DragonPhases.HOVER.ordinal)) ?: DragonPhases.HOLDING

    val isSitting: Boolean get() = phase.sitting

    /** Entity event 3: the dragon never sets the dead flag (entity/combat-visuals 30). */
    override fun die() {
        if (isSitting) return
        data[HEALTH_DATA] = 1.0f
        data[PHASE_DATA] = DragonPhases.DEATH.ordinal
    }

    private fun part(index: Int, width: Float, height: Float) = EnderDragonPart(this, index, width, height).also { it.startInit() }

    val head = part(0, 1.0f, 1.0f)
    val neck = part(1, 3.0f, 3.0f)
    val body = part(2, 5.0f, 3.0f)
    val tail = arrayOf(part(3, 2.0f, 2.0f), part(4, 2.0f, 2.0f), part(5, 2.0f, 2.0f))
    val wing1 = part(6, 4.0f, 2.0f)
    val wing2 = part(7, 4.0f, 2.0f)

    /** Sub-parts in id order, ids `id + 1..8` (entity/interpolation-tracking 10c, entity/client-entities 22). */
    val parts = arrayOf(head, neck, body, tail[0], tail[1], tail[2], wing1, wing2)

    var flap = 0.0f
    var oldFlap = 0.0f
        private set
    var growlTime = 100
    var nearestCrystal: EndCrystal? = null
        private set
    var flameTicks = 0
        private set
    var dyingTime = 0
        private set

    private val historyY = DoubleArray(HISTORY)
    private val historyYaw = FloatArray(HISTORY)
    private var historyHead = -1
    private var lastPhase = phase

    init {
        noPhysics = true
        data.observe<Any>(PHASE_DATA) {
            val phase = phase
            if (phase == lastPhase) return@observe
            lastPhase = phase
            when (phase) {
                DragonPhases.SITTING_FLAMING -> flameTicks = 0
                DragonPhases.DEATH -> dyingTime = 0
                else -> Unit
            }
        }
    }

    private fun record(y: Double, yaw: Float) {
        if (historyHead < 0) {
            historyY.fill(y)
            historyYaw.fill(yaw)
        }
        historyHead = (historyHead + 1) % HISTORY
        historyY[historyHead] = y
        historyYaw[historyHead] = yaw
    }

    fun historyY(delay: Int) = historyY[(historyHead - delay) and (HISTORY - 1)]
    fun historyYaw(delay: Int) = historyYaw[(historyHead - delay) and (HISTORY - 1)]
    fun historyY(delay: Int, partial: Float) = EntityAngles.lerp(partial.toDouble(), historyY(delay + 1), historyY(delay))
    fun historyYaw(delay: Int, partial: Float) = EntityAngles.lerpAngle(partial, historyYaw(delay + 1), historyYaw(delay))

    private fun growl() = localSound(GROWL, physics.position, 2.5f, 0.8f + random.nextFloat() * 0.3f)

    private fun scatter() = physics.position.let { Vec3d(it.x + ((random.nextFloat() - 0.5f) * 8.0f), it.y + 2.0 + ((random.nextFloat() - 0.5f) * 4.0f), it.z + ((random.nextFloat() - 0.5f) * 8.0f)) }

    /** Temporary head pitch of the landing phase for the podium heightmap [height]. */
    fun landingPitch(height: Int): Float {
        val position = physics.position
        val x = position.x - 0.5
        val y = position.y - (height + 0.5)
        val z = position.z - 0.5
        val distance = maxOf(sqrt(x * x + y * y + z * z).toFloat() / 4.0f, 1.0f)
        return -(6.0f / distance) * 1.5f * 5.0f
    }

    private fun podiumHeight(): Int {
        val world = session.world
        val map = world.chunks[ChunkPosition(0, 0)]?.heightmaps?.get(MOTION_BLOCKING_NO_LEAVES) ?: return world.dimension.minY
        return map[0] + world.dimension.minY
    }

    /** Squared distance from the dragon to the centre of the podium heightmap position in column 0,0. */
    fun podiumDistanceSquared(): Double {
        val position = physics.position
        val x = position.x - 0.5
        val y = position.y - (podiumHeight() + 0.5)
        val z = position.z - 0.5
        return x * x + y * y + z * z
    }

    private fun breath(pitch: Float, horizontal: Float, vertical: Float, streams: Int, base: Vec3d) {
        val look = EntityEffects.viewVector(pitch, physics.headYaw).normalize()
        val data = session.registries.particleType[DRAGON_BREATH]?.let { CodecParticleData(it, mapOf("power" to 1.0f)) }
        val head = head.position
        repeat(8) {
            val position = Vec3d(head.x + random.nextGaussian() / 2.0, head.y + 0.5 + random.nextGaussian() / 2.0, head.z + random.nextGaussian() / 2.0)
            if (streams == 0) return@repeat particle(DRAGON_BREATH, position, Vec3d(-look.x * horizontal + base.x, -look.y * vertical + base.y, -look.z * horizontal + base.z), data)
            for (j in 0 until streams) particle(DRAGON_BREATH, position, Vec3d(-look.x * horizontal * j, -look.y * vertical, -look.z * horizontal * j), data)
        }
    }

    private fun tickPhase() {
        when (phase) {
            DragonPhases.LANDING -> breath(landingPitch(podiumHeight()), 0.08f, 0.3f, 0, physics.velocity.unsafe)
            DragonPhases.SITTING_FLAMING -> if (++flameTicks % 2 == 0 && flameTicks < 10) breath(-45.0f, 0.08f, 0.6f, 6, Vec3d.EMPTY)
            DragonPhases.SITTING_ATTACKING -> growl()
            DragonPhases.DEATH -> if (dyingTime++ % 10 == 0) particle(EXPLOSION_EMITTER, scatter())
            else -> Unit
        }
    }

    /** Sub-part positioning (entity/mob-client-ticks 15). */
    fun positionParts() {
        val yaw = physics.rotation.yaw
        bodyYaw = yaw
        val old = Array(parts.size) { parts[it].position }
        val tilt = (historyY(5) - historyY(10)).toFloat() * 10.0f * K
        val ct = VanillaMath.cos(tilt)
        val st = VanillaMath.sin(tilt)
        val r1 = yaw * K
        val s1 = VanillaMath.sin(r1)
        val c1 = VanillaMath.cos(r1)
        val hy = if (isSitting) -1.0f else (historyY(5) - historyY(0)).toFloat()
        val position = physics.position
        fun EnderDragonPart.offset(x: Float, y: Double, z: Float) {
            this.position = Vec3d(position.x + x, position.y + y, position.z + z)
        }
        body.offset(s1 * 0.5f, 0.0, -c1 * 0.5f)
        wing1.offset(c1 * 4.5f, 2.0, s1 * 4.5f)
        wing2.offset(-c1 * 4.5f, 2.0, -s1 * 4.5f)
        head.offset(s1 * 6.5f * ct, (hy + st * 6.5f).toDouble(), -c1 * 6.5f * ct)
        neck.offset(s1 * 5.5f * ct, (hy + st * 5.5f).toDouble(), -c1 * 5.5f * ct)
        for (k in 0 until 3) {
            val index = 12 + k * 2
            val rotation = r1 + VanillaMath.wrapDegrees(historyYaw(index) - historyYaw(5)) * K
            val s = VanillaMath.sin(rotation)
            val c = VanillaMath.cos(rotation)
            val dd = (k + 1) * 2.0f
            tail[k].offset(-(s1 * 1.5f + s * dd) * ct, historyY(index) - historyY(5) - ((dd + 1.5f) * st).toDouble() + 1.5, (c1 * 1.5f + c * dd) * ct)
        }
        for ((index, part) in parts.withIndex()) part.oldPosition = old[index]
    }

    /** Ender dragon client movement step (entity/mob-client-ticks 15). */
    override fun movementStep() {
        if (VanillaMath.cos(oldFlap * TAU) <= -0.3f && VanillaMath.cos(flap * TAU) >= -0.3f && !isSilent) {
            localSound(FLAP, physics.position, 5.0f, 0.8f + random.nextFloat() * 0.3f)
        }
        if (!isSilent && !isSitting && --growlTime < 0) {
            growl()
            growlTime = 200 + random.nextInt(200)
        }
        oldFlap = flap
        if (isDeadOrDying) return particle(EXPLOSION, scatter())
        nearestCrystal?.let {
            if (it.removed) nearestCrystal = null else if (age % 10 == 0 && health < attributes[MinecraftAttributes.MAX_HEALTH]) data[HEALTH_DATA] = (health + 1.0).toFloat()
        }
        if (random.nextInt(10) == 0) findCrystal()
        val velocity = physics.velocity
        flap += if (isSitting) 0.1f else (0.2 / (sqrt(velocity.x * velocity.x + velocity.z * velocity.z).toFloat() * 10.0f + 1.0f)).toFloat() * 2.0.pow(velocity.y).toFloat()
        physics.forceSetRotation(EntityRotation(VanillaMath.wrapDegrees(physics.rotation.yaw), physics.rotation.pitch))
        if (!hasAi) {
            flap = 0.5f
            return
        }
        record(physics.position.y, physics.rotation.yaw)
        tickPhase()
        positionParts()
    }

    private fun findCrystal() {
        val area = physics.aabb?.grow(32.0) ?: return
        var nearest: EndCrystal? = null
        var distance = Double.MAX_VALUE
        for (entity in session.world.entities) {
            if (entity !is EndCrystal || entity.physics.aabb?.intersects(area) != true) continue
            val current = Vec3dUtil.distance2(entity.physics.position, physics.position)
            if (current >= distance) continue
            distance = current
            nearest = entity
        }
        nearestCrystal = nearest
    }

    enum class DragonPhases(val sitting: Boolean = false) {
        HOLDING,
        STRAFING,
        LANDING_APPROACH,
        LANDING,
        TAKEOFF,
        SITTING_FLAMING(true),
        SITTING_SCANNING(true),
        SITTING_ATTACKING(true),
        CHARGE_PLAYER,
        DEATH,
        HOVER(true),
        ;

        companion object : ValuesEnum<DragonPhases> {
            override val VALUES: Array<DragonPhases> = values()
            override val NAME_MAP: Map<String, DragonPhases> = EnumUtil.getEnumValues(VALUES)
        }
    }

    companion object : EntityFactory<EnderDragon> {
        override val identifier = minecraft("ender_dragon")
        private val PHASE_DATA = EntityDataField("ENDER_DRAGON_PHASE")
        private val EXPLOSION_EMITTER = minecraft("explosion_emitter")
        private val EXPLOSION = minecraft("explosion")
        private val DRAGON_BREATH = minecraft("dragon_breath")
        private val FLAP = minecraft("entity.ender_dragon.flap")
        private val GROWL = minecraft("entity.ender_dragon.growl")
        private const val HISTORY = 64
        private const val MOTION_BLOCKING_NO_LEAVES = 5
        private const val K = VanillaMath.DEGREES_TO_RADIANS
        private const val TAU = VanillaMath.PI * 2.0f


        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): EnderDragon {
            return EnderDragon(session, entityType, data, position, rotation)
        }
    }
}
