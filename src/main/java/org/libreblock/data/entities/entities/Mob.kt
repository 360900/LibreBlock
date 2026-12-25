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
package org.libreblock.data.entities.entities

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.bit.BitByte.isBitMask
import de.bixilon.kutil.primitive.IntUtil.toInt
import org.libreblock.data.entities.EntityEffects.entitySound
import org.libreblock.data.entities.EntityEffects.poof
import org.libreblock.data.entities.EntityEffects.voicePitch
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.properties.riding.VehicleEquipment
import org.libreblock.data.entities.interpolation.EntityAngles
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.physics.VanillaMath
import org.libreblock.protocol.network.session.play.PlaySession
import kotlin.math.abs

abstract class Mob(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : LivingEntity(session, entityType, data, position, rotation) {
    private var flags by data(FLAGS_DATA, 0x00) { it.toInt() }

    /** Marked persistent by a local golden dandelion step (entity/interaction-results 30.2). */
    var persistenceRequired = false

    private fun getMobFlags(bitMask: Int): Boolean {
        return flags.isBitMask(bitMask)
    }

    @get:SynchronizedEntityData
    val hasAi: Boolean
        get() = !getMobFlags(0x01)

    override val controllingPassenger: Entity?
        get() = primaryPassenger ?: attachment.firstPassenger?.takeIf { hasAi && it is Mob && !VehicleEquipment.isInEntityTag(it, NON_CONTROLLING_RIDER, emptySet()) }

    @get:SynchronizedEntityData
    val isLeftHanded: Boolean
        get() = getMobFlags(0x02)

    @get:SynchronizedEntityData
    open val isAggressive: Boolean
        get() = getMobFlags(0x04)

    /** Zombification shaking while not immune, with AI, and in an environment where piglins zombify. */
    protected fun isShaking(immuneToZombification: Boolean): Boolean =
        !immuneToZombification && hasAi && session.world.environment.evaluate(EnvironmentAttributes.PIGLINS_ZOMBIFY, physics.position)

    override fun handleEvent(id: Int): Boolean {
        if (id != 20) return super.handleEvent(id)
        poof()
        return true
    }

    var ambientSoundTime = 0
    protected open val ambientSoundInterval: Int get() = 80

    protected open fun playAmbientSound() = entitySound(null, 1.0f, voicePitch())

    /** Ambient-sound timer (entity/mob-client-ticks, Notation). */
    override fun baseTick() {
        super.baseTick()
        if (!isAlive || random.nextInt(1000) >= ambientSoundTime++) return
        ambientSoundTime = -ambientSoundInterval
        playAmbientSound()
    }

    /** Max head turn of the body control (entity/client-entities 29). */
    open val maxHeadTurn: Float get() = 75.0f

    var stableTime = 0
        private set
    var lastStableHead = 0.0f
        private set

    protected open fun useBodyControl() = true

    /** Body control (entity/client-entities 28). */
    override fun turnBody(target: Float) {
        if (!useBodyControl()) return
        val position = physics.position
        val old = physics.oldPosition
        val x = position.x - old.x
        val z = position.z - old.z
        val max = maxHeadTurn
        if (x * x + z * z > MOVING_THRESHOLD) {
            bodyYaw = physics.rotation.yaw
            setHeadRotation(EntityAngles.clampTowards(physics.headYaw, bodyYaw, max))
            stableTime = 0
            lastStableHead = physics.headYaw
            return
        }
        if (attachment.firstPassenger is Mob) return
        val head = physics.headYaw
        if (abs(head - lastStableHead) > 15.0f) {
            stableTime = 0
            lastStableHead = head
            bodyYaw = EntityAngles.clampTowards(bodyYaw, head, max)
            return
        }
        if (++stableTime <= 10) return
        bodyYaw = EntityAngles.clampTowards(bodyYaw, head, max * (1.0f - ((stableTime - 10) / 10.0f).coerceIn(0.0f, 1.0f)))
    }

    /** Clamps the head yaw to the body yaw (armadillo and camel, entity/client-entities 29). */
    fun clampHeadToBody(max: Float) {
        val difference = VanillaMath.wrapDegrees(bodyYaw - physics.headYaw)
        setHeadRotation(physics.headYaw + difference - difference.coerceIn(-max, max))
    }

    companion object {
        const val MOVING_THRESHOLD = 2.5000003E-7
        private val FLAGS_DATA = EntityDataField("MOB_FLAGS")
        private val NON_CONTROLLING_RIDER = minecraft("non_controlling_rider")
    }
}
