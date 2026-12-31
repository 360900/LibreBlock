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

package org.libreblock.protocol.packets.s2c.play.tab

import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.chat.signature.MessageValidator
import org.libreblock.data.chat.signature.ProfileKeySet
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.scoreboard.team.Team
import org.libreblock.data.scoreboard.team.TeamFormatting
import org.libreblock.data.text.TextComponent
import org.libreblock.modding.event.events.TabListEntryChangeEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.repeat
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.text
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.varInt
import org.libreblock.protocol.packets.s2c.play.entity.spawn.EntityObjectSpawnS2CP
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.test.LogCapture
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.security.KeyPairGenerator
import java.util.*

/** The player list entries of other/gaps-7 Part 2. */
@Test(groups = ["protocol"])
class PlayerInfoEntriesTest {
    private val u = UUID(1, 1)
    private val v = UUID(2, 2)

    private fun session() = PlayPacketTestUtil.session()
    private fun str(value: String) = varInt(value.length) + " " + value.toByteArray().joinToString(" ") { "%02x".format(it) }
    private fun uuid(uuid: UUID) = "%016x%016x".format(uuid.mostSignificantBits, uuid.leastSignificantBits)

    private fun PlaySession.update(actions: Int, vararg entries: Pair<UUID, String>) {
        val body = "%02x ${varInt(entries.size)} ".format(actions) + entries.joinToString(" ") { uuid(it.first) + " " + it.second }
        PlayPacketTestUtil.read(this, body, ::TabListS2CP).handle(this)
    }

    private fun PlaySession.remove(vararg uuids: UUID) = PlayPacketTestUtil.read(this, "${varInt(uuids.size)} " + uuids.joinToString(" ") { uuid(it) }, ::TabListRemoveS2CP).handle(this)

    private fun add(name: String) = "${str(name)} 00"

    private fun PlaySession.spawn(uuid: UUID) {
        val types = registries.entityType
        val typeId = types.getId(types[PlayerEntity]!!)
        PlayPacketTestUtil.read(this, "07 ${uuid(uuid)} ${varInt(typeId)} ${repeat("00", 29)}", ::EntityObjectSpawnS2CP).handle(this)
    }

    private fun PlaySession.remote(uuid: UUID): RemotePlayerEntity {
        spawn(uuid)
        return world.entities[uuid] as RemotePlayerEntity
    }

    /** Measured on 1.16.5: each join sends it to every player. */
    fun `a game mode before the entry is no warning on servers that send it so`() {
        for ((protocol, warnings) in listOf(754 to 0, ProtocolDefinition.PROTOCOL_VERSION to 1)) {
            val session = session()
            (session.connection as TestNetwork).serverProtocol = protocol
            assertEquals(LogCapture.warnings("unknown player") { session.update(0x04, u to "01") }.size, warnings, "$protocol")
            assertNull(session.tabList.uuid[u])
        }
    }

    fun `any other update for an unknown player is a warning on every server`() {
        for (protocol in listOf(754, ProtocolDefinition.PROTOCOL_VERSION)) {
            val session = session()
            (session.connection as TestNetwork).serverProtocol = protocol
            for ((action, value) in listOf(0x10 to varInt(80), 0x08 to "01", 0x14 to "01 ${varInt(80)}")) {
                assertEquals(LogCapture.warnings("unknown player") { session.update(action, u to value) }.size, 1, "$protocol $action")
            }
        }
    }

    fun `a remote spawn without a profile is ignored`() {
        val session = session()
        session.spawn(u)
        assertNull(session.world.entities[u])
        assertNull(session.social.seen[u])
    }

    fun `add and listed make a listed default entry`() {
        val session = session()
        session.update(0x09, u to "${add("Al")} 01")
        val entry = session.tabList.uuid[u]!!
        assertEquals(entry.name, "Al")
        assertEquals(entry.gamemode, Gamemodes.SURVIVAL)
        assertEquals(entry.ping, 0)
        assertNull(entry.displayName)
        assertTrue(entry.hat)
        assertEquals(entry.listPriority, 0)
        assertTrue(entry.listed)
    }

    fun `new entries are not listed`() {
        val session = session()
        session.update(0x01, u to add("Al"))
        assertFalse(session.tabList.uuid[u]!!.listed)
    }

    fun `a second add keeps the profile and applies the other actions`() {
        val session = session()
        val joined = mutableListOf<UUID>()
        session.events.listen<TabListEntryChangeEvent> { event -> joined += event.entries.filter { it.value?.name != null }.keys }
        session.update(0x01, u to add("Al"))
        session.update(0x11, u to "${add("Bo")} ${varInt(80)}")
        val entry = session.tabList.uuid[u]!!
        assertEquals(entry.name, "Al")
        assertEquals(entry.ping, 80)
        assertEquals(joined, listOf(u))
    }

