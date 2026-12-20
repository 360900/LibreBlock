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

package org.libreblock.protocol.packets.s2c.play.block.chunk

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.world.chunk.chunk.ChunkData
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.chunk.update.block.ProposedBlockChange
import org.libreblock.data.world.positions.InChunkPosition
import org.libreblock.test.IT
import org.libreblock.data.world.chunk.update.WorldUpdateEvent
import org.libreblock.data.world.chunk.update.block.SingleBlockUpdate
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.packets.s2c.play.block.BlockBreakS2CP
import org.libreblock.protocol.packets.s2c.play.block.BlockS2CP
import org.libreblock.protocol.packets.s2c.play.block.BlocksS2CP
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.bytes
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.concat
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.long
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.varInt
import org.libreblock.protocol.packets.s2c.play.block.chunk.ChunkFormatTestUtil.varLong
import org.libreblock.protocol.packets.s2c.play.entity.move.PositionRotationS2CP
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["client-chunks"])
class ClientChunksBlockChangesTest {

    private fun packBlockPos(x: Int, y: Int, z: Int): Long {
        return ((x.toLong() and 0x3FFFFFFL) shl 38) or ((z.toLong() and 0x3FFFFFFL) shl 12) or (y.toLong() and 0xFFFL)
    }

    private fun ack(session: org.libreblock.protocol.network.session.play.PlaySession, sequence: Int) {
        BlockBreakS2CP(ChunkFormatTestUtil.buffer(session, varInt(sequence))).handle(session)
    }

    private fun blockUpdate(session: org.libreblock.protocol.network.session.play.PlaySession, pos: BlockPosition, stateId: Int) {
        val body = concat(long(packBlockPos(pos.x, pos.y, pos.z)), varInt(stateId))
        BlockS2CP(ChunkFormatTestUtil.buffer(session, body)).handle(session)
    }

    fun `section blocks update wire vector applies stone then air in wire order`() {
        val session = ChunkFormatTestUtil.session()
        session.world.chunks.update(ChunkPosition(1, -2), ChunkData(), false)
        val stone = session.registries.blockState.forceGet(1)!!
        session.world[BlockPosition(16, 64, -32)] = stone

        val packet = bytes("57 00 00 07 FF FF E0 00 04 02 F5 26 00")
        assertEquals(packet[0].toInt() and 0xFF, 87)
        BlocksS2CP(ChunkFormatTestUtil.buffer(session, packet.copyOfRange(1, packet.size))).handle(session)

        assertEquals(session.world[BlockPosition(19, 69, -25)], stone)
        assertNull(session.world[BlockPosition(16, 64, -32)])
    }

    fun `air write into empty section does nothing and emits no mark`() {
        val session = ChunkFormatTestUtil.session()
        session.world.chunks.update(ChunkPosition(0, 0), ChunkData(), false)
        val updates = mutableListOf<SingleBlockUpdate>()
        session.events.listen<WorldUpdateEvent> { (it.update as? SingleBlockUpdate)?.let { u -> updates += u } }

        blockUpdate(session, BlockPosition(2, 64, 2), 0)
        assertTrue(updates.isEmpty())
    }

    private fun airVariants(session: org.libreblock.protocol.network.session.play.PlaySession) {
        session.registries.blockState.set(19478, IT.REGISTRIES.block[minecraft("void_air")]!!.states.default)
        session.registries.blockState.set(19479, IT.REGISTRIES.block[minecraft("cave_air")]!!.states.default)
    }

    fun `air variants into a zero count section allocate nothing and emit nothing`() {
        val session = ChunkFormatTestUtil.session()
        airVariants(session)
        val chunk = session.world.chunks.update(ChunkPosition(0, 0), ChunkData(), false)
        val updates = mutableListOf<Any>()
        session.events.listen<WorldUpdateEvent> { updates += it.update }

        for (id in listOf(0, 19478, 19479)) blockUpdate(session, BlockPosition(2, 4, 2), id)
        val entries = listOf(0L, 19478L, 19479L).mapIndexed { index, id -> varLong((id shl 12) or (index.toLong() shl 8) or 4L) }
        BlocksS2CP(ChunkFormatTestUtil.buffer(session, concat(long(0L), varInt(entries.size), *entries.toTypedArray()))).handle(session)
        val cave = session.registries.blockState.forceGet(19479)!!
        val void = session.registries.blockState.forceGet(19478)!!
        chunk.apply(ProposedBlockChange(InChunkPosition(1, 4, 1), cave), ProposedBlockChange(InChunkPosition(2, 4, 1), void), ProposedBlockChange(InChunkPosition(3, 4, 1), null))
        chunk.apply(ProposedBlockChange(InChunkPosition(1, 4, 1), cave))

        assertNull(chunk[0])
        assertTrue(updates.isEmpty())
    }

