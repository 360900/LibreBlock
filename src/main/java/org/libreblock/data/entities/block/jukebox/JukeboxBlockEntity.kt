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

package org.libreblock.data.entities.block.jukebox

import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.json.JsonUtil.toJsonObject
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.BlockEntityFactory
import org.libreblock.data.entities.block.BlockEntityNbt.int
import org.libreblock.data.entities.block.BlockEntityNbt.itemStack
import org.libreblock.data.entities.block.BlockEntityNeighbours
import org.libreblock.data.entities.block.BlockEntityNbt.stringOrNull
import org.libreblock.data.entities.block.container.ContainerBlockEntity
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.data.registries.jukebox.JukeboxSong
import org.libreblock.data.registries.misc.event.world.LevelEventHandler
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.util.KUtil.toResourceLocation

class JukeboxBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state) {
    var item: ItemStack? = null
        private set
    var song: Song? = null
        private set
    var elapsed = 0L
        private set
    var playlistPosition: Int? = null

    data class Song(val id: ResourceLocation, val lengthSeconds: Float) {
        val lengthTicks get() = JukeboxSong.lengthTicks(lengthSeconds)
        val finishedAt get() = lengthTicks + JukeboxSong.END_PADDING
    }

    override fun read(nbt: JsonObject) {
        val newItem = itemStack(session, nbt["RecordItem"])
        if (item != null && !same(item, newItem)) stop()
        item = newItem
        if (newItem != null) {
            val ticks = nbt["ticks_since_song_started"]
            if (ticks is Number) {
                songFor(newItem)?.let { song ->
                    if (ticks.toLong() < song.finishedAt) {
                        this.song = song
                        elapsed = ticks.toLong()
                    }
                }
            }
        }
        playlistPosition = (nbt["playlist_position"] as? Number)?.toInt()
    }

    private fun same(a: ItemStack?, b: ItemStack?): Boolean {
        if (a == null || b == null) return a == b
        return a.item == b.item && a.components == b.components
    }

    /** The song of the stack's `minecraft:jukebox_playable` over its item's default (block/entities 185). */
    private fun songFor(stack: ItemStack): Song? {
        val value = ItemData[stack, PLAYABLE] ?: return null
        if (value is Codecs.IdOr<*>) return session.registries.jukeboxSong.getOrNull(value.id)?.let { Song(it.identifier, it.lengthSeconds) }
        val id = when (value) {
            is String -> value
            is Map<*, *> -> value["id"]?.toString() ?: value["song"]?.toString()
            else -> null
        } ?: return null
        val length = (value as? Map<*, *>)?.let {
            (it["length_in_seconds"] as? Number)?.toFloat() ?: (it["length"] as? Number)?.toFloat()
        } ?: session.registries.jukeboxSong[id.toResourceLocation()]?.lengthSeconds ?: 0.0f
        return Song(id.toResourceLocation(), length)
    }

    private fun stop() {
        if (song == null) return
        song = null
        elapsed = 0
        songChanged()
    }

    private fun isFinished() = song?.let { elapsed >= it.finishedAt } ?: false

    override fun tick() {
        if (state.getOrNull(BlockProperties.JUKEBOX_HAS_RECORD) != true) return
        val song = this.song
        if (song != null) {
            if (isFinished()) stop() else elapsed++
            return
        }
        if (playlistCondition()) advance()
    }

    private fun containerAbove(): ContainerBlockEntity? {
        val above = position + 1
        val block = session.world[above]?.block?.identifier ?: return null
        if (block.path !in JUKEBOX_CONTAINERS) return null
        return session.world.getBlockEntityOrNull(above) as? ContainerBlockEntity
    }

    private fun singleChest(): Boolean {
        val state = state
        return state.block.identifier.path == "chest" && state.getOrNull(BlockProperties.CHEST_TYPE)?.name == "SINGLE"
    }

    private fun playlistCondition(): Boolean {
        if (item?.let { ItemData.has(it, PLAYABLE) } != true) return false
        val above = position + 1
        val block = session.world[above]?.block ?: return false
        if (block.identifier.path !in JUKEBOX_CONTAINERS) return false
        if (block.identifier.path == "chest" && !singleChest()) return false
        return session.world.getBlockEntityOrNull(above) is ContainerBlockEntity
    }

    private fun advance() {
        val container = containerAbove() ?: return
        val size = container.slots
        if (size <= 0) return
        val start = (playlistPosition ?: -1).coerceIn(-1, size)
        for (offset in 1..size) {
            val slot = Math.floorMod(start + offset, size)
            val stack = container.items[slot] ?: continue
            if (!ItemData.has(stack, PLAYABLE)) continue
            playlistPosition = slot
            container.items[slot] = item
            item = stack
            session.world[position] = state.withProperties(BlockProperties.JUKEBOX_HAS_RECORD to true)
            song = songFor(stack)
            elapsed = 0
            songChanged()
            return
        }
        playlistPosition = null
        if (playlistCondition()) {
            song = item?.let { songFor(it) }
            elapsed = 0
            songChanged()
        }
    }

    override fun onRemoved() = LevelEventHandler.handle(session, LevelEventHandler.RECORD_STOP, position, 0, false)

    private fun songChanged() {
        BlockEntityNeighbours.changed(session.world, position)
    }

    private fun comparatorStep() = songChanged()

    companion object : BlockEntityFactory<JukeboxBlockEntity> {
        override val identifier = minecraft("jukebox")
        private const val PLAYABLE = "minecraft:jukebox_playable"
        private val JUKEBOX_CONTAINERS = setOf("chest", "trapped_chest", "barrel", "hopper", "dispenser", "dropper", "shulker_box")

        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = JukeboxBlockEntity(session, position, state)
    }
}
