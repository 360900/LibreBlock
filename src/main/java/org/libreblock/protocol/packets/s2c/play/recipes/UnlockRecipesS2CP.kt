/*
 * LibreBlock
 * Copyright (C) 2020-2024 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.packets.s2c.play.recipes

import de.bixilon.kutil.enums.EnumUtil
import de.bixilon.kutil.enums.ValuesEnum
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.ProtocolVersions.V_17W48A
import org.libreblock.protocol.protocol.ProtocolVersions.V_1_12
import org.libreblock.protocol.protocol.ProtocolVersions.V_20W27A
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.recipes.Recipe
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class UnlockRecipesS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val action = Actions[if (buffer.versionId < V_1_12) buffer.readInt() else buffer.readVarInt()]

    val crafting = RecipeBookState(buffer)
    val smelting: RecipeBookState? = if (buffer.versionId >= V_17W48A) RecipeBookState(buffer) else null // ToDo
    val blasting: RecipeBookState? = if (buffer.versionId >= V_20W27A) RecipeBookState(buffer) else null
    val smoking: RecipeBookState? = if (buffer.versionId >= V_20W27A) RecipeBookState(buffer) else null


    val listed: List<Recipe>

    init {
        val listed: MutableList<Recipe> = mutableListOf()
        val recipes = buffer.session.registries.recipes
        for (i in 0 until buffer.readVarInt()) {
            val recipe = if (buffer.versionId < V_17W48A) recipes.getOrNull(buffer.readVarInt()) else recipes[buffer.readResourceLocation()]
            listed += recipe ?: continue
        }
        this.listed = listed
    }

    val tagged: List<Recipe>

    init {
        val tagged: MutableList<Recipe> = mutableListOf()
        if (action == Actions.INITIALIZE) {
            val recipes = buffer.session.registries.recipes
            for (i in 0 until buffer.readVarInt()) {
                tagged += recipes[if (buffer.versionId < V_17W48A) buffer.readVarInt() else buffer.readResourceLocation()] ?: continue
            }
        }
        this.tagged = tagged
    }

    override fun log(reducedLog: Boolean) {
        if (reducedLog) {
            return
        }
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Recipes (action=$action, crafting=$crafting, smelting=$smelting, blasting=$blasting, smoking=$smoking, listed=$listed, tagged=$tagged)" }
    }

    enum class Actions {
        INITIALIZE,
        ADD,
        REMOVE,
        ;

        companion object : ValuesEnum<Actions> {
            override val VALUES: Array<Actions> = values()
            override val NAME_MAP: Map<String, Actions> = EnumUtil.getEnumValues(VALUES)
        }
    }

    data class RecipeBookState(
        val bookOpen: Boolean,
        val filtering: Boolean,
    ) {
        constructor(buffer: PlayInByteBuffer) : this(buffer.readBoolean(), buffer.readBoolean())
    }
}
