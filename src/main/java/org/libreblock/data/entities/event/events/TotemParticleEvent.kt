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

package org.libreblock.data.entities.event.events

import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.event.EntityEvent
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.particle.types.TrackingEmitter

/** The totem emitter of entity event 35, spec `rendering/particles` rule 148. */
object TotemParticleEvent : EntityEvent<Entity> {
    override val identifier = minecraft("totem_of_undying_particle")
    private val TOTEM = minecraft("totem_of_undying")

    override fun handle(entity: Entity) {
        val renderer = entity.session.world.particle ?: return
        renderer.add(TrackingEmitter(entity.session, entity, TOTEM, TrackingEmitter.TOTEM_LIFETIME))
    }
}
