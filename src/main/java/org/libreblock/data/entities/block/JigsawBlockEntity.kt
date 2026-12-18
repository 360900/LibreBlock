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
import org.libreblock.data.entities.block.BlockEntityNbt.int
import org.libreblock.data.entities.block.BlockEntityNbt.string
import org.libreblock.data.entities.block.BlockEntityNbt.stringOrNull
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.Orientations
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocationUtil
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession

class JigsawBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state) {
    var name = "minecraft:empty"
    var target = "minecraft:empty"
    var pool = "minecraft:empty"
    var finalState = "minecraft:air"
    var joint = "rollable"
    var placementPriority = 0
    var selectionPriority = 0

    var editorPool = ""
    var editorName = ""
    var editorTarget = ""
    var editorFinalState = ""
    var editorPlacementPriority = ""
    var editorSelectionPriority = ""

    private fun loadJoint(): String {
        val orientation = state.getOrNull(BlockProperties.ORIENTATION) ?: return "aligned"
        return if (verticalFront(orientation)) "rollable" else "aligned"
    }

    override fun read(nbt: JsonObject) {
        name = nbt.identifier("name")
        target = nbt.identifier("target")
        pool = nbt.identifier("pool")
        finalState = nbt.string("final_state", "minecraft:air")
        joint = nbt.string("joint", "").takeIf { it == "rollable" || it == "aligned" } ?: loadJoint()
        placementPriority = nbt.int("placement_priority", 0)
        selectionPriority = nbt.int("selection_priority", 0)
    }

    private fun JsonObject.identifier(key: String): String {
        val value = stringOrNull(key) ?: return EMPTY
        return runCatching { ResourceLocationUtil.identifier(value).toString() }.getOrNull() ?: EMPTY
    }

    companion object : BlockEntityFactory<JigsawBlockEntity> {
        private const val EMPTY = "minecraft:empty"
        override val identifier = minecraft("jigsaw")

        fun verticalFront(orientation: Orientations): Boolean = orientation.name.startsWith("UP_") || orientation.name.startsWith("DOWN_")

        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = JigsawBlockEntity(session, position, state)
    }
}
