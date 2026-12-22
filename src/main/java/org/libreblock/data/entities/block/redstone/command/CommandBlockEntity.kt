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

package org.libreblock.data.entities.block.redstone.command

import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.BlockEntityFactory
import org.libreblock.data.entities.block.BlockEntityNbt.boolean
import org.libreblock.data.entities.block.BlockEntityNbt.int
import org.libreblock.data.entities.block.BlockEntityNbt.long
import org.libreblock.data.entities.block.BlockEntityNbt.string
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.NbtComponents
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.WeakHashMap

class CommandBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state) {
    enum class Mode { IMPULSE, CHAIN, REPEAT }

    val mode: Mode = when (state.block.identifier.path) {
        "chain_command_block" -> Mode.CHAIN
        "repeating_command_block" -> Mode.REPEAT
        else -> Mode.IMPULSE
    }
    val conditional get() = state.getOrNull(BlockProperties.COMMAND_BLOCK_CONDITIONAL) == true

    var command = ""
    var successCount = 0
    var customName: ChatComponent? = null
    var trackOutput = true
    var lastOutput: ChatComponent? = null
    var updateLastExecution = true
    var lastExecution = -1L
    var powered = false
    var conditionMet = false
    var auto = mode == Mode.CHAIN

    override fun read(nbt: JsonObject) {
        val wasAuto = auto
        command = nbt.string("Command", "")
        successCount = nbt.int("SuccessCount", 0)
        customName = text(nbt["CustomName"])
        trackOutput = nbt.boolean("TrackOutput", true)
        lastOutput = if (trackOutput) text(nbt["LastOutput"]) else null
        updateLastExecution = nbt.boolean("UpdateLastExecution", true)
        val execution = nbt.long("LastExecution", -1)
        lastExecution = if (updateLastExecution && execution != -1L) execution else -1L
        powered = nbt.boolean("powered", false)
        conditionMet = nbt.boolean("conditionMet", false)
        auto = nbt.boolean("auto", false)

        if (!wasAuto && auto && mode != Mode.CHAIN && !powered) {
            conditionMet = if (!conditional) true else {
                val facing = state.getOrNull(BlockProperties.FACING) ?: Directions.NORTH
                val other = session.world.getBlockEntity(position + facing.inverted) as? CommandBlockEntity
                (other?.successCount ?: 0) > 0
            }
        }
    }

    private fun text(value: Any?): ChatComponent? = value?.let { runCatching { NbtComponents.of(it, session.languageView, session.registries) }.getOrNull() }

    companion object : BlockEntityFactory<CommandBlockEntity> {
        override val identifier = minecraft("command_block")

        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = CommandBlockEntity(session, position, state)
    }
}

/** The command block editor's local state (block/entities, Command block, Editor). */
class CommandBlockEditor(val session: PlaySession, val entity: CommandBlockEntity) {
    var command = ""
    var previousOutput = ""
    var trackOutput = entity.trackOutput
    var mode = CommandBlockEntity.Mode.IMPULSE
    var conditional = false
    var automatic = false
    var enabled = false
    @Volatile
    var refreshes = 0
    private var seen = 0

    init {
        OPEN[session] = WeakReference(this)
        trackOutput = entity.trackOutput
        previousOutput = if (entity.trackOutput) entity.lastOutput?.message ?: "" else "-"
        mode = CommandBlockEntity.Mode.IMPULSE
        conditional = false
        automatic = false
        enabled = false
    }

    fun refresh(source: CommandBlockEntity = entity) {
        command = source.command
        trackOutput = source.trackOutput
        previousOutput = if (source.trackOutput) source.lastOutput?.message ?: "" else "-"
        mode = source.mode
        conditional = source.conditional
        automatic = source.auto
        enabled = true
        refreshes++
    }

    /** Whether a data packet refreshed this editor since the last call, also one that arrived before its screen was built. */
    fun consumeRefresh(): Boolean {
        val refreshes = refreshes
        if (seen == refreshes) return false
        seen = refreshes
        return true
    }

    fun close() {
        if (OPEN[session]?.get() === this) OPEN.remove(session)
    }

    fun done() {
        entity.trackOutput = trackOutput
        if (!trackOutput) entity.lastOutput = null
        close()
    }

    companion object {
        /** Weak values: a strong one would keep its session key, and with it the session, reachable. */
        private val OPEN = Collections.synchronizedMap(WeakHashMap<PlaySession, WeakReference<CommandBlockEditor>>())

        fun open(session: PlaySession, entity: CommandBlockEntity) = CommandBlockEditor(session, entity)

        fun refresh(session: PlaySession, loaded: CommandBlockEntity) {
            OPEN[session]?.get()?.refresh()
        }
    }
}
