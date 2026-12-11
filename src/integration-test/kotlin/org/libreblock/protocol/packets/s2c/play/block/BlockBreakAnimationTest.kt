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

package org.libreblock.protocol.packets.s2c.play.block

import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.annotations.Test

/** `minecraft:block_destruction` handling of spec `rendering/block-breaking-outline`, rules 11 and 27. */
@Test(groups = ["network"])
class BlockBreakAnimationTest {

    private fun PlaySession.receive(id: Int, position: BlockPosition, stage: Int) {
        val buffer = PlayOutByteBuffer(this)
        buffer.writeVarInt(id)
        buffer.writeBlockPosition(position)
        buffer.writeByte(stage)
        BlockBreakAnimationS2CP(PlayInByteBuffer(buffer.toArray(), this)).handle(this)
    }

    fun `stores remote and own breakers`() {
        val session = createSession()
        val position = BlockPosition(5, 64, 5)
        session.receive(10, position, 3)
        session.receive(session.player.id, position, 7)
        assertEquals(session.world.breaking[position], 7)
    }

    fun `unsigned stage above 9 removes by id`() {
        val session = createSession()
        val position = BlockPosition(5, 64, 5)
        session.receive(10, position, 3)
        session.receive(10, BlockPosition(0, 0, 0), 200)
        assertNull(session.world.breaking[position])
    }

    fun `cleared with the level`() {
        val session = createSession()
        session.receive(10, BlockPosition(1, 2, 3), 4)
        session.world.clear()
        assertNull(session.world.breaking[BlockPosition(1, 2, 3)])
    }
}
