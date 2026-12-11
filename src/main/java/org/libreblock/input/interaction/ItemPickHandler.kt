/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.input.interaction

import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.camera.target.targets.EntityTarget
import org.libreblock.protocol.packets.c2s.play.item.ItemPickC2SP
import org.libreblock.protocol.packets.c2s.play.item.PickItemFromEntityC2SP

/** Pick requests (combat/interaction statement 72). */
class ItemPickHandler(
    private val interactions: InteractionManager,
) {
    private val session = interactions.session

    fun pick(includeData: Boolean) {
        when (val target = interactions.camera.target.target) {
            is BlockTarget -> session.connection.send(ItemPickC2SP(target.blockPosition, includeData))
            is EntityTarget -> session.connection.send(PickItemFromEntityC2SP(target.entity.id ?: return, includeData))
            else -> Unit
        }
    }
}
