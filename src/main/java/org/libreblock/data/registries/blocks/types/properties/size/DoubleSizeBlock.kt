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

package org.libreblock.data.registries.blocks.types.properties.size

import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.registries.blocks.properties.EnumProperty
import org.libreblock.data.registries.blocks.properties.Halves
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession

interface DoubleSizeBlock : MultiSizeBlock {


    fun isTop(state: BlockState, session: PlaySession) = state[HALF] == Halves.UPPER
    fun getTop(state: BlockState, session: PlaySession): BlockState = state.withProperties(HALF to Halves.UPPER)
    fun getBottom(state: BlockState, session: PlaySession): BlockState = state.withProperties(HALF to Halves.LOWER)

    override fun onBreak(session: PlaySession, position: BlockPosition, state: BlockState, entity: BlockEntity?) {
        val offset = if (isTop(state, session)) Directions.DOWN else Directions.UP
        session.world[position + offset] = null
    }

    override fun onPlace(session: PlaySession, position: BlockPosition, state: BlockState, entity: BlockEntity?) {

        val top = isTop(state, session)

        val offset = if (top) Directions.DOWN else Directions.UP
        val otherState = if (top) getTop(state, session) else getBottom(state, session)

        session.world[position + offset] = otherState
    }

    companion object {
        val HALF = EnumProperty("half", Halves, Halves.set(Halves.UPPER, Halves.LOWER))
    }
}
