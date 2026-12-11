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
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.network.session.play.PlaySession

class ThrownPotion(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : ThrowableItemProjectile(session, entityType, data, position, rotation) {
    override val gravity: Double get() = 0.05

    @get:SynchronizedEntityData
    override val item: ItemStack?
        get() = super.item
    override val defaultItemType: ResourceLocation
        get() = when (type.identifier) {
            SPLASH -> SPLASH_ITEM
            LINGERING -> LINGERING_ITEM
            else -> POTION_ITEM
        }

    companion object : EntityFactory<ThrownPotion> {
        private val SPLASH = minecraft("splash_potion")
        private val LINGERING = minecraft("lingering_potion")
        private val POTION_ITEM = minecraft("potion")
        private val SPLASH_ITEM = minecraft("splash_potion")
        private val LINGERING_ITEM = minecraft("lingering_potion")
        override val identifier = minecraft("potion")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): ThrownPotion {
            return ThrownPotion(session, entityType, data, position, rotation)
        }
    }
}
