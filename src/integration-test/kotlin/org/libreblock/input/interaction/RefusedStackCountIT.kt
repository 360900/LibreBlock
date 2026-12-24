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

package org.libreblock.input.interaction

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.data.container.PlayerSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.interaction.InteractionSpecUtil.create
import org.libreblock.input.interaction.InteractionSpecUtil.creative
import org.libreblock.input.interaction.InteractionSpecUtil.item
import org.libreblock.input.interaction.InteractionSpecUtil.packets
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.play.block.BlockInteractC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.PlayerActionC2SP
import org.libreblock.protocol.packets.c2s.play.item.UseItemC2SP
import org.libreblock.protocol.packets.s2c.play.block.BlockBreakS2CP
import org.libreblock.protocol.packets.s2c.play.block.BlockS2CP
import org.libreblock.protocol.packets.s2c.play.container.ContainerItemS2CP
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** The stack count after the server refused a placement: blocks come back, the count only with a slot packet. */
@Test(groups = ["interaction"])
class RefusedStackCountIT {
    private fun PlaySession.buffer(write: PlayOutByteBuffer.() -> Unit) = PlayInByteBuffer(PlayOutByteBuffer(this).apply(write).toArray(), this)
    private val LocalPlayerEntity.count get() = items.inventory.getHotbarSlot()?.count ?: 0

    private fun player(count: Int): LocalPlayerEntity {
        val player = create(floor = true)
        player.items.inventory.setHotbarSlot(value = ItemStack(item(player.session, "stone"), count))
        player.session.packets()
        return player
    }

    /** Clicks the top of the floor at [x], 2; returns the sequence. */
    private fun LocalPlayerEntity.place(x: Int): Int {
        val floor = BlockPosition(x, 63, 2)
        session.camera.interactions.use.useOn(BlockTarget(Vec3d(x + 0.5, 64.0, 2.5), 2.0, Directions.UP, session.world[floor]!!, null, floor), Hands.MAIN)
        return session.packets().filterIsInstance<BlockInteractC2SP>().single().sequence
    }

    private fun PlaySession.ack(sequence: Int) = BlockBreakS2CP(buffer { writeVarInt(sequence) }).handle(this)

    private fun LocalPlayerEntity.refused(x: Int) {
        val position = BlockPosition(x, 64, 2)
        val sequence = place(x)
        assertNotNull(session.world[position])
        BlockS2CP(session.buffer { writeBlockPosition(position); writeVarInt(0) }).handle(session)
        session.ack(sequence)
        assertNull(session.world[position])
    }

    fun `the lowered count stays until the server sends the slot`() {
        val player = player(10)
        val session = player.session
        player.refused(2)
        assertEquals(player.count, 9)

        session.ack(player.place(3))
        assertEquals(player.count, 8)
        ContainerItemS2CP(session.buffer { writeVarInt(0); writeVarInt(1); writeShort(36 + player.items.hotbar); writeItemStack(ItemStack(item(session, "stone"), 9)) }).handle(session)
        assertEquals(player.count, 9)
        assertEquals(player.items.inventory.getHotbarSlot()!!.popTime, PlayerSlots.POP_TIME)
    }

    fun `a drop leaves the error`() {
        val player = player(10)
        player.refused(2)
        player.session.camera.interactions.hotbar.drop(false)
        assertEquals(player.count, 8)
        assertEquals(player.session.packets().filterIsInstance<PlayerActionC2SP>().single().action, PlayerActionC2SP.Actions.DROP_ITEM)
        player.session.camera.interactions.hotbar.drop(true)
        assertEquals(player.count, 0)
    }

    fun `a stack shown as empty acts as an empty hand`() {
        val player = player(1)
        player.refused(2)
        assertNull(player.items.inventory.getHotbarSlot())
        player.session.camera.interactions.use.start()
        assertTrue(player.session.packets().none { it is UseItemC2SP })
        player.place(3) // still sent, the server uses its own stack
        assertNull(player.session.world[BlockPosition(3, 64, 2)])
    }

    fun `infinite materials keep the count`() {
        val player = player(10)
        player.creative()
        player.refused(2)
        assertEquals(player.count, 10)
    }
}