    fun `air variants into a populated section are stored`() {
        val session = ChunkFormatTestUtil.session()
        airVariants(session)
        val chunk = session.world.chunks.update(ChunkPosition(0, 0), ChunkData(), false)
        val stone = session.registries.blockState.forceGet(1)!!
        val cave = session.registries.blockState.forceGet(19479)!!
        val void = session.registries.blockState.forceGet(19478)!!
        session.world[BlockPosition(0, 4, 0)] = stone

        val entries = listOf(19478L, 19479L).mapIndexed { index, id -> varLong((id shl 12) or ((index + 1).toLong() shl 8) or 4L) }
        BlocksS2CP(ChunkFormatTestUtil.buffer(session, concat(long(0L), varInt(entries.size), *entries.toTypedArray()))).handle(session)
        chunk.apply(ProposedBlockChange(InChunkPosition(3, 4, 0), cave), ProposedBlockChange(InChunkPosition(4, 4, 0), void))
        assertSame(session.world[BlockPosition(1, 4, 0)], void)
        assertSame(session.world[BlockPosition(2, 4, 0)], cave)
        assertSame(session.world[BlockPosition(3, 4, 0)], cave)
        assertSame(session.world[BlockPosition(4, 4, 0)], void)
        assertEquals(chunk[0]!!.blocks.count, 1)

        blockUpdate(session, BlockPosition(0, 4, 0), 19479)
        assertTrue(chunk[0]!!.blocks.isEmpty)
        for (x in 0..4) assertNull(session.world[BlockPosition(x, 4, 0)])
    }

    fun `block update into unstored column is ignored`() {
        val session = ChunkFormatTestUtil.session()
        val updates = mutableListOf<SingleBlockUpdate>()
        session.events.listen<WorldUpdateEvent> { (it.update as? SingleBlockUpdate)?.let { u -> updates += u } }

        blockUpdate(session, BlockPosition(2, 64, 2), 1)
        assertNull(session.world[BlockPosition(2, 64, 2)])
        assertTrue(updates.isEmpty())
    }

    fun `section blocks update with duplicate positions applies last in wire order`() {
        val session = ChunkFormatTestUtil.session()
        session.world.chunks.update(ChunkPosition(0, 0), ChunkData(), false)
        val granite = session.registries.blockState.forceGet(2)!!
        val e1 = (1L shl 12) or 0L
        val e2 = (2L shl 12) or 0L
        val body = concat(long(0L), varInt(2), varLong(e1), varLong(e2))

        BlocksS2CP(ChunkFormatTestUtil.buffer(session, body)).handle(session)
        assertEquals(session.world[BlockPosition(0, 0, 0)], granite)
    }

    fun `out of coordinate bounds write is ignored`() {
        val session = ChunkFormatTestUtil.session()
        val stone = session.registries.blockState.forceGet(1)!!
        assertFalse(session.world.isValidPosition(BlockPosition.unchecked(2097062 * 16, 64, 0)))
        assertFalse(session.world.isValidPosition(BlockPosition.unchecked(-2097062 * 16, 64, 0)))
        assertTrue(session.world.isValidPosition(BlockPosition.unchecked(2097061 * 16 + 15, 64, 0)))
        assertTrue(session.world.isValidPosition(BlockPosition.unchecked(-2097061 * 16, 64, 0)))
        assertFalse(session.world.setBlock(BlockPosition.unchecked(2097062 * 16, 64, 0), stone))
    }

