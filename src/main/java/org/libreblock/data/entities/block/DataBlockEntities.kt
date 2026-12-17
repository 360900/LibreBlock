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

package org.libreblock.data.entities.block

import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.json.JsonUtil.toJsonObject
import org.libreblock.data.entities.block.BlockEntityNbt.int
import org.libreblock.data.entities.block.BlockEntityNbt.intArray
import org.libreblock.data.entities.block.BlockEntityNbt.list
import org.libreblock.data.entities.block.BlockEntityNbt.stringOrNull
import org.libreblock.data.direction.Directions
import org.libreblock.data.predicates.AdventurePredicates
import org.libreblock.data.predicates.BlockEntitySave
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.golem.CopperGolemStatueRenderer
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.UUID

class BeehiveBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state) {
    data class Bee(val entityData: JsonObject?, val ticksInHive: Int, val minTicksInHive: Int)

    val bees: MutableList<Bee> = mutableListOf()
    var flowerPosition: IntArray? = null

    override fun read(nbt: JsonObject) {
        bees.clear()
        val data = nbt.list("bees") ?: emptyList()
        for (value in data) {
            val entry = value?.toJsonObject() ?: continue
            bees += Bee(entry["entity_data"]?.toJsonObject(), entry.int("ticks_in_hive", 0), entry.int("min_ticks_in_hive", 0))
        }
        flowerPosition = nbt.intArray("flower_pos")
    }

    /** The occupants of a hive placed locally from a stack's `minecraft:bees` (block/reactions-containers 25.4). */
    fun occupy(entries: List<*>) {
        for (entry in entries) {
            val map = entry as? Map<*, *> ?: continue
            val data = (map["entity_data"] as? Map<*, *>)?.let { raw ->
                LinkedHashMap<String, Any>().also { out ->
                    for ((key, value) in raw) BlockEntitySave.normalizeNbt(value)?.let { out[key.toString()] = it }
                }
            }
            bees += Bee(data, (map["ticks_in_hive"] as? Number)?.toInt() ?: 0, (map["min_ticks_in_hive"] as? Number)?.toInt() ?: 0)
        }
    }

    companion object : BlockEntityFactory<BeehiveBlockEntity> {
        override val identifier = minecraft("beehive")
        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = BeehiveBlockEntity(session, position, state)
    }
}

data class VibrationEventModel(
    var gameEvent: String,
    var distance: Float,
    var pos: List<Double>,
    var source: UUID? = null,
    var projectileOwner: UUID? = null,
)

data class VibrationListenerModel(
    var eventDelay: Int = 0,
    var selectorTick: Long = -1L,
    var event: VibrationEventModel? = null,
) {
    fun read(value: Any?) {
        eventDelay = 0
        selectorTick = -1L
        event = null
        val map = value as? Map<*, *> ?: return
        eventDelay = (map["event_delay"] as? Number)?.toInt() ?: 0
        selectorTick = ((map["selector"] as? Map<*, *>)?.get("tick") as? Number)?.toLong() ?: -1L
        event = (map["event"] as? Map<*, *>)?.let { event ->
            val gameEvent = (event["game_event"] as? String)?.let { AdventurePredicates.normalizeIdentifier(it) } ?: return@let null
            val distance = (event["distance"] as? Number)?.toFloat() ?: 0.0f
            val pos = (event["pos"] as? List<*>)?.takeIf { it.size == 3 }?.map { (it as? Number)?.toDouble() ?: return@let null } ?: return@let null
            VibrationEventModel(gameEvent, distance, pos, uuid(event["source"]), uuid(event["projectile_owner"]))
        }
    }

    fun toNbt(): Map<String, Any> {
        val out = LinkedHashMap<String, Any>()
        out["event_delay"] = eventDelay
        out["selector"] = mapOf("tick" to selectorTick)
        event?.let { event ->
            val map = LinkedHashMap<String, Any>()
            map["game_event"] = event.gameEvent
            map["distance"] = event.distance
            map["pos"] = event.pos
            event.source?.let { map["source"] = BlockEntitySave.uuidInts(it) }
            event.projectileOwner?.let { map["projectile_owner"] = BlockEntitySave.uuidInts(it) }
            out["event"] = map
        }
        return out
    }

    private fun uuid(value: Any?): UUID? = when (value) {
        is IntArray -> if (value.size == 4) UUID((value[0].toLong() shl 32) or (value[1].toLong() and 0xFFFFFFFFL), (value[2].toLong() shl 32) or (value[3].toLong() and 0xFFFFFFFFL)) else null
        is List<*> -> if (value.size == 4 && value.all { it is Number }) {
            val array = value.map { (it as Number).toInt() }
            UUID((array[0].toLong() shl 32) or (array[1].toLong() and 0xFFFFFFFFL), (array[2].toLong() shl 32) or (array[3].toLong() and 0xFFFFFFFFL))
        } else null

        is String -> try {
            UUID.fromString(value)
        } catch (error: IllegalArgumentException) {
            Log.log(LogMessageType.OTHER, LogLevels.WARN) { "Invalid UUID in vibration event: $value ($error)" }
            null
        }

        else -> null
    }
}

data class CatalystCursorModel(
    var pos: IntArray,
    var charge: Int = 0,
    var decayDelay: Int = 1,
    var updateDelay: Int = 0,
    var facings: List<Directions> = emptyList(),
) {
    fun toNbt(): Map<String, Any> {
        val out = LinkedHashMap<String, Any>()
        out["pos"] = pos.copyOf()
        if (charge != 0) out["charge"] = charge
        if (decayDelay != 1) out["decay_delay"] = decayDelay
        if (updateDelay != 0) out["update_delay"] = updateDelay
        val distinct = facings.distinct().sortedBy { it.ordinal }
        if (distinct.isNotEmpty()) out["facings"] = distinct.map { it.name.lowercase() }
        return out
    }
}

