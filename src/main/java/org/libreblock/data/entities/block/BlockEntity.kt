/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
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
import de.bixilon.kutil.json.MutableJsonObject
import org.libreblock.data.Tickable
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderer
import org.libreblock.protocol.network.session.play.PlaySession

abstract class BlockEntity(
    val session: PlaySession,
    val position: BlockPosition,
    state: BlockState,
) : Tickable {
    var state = state
        private set

    fun toNbt() = HashMap<String, Any>().apply { toNbt(this) }
    open fun toNbt(nbt: MutableJsonObject) = Unit
    open fun updateNBT(nbt: JsonObject) = Unit

    open fun update(state: BlockState) {
        this.state = state
    }

    open fun createRenderer(context: RenderContext): BlockEntityRenderer? = null

    override fun tick() = Unit
}
