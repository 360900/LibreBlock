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
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession

open class Guardian(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Monster(session, entityType, data, position, rotation) {

    @get:SynchronizedEntityData
    val isMoving: Boolean
        get() = data.getBoolean(IS_MOVING_DATA, false)

    @get:SynchronizedEntityData
    val _target: Int?
        get() = data.get(TARGET_DATA, null)

    val target: Entity?
        get() = session.world.entities[_target]

    open val attackDuration: Int get() = 80

    /** Client ticks since the synced attack target last changed, capped at [attackDuration], while it is set (sound/engine 6.7). */
    var clientAttackTime = 0
        private set
    private var attackTarget = 0

    override fun tick() {
        super.tick()
        val target = _target ?: 0
        if (target != attackTarget) {
            attackTarget = target
            clientAttackTime = 0
        }
        if (target != 0 && clientAttackTime < attackDuration) clientAttackTime++
    }


    companion object : EntityFactory<Guardian> {
        override val identifier = minecraft("guardian")
        private val IS_MOVING_DATA = EntityDataField("GUARDIAN_IS_MOVING")
        private val TARGET_DATA = EntityDataField("GUARDIAN_TARGET_ENTITY_ID")


        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Guardian {
            return Guardian(session, entityType, data, position, rotation)
        }
    }
}
