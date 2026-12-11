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
package org.libreblock.data.entities.entities.projectile

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityEffects
import org.libreblock.data.entities.EntityEffects.colorData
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

class Arrow(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : AbstractArrow(session, entityType, data, position, rotation) {
    override fun handleEvent(id: Int): Boolean {
        when (id) {
            0 -> puff()
            else -> return super.handleEvent(id)
        }
        return true
    }

    override fun tick() {
        super.tick()
        val color = effectColor
        if (color == -1) return
        val count = if (!inGround) 2 else if (inGroundTime % 5 == 0) 1 else 0
        repeat(count) { effectParticle(color) }
    }

    private fun effectParticle(color: Int) {
        particle(EntityEffects.ENTITY_EFFECT, Vec3d(randomX(0.5), randomY(), randomZ(0.5)), data = colorData(EntityEffects.ENTITY_EFFECT, color))
    }

    /** Event 0: 20 effect particles with the color at alpha 1 (entity/client-entities 52). */
    fun puff() {
        val color = effectColor
        if (color == -1) return
        repeat(20) { effectParticle(color or (0xFF shl 24)) }
    }


    @get:SynchronizedEntityData
    val effectColor: Int
        get() = data.get(EFFECT_COLOR_DATA, -1)


    companion object : EntityFactory<Arrow> {
        override val identifier = minecraft("arrow")
        private val EFFECT_COLOR_DATA = EntityDataField("ARROW_EFFECT_COLOR")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Arrow {
            return Arrow(session, entityType, data, position, rotation)
        }
    }
}