    fun `updates for unknown entries are skipped`() {
        val session = session()
        session.update(0x10, v to varInt(80))
        assertTrue(session.tabList.uuid.isEmpty())
    }

    fun `absent display name clears it`() {
        val session = session()
        session.update(0x21, u to "${add("Al")} 01 ${text("X")}")
        assertEquals(session.tabList.uuid[u]!!.displayName?.message, "X")
        session.update(0x20, u to "00")
        assertNull(session.tabList.uuid[u]!!.displayName)
    }

    fun `negative latency and any list order are kept`() {
        val session = session()
        session.update(0x51, u to "${add("Al")} ${varInt(-1)} ${varInt(-5)}")
        assertEquals(session.tabList.uuid[u]!!.ping, -1)
        assertEquals(session.tabList.uuid[u]!!.listPriority, -5)
    }

    fun `local player turning spectator stops vertically`() {
        val session = session()
        val local = session.player.uuid
        session.update(0x01, local to add("Me"))
        session.player.physics.velocity.y = -0.5
        session.update(0x04, local to varInt(3))
        assertEquals(session.player.physics.velocity.y, 0.0)
        assertEquals(session.tabList.uuid[local]!!.gamemode, Gamemodes.SPECTATOR)
        assertEquals(session.player.gamemode, Gamemodes.SPECTATOR)
        assertEquals(session.player.localGamemode, Gamemodes.SURVIVAL)

        session.player.physics.velocity.y = -0.5
        session.update(0x04, local to varInt(3))
        assertEquals(session.player.physics.velocity.y, -0.5)
    }

    fun `a looked up entry is kept after removal and not refreshed on re-add`() {
        val session = session()
        session.update(0x09, u to "${add("Al")} 01")
        session.update(0x04, u to varInt(1))
        val player = session.remote(u)
        assertEquals(player.gamemode, Gamemodes.CREATIVE)
        session.remove(u)
        assertNull(session.tabList.uuid[u])
        assertSame(session.world.entities[u], player)
        assertEquals(player.gamemode, Gamemodes.CREATIVE)
        session.update(0x85, u to "${add("Al")} 03 00")
        assertEquals(session.tabList.uuid[u]!!.gamemode, Gamemodes.SPECTATOR)
        assertEquals(player.gamemode, Gamemodes.CREATIVE)
        assertTrue(player.resolveAdditional()!!.hat)
    }

    fun `an entity that never looked its entry up finds none after removal`() {
        val session = session()
        session.update(0x05, u to "${add("Al")} 03")
        val player = session.remote(u)
        assertEquals(session.social.seen[u], "Al")
        session.remove(u)
        assertEquals(player.gamemode, Gamemodes.SURVIVAL)
        assertSame(session.world.entities[u], player)
        session.update(0x85, u to "${add("Al")} 01 00")
        assertEquals(player.gamemode, Gamemodes.CREATIVE)
        assertFalse(player.resolveAdditional()!!.hat)
    }

    fun `a player team follows the scoreboard name after the entry is removed`() {
        val session = session()
        session.update(0x09, u to "${add("Al")} 01")
        val player = session.remote(u)
        assertEquals(player.gamemode, Gamemodes.SURVIVAL)
        val red = Team("red", TeamFormatting(TextComponent("red"), prefix = TextComponent("["), suffix = TextComponent("]")))
        session.scoreboard.teams[red.name] = red
        session.scoreboard.join(red, "Al")
        assertSame(player.team, red)
        session.remove(u)
        assertSame(player.team, red)
        assertEquals(player.name?.message, "[Al]")
        session.scoreboard.leave(red, "Al")
        assertNull(player.team)
        assertEquals(player.name?.message, "Al")
        val blue = Team("blue")
        session.scoreboard.teams[blue.name] = blue
        session.scoreboard.join(blue, "Al")
        assertSame(player.team, blue)

        val fresh = session()
        fresh.update(0x09, u to "${add("Al")} 01")
        val other = fresh.remote(u)
        fresh.remove(u)
        val green = Team("green", TeamFormatting(TextComponent("green"), prefix = TextComponent("<"), suffix = TextComponent(">")))
        fresh.scoreboard.teams[green.name] = green
        fresh.scoreboard.join(green, "Al")
        fresh.update(0x01, u to add("Bo"))
        assertSame(other.team, green)
        assertEquals(other.name?.message, "<Al>")
    }

    fun `removing an unknown entry tells the social manager`() {
        val session = session()
        val left = mutableListOf<UUID>()
        session.events.listen<TabListEntryChangeEvent> { event -> left += event.entries.filter { it.value == null }.keys }
        session.remove(v)
        assertEquals(left, listOf(v))
        assertTrue(session.tabList.uuid.isEmpty())
    }

    private val key = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair().public.encoded

