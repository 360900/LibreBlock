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
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession

class IronGolem(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : AbstractGolem(session, entityType, data, position, rotation) {
    override fun leashOffset(partial: Float): Vec3d = leashOffset(0.875f * eyeHeight, 0.4f * dimensions.x)

    var attackTicks = 0
        private set
    var offerFlower = 0
        private set

    override fun handleEvent(id: Int): Boolean {
        when (id) {
            4 -> attackTicks = 10
            11 -> offerFlower = 400
            34 -> offerFlower = 0
            else -> return super.handleEvent(id)
        }
        return true
    }


    private fun getIronGolemFlag(bitMask: Int): Boolean {
        return data.getBitMask(FLAGS_DATA, bitMask, 0x00)
    }

    @get:SynchronizedEntityData
    val isPlayerCreated: Boolean
        get() = getIronGolemFlag(0x01)

    /** Iron golem movement step (entity/mob-client-ticks 40). */
    override fun movementStep() {
        if (attackTicks > 0) attackTicks--
        if (offerFlower > 0) offerFlower--
        super.movementStep()
    }

    /** Iron golem sprint emitter condition (entity/mob-tick-gaps 3). */
    override fun canSprintParticle(): Boolean {
        val velocity = physics.velocity
        return velocity.x * velocity.x + velocity.z * velocity.z > SPRINT_THRESHOLD && random.nextInt(5) == 0
    }

    companion object : EntityFactory<IronGolem> {
        override val identifier = minecraft("iron_golem")
        private val FLAGS_DATA = EntityDataField("IRON_GOLEM_FLAGS")
        private const val SPRINT_THRESHOLD = 2.5000003E-7f.toDouble()


        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): IronGolem {
            return IronGolem(session, entityType, data, position, rotation)
        }
    }
}
