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

package org.libreblock.data.debug

import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.protocol.protocol.buffers.play.DebugSubscriptionData

/** Values and events of the debug subscriptions (spec ui/debug-overlay, Behavior 9.1 to 9.4). */
class DebugSubscriber {
    private val chunks: MutableMap<Pair<Int, ChunkPosition>, Value> = mutableMapOf()
    private val blocks: MutableMap<Pair<Int, BlockPosition>, Value> = mutableMapOf()
    private val entities: MutableMap<Pair<Int, Int>, Value> = mutableMapOf()
    private val events: MutableList<Event> = mutableListOf()
    private val highlights: MutableList<GameTestHighlight> = mutableListOf()
    private val tagQueries: MutableMap<Int, (Any?) -> Unit> = mutableMapOf()
    private var nextTransactionId = 0
    var tick = 0L
        private set

    data class Value(val data: DebugSubscriptionData, val expiry: Long)
    data class Event(val type: Int, val data: DebugSubscriptionData, val expiry: Long)
    data class GameTestHighlight(val absolute: BlockPosition, val relative: BlockPosition, val createdAt: Long)

    private fun expiry(type: Int) = EXPIRY[type]?.let { tick + it } ?: -1L

    private fun <K> MutableMap<K, Value>.update(key: K, type: Int, data: DebugSubscriptionData?) {
        if (data == null) remove(key) else this[key] = Value(data, expiry(type))
    }

    @Synchronized
    fun chunk(type: Int, position: ChunkPosition, data: DebugSubscriptionData?) = chunks.update(type to position, type, data)

    @Synchronized
    fun block(type: Int, position: BlockPosition, data: DebugSubscriptionData?) = blocks.update(type to position, type, data)

    @Synchronized
    fun entity(type: Int, id: Int, data: DebugSubscriptionData?) = entities.update(type to id, type, data)

    @Synchronized
    fun event(type: Int, data: DebugSubscriptionData) {
        events += Event(type, data, expiry(type))
    }

    @Synchronized
    operator fun get(type: Int, position: ChunkPosition) = chunks[type to position]?.data

    @Synchronized
    operator fun get(type: Int, position: BlockPosition) = blocks[type to position]?.data

    @Synchronized
    operator fun get(type: Int, id: Int) = entities[type to id]?.data

    @Synchronized
    fun events(type: Int) = events.filter { it.type == type }.map { it.data }

    @Synchronized
    fun chunkValues(type: Int): Map<ChunkPosition, DebugSubscriptionData> = chunks.entries.filter { it.key.first == type }.associate { it.key.second to it.value.data }

    @Synchronized
    fun blockValues(type: Int): Map<BlockPosition, DebugSubscriptionData> = blocks.entries.filter { it.key.first == type }.associate { it.key.second to it.value.data }

    @Synchronized
    fun entityValues(type: Int): Map<Int, DebugSubscriptionData> = entities.entries.filter { it.key.first == type }.associate { it.key.second to it.value.data }

    @Synchronized
    fun highlight(absolute: BlockPosition, relative: BlockPosition, now: Long = System.nanoTime() / 1_000_000) {
        highlights += GameTestHighlight(absolute, relative, now)
    }

    @Synchronized
    fun highlights(now: Long = System.nanoTime() / 1_000_000): List<GameTestHighlight> {
        highlights.removeIf { now - it.createdAt > HIGHLIGHT_EXPIRY_MS }
        return highlights.toList()
    }

    @Synchronized
    fun registerTagQuery(callback: (Any?) -> Unit): Int {
        val id = ++nextTransactionId
        tagQueries[id] = callback
        return id
    }

    @Synchronized
    fun completeTagQuery(transactionId: Int, nbt: Any?) {
        tagQueries.remove(transactionId)?.invoke(nbt)
    }

    @Synchronized
    fun clear() {
        chunks.clear()
        blocks.clear()
        entities.clear()
        events.clear()
        highlights.clear()
        tagQueries.clear()
    }

    @Synchronized
    fun unload(position: ChunkPosition) {
        chunks.keys.removeIf { it.second == position }
        blocks.keys.removeIf { it.second.chunkPosition == position }
    }

    @Synchronized
    fun remove(entity: Int) {
        entities.keys.removeIf { it.second == entity }
    }

    @Synchronized
    fun tick() {
        tick++
        for (values in listOf(chunks, blocks, entities)) values.values.removeIf { it.expiry in 0..tick }
        events.removeIf { it.expiry in 0..tick }
    }

    companion object {
        val EXPIRY = mapOf(6 to 100, 9 to 200, 14 to 200, 15 to 60)
        const val HIGHLIGHT_EXPIRY_MS = 10000L
    }
}