    fun `survival slow break records nothing on start and stone on finish`() {
        val session = ChunkFormatTestUtil.session()
        session.world.chunks.update(ChunkPosition(0, 0), ChunkData(), false)
        val stone = session.registries.blockState.forceGet(1)!!
        val p = BlockPosition(3, 64, 3)
        session.world[p] = stone
        session.player.forceTeleport(Vec3d(1.5, 64.0, 1.5))

        val seq1 = session.world.predictions.predict { it }
        assertEquals(seq1, 1)
        assertEquals(session.world.predictions.size, 0)

        val seq2 = session.world.predictions.predict { seq ->
            session.world.setBlock(p, null)
            seq
        }
        assertEquals(seq2, 2)
        assertNull(session.world[p])
        val entry = session.world.predictions.get(p)
        assertNotNull(entry)
        assertEquals(entry!!.sequence, 2)
        assertEquals(entry.state, stone)
        assertEquals(entry.position, Vec3d(1.5, 64.0, 1.5))
    }

    fun `server update for predicted block updates remembered state and ack writes nothing`() {
        val session = ChunkFormatTestUtil.session()
        session.world.chunks.update(ChunkPosition(0, 0), ChunkData(), false)
        val stone = session.registries.blockState.forceGet(1)!!
        val p = BlockPosition(3, 64, 3)
        session.world[p] = stone

        session.world.predictions.predict { it }
        session.world.predictions.predict { session.world.setBlock(p, null) }

        val updates = mutableListOf<SingleBlockUpdate>()
        session.events.listen<WorldUpdateEvent> { (it.update as? SingleBlockUpdate)?.let { u -> updates += u } }

        blockUpdate(session, p, 0)
        assertNull(session.world.predictions.get(p)!!.state)
        assertTrue(updates.isEmpty())

        ack(session, 2)
        assertNull(session.world.predictions.get(p))
        assertNull(session.world[p])
        assertTrue(updates.isEmpty())
    }

    fun `ack without server update restores stone and snaps overlapping player`() {
        val session = ChunkFormatTestUtil.session()
        session.world.chunks.update(ChunkPosition(0, 0), ChunkData(), false)
        val stone = session.registries.blockState.forceGet(1)!!
        val p = BlockPosition(3, 64, 3)
        session.world[p] = stone

        val recordedPos = Vec3d(1.5, 64.0, 1.5)
        session.player.forceTeleport(recordedPos)
        session.world.predictions.predict { it }
        session.world.predictions.predict { session.world.setBlock(p, null) }

        // Move player inside P with velocity and rotation set
        session.player.forceTeleport(Vec3d(3.5, 64.0, 3.5))
        session.player.forceRotate(EntityRotation(45.0f, 15.0f))
        session.player.physics.velocity.put(Vec3d(0.1, 0.2, 0.3))

        ack(session, 2)

        assertEquals(session.world[p], stone)
        assertEquals(session.player.physics.position, recordedPos)
        assertEquals(session.player.physics.rotation, EntityRotation(45.0f, 15.0f))
        assertEquals(session.player.physics.velocity.unsafe, Vec3d(0.1, 0.2, 0.3))
    }

    fun `teleport at sequence 2 suppresses snap for ack 2`() {
        val session = ChunkFormatTestUtil.session()
        session.world.chunks.update(ChunkPosition(0, 0), ChunkData(), false)
        val stone = session.registries.blockState.forceGet(1)!!
        val p = BlockPosition(3, 64, 3)
        session.world[p] = stone

        session.player.forceTeleport(Vec3d(1.5, 64.0, 1.5))
        session.world.predictions.predict { it }
        session.world.predictions.predict { session.world.setBlock(p, null) }

        // Server position packet sets t = p (= 2)
        val tpPos = Vec3d(3.5, 64.0, 3.5)
        val tpBody = concat(
            varInt(1),
            long(java.lang.Double.doubleToLongBits(tpPos.x)),
            long(java.lang.Double.doubleToLongBits(tpPos.y)),
            long(java.lang.Double.doubleToLongBits(tpPos.z)),
            long(0L), long(0L), long(0L),
            ByteArray(8),
            ByteArray(4),
        )
        PositionRotationS2CP(ChunkFormatTestUtil.buffer(session, tpBody)).handle(session)
        assertEquals(session.world.predictions.lastTeleport, 2)

        ack(session, 2)

        assertEquals(session.world[p], stone)
        assertEquals(session.player.physics.position, tpPos)
    }

