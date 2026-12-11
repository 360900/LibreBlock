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
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession

class Enderman(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Monster(session, entityType, data, position, rotation) {

    // ToDo: No clue here
    @get:SynchronizedEntityData
    val carriedBlock: BlockState?
        get() = data.get<BlockState?>(CARRIED_BLOCK_DATA, null)

    @get:SynchronizedEntityData
    val isScreaming: Boolean
        get() = data.getBoolean(SCREAMING_DATA, false)

    @get:SynchronizedEntityData
    val isStarring: Boolean
        get() = data.getBoolean(STARRING_DATA, false)


    private var lastStare = Int.MIN_VALUE

    init {
        data.observe<Any>(SCREAMING_DATA) {
            if (!isStarring || age < lastStare + 400) return@observe
            lastStare = age
            if (!isSilent) localSound(STARE, physics.position.plus(y = eyeHeight.toDouble()), 2.5f, 1.0f)
        }
    }

    private fun portal(y: Double) = repeat(2) {
        val position = Vec3d(randomX(0.5), randomY() - y, randomZ(0.5))
        particle(PORTAL, position, Vec3d((random.nextDouble() - 0.5) * 2.0, -random.nextDouble(), (random.nextDouble() - 0.5) * 2.0))
    }

    /** Enderman movement step (entity/mob-client-ticks 34). */
    override fun movementStep() {
        portal(0.25)
        super.movementStep()
    }

    companion object : EntityFactory<Enderman> {
        private val STARE = minecraft("entity.enderman.stare")
        private val PORTAL = minecraft("portal")
        override val identifier = minecraft("enderman")
        private val CARRIED_BLOCK_DATA = EntityDataField("ENDERMAN_CARRIED_BLOCK")
        private val SCREAMING_DATA = EntityDataField("ENDERMAN_IS_SCREAMING")
        private val STARRING_DATA = EntityDataField("ENDERMAN_IS_STARRING")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Enderman {
            return Enderman(session, entityType, data, position, rotation)
        }
    }
}
