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
package org.libreblock.data.entities.entities.monster

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityEffects.localSound
import org.libreblock.data.entities.EntityEffects.particle
import org.libreblock.data.entities.EntityEffects.randomX
import org.libreblock.data.entities.EntityEffects.randomY
import org.libreblock.data.entities.EntityEffects.randomZ
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession

class Blaze(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Monster(session, entityType, data, position, rotation) {

    private fun getBlazeFlag(bitMask: Int): Boolean {
        return data.getBitMask(BLAZE_DATA, bitMask, 0x00)
    }

    @get:SynchronizedEntityData
    val isBurning: Boolean
        get() = getBlazeFlag(0x01)

    override val showsFire: Boolean get() = isBurning


    /** Blaze movement step (entity/mob-client-ticks 33). */
    override fun movementStep() {
        val velocity = physics.velocity
        if (!physics.onGround && velocity.y < 0.0) velocity.y *= 0.6
        val position = physics.position
        if (random.nextInt(24) == 0 && !isSilent) localSound(BURN, Vec3d(position.x + 0.5, position.y + 0.5, position.z + 0.5), 1.0f + random.nextFloat(), random.nextFloat() * 0.7f + 0.3f)
        repeat(2) { particle(LARGE_SMOKE, Vec3d(randomX(0.5), randomY(), randomZ(0.5))) }
        super.movementStep()
    }

    companion object : EntityFactory<Blaze> {
        private val BURN = minecraft("entity.blaze.burn")
        private val LARGE_SMOKE = minecraft("large_smoke")
        override val identifier = minecraft("blaze")
        private val BLAZE_DATA = EntityDataField("BLAZE_FLAGS")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Blaze {
            return Blaze(session, entityType, data, position, rotation)
        }
    }
}
