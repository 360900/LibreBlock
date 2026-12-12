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

package org.libreblock.data.registries.blocks.registry

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.exception.Broken
import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.air.AirBlock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.registry.AbstractRegistry
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.protocol.versions.Version
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap

class BlockStateRegistry : AbstractRegistry<BlockState?> {
    override var parent: AbstractRegistry<BlockState?>? = null
    private val idMap: Int2ObjectOpenHashMap<BlockState> = Int2ObjectOpenHashMap()
    private val reverseMap: MutableMap<BlockState, Int> = HashMap()

    override val size get() = idMap.size + (parent?.size ?: 0)

    override fun noParentIterator(): Iterator<BlockState?> {
        return idMap.values.iterator()
    }

    override fun clear() {
        idMap.clear()
        reverseMap.clear()
    }

    override fun get(any: Any?) = when (any) {
        is Int -> getOrNull(any)
        else -> TODO("Not yet implemented")
    }


    private fun _get(id: Int): BlockState? {
        return idMap[id] ?: parent.unsafeCast<BlockStateRegistry?>()?._get(id)
    }

    fun forceGet(id: Int): BlockState? {
        return _get(id)
    }

    @Deprecated("Use getOrNull", ReplaceWith("getOrNull(id)"))
    override fun get(id: Int): BlockState? {
        return getOrNull(id)
    }

    override fun getOrNull(id: Int): BlockState? {
        if (id == ProtocolDefinition.AIR_ID) return null
        val state = forceGet(id) ?: return null

        @Suppress("DEPRECATION")
        if (state.block is AirBlock) {
            return null
        }
        return state
    }

    override fun contains(id: Int): Boolean {
        if (id == ProtocolDefinition.AIR_ID) return true
        return forceGet(id) != null
    }

    /** Strict wire lookup: an id that is no state is an error; [getOrNull] is the lenient one. */
    fun strict(id: Int): BlockState? {
        if (!contains(id)) throw IllegalArgumentException("Unknown block state id $id")
        return getOrNull(id)
    }

    override fun getId(value: BlockState?): Int {
        if (value == null) return 0
        reverseMap[value]?.let { return it }
        return parent?.getId(value) ?: 0
    }

    override fun add(identifier: ResourceLocation, id: Int?, data: JsonObject, version: Version, registries: Registries?) = Broken()

    override fun optimize() {
        idMap.trim()
    }

    operator fun set(id: Int, state: BlockState) {
        reverseMap[state] = id
        val previous = idMap.put(id, state)
        if (previous != null) {
            Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Block state $state just replaced $previous (id=$id)" }
        }
    }
}