open class DataBlockEntityWithListener(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state)

class SculkSensorBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : DataBlockEntityWithListener(session, position, state) {
    var lastVibrationFrequency = 0
    var listener: JsonObject? = null
    val listenerData = VibrationListenerModel()

    override fun read(nbt: JsonObject) {
        lastVibrationFrequency = nbt.int("last_vibration_frequency", 0)
        listener = nbt["listener"]?.toJsonObject()
        listenerData.read(nbt["listener"])
    }

    companion object : BlockEntityFactory<SculkSensorBlockEntity> {
        override val identifier = minecraft("sculk_sensor")
        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = SculkSensorBlockEntity(session, position, state)
    }
}

class CalibratedSculkSensorBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : DataBlockEntityWithListener(session, position, state) {
    var lastVibrationFrequency = 0
    var listener: JsonObject? = null
    val listenerData = VibrationListenerModel()

    override fun read(nbt: JsonObject) {
        lastVibrationFrequency = nbt.int("last_vibration_frequency", 0)
        listener = nbt["listener"]?.toJsonObject()
        listenerData.read(nbt["listener"])
    }

    companion object : BlockEntityFactory<CalibratedSculkSensorBlockEntity> {
        override val identifier = minecraft("calibrated_sculk_sensor")
        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = CalibratedSculkSensorBlockEntity(session, position, state)
    }
}

class SculkShriekerBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : DataBlockEntityWithListener(session, position, state) {
    var warningLevel = 0
    var listener: JsonObject? = null
    val listenerData = VibrationListenerModel()

    override fun read(nbt: JsonObject) {
        warningLevel = nbt.int("warning_level", 0)
        listener = nbt["listener"]?.toJsonObject()
        listenerData.read(nbt["listener"])
    }

    companion object : BlockEntityFactory<SculkShriekerBlockEntity> {
        override val identifier = minecraft("sculk_shrieker")
        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = SculkShriekerBlockEntity(session, position, state)
    }
}

class SculkCatalystBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : DataBlockEntityWithListener(session, position, state) {
    val cursors: MutableList<CatalystCursorModel> = mutableListOf()

    override fun read(nbt: JsonObject) {
        cursors.clear()
        val list = nbt["cursors"] as? List<*> ?: return
        for (raw in list.take(32)) {
            val map = raw as? Map<*, *> ?: continue
            val rawPos = map["pos"]
            val pos = when (rawPos) {
                is IntArray -> if (rawPos.size == 3) rawPos.copyOf() else continue
                is List<*> -> if (rawPos.size == 3 && rawPos.all { it is Number }) IntArray(3) { (rawPos[it] as Number).toInt() } else continue
                else -> continue
            }
            val charge = (map["charge"] as? Number)?.toInt() ?: 0
            val decayDelay = (map["decay_delay"] as? Number)?.toInt() ?: 1
            val updateDelay = (map["update_delay"] as? Number)?.toInt() ?: 0
            val facings = (map["facings"] as? List<*>)?.mapNotNull { value ->
                when (value) {
                    is Number -> Directions[Math.floorMod(value.toInt(), Directions.SIZE)]
                    else -> Directions.VALUES.firstOrNull { it.name.equals(value?.toString(), ignoreCase = true) }
                }
            } ?: emptyList()
            cursors += CatalystCursorModel(pos, charge, decayDelay, updateDelay, facings)
        }
    }

    companion object : BlockEntityFactory<SculkCatalystBlockEntity> {
        override val identifier = minecraft("sculk_catalyst")
        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = SculkCatalystBlockEntity(session, position, state)
    }
}

class CreakingHeartBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : DataBlockEntity(session, position, state) {
    var creaking: String? = null

    override fun read(nbt: JsonObject) {
        super.read(nbt)
        creaking = when (val value = nbt["creaking"]) {
            is String -> value
            is IntArray -> if (value.size == 4) UUID((value[0].toLong() shl 32) or (value[1].toLong() and 0xFFFFFFFFL), (value[2].toLong() shl 32) or (value[3].toLong() and 0xFFFFFFFFL)).toString() else null
            is List<*> -> if (value.size == 4 && value.all { it is Number }) {
                val array = IntArray(4) { (value[it] as Number).toInt() }
                UUID((array[0].toLong() shl 32) or (array[1].toLong() and 0xFFFFFFFFL), (array[2].toLong() shl 32) or (array[3].toLong() and 0xFFFFFFFFL)).toString()
            } else null

            else -> null
        }
    }

    companion object : BlockEntityFactory<CreakingHeartBlockEntity> {
        override val identifier = minecraft("creaking_heart")
        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = CreakingHeartBlockEntity(session, position, state)
    }
}

class EndPortalBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : DataBlockEntity(session, position, state) {
    companion object : BlockEntityFactory<EndPortalBlockEntity> {
        override val identifier = minecraft("end_portal")
        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = EndPortalBlockEntity(session, position, state)
    }
}

class CopperGolemStatueBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : DataBlockEntity(session, position, state) {
    override fun read(nbt: JsonObject) = Unit

    override fun createRenderer(context: RenderContext): BlockEntityRenderer = CopperGolemStatueRenderer(this, context)

    companion object : BlockEntityFactory<CopperGolemStatueBlockEntity> {
        override val identifier = minecraft("copper_golem_statue")
        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = CopperGolemStatueBlockEntity(session, position, state)
    }
}
