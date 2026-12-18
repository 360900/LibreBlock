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
package org.libreblock.data.entities.entities.animal

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.interpolation.EntityAngles
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession
import kotlin.math.max
import kotlin.math.min

class Bee(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Animal(session, entityType, data, position, rotation) {
    override fun leashOffset(partial: Float): Vec3d = leashOffset(0.5f * eyeHeight, 0.2f * dimensions.x)

    override val walkOmnidirectional: Boolean get() = true

    private fun getBeeFlag(bitMask: Int): Boolean {
        return data.getBitMask(FLAGS_DATA, bitMask, 0x00)
    }

    @get:SynchronizedEntityData
    val isAngry: Boolean
        get() = getBeeFlag(0x02)

    @get:SynchronizedEntityData
    val isRolling: Boolean
        get() = getBeeFlag(0x02)

    @get:SynchronizedEntityData
    val hasStung: Boolean
        get() = getBeeFlag(0x04)

    @get:SynchronizedEntityData
    val hasNectar: Boolean
        get() = getBeeFlag(0x08)

    /** Game time at which the anger ends, -1 when not angry. */
    @get:SynchronizedEntityData
    val angerEnd: Long
        get() = (data.get<Any?>(REMAINING_ANGER_DATA, -1L) as? Number)?.toLong() ?: -1L

    fun isAngry(time: Long) = angerEnd > 0 && angerEnd - time > 0

    /** The target stored by a local hive harvest (block/reactions-containers 25.3); the server never sends one. */
    var target: Entity? = null


    var roll = 0.0f
        private set
    var oldRoll = 0.0f
        private set

    fun roll(partial: Float) = EntityAngles.lerp(partial, oldRoll, roll)

    /** Bee client tick (entity/mob-client-ticks 23). */
    override fun tick() {
        super.tick()
        if (hasNectar && random.nextFloat() < 0.05f) {
            val position = physics.position
            val level = session.world.random
            var i = 0
            while (i < random.nextInt(2) + 1) {
                val x = EntityAngles.lerp(level.nextDouble(), position.x - 0.3f, position.x + 0.3f)
                particle(FALLING_NECTAR, Vec3d(x, position.y + dimensions.y * 0.5f, EntityAngles.lerp(level.nextDouble(), position.z - 0.3f, position.z + 0.3f)))
                i++
            }
        }
        oldRoll = roll
        roll = if (isRolling) min(1.0f, roll + 0.2f) else max(0.0f, roll - 0.24f)
    }

    companion object : EntityFactory<Bee> {
        private val FALLING_NECTAR = minecraft("falling_nectar")
        override val identifier = minecraft("bee")
        private val FLAGS_DATA = EntityDataField("BEE_FLAGS")
        private val REMAINING_ANGER_DATA = EntityDataField("BEE_REMAINING_ANGER_TIME")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Bee {
            return Bee(session, entityType, data, position, rotation)
        }
    }
}
