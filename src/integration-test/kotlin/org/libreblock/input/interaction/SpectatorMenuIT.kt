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

import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.input.interaction.InteractionManager.Keys
import org.libreblock.input.interaction.InteractionSpecUtil.bytes
import org.libreblock.input.interaction.InteractionSpecUtil.create
import org.libreblock.input.interaction.InteractionSpecUtil.encode
import org.libreblock.input.interaction.InteractionSpecUtil.item
import org.libreblock.input.interaction.spectator.SpectatorMenu
import org.libreblock.physics.ItemUsing
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.play.entity.EntitySpectateC2SP
import org.libreblock.protocol.packets.s2c.play.tab.TabListS2CP
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.test.testGamemode
import org.testng.Assert.*
import org.testng.annotations.Test
import java.util.*

/** ui/spectator-menu test vectors that run through the session: input test, tick order and the teleport packet. */
@Test(groups = ["interaction"])
class SpectatorMenuIT {
    private val bo = UUID.fromString("80000000-0000-0000-0000-000000000000")
    private val fa = UUID.fromString("7fffffff-ffff-ffff-ffff-ffffffffffff")

    private fun PlaySession.tab(uuid: UUID, name: String? = null, gamemode: Gamemodes? = null, listed: Boolean? = null) {
        val buffer = PlayOutByteBuffer(this)
        buffer.writeByte((if (name != null) 0x01 else 0) or (if (gamemode != null) 0x04 else 0) or (if (listed != null) 0x08 else 0))
        buffer.writeVarInt(1)
        buffer.writeUUID(uuid)
        if (name != null) {
            buffer.writeString(name)
            buffer.writeVarInt(0)
        }
        gamemode?.let { buffer.writeVarInt(it.ordinal) }
        listed?.let { buffer.writeBoolean(it) }
        TabListS2CP(PlayInByteBuffer(buffer.toArray(), this)).handle(this)
    }

    /** P of the test vectors: 8 survival players, Sp and the local player spectators. */
    private fun spectator(): LocalPlayerEntity {
        val player = create()
        val session = player.session
        session.world.entities.remove(0)
        session.world.entities.add(0, player.uuid, player)
        player.testGamemode(Gamemodes.SPECTATOR)
        for ((uuid, name) in listOf(
            "80000000-0000-0000-0000-000000000000" to "Bo", "ffffffff-ffff-ffff-ffff-ffffffffffff" to "Cy", "00000000-0000-0000-8000-000000000000" to "Di",
            "00000000-0000-0000-0000-000000000001" to "Ed", "00000000-0000-0000-0000-000000000005" to "Ava", "00000000-0000-0000-7fff-ffffffffffff" to "Hu",
            "00000000-0000-0001-0000-000000000000" to "Gu", "7fffffff-ffff-ffff-ffff-ffffffffffff" to "Fa",
        )) session.tab(UUID.fromString(uuid), name, Gamemodes.SURVIVAL, true)
        session.tab(UUID(0, 0), "Sp", Gamemodes.SPECTATOR, true)
        session.tab(player.uuid, player.additional.name, Gamemodes.SPECTATOR, true)
        session.sent()
        return player
    }

    private val LocalPlayerEntity.menu get() = session.camera.interactions.spectatorMenu.menu

    private fun LocalPlayerEntity.key(vararg slots: Int) {
        for (slot in slots) session.camera.interactions.pressHotbar(slot)
    }

    private fun LocalPlayerEntity.step(): List<EntitySpectateC2SP> {
        session.camera.interactions.tick()
        forceTick()
        return session.sent()
    }

    private fun PlaySession.sent(): List<EntitySpectateC2SP> {
        val network = connection as TestNetwork
        val packets = ArrayList<EntitySpectateC2SP>()
        while (true) packets += (network.take() ?: break) as? EntitySpectateC2SP ?: continue
        return packets
    }

    private fun LocalPlayerEntity.keys(vararg slots: Int) = slots.flatMap { key(it); step() }

    fun `teleport packets through the keys`() {
        val player = spectator()
        val session = player.session
        assertTrue(player.keys(0, 0, 0, 7, 7).isEmpty())
        assertEquals(Pair(1, 7), Pair(player.menu.page, player.menu.selected))
        assertTrue(player.keys(1).isEmpty())
        val fa = player.keys(1).single()
        assertEquals(fa.uuid, this.fa)
        assertEquals(session.encode(fa), bytes(0x40, 0x7F, *IntArray(15) { 0xFF }))

        player.press(Keys.SPECTATOR_HOTBAR)
        assertEquals(session.encode(player.step().single()), bytes(0x40, 0x7F, *IntArray(15) { 0xFF }))
        assertEquals(Pair(1, 1), Pair(player.menu.page, player.menu.selected))

        val bo = player.keys(0, 0, 0).single()
        assertEquals(bo.uuid, this.bo)
        assertEquals(session.encode(bo), bytes(0x40, 0x80, *IntArray(15) { 0x00 }))

        assertTrue(player.keys(8, 8).isEmpty())
        assertFalse(player.menu.open)
        assertEquals(player.menu.lastSelection, 0L)
    }