    /** A chat session with a key that is valid for an hour */
    private fun chat() = "01 ${uuid(v)} ${"%016x".format(System.currentTimeMillis() + 3_600_000L)} ${varInt(key.size)} ${key.joinToString("") { "%02x".format(it) }} 01 09"

    /** Whoever draws the list waits for its lock, and an observer can wait for whoever draws. */
    fun `signatures are checked and observers told without the lock of the list`() {
        val session = session()
        val list = session.tabList
        val calls = ArrayList<Pair<String, Boolean>>()
        session.secureChat.keys = object : ProfileKeySet {
            override val empty get() = false
            override fun verify(payload: ByteArray, signature: ByteArray) = true.also { calls += "signature" to Thread.holdsLock(list) }
        }
        session.update(0x01, u to add("Al"))
        val entry = list.uuid[u]!!
        fun state() = "${entry.gamemode} ${entry.listed} ${entry.ping} ${entry.chatSession != null}"
        entry::gamemode.observe(this) { calls += "gamemode ${state()}" to Thread.holdsLock(list) }
        entry::ping.observe(this) { calls += "ping ${state()}" to Thread.holdsLock(list) }

        session.update(0x1E, u to "${chat()} 01 01 ${varInt(80)}")
        val state = "${Gamemodes.CREATIVE} true 80 true"
        assertEquals(calls, listOf("signature" to false, "gamemode $state" to false, "ping $state" to false))

        calls.clear()
        session.update(0x14, u to "01 ${varInt(80)}")
        assertEquals(calls, emptyList<Pair<String, Boolean>>())
        // nobody to check it for
        session.update(0x02, v to chat())
        assertEquals(calls, emptyList<Pair<String, Boolean>>())
    }

    fun `additional keeps the first entry after removal and re-add`() {
        val session = session()
        session.update(0x01, u to add("Al"))
        val remote = session.remote(u)
        val remoteEntry = remote.additional
        session.remove(u)
        session.update(0x01, u to add("Bo"))
        assertSame(remote.additional, remoteEntry)

        val other = session()
        val local = other.player
        other.update(0x01, local.uuid to add("Me"))
        val localEntry = local.additional
        other.remove(local.uuid)
        other.update(0x01, local.uuid to add("Me2"))
        assertSame(local.additional, localEntry)
    }

    fun `player entity entry lookups take the list lock`() {
        val session = session()
        val list = session.tabList
        val calls = ArrayList<Pair<String, Boolean>>()
        list::uuid.forceSet(object : HashMap<UUID, PlayerAdditional>() {
            override fun get(key: UUID): PlayerAdditional? = super.get(key).also { calls += "get" to Thread.holdsLock(list) }
            override fun put(key: UUID, value: PlayerAdditional): PlayerAdditional? = super.put(key, value).also { calls += "put" to Thread.holdsLock(list) }
            override fun remove(key: UUID): PlayerAdditional? = super.remove(key).also { calls += "remove" to Thread.holdsLock(list) }
            override val entries: MutableSet<MutableMap.MutableEntry<UUID, PlayerAdditional>> get() = super.entries.also { calls += "entries" to Thread.holdsLock(list) }
        })
        list.exclusive { list.uuid[u] = PlayerAdditional("Al") }
        calls.clear()
        session.spawn(u)
        assertTrue(calls.isNotEmpty(), "building the entity looked the entry up")
        assertTrue(calls.all { it.second }, calls.toString())
        val player = session.world.entities[u] as RemotePlayerEntity
        player.forgetListEntry()
        calls.clear()
        assertEquals(player.gamemode, Gamemodes.SURVIVAL)
        assertTrue(calls.isNotEmpty(), "resolving looked the entry up")
        assertTrue(calls.all { it.second }, calls.toString())
    }

    /** An entry is complete before anybody can find it. */
    fun `an entry is complete before anybody can find it`() {
        val session = session()
        val list = session.tabList
        session.secureChat.keys = object : ProfileKeySet {
            override val empty get() = false
            override fun verify(payload: ByteArray, signature: ByteArray) = true
        }
        val found = ArrayList<List<Any?>>()
        list::uuid.forceSet(object : HashMap<UUID, PlayerAdditional>() {
            override fun put(key: UUID, value: PlayerAdditional): PlayerAdditional? {
                found += listOf(value.name, value.gamemode, value.listed, value.ping, value.listPriority, value.hat, value.displayName?.message, value.chatSession?.sessionId, value.validator is MessageValidator.KeyBased, Thread.holdsLock(list))
                return super.put(key, value)
            }
        })
        fun entry(name: String) = "${add(name)} ${chat()} 03 01 ${varInt(80)} 01 ${text("X")} ${varInt(7)} 00"
        session.update(0xFF, u to entry("Al"), v to entry("Bo"))
        assertEquals(found, listOf("Al", "Bo").map { listOf(it, Gamemodes.SPECTATOR, true, 80, 7, false, "X", v, true, true) })
    }
}
