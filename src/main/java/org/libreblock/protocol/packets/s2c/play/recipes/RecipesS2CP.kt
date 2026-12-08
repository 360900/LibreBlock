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

package org.libreblock.protocol.packets.s2c.play.recipes

import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.ProtocolVersions.V_19W03A
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.recipes.OtherRecipe
import org.libreblock.recipes.Recipe
import org.libreblock.recipes.RecipeFactories
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class RecipesS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val recipes: Map<ResourceLocation, Recipe>

    init {
        val recipes: MutableMap<ResourceLocation, Recipe> = mutableMapOf()
        for (i in 0 until buffer.readVarInt()) {
            val id: ResourceLocation
            val type: ResourceLocation
            if (buffer.versionId >= V_19W03A) {
                type = buffer.readResourceLocation()
                id = buffer.readResourceLocation()
            } else {
                id = buffer.readResourceLocation()
                type = buffer.readResourceLocation()
            }
            val factory = RecipeFactories[type]
            if (factory == null) {
                Log.log(LogMessageType.OTHER, LogLevels.VERBOSE) { "Can not find recipe type $type" }
            }
            val recipe = factory?.build(buffer) ?: OtherRecipe(type)
            recipes[id] = recipe
        }
        this.recipes = recipes
    }

    override fun log(reducedLog: Boolean) {
        if (reducedLog) {
            Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Recipes (count=${recipes.size})" }
        } else {
            Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Recipes (recipes=$recipes)" }
        }
    }

    override fun handle(session: PlaySession) {
        for ((identifier, recipe) in recipes) {
            session.registries.recipes.add(null, identifier, recipe)
        }
    }
}
