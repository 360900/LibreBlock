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

package org.libreblock.input.interaction

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.world.chunk.ChunkSize
import org.libreblock.data.world.chunk.chunk.ChunkData
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.interaction.InteractionSpecUtil.create
import org.libreblock.input.interaction.InteractionSpecUtil.stone
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** combat/interaction, Prediction and acknowledgement: test vectors. */
@Test(groups = ["interaction"])
class PredictionIT {
    private val position = BlockPosition(0, 65, 2)

    fun `server update is stored until the acknowledgement`() {
        val player = create()
        val session = player.session
        val predictions = session.predictions
        session.world[position] = stone(session)
        predictions.predict { }
        predictions.predict { }
        var sequence = 0
        predictions.predict {
            sequence = it
            predictions.set(position, null)
        }
        assertEquals(sequence, 3)
        assertNull(session.world[position])

        assertTrue(predictions.intercept(position, stone(session)))
        assertNull(session.world[position])

        predictions.acknowledge(2)
        assertNull(session.world[position])
        predictions.acknowledge(3)
        assertEquals(session.world[position], stone(session))
        assertFalse(predictions.intercept(position, null))
    }

    fun `first sequence is 1 and further changes update it`() {
        val player = create()
        val session = player.session
        val predictions = session.predictions
        predictions.predict { assertEquals(it, 1); predictions.set(position, stone(session)) }
        predictions.predict { predictions.set(position, null) }
        assertEquals(predictions[position]!!.sequence, 2)
        assertNull(predictions[position]!!.state)
        predictions.acknowledge(1)
        assertTrue(predictions[position] != null)
        predictions.acknowledge(2)
        assertNull(session.world[position])
        assertNull(predictions[position])
    }

    fun `changes outside a prediction are not recorded`() {
        val player = create()
        val session = player.session
        session.predictions.set(position, stone(session))
        assertNull(session.predictions[position])
    }

    fun `acknowledged state colliding with the player moves the player back`() {
        val player = create()
        val session = player.session
        val feet = BlockPosition(0, 64, 0)
        session.world[feet] = stone(session)
        session.predictions.predict { session.predictions.set(feet, null) }
        player.forceTeleport(Vec3d(0.5, 64.5, 0.5))
        session.predictions.acknowledge(1)
        assertEquals(session.world[feet], stone(session))
        assertEquals(player.physics.position, Vec3d(0.5, 64.0, 0.5))
    }

    fun `an acknowledged state equal to the world's writes and moves nothing`() {
        val player = create()
        val session = player.session
        val feet = BlockPosition(0, 64, 0)
        session.world[feet] = stone(session)
        session.predictions.predict { session.predictions.set(feet, null) }
        session.world[feet] = stone(session)
        player.forceTeleport(Vec3d(0.5, 64.5, 0.5))
        session.predictions.acknowledge(1)
        assertNull(session.predictions[feet])
        assertEquals(session.world[feet], stone(session))
        assertEquals(player.physics.position, Vec3d(0.5, 64.5, 0.5))
    }

    fun `a chunk packet leaves the table alone and the acknowledgement compares with its state`() {
        for (stone in listOf(true, false)) {
            val player = create()
            val session = player.session
            val feet = BlockPosition(0, 64, 0)
            val recorded = player.physics.position
            session.world[feet] = stone(session)
            session.predictions.predict { session.predictions.set(feet, null) }
            val inside = Vec3d(0.5, 64.5, 0.5)
            player.physics.snap(inside)
            val sections = arrayOfNulls<Array<BlockState?>>(session.world.dimension.sections)
            if (stone) sections[4 - session.world.dimension.minSection] = arrayOfNulls<BlockState>(ChunkSize.BLOCKS_PER_SECTION).also { it[feet.inSectionPosition.index] = stone(session) }
            session.world.chunks.update(feet.chunkPosition, ChunkData(blocks = sections), false)
            assertEquals(session.world[feet], if (stone) stone(session) else null)
            assertEquals(session.predictions[feet]!!.state, stone(session))
            assertEquals(player.physics.position, inside)

            session.predictions.acknowledge(1)
            assertEquals(session.world[feet], stone(session))
            assertNull(session.predictions[feet])
            assertEquals(player.physics.position, if (stone) inside else recorded)
        }
    }

    fun `rollback into an unloaded column writes nothing but still moves the player`() {
        for ((teleport, snapped) in listOf(3 to true, 5 to false)) {
            val player = create()
            val session = player.session
            val world = session.world
            val predictions = session.predictions
            val block = BlockPosition(0, 64, 0)
            val recorded = player.physics.position
            world[block] = stone(session)
            for (sequence in 1..5) {
                predictions.predict { if (sequence == 1) assertTrue(predictions.set(block, null)) }
                if (sequence == teleport) predictions.teleport()
            }
            val position = Vec3d(0.5, 64.5, 0.5)
            player.physics.snap(position)
            world.chunks.unload(block.chunkPosition)

            predictions.acknowledge(5)

            assertNull(world.chunks[block.chunkPosition])
            assertNull(predictions[block])
            assertEquals(player.physics.position, if (snapped) recorded else position)
            assertEquals(player.physics.oldPosition, if (snapped) recorded else position)
        }
    }

    fun `teleport after the prediction keeps the position`() {
        val player = create()
        val session = player.session
        val feet = BlockPosition(0, 64, 0)
        session.world[feet] = stone(session)
        session.predictions.predict { session.predictions.set(feet, null) }
        player.forceTeleport(Vec3d(0.5, 64.5, 0.5))
        session.predictions.teleport()
        session.predictions.acknowledge(1)
        assertEquals(player.physics.position, Vec3d(0.5, 64.5, 0.5))
    }

    /** The second prediction must not remember the first one's state as the server's while the acknowledgement puts the server's back. */
    fun `a prediction during an acknowledgement waits for its writes`() {
        val player = create()
        val session = player.session
        val predictions = session.predictions
        val taken = java.util.concurrent.CountDownLatch(1)
        session.world[position] = null
        predictions.predict { predictions.set(position, stone(session)) }
        val acknowledge = Thread { taken.countDown(); predictions.acknowledge(1) }
        synchronized(session.world.chunks) {
            acknowledge.start()
            taken.await()
            val end = System.nanoTime() + 5_000_000_000L
            while (acknowledge.state != Thread.State.BLOCKED && System.nanoTime() < end) Thread.sleep(1)
            assertTrue(predictions[position] != null, "taken out before its state could be written")
            predictions.predict { predictions.set(position, null) }
        }
        acknowledge.join(5000)
        predictions.acknowledge(2)
        assertNull(session.world[position])
        assertNull(predictions[position])
    }
}
