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
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.blocks.flags.BlockFlags
import org.libreblock.protocol.packets.c2s.play.item.ItemPickC2SP
import org.libreblock.protocol.packets.c2s.play.item.PickItemFromEntityC2SP
import org.libreblock.protocol.via.ViaTranslation

/** Pick requests (combat/interaction statement 72). */
class ItemPickHandler(
    private val interactions: InteractionManager,
) {
    private val session = interactions.session
    val local = LocalPick(session)

    fun pick(includeData: Boolean) {
        val target = interactions.camera.target.result
        // before 1.21.4 servers do not pick for the client: the translation drops the request
        if (ViaTranslation.picksOnClient(session.connection.serverProtocol)) return pickLocally(target)
        when (target) {
            is BlockTarget -> session.connection.send(ItemPickC2SP(target.blockPosition, includeData))
            is EntityTarget -> session.connection.send(PickItemFromEntityC2SP(target.entity.id ?: return, includeData))
            else -> Unit
        }
    }

    private fun pickLocally(target: Any?) {
        when (target) {
            is BlockTarget -> if (session.player.gamemode != Gamemodes.SPECTATOR) stack(target)?.let(local::take)
            is EntityTarget -> local.pick(target.entity)
        }
    }

    private fun stack(target: BlockTarget): ItemStack? {
        val block = target.state.block.identifier
        return local.stack(BlockFlags[block]?.let { it.item ?: return null } ?: block)
    }
}
