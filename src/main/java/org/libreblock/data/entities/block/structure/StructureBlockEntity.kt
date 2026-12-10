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

package org.libreblock.data.entities.block.structure

import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.BlockEntityFactory
import org.libreblock.data.entities.block.BlockEntityNbt.boolean
import org.libreblock.data.entities.block.BlockEntityNbt.float
import org.libreblock.data.entities.block.BlockEntityNbt.int
import org.libreblock.data.entities.block.BlockEntityNbt.long
import org.libreblock.data.entities.block.BlockEntityNbt.string
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.StructureBlockModes
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.KUtil.toResourceLocation

class StructureBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state) {
    enum class Rotation { NONE, CLOCKWISE_90, CLOCKWISE_180, COUNTERCLOCKWISE_90 }
    enum class Mirror { NONE, LEFT_RIGHT, FRONT_BACK }

    var name = ""
    var author = ""
    var metadata = ""
    var posX = 0
    var posY = 1
    var posZ = 0
    var sizeX = 0
    var sizeY = 0
    var sizeZ = 0
    var rotation = Rotation.NONE
    var mirror = Mirror.NONE
    var mode = modeOf(state)
    var ignoreEntities = true
    var strict = false
    var powered = false
    var showAir = false
    var showBoundingBox = true
    var integrity = 1.0f
    var seed = 0L

    private var capturedMode = mode
    private var capturedMirror = mirror
    private var capturedRotation = rotation
    private var capturedIgnore = ignoreEntities
    private var capturedStrict = strict
    private var capturedAir = showAir
    private var capturedBox = showBoundingBox

    override fun read(nbt: JsonObject) {
        val name = nbt.string("name", "")
        this.name = when {
            name.isEmpty() -> ""
            ':' in name -> name.takeIf { runCatching { it.toResourceLocation() }.isSuccess } ?: ""
            else -> ("minecraft:$name").takeIf { runCatching { it.toResourceLocation() }.isSuccess } ?: ""
        }
        author = nbt.string("author", "")
        metadata = nbt.string("metadata", "")
        posX = nbt.int("posX", 0).coerceIn(-48, 48)
        posY = nbt.int("posY", 1).coerceIn(-48, 48)
        posZ = nbt.int("posZ", 0).coerceIn(-48, 48)
        sizeX = nbt.int("sizeX", 0).coerceIn(0, 48)
        sizeY = nbt.int("sizeY", 0).coerceIn(0, 48)
        sizeZ = nbt.int("sizeZ", 0).coerceIn(0, 48)
        rotation = runCatching { Rotation.valueOf(nbt.string("rotation", "")) }.getOrDefault(Rotation.NONE)
        mirror = runCatching { Mirror.valueOf(nbt.string("mirror", "")) }.getOrDefault(Mirror.NONE)
        mode = readMode(nbt)
        ignoreEntities = nbt.boolean("ignoreEntities", true)
        strict = nbt.boolean("strict", false)
        powered = nbt.boolean("powered", false)
        showAir = nbt.boolean("showair", false)
        showBoundingBox = nbt.boolean("showboundingbox", true)
        integrity = nbt.float("integrity", 1.0f)
        seed = nbt.long("seed", 0)
        writeMode(mode)
    }

    private fun readMode(nbt: JsonObject): StructureBlockModes {
        val raw = nbt["mode"] as? String ?: return StructureBlockModes.DATA
        return StructureBlockModes.VALUES.firstOrNull { it.name == raw } ?: StructureBlockModes.DATA
    }

    private fun modeOf(state: BlockState): StructureBlockModes = state.getOrNull(BlockProperties.STRUCTURE_BLOCK_MODE) as? StructureBlockModes ?: StructureBlockModes.DATA

    fun changeMode(mode: StructureBlockModes) {
        this.mode = mode
        writeMode(mode)
    }

    private fun writeMode(mode: StructureBlockModes) {
        val world = session.world
        val current = world[position] ?: return
        if (current.block.identifier.path != "structure_block") return
        world[position] = current.withProperties(BlockProperties.STRUCTURE_BLOCK_MODE to mode)
    }

    fun capture() {
        capturedMode = mode
        capturedMirror = mirror
        capturedRotation = rotation
        capturedIgnore = ignoreEntities
        capturedStrict = strict
        capturedAir = showAir
        capturedBox = showBoundingBox
    }

    fun restore() {
        mode = capturedMode
        mirror = capturedMirror
        rotation = capturedRotation
        ignoreEntities = capturedIgnore
        strict = capturedStrict
        showAir = capturedAir
        showBoundingBox = capturedBox
        writeMode(mode)
    }

    data class Box(val x0: Int, val z0: Int, val x1: Int, val z1: Int, val y0: Int, val y1: Int)

    fun box(): Box? {
        val mode = mode
        if (mode == StructureBlockModes.CORNER || mode == StructureBlockModes.DATA) return null
        if (mode == StructureBlockModes.SAVE && showAir) return saveBox()
        if (mode == StructureBlockModes.LOAD && !showBoundingBox) return null
        return saveBox()
    }

    private fun saveBox(): Box? {
        if (sizeX < 1 || sizeY < 1 || sizeZ < 1) return null
        var a = sizeX
        var b = sizeZ
        when (mirror) {
            Mirror.LEFT_RIGHT -> { a = sizeX; b = -sizeZ }
            Mirror.FRONT_BACK -> { a = -sizeX; b = sizeZ }
            Mirror.NONE -> Unit
        }
        val ox = posX
        val oz = posZ
        return when (rotation) {
            Rotation.NONE -> {
                val x0 = if (a < 0) ox + 1 else ox
                val z0 = if (b < 0) oz + 1 else oz
                Box(x0, z0, x0 + a, z0 + b, posY, posY + sizeY)
            }

            Rotation.CLOCKWISE_90 -> {
                val x0 = if (b < 0) ox else ox + 1
                val z0 = if (a < 0) oz + 1 else oz
                Box(x0, z0, x0 - b, z0 + a, posY, posY + sizeY)
            }

            Rotation.CLOCKWISE_180 -> {
                val x0 = if (a < 0) ox else ox + 1
                val z0 = if (b < 0) oz else oz + 1
                Box(x0, z0, x0 - a, z0 - b, posY, posY + sizeY)
            }

            Rotation.COUNTERCLOCKWISE_90 -> {
                val x0 = if (b < 0) ox + 1 else ox
                val z0 = if (a < 0) oz else oz + 1
                Box(x0, z0, x0 + b, z0 - a, posY, posY + sizeY)
            }
        }
    }

    companion object : BlockEntityFactory<StructureBlockEntity> {
        override val identifier = minecraft("structure_block")

        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = StructureBlockEntity(session, position, state)
    }
}
