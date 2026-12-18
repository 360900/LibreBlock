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
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.interpolation.EntityInterpolator
import org.libreblock.data.entities.interpolation.LinearInterpolator
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.physics.entities.item.ExperienceOrbPhysics
import org.libreblock.protocol.network.session.play.PlaySession

class ExperienceOrb : Entity {
    override fun createInterpolator(): EntityInterpolator = LinearInterpolator(this)

    override val simulatedEverywhere: Boolean get() = true

    override fun createPhysics() = ExperienceOrbPhysics(this)

    override fun physics(): ExperienceOrbPhysics = physics.unsafeCast()

    @get:SynchronizedEntityData
    val count: Int
        get() = data.get(VALUE, 0)

    constructor(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : super(session, entityType, data, position, rotation)

    constructor(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, count: Int) : super(session, entityType, data, position, EntityRotation(0.0f, 0.0f)) {
        data[VALUE] = count
    }

    override fun onAttack(attacker: Entity): Boolean = false

    /** entity/mob-tick-gaps 6.4. */
    override fun waterSplash(velocity: Vec3d, surface: Double) = Unit

    companion object : EntityFactory<ExperienceOrb> {
        override val identifier = minecraft("experience_orb")
        private val VALUE = EntityDataField("EXPERIENCE_ORB_VALUE")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): ExperienceOrb {
            return ExperienceOrb(session, entityType, data, position, rotation)
        }
    }
}
