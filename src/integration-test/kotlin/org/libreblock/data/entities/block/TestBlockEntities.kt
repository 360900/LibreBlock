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
import org.libreblock.data.registries.blocks.TestBlocks
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.test.ITUtil.allocate

object TestBlockEntities {
    val ENTITY1 = TestBlockEntity(PlaySession::class.java.allocate(), BlockPosition(1, 2, 3), TestBlocks.ENTITY1.states.default)
    val ENTITY2 = TestBlockEntity(PlaySession::class.java.allocate(), BlockPosition(1, 3, 3), TestBlocks.ENTITY2.states.default)


    class TestBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state) {
        var data: JsonObject? = null

        override fun updateNBT(nbt: JsonObject) {
            this.data = nbt
        }
    }
}
