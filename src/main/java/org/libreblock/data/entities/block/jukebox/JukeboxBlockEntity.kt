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
import org.libreblock.data.entities.block.BlockEntityNbt.long
import org.libreblock.data.entities.block.BlockEntityNeighbours
import org.libreblock.data.entities.block.BlockEntityNbt.stringOrNull
import org.libreblock.data.entities.block.container.ContainerBlockEntity
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.ChestTypes
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.data.registries.jukebox.JukeboxSong
import org.libreblock.data.registries.misc.event.world.LevelEventHandler
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.tags.block.MinecraftBlockTags.isIn
import org.libreblock.util.KUtil.toResourceLocation

class JukeboxBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state) {
    var item: ItemStack? = null
        private set
    var song: Song? = null
        private set
    var elapsed = 0L
        private set
    var playlistPosition: Int? = null
    private var advancing = false

    data class Song(val id: ResourceLocation?, val lengthSeconds: Float) {
        val lengthTicks get() = JukeboxSong.lengthTicks(lengthSeconds)
        val finishedAt get() = lengthTicks + JukeboxSong.END_PADDING
    }

    override fun read(nbt: JsonObject) {
        val newItem = itemStack(session, nbt["RecordItem"])
        if (item != null && !same(item, newItem)) stop()
        item = newItem
        if (newItem != null) {
            if (nbt["ticks_since_song_started"] is Number) {
                val ticks = nbt.long("ticks_since_song_started", 0L)
                songFor(newItem)?.let { song ->
                    if (ticks < song.finishedAt) {
                        this.song = song
                        elapsed = ticks
                    }
                }
            }
        }
        playlistPosition = if (nbt["playlist_position"] is Number) nbt.int("playlist_position", 0) else null
    }

    private fun same(a: ItemStack?, b: ItemStack?): Boolean {
        if (a == null || b == null) return a == b
        return a.item == b.item && a.components == b.components
    }

    /** The song of the stack's `minecraft:jukebox_playable` over its item's default (block/entities 185). */
    private fun songFor(stack: ItemStack): Song? {
        val value = ItemData[stack, PLAYABLE] ?: return null
        JukeboxSong.inline(value)?.let { return Song(null, it.lengthSeconds) }
        if (value is Codecs.IdOr<*>) return if (value.id >= 0) session.registries.jukeboxSong.getOrNull(value.id)?.let { Song(it.identifier, it.lengthSeconds) } else null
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
        LevelEventHandler.handle(session, LevelEventHandler.RECORD_STOP, position, 0, false)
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
        val above = position.plusY()
        val state = session.world[above] ?: return null
        if (!state.isIn(session.tags, JUKEBOX_CONTAINERS)) return null
        if (state.getOrNull(BlockProperties.CHEST_TYPE).let { it != null && it != ChestTypes.SINGLE }) return null
        return session.world.getBlockEntity(above) as? ContainerBlockEntity
    }

    private fun playlistCondition(): Boolean = item?.let { ItemData.has(it, PLAYABLE) } == true && containerAbove() != null

    private fun startSong(song: Song?) {
        this.song = song
        elapsed = 0
        val id = song?.id?.let { session.registries.jukeboxSong[it] }?.let { session.registries.jukeboxSong.getId(it) }
        if (id != null) LevelEventHandler.handle(session, LevelEventHandler.RECORD_START, position, id, false)
        songChanged()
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
            BlockEntityNeighbours.changed(session.world, position.plusY())
            startSong(songFor(stack))
            return
        }
        playlistPosition = null
        if (playlistCondition()) startSong(item?.let { songFor(it) })
    }

    override fun onRemoved() = LevelEventHandler.handle(session, LevelEventHandler.RECORD_STOP, position, 0, false)

    private fun songChanged() {
        if (!advancing && song == null && playlistCondition()) {
            advancing = true
            try { advance() } finally { advancing = false }
        }
        BlockEntityNeighbours.changed(session.world, position)
    }

    companion object : BlockEntityFactory<JukeboxBlockEntity> {
        override val identifier = minecraft("jukebox")
        private const val PLAYABLE = "minecraft:jukebox_playable"
        private val JUKEBOX_CONTAINERS = minecraft("jukebox_containers")

        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = JukeboxBlockEntity(session, position, state)
    }
}
