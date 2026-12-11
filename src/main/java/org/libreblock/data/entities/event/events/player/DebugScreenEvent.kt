/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.entities.event.events.player

import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.event.EntityEvent
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation

/** Entity events 22 and 23 of spec ui/debug-overlay, Behavior 7.2. */
abstract class DebugScreenEvent(override val identifier: ResourceLocation, private val reduced: Boolean) : EntityEvent<PlayerEntity> {

    override fun handle(entity: PlayerEntity) {
        if (entity is LocalPlayerEntity) entity.reducedDebugInfo = reduced
    }

    object Reduced : DebugScreenEvent(minecraft("reduced_debug_screen"), true)
    object Extended : DebugScreenEvent(minecraft("extended_debug_screen"), false)
}

/** Entity events 24..28 setting the local player's operator permission level (0..4). */
abstract class OpPermissionEvent(override val identifier: ResourceLocation, private val level: Int) : EntityEvent<PlayerEntity> {

    override fun handle(entity: PlayerEntity) {
        if (entity is LocalPlayerEntity) entity.permissionLevel = level
    }

    object Level0 : OpPermissionEvent(minecraft("op_permission_level_0"), 0)
    object Level1 : OpPermissionEvent(minecraft("op_permission_level_1"), 1)
    object Level2 : OpPermissionEvent(minecraft("op_permission_level_2"), 2)
    object Level3 : OpPermissionEvent(minecraft("op_permission_level_3"), 3)
    object Level4 : OpPermissionEvent(minecraft("op_permission_level_4"), 4)
}