    fun `ack 3 after teleport at t 2 snaps even for entry recorded before teleport`() {
        val session = ChunkFormatTestUtil.session()
        session.world.chunks.update(ChunkPosition(0, 0), ChunkData(), false)
        val stone = session.registries.blockState.forceGet(1)!!
        val p = BlockPosition(3, 64, 3)
        val q = BlockPosition(6, 64, 6)
        session.world[p] = stone

        val recordedPos = Vec3d(1.5, 64.0, 1.5)
        session.player.forceTeleport(recordedPos)
        session.world.predictions.predict { it }
        session.world.predictions.predict { session.world.setBlock(p, null) } // seq 2
        session.world.predictions.teleport() // t = 2

        session.player.forceTeleport(Vec3d(3.5, 64.0, 3.5)) // overlapping P
        session.world.predictions.predict { session.world.setBlock(q, stone) } // seq 3 (remembered air)

        ack(session, 3)

        assertEquals(session.world[p], stone)
        assertNull(session.world[q])
        assertEquals(session.player.physics.position, recordedPos)
    }

    fun `second prediction on same block updates sequence only and keeps original state`() {
        val session = ChunkFormatTestUtil.session()
        session.world.chunks.update(ChunkPosition(0, 0), ChunkData(), false)
        val granite = session.registries.blockState.forceGet(2)!!
        val q = BlockPosition(4, 64, 4)

        session.world.predictions.predict { session.world.setBlock(q, granite) } // seq 1, remembered air
        session.world.predictions.predict { session.world.setBlock(q, null) } // seq 2, keeps remembered air

        ack(session, 1)
        val kept = session.world.predictions.get(q)
        assertNotNull(kept)
        assertEquals(kept!!.sequence, 2)
        assertNull(kept.state)

        ack(session, 2)
        assertNull(session.world.predictions.get(q))
        assertNull(session.world[q])
    }

    fun `server block update for unpredicted position applies immediately`() {
        val session = ChunkFormatTestUtil.session()
        session.world.chunks.update(ChunkPosition(0, 0), ChunkData(), false)
        val stone = session.registries.blockState.forceGet(1)!!
        val p = BlockPosition(3, 64, 3)
        val r = BlockPosition(5, 64, 5)
        session.world[p] = stone

        session.world.predictions.predict { session.world.setBlock(p, null) }
        blockUpdate(session, r, 1)

        assertEquals(session.world[r], stone)
    }

    fun `negative or small ack and new world reset behave as specified`() {
        val session = ChunkFormatTestUtil.session()
        session.world.chunks.update(ChunkPosition(0, 0), ChunkData(), false)
        val stone = session.registries.blockState.forceGet(1)!!
        val p = BlockPosition(3, 64, 3)
        session.world[p] = stone

        session.world.predictions.predict { it }
        session.world.predictions.predict { session.world.setBlock(p, null) }
        ack(session, -1)
        ack(session, 1)
        assertEquals(session.world.predictions.size, 1)

        session.world.clear()
        assertEquals(session.world.predictions.size, 0)
        assertEquals(session.world.predictions.sequence, 0)
        assertEquals(session.world.predictions.lastTeleport, -1)
        ack(session, 10)
    }

    fun `predicted neighbor shape updates nest to depth 512 and mark player-caused`() {
        val session = ChunkFormatTestUtil.session()
        for (cx in 0..35) session.world.chunks.update(ChunkPosition(cx, 0), ChunkData(), false)
        val stone = session.registries.blockState.forceGet(1)!!

        var maxChain = 0
        val playerCausedFlags = mutableListOf<Boolean>()
        session.events.listen<WorldUpdateEvent> { (it.update as? SingleBlockUpdate)?.let { u -> playerCausedFlags += u.playerCaused } }
        session.world.neighborShapeUpdater = { world, neighbor, from, changed, _, depth ->
            if (neighbor.x == changed.x + 1 && neighbor.y == changed.y && neighbor.z == changed.z) {
                maxChain++
                world.setBlock(neighbor, stone, playerCaused = true, updateNeighbors = true, neighborDepth = depth)
            }
        }

        session.world.predictions.predict { session.world.setBlock(BlockPosition(0, 64, 0), stone) }

        assertEquals(maxChain, 512)
        assertTrue(playerCausedFlags.all { it })
        assertEquals(session.world.predictions.size, 513)

        // Server write triggers no neighbor updates and is not player-caused
        playerCausedFlags.clear()
        maxChain = 0
        session.world.applyServerBlockChange(BlockPosition(0, 70, 0), stone)
        assertEquals(maxChain, 0)
        assertEquals(playerCausedFlags, listOf(false))
    }
}
