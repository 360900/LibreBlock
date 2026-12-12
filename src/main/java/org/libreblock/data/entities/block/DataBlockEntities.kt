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
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.golem.CopperGolemStatueRenderer
import org.libreblock.protocol.network.session.play.PlaySession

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
            bees += Bee(null, (map["ticks_in_hive"] as? Number)?.toInt() ?: 0, (map["min_ticks_in_hive"] as? Number)?.toInt() ?: 0)
        }
    }

    companion object : BlockEntityFactory<BeehiveBlockEntity> {
        override val identifier = minecraft("beehive")
        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = BeehiveBlockEntity(session, position, state)
    }
}

open class DataBlockEntityWithListener(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state)

class SculkSensorBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : DataBlockEntityWithListener(session, position, state) {
    var lastVibrationFrequency = 0
    var listener: JsonObject? = null

    override fun read(nbt: JsonObject) {
        lastVibrationFrequency = nbt.int("last_vibration_frequency", 0)
        listener = nbt["listener"]?.toJsonObject()
    }

    companion object : BlockEntityFactory<SculkSensorBlockEntity> {
        override val identifier = minecraft("sculk_sensor")
        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = SculkSensorBlockEntity(session, position, state)
    }
}

class CalibratedSculkSensorBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : DataBlockEntityWithListener(session, position, state) {
    var lastVibrationFrequency = 0
    var listener: JsonObject? = null

    override fun read(nbt: JsonObject) {
        lastVibrationFrequency = nbt.int("last_vibration_frequency", 0)
        listener = nbt["listener"]?.toJsonObject()
    }

    companion object : BlockEntityFactory<CalibratedSculkSensorBlockEntity> {
        override val identifier = minecraft("calibrated_sculk_sensor")
        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = CalibratedSculkSensorBlockEntity(session, position, state)
    }
}

class SculkShriekerBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : DataBlockEntityWithListener(session, position, state) {
    var warningLevel = 0
    var listener: JsonObject? = null

    override fun read(nbt: JsonObject) {
        warningLevel = nbt.int("warning_level", 0)
        listener = nbt["listener"]?.toJsonObject()
    }

    companion object : BlockEntityFactory<SculkShriekerBlockEntity> {
        override val identifier = minecraft("sculk_shrieker")
        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = SculkShriekerBlockEntity(session, position, state)
    }
}

class SculkCatalystBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : DataBlockEntityWithListener(session, position, state) {
    override fun read(nbt: JsonObject) = Unit

    companion object : BlockEntityFactory<SculkCatalystBlockEntity> {
        override val identifier = minecraft("sculk_catalyst")
        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = SculkCatalystBlockEntity(session, position, state)
    }
}

class CreakingHeartBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : DataBlockEntity(session, position, state) {
    var creaking: String? = null

    override fun read(nbt: JsonObject) {
        super.read(nbt)
        creaking = nbt.stringOrNull("creaking")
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
