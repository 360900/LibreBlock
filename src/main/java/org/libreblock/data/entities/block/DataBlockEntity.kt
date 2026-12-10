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
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession

/** A block entity without client behavior; it only keeps its loaded data. */
open class DataBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state) {
    var data: JsonObject = emptyMap()
    var reader: ((DataBlockEntity, JsonObject) -> Unit)? = null

    override fun read(nbt: JsonObject) {
        data = nbt
        reader?.invoke(this, nbt)
    }
}

class DataBlockEntityFactory(
    override val identifier: ResourceLocation,
    private val reader: ((DataBlockEntity, JsonObject) -> Unit)? = null,
) : BlockEntityFactory<DataBlockEntity> {
    override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = DataBlockEntity(session, position, state).apply { this.reader = this@DataBlockEntityFactory.reader }

    fun read(entity: DataBlockEntity, nbt: JsonObject) = reader?.invoke(entity, nbt) ?: Unit
}

class ComparatorBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : DataBlockEntity(session, position, state) {
    var outputSignal = 0

    override fun read(nbt: JsonObject) {
        super.read(nbt)
        outputSignal = BlockEntityNbt.run { nbt.int("OutputSignal", 0) }
    }

    companion object : BlockEntityFactory<ComparatorBlockEntity> {
        override val identifier = minecraft("comparator")
        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = ComparatorBlockEntity(session, position, state)
    }
}
