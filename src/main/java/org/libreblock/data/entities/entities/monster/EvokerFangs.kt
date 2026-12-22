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
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.protocol.network.session.play.PlaySession

class EvokerFangs(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Entity(session, entityType, data, position, rotation) {
    override fun handleEvent(id: Int): Boolean {
        when (id) {
            4 -> startAttack()
            else -> return super.handleEvent(id)
        }
        return true
    }

    var life = 22
        private set
    var attackStarted = false
        private set

    /** Bite progress at the entity partial tick [partial] (other/gaps-13 2). */
    fun bite(partial: Float) = bite(attackStarted, life, partial)

    /** The name tag text: the custom name or the type name, with team formatting (other/gaps-13 4.6). */
    val displayName: ChatComponent
        get() {
            val id = type.identifier
            val name = customName ?: session.language.forceTranslate(type.translationKey ?: minecraft("entity.${id.namespace}.${id.path}"))
            return team?.formatting?.decorate(name) ?: name
        }

    /** Evoker fangs client tick (entity/client-entities 49c), with the below-world discard (other/gaps-13 5). */
    override fun tick() {
        baseTickFire()
        super.tick()
        if (physics.position.y < session.world.dimension.minY - 64) return discard()
        if (!attackStarted) return
        if (--life != 14) return
        val position = physics.position
        val width = dimensions.x
        repeat(12) {
            val x = position.x + (2.0 * random.nextDouble() - 1.0) * width * 0.5
            val y = position.y + 0.05 + random.nextDouble() + 1.0
            val z = position.z + (2.0 * random.nextDouble() - 1.0) * width * 0.5
            val velocity = Vec3d((2.0 * random.nextDouble() - 1.0) * 0.3, 0.3 + random.nextDouble() * 0.3, (2.0 * random.nextDouble() - 1.0) * 0.3)
            particle(CRIT, Vec3d(x, y, z), velocity)
        }
    }

    /** Event 4 (entity/client-entities 52, other/gaps-13 1): a repeated event keeps the life counter. */
    fun startAttack() {
        attackStarted = true
        if (!isSilent) localSound(ATTACK, physics.position, 1.0f, 0.85f + 0.2f * random.nextFloat())
    }


    companion object : EntityFactory<EvokerFangs> {
        private val CRIT = minecraft("crit")
        private val ATTACK = minecraft("entity.evoker_fangs.attack")
        override val identifier = minecraft("evoker_fangs")

        /** other/gaps-13 2: 0 before event 4, 1 at a life of 2 or less, else 1 − (life − 2 − [partial]) / 20 in single precision. */
        fun bite(started: Boolean, life: Int, partial: Float): Float {
            if (!started) return 0.0f
            val remaining = life - 2
            return if (remaining <= 0) 1.0f else 1.0f - (remaining - partial) / 20.0f
        }

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): EvokerFangs {
            return EvokerFangs(session, entityType, data, position, rotation)
        }
    }
}
