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

package org.libreblock.data.entities.block.test

import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.json.JsonUtil.toJsonObject
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.BlockEntityFactory
import org.libreblock.data.entities.block.BlockEntityNbt.boolean
import org.libreblock.data.entities.block.BlockEntityNbt.int
import org.libreblock.data.entities.block.BlockEntityNbt.intArray
import org.libreblock.data.entities.block.BlockEntityNbt.list
import org.libreblock.data.entities.block.BlockEntityNbt.map
import org.libreblock.data.entities.block.BlockEntityNbt.string
import org.libreblock.data.entities.block.BlockEntityNbt.stringOrNull
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocationUtil
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.NbtComponents
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.KUtil.toResourceLocation

class TestBlockBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state) {
    enum class Mode { START, LOG, FAIL, ACCEPT }

    var mode = creationMode()
    var message = ""
    var powered = false

    private fun creationMode(): Mode {
        val value = state.properties.entries.firstOrNull { it.key.name == "mode" }?.value?.toString()?.uppercase() ?: return Mode.FAIL
        return runCatching { Mode.valueOf(value) }.getOrDefault(Mode.FAIL)
    }

    override fun read(nbt: JsonObject) {
        mode = nbt.string("mode", "").let { name -> Mode.entries.firstOrNull { it.name.lowercase() == name } } ?: Mode.FAIL
        message = nbt.string("message", "")
        powered = nbt.boolean("powered", false)
    }

    companion object : BlockEntityFactory<TestBlockBlockEntity> {
        override val identifier = minecraft("test_block")
        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = TestBlockBlockEntity(session, position, state)
    }
}

class TestInstanceBlockBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state) {
    enum class Rotation { NONE, CLOCKWISE_90, CLOCKWISE_180, COUNTERCLOCKWISE_90 }
    enum class Status { CLEARED, RUNNING, FINISHED }

    data class Error(val position: IntArray, val text: ChatComponent?)

    var test: String? = null
    var size = intArrayOf(0, 0, 0)
    var rotation = Rotation.NONE
    var ignoreEntities = false
    var status = Status.CLEARED
    var errorMessage: ChatComponent? = null
    val errors: MutableList<Error> = mutableListOf()

    /** From the test_instance registry entry; defaults come from this spec. */
    var testRotation = Rotation.NONE
    var testPadding = 0
    var testRequired = true

    private fun applyTest(test: String?) {
        testRotation = Rotation.NONE
        testPadding = 0
        testRequired = true
        val entry = test?.toResourceLocation()?.let { session.registries.syncedData[minecraft("test_instance")]?.get(it) as? Map<*, *> } ?: return
        (entry["rotation"] as? String)?.let { name -> testRotation = runCatching { Rotation.valueOf(name.uppercase().replace("180", "CLOCKWISE_180")) }.getOrDefault(Rotation.NONE) }
        testPadding = (entry["padding"] as? Number)?.toInt() ?: 0
        testRequired = (entry["required"] as? Boolean) ?: (entry["required"] as? Number)?.let { it.toDouble() != 0.0 } ?: true
    }

    private data class Data(val test: String?, val size: IntArray, val rotation: Rotation, val ignoreEntities: Boolean, val status: Status, val errorMessage: ChatComponent?)

    private fun rotation(name: String?): Rotation? = when (name) {
        "none" -> Rotation.NONE
        "clockwise_90" -> Rotation.CLOCKWISE_90
        "180" -> Rotation.CLOCKWISE_180
        "counterclockwise_90" -> Rotation.COUNTERCLOCKWISE_90
        else -> null
    }

    private fun decodeData(data: JsonObject): Data? {
        val size = data.intArray("size")?.takeIf { it.size == 3 } ?: return null
        val rotation = rotation(data["rotation"] as? String) ?: return null
        if (data["ignore_entities"] !is Number) return null
        val ignoreEntities = data.boolean("ignore_entities", false)
        val status = when (data["status"] as? String) {
            "cleared" -> Status.CLEARED
            "running" -> Status.RUNNING
            "finished" -> Status.FINISHED
            else -> return null
        }
        val test = if (data.containsKey("test")) {
            val raw = data["test"] as? String ?: return null
            raw.takeIf { runCatching { ResourceLocationUtil.identifier(it) }.isSuccess } ?: return null
        } else null
        val error = data["error_message"]?.let { runCatching { NbtComponents.of(it, session.languageView, session.registries) }.getOrNull() }
        return Data(test, size, rotation, ignoreEntities, status, error)
    }

    override fun read(nbt: JsonObject) {
        val data = nbt.map("data")
        if (data != null) {
            val decoded = decodeData(data)
            if (decoded != null) {
                test = decoded.test
                applyTest(test)
                size = decoded.size
                rotation = decoded.rotation
                ignoreEntities = decoded.ignoreEntities
                status = decoded.status
                errorMessage = decoded.errorMessage
                val world = session.world
                if (world.getBlockEntityOrNull(position) === this) {
                    org.libreblock.data.entities.block.BlockEntityNeighbours.changed(world, position)
                }
            }
        }
        errors.clear()
        val list = nbt.list("errors") ?: return
        for (value in list) {
            val entry = value?.toJsonObject() ?: continue
            val pos = entry.intArray("pos")?.takeIf { it.size == 3 } ?: continue
            errors += Error(pos, entry["text"]?.let { NbtComponents.of(it, session.languageView, session.registries) })
        }
    }

    val effectiveRotation: Rotation
        get() = compose(testRotation, rotation)

    fun beamColor(): RGBAColor? = when {
        status == Status.CLEARED -> null
        status == Status.RUNNING -> RGBAColor(0x80, 0x80, 0x80)
        errorMessage == null -> RGBAColor(0x00, 0xff, 0x00)
        testRequired -> RGBAColor(0xff, 0x00, 0x00)
        else -> RGBAColor(0xff, 0x80, 0x00)
    }

    data class Box(val x: Int, val y: Int, val z: Int, val sizeX: Int, val sizeY: Int, val sizeZ: Int)

    fun box(): Box? {
        if (size.any { it < 1 }) return null
        val swapped = effectiveRotation == Rotation.CLOCKWISE_90 || effectiveRotation == Rotation.COUNTERCLOCKWISE_90
        val x = testPadding
        val y = 1 + testPadding
        val z = 1 + testPadding
        return if (swapped) Box(x, y, z, size[2], size[1], size[0]) else Box(x, y, z, size[0], size[1], size[2])
    }

    companion object : BlockEntityFactory<TestInstanceBlockBlockEntity> {
        override val identifier = minecraft("test_instance_block")

        fun compose(test: Rotation, data: Rotation): Rotation {
            val value = (test.ordinal + data.ordinal) % 4
            return Rotation.entries[value]
        }

        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = TestInstanceBlockBlockEntity(session, position, state)
    }
}
