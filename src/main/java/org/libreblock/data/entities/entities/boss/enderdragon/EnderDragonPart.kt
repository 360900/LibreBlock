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

package org.libreblock.data.entities.entities.boss.enderdragon

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity

/**
 * A hitbox part of an ender dragon (entity/types, Ender dragon parts): an entity of the dragon's type that only the client creates, never
 * tracked on its own, with the id dragon id + [index] + 1 (entity/interpolation-tracking 10c).
 */
class EnderDragonPart(val parent: EnderDragon, val index: Int, width: Float, height: Float) : Entity(parent.session, parent.type, EntityData(parent.session), Vec3d.EMPTY, EntityRotation.EMPTY) {
    override val dimensions = Vec2f(width, height)
    override val eyeHeight: Float get() = dimensions.y * EYE
    override val id: Int? get() = parent.id?.let { it + index + 1 }
    override val acceptsPassengers: Boolean get() = false

    var position: Vec3d
        get() = physics.position
        set(value) = physics.forceTeleport(value)
    var oldPosition: Vec3d
        get() = physics.oldPosition
        set(value) = physics.setOld(value, physics.oldRotation)

    companion object {
        const val EYE = 0.85f
    }
}