    private fun LocalPlayerEntity.press(key: Keys) = session.camera.interactions.press(key)

    fun `two hotbar keys in one tick open and select`() {
        val player = spectator()
        player.key(1, 0)
        player.step()
        assertTrue(player.menu.open)
        assertEquals(player.menu.selected, 1)
    }

    fun `a hotbar key then the spectator key in one tick activate`() {
        val player = spectator()
        player.keys(0)
        player.key(0)
        player.press(Keys.SPECTATOR_HOTBAR)
        player.step()
        assertEquals(player.menu.category!!.prompt, SpectatorMenu.TELEPORT_PROMPT)
        assertEquals(player.menu.selected, -1)
    }

    fun `own entry turned survival without a game event`() {
        val player = spectator()
        player.items.hotbar = 4
        player.keys(0)
        player.session.tab(player.uuid, gamemode = Gamemodes.SURVIVAL)
        player.keys(0)
        assertEquals(player.items.hotbar, 0)
        assertEquals(player.menu.selected, -1)
        assertFalse(player.session.camera.interactions.spectatorMenu.active)
        player.press(Keys.SPECTATOR_HOTBAR)
        player.step()
        assertEquals(player.menu.selected, -1)
        assertTrue(player.menu.open)
        assertEquals(player.gamemode, Gamemodes.SURVIVAL)
    }

    fun `game event to survival keeps the menu keys`() {
        val player = spectator()
        player.keys(0)
        player.localGamemode = Gamemodes.SURVIVAL
        player.items.hotbar = 4
        player.keys(0)
        assertEquals(player.menu.selected, 0)
        player.keys(0)
        assertEquals(player.menu.category!!.prompt, SpectatorMenu.TELEPORT_PROMPT)
        assertEquals(player.items.hotbar, 4)
        assertTrue(player.menu.open)
    }

    fun `own entry spectator while the local game mode is survival`() {
        val player = spectator()
        player.localGamemode = Gamemodes.SURVIVAL
        val flying = player.abilities.flyingSpeed
        player.keys(0)
        assertTrue(player.menu.open)
        assertTrue(player.session.camera.interactions.spectatorMenu.scroll(1))
        assertEquals(player.menu.selected, -1)
        assertEquals(player.abilities.flyingSpeed, flying)
    }

    fun `wheel without a menu is left to flight speed`() {
        val player = spectator()
        assertFalse(player.session.camera.interactions.spectatorMenu.scroll(1))
        assertFalse(player.menu.open)
    }

    fun `a re-added own entry is not looked up again until respawn`() {
        val player = spectator()
        val session = player.session
        session.tab(player.uuid, gamemode = Gamemodes.SURVIVAL)
        player.items.hotbar = 4
        player.keys(1)
        assertEquals(player.items.hotbar, 1)
        session.tabList.remove(player.uuid)
        session.tab(player.uuid, player.additional.name, Gamemodes.SPECTATOR, true)
        player.keys(0)
        assertFalse(player.menu.open)
        assertEquals(player.items.hotbar, 0)
        player.respawn(modifiers = false, entityData = false)
        session.player.keys(0)
        assertTrue(session.player.menu.open)
    }

    fun `display test reads the local game mode, not the own entry`() {
        val player = spectator()
        val handler = player.session.camera.interactions.spectatorMenu
        player.session.tab(player.uuid, gamemode = Gamemodes.SURVIVAL)
        assertTrue(handler.displayed)
        player.session.tab(player.uuid, gamemode = Gamemodes.SPECTATOR)
        player.localGamemode = Gamemodes.SURVIVAL
        assertFalse(handler.displayed)
        assertTrue(handler.active)
    }

    fun `a spectator key press waits while an item is used`() {
        val player = spectator()
        val interactions = player.session.camera.interactions
        interactions.useDown = true
        player.press(Keys.SPECTATOR_HOTBAR)
        repeat(3) {
            player.using = ItemUsing(Hands.MAIN, ItemStack(item(player.session, "bow")), 72000)
            player.step()
            assertFalse(player.menu.open)
        }
        player.using = null
        interactions.useDown = false
        player.step()
        assertTrue(player.menu.open)
    }

    fun `opening a screen clears a pending spectator key press`() {
        val player = spectator()
        val interactions = player.session.camera.interactions
        interactions.useDown = true
        player.press(Keys.SPECTATOR_HOTBAR)
        player.using = ItemUsing(Hands.MAIN, ItemStack(item(player.session, "bow")), 72000)
        player.step()
        interactions.screenOpened()
        player.using = null
        interactions.useDown = false
        repeat(2) { player.step() }
        assertFalse(player.menu.open)
    }

    fun `the spectator key outside spectator does nothing`() {
        val player = create()
        player.press(Keys.SPECTATOR_HOTBAR)
        player.step()
        assertFalse(player.menu.open)
    }
}
