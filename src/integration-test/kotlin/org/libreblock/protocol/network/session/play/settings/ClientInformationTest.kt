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

package org.libreblock.protocol.network.session.play.settings

import org.libreblock.data.entities.entities.player.SkinParts
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.c2s.common.SettingsC2SP
import org.libreblock.protocol.packets.s2c.play.block.chunk.ViewDistanceS2CP
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.annotations.Test

@Test(groups = ["network"], singleThreaded = true)
class ClientInformationTest {

    private fun PlaySession.take() = (connection as TestNetwork).take()

    private fun PlaySession.drain() {
        while (take() != null) Unit
    }

    private fun bytes(session: PlaySession, packet: SettingsC2SP) = PlayOutByteBuffer(session).apply { packet.write(this) }.toArray()

    private fun <T> withParts(session: PlaySession, parts: Set<SkinParts>, run: () -> T): T {
        val skin = session.profiles.session.skin.parts
        val previous = skin.toSet()
        skin.clear()
        skin += parts
        try {
            return run()
        } finally {
            skin.clear()
            skin += previous
        }
    }

    fun `skin part mask`() {
        val session = createSession()
        val manager = ClientSettingsManager(session)
        withParts(session, SkinParts.entries.toSet()) {
            assertEquals(manager.information().skinParts, 127)
            assertEquals(bytes(session, manager.information().packet())[1 + manager.information().locale.length + 3], 0x7F.toByte())
        }
        withParts(session, setOf(SkinParts.CAPE, SkinParts.HAT)) { assertEquals(manager.information().skinParts, 65) }
    }

    fun `first save in play always sends`() {
        val session = createSession()
        val manager = ClientSettingsManager(session)
        session.drain()
        manager.sendInitial()
        assertEquals(session.take()!!::class, SettingsC2SP::class)
        manager.reset()
        manager.sendClientSettings()
        assertEquals(session.take()!!::class, SettingsC2SP::class)
        manager.sendClientSettings()
        assertNull(session.take())
        manager.reset()
        manager.sendClientSettings()
        assertEquals(session.take()!!::class, SettingsC2SP::class)
    }

    fun `option changes are sent only when the options are saved`() {
        val session = createSession()
        val manager = ClientSettingsManager(session)
        val skin = session.profiles.session.skin
        val blocks = session.profiles.block
        val chat = session.profiles.gui.chat
        val previous = blocks.viewDistance
        manager.initSkins()
        session.drain()
        manager.reset()
        try {
            for (distance in 3..6) blocks.viewDistance = distance
            skin.jacket = !skin.jacket
            skin.hat = !skin.hat
            chat.chatColors = !chat.chatColors
            session.profiles.session.playerListing = !session.profiles.session.playerListing
            assertNull(session.take())
            manager.sendClientSettings()
            val packet = session.take() as SettingsC2SP
            assertEquals(packet.viewDistance, 6)
            assertEquals(packet.skinParts.toSet(), skin.parts)
            assertNull(session.take())
        } finally {
            blocks.viewDistance = previous
            skin.jacket = !skin.jacket
            skin.hat = !skin.hat
            chat.chatColors = !chat.chatColors
            session.profiles.session.playerListing = !session.profiles.session.playerListing
        }
    }

    fun `view distance stays the client option`() {
        val session = createSession()
        val manager = ClientSettingsManager(session)
        val profile = session.profiles.block
        val previous = profile.viewDistance
        profile.viewDistance = 12
        try {
            assertEquals(ViewDistanceS2CP(PlayInByteBuffer(OutByteBuffer().apply { writeVarInt(8) }.toArray(), session)).viewDistance, 8)
            assertEquals(manager.information().viewDistance, 12)
            assertEquals((manager.information().packet()).viewDistance, 12)
        } finally {
            profile.viewDistance = previous
        }
    }

    fun `text filtering is the account's flag, unset here`() {
        val session = createSession()
        val manager = ClientSettingsManager(session)
        assertFalse(session.account.textFiltering)
        assertFalse(manager.information().textFiltering)
        assertFalse(manager.information().packet().textFiltering)
    }

    /** A changed language is loaded by the connected session and sent when the options are saved; an ended one, whose assets are unloaded, leaves it alone instead of failing to load it. */
    fun `an ended session ignores a language change`() {
        val live = createSession()
        val ended = createSession()
        val connected = ClientSettingsManager(live)
        val closed = ClientSettingsManager(ended)
        ended.state = PlaySessionStates.DISCONNECTED
        live.drain()
        ended.drain()
        val general = live.profiles.eros.general
        val previous = general.language
        val language = ended.language
        general.language = if (previous == "de_de") "en_us" else "de_de"
        try {
            assertNull(live.take())
            connected.sendClientSettings()
            closed.sendClientSettings()
            assertEquals((live.take() as SettingsC2SP).locale, general.language)
            assertEquals(connected.information().locale, general.language)
            assertNull(ended.take())
            assertSame(ended.language, language)
            assertEquals(closed.information().locale, previous)
        } finally {
            general.language = previous
        }
    }

    fun `view distance range`() {
        assertEquals(ClientSettingsManager.maxViewDistance(999999999L), 16)
        assertEquals(ClientSettingsManager.maxViewDistance(1000000000L), 32)
    }
}
