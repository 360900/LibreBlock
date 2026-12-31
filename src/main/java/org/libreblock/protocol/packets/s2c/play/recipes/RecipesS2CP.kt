/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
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
package org.libreblock.protocol.packets.s2c.play.recipes

import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.RegistryLookups.readHolderId
import org.libreblock.protocol.protocol.buffers.codec.Codecs.IdSet
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.SlotDisplay
import org.libreblock.protocol.protocol.buffers.play.readItemIdSet
import org.libreblock.protocol.protocol.buffers.play.readSlotDisplay
import org.libreblock.protocol.via.OlderContent
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class RecipesS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val propertySets: Map<ResourceLocation, Set<Int>> = buffer.readMap(
        key = { buffer.readResourceLocation() },
        value = { buffer.readSet { buffer.readHolderId(buffer.session.registries.item) } },
    )
    val stonecutterRecipes: List<StonecutterRecipe> = buffer.readArray {
        StonecutterRecipe(buffer.readItemIdSet(allowEmpty = false), buffer.readSlotDisplay())
    }.toList()

    override fun handle(session: PlaySession) {
        val recipes = session.player.items.recipes
        recipes.propertySets = OlderContent.recipes(session.connection.serverProtocol, propertySets, session.registries)
        recipes.stonecutter = stonecutterRecipes
    }

    override fun log(reducedLog: Boolean) {
        if (reducedLog) {
            Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Recipes (propertySets=${propertySets.size}, stonecutter=${stonecutterRecipes.size})" }
        } else {
            Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Recipes (propertySets=$propertySets, stonecutter=$stonecutterRecipes)" }
        }
    }

    data class StonecutterRecipe(val ingredients: IdSet, val result: SlotDisplay)
}
