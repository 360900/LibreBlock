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
package org.libreblock.data.entities.entities.ambient

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.math.simple.DoubleMath.floor
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.animation.AnimationState
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession

class Bat(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : AmbientCreature(session, entityType, data, position, rotation) {

    private fun getBatFlag(bitMask: Int): Boolean {
        return data.getBitMask(FLAGS_DATA, bitMask, 0x00)
    }

    @get:SynchronizedEntityData
    val isHanging: Boolean
        get() = getBatFlag(0x01)


    val flying = AnimationState()
    val resting = AnimationState()

    /** Bat client tick (entity/mob-client-ticks 20). */
    override fun tick() {
        super.tick()
        if (isHanging) {
            physics.velocity.clear()
            val position = physics.position
            physics.forceTeleport(Vec3d(position.x, position.y.floor + 1.0 - dimensions.y, position.z))
            flying.stop()
            resting.startIfStopped(age)
        } else {
            physics.velocity.y *= 0.6
            resting.stop()
            flying.startIfStopped(age)
        }
    }

    companion object : EntityFactory<Bat> {
        override val identifier = minecraft("bat")
        private val FLAGS_DATA = EntityDataField("BAT_FLAGS")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Bat {
            return Bat(session, entityType, data, position, rotation)
        }
    }
}
