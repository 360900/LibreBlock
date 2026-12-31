/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.data.entities.entities.animal.water

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.registries.registries.resolveVariant
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.entities.variants.MobVariant
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession

class ZombieNautilus(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : AbstractNautilus(session, entityType, data, position, rotation) {

    override val isBaby: Boolean get() = false

    @get:SynchronizedEntityData
    val variant: Int
        get() = when (val raw = data.get<Any?>(VARIANT_DATA, null)) {
            is Number -> raw.toInt()
            else -> variantEntry?.let { session.registries.zombieNautilusVariants.getId(it) } ?: 0
        }

    /** The synced variant (data/synced-registries 5.7); the temperate variant while the id is unknown. */
    val variantEntry: MobVariant?
        get() = session.registries.zombieNautilusVariants.resolveVariant(data.get<Any?>(VARIANT_DATA, null), DEFAULT_VARIANT)

    companion object : EntityFactory<ZombieNautilus> {
        override val identifier = minecraft("zombie_nautilus")
        private val VARIANT_DATA = EntityDataField("ZOMBIE_NAUTILUS_VARIANT")
        private val DEFAULT_VARIANT = minecraft("temperate")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): ZombieNautilus {
            return ZombieNautilus(session, entityType, data, position, rotation)
        }
    }
}
