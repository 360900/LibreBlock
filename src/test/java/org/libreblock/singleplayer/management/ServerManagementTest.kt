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


package org.libreblock.singleplayer.management

import com.fasterxml.jackson.databind.JsonNode
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.libreblock.singleplayer.management.ManagementSchema.Setting
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/** Spec protocol/server-management F to I: the method vectors from the client's side (request sent, result read). */
class ServerManagementTest {
    private val server = FakeManagementServer()
    private val results = ArrayDeque<String>()
    private val management by lazy { ServerManagement(ManagementClient.connect("127.0.0.1", server.port, FakeManagementServer.SECRET, 5.seconds)) }

    init {
        server.handler = { text ->
            val id = ManagementMessages.MAPPER.readTree(text)["id"]
            val result = results.removeFirst()
            listOf(if (result.startsWith("{\"code\"")) """{"jsonrpc":"2.0","id":$id,"error":$result}""" else """{"jsonrpc":"2.0","id":$id,"result":$result}""")
        }
    }

    @AfterEach
    fun teardown() {
        management.close()
        server.close()
    }

    private fun json(text: String): JsonNode = ManagementMessages.MAPPER.readTree(text)

    /** Answers the next request with [result] and returns the request's method and params. */
    private fun <T> call(result: String, block: ServerManagement.() -> T): Pair<T, JsonNode> {
        results += result
        var request = ""
        val value = try {
            management.block()
        } finally {
            request = server.next()
        }
        return value to json(request)
    }

    private fun assertRequest(method: String, params: String?, request: JsonNode) {
        assertEquals("2.0", request["jsonrpc"].asText())
        assertEquals("minecraft:$method", request["method"].asText())
        assertEquals(params?.let(::json), request["params"])
    }

    @Test
    fun `reads the server state`() {
        val (idle, request) = call("""{"started":true,"version":{"name":"26.4","protocol":778}}""") { status() }
        assertRequest("server/status", null, request)
        assertEquals(ServerState(true, emptyList(), ServerVersion("26.4", 778)), idle)

        val (busy, _) = call("""{"started":true,"players":[{"id":"$U","name":"Steve"}],"version":{"name":"26.4","protocol":778}}""") { status() }
        assertEquals(listOf(STEVE), busy.players)
        assertEquals(ServerVersion(ServerManagement.GAME_VERSION, ServerManagement.PROTOCOL), busy.version)
        assertFalse(call("""{"started":false,"version":{"name":"26.4","protocol":778}}""") { status() }.first.started)
    }

    @Test
    fun `kicks players and echoes the request's player`() {
        val (byName, request) = call("""[{"name":"steve"}]""") { kick(listOf(KickPlayer(ManagedPlayer(name = "steve")))) }
        assertRequest("players/kick", """{"kick":[{"player":{"name":"steve"}}]}""", request)
        assertEquals(listOf(ManagedPlayer(name = "steve")), byName)

        assertEquals(emptyList(), call("[]") { kick(listOf(KickPlayer(ManagedPlayer(name = "Alex")))) }.first)
        val (byId, idRequest) = call("""[{"id":"$U","name":"Nobody"}]""") { kick(listOf(KickPlayer(ManagedPlayer(UUID.fromString(U), "Nobody")))) }
        assertRequest("players/kick", """{"kick":[{"player":{"id":"$U","name":"Nobody"}}]}""", idRequest)
        assertEquals(listOf(ManagedPlayer(UUID.fromString(U), "Nobody")), byId)
    }

    @Test
    fun `sends system messages`() {
        val (overlay, request) = call("true") { systemMessage(SystemMessage(ManagedMessage(literal = "Hi"), true)) }
        assertRequest("server/system_message", """{"message":{"message":{"literal":"Hi"},"overlay":true}}""", request)
        assertTrue(overlay)

        val (_, translatable) = call("true") { systemMessage(SystemMessage(ManagedMessage("Hi", "a.b", listOf("x")), false)) }
        assertRequest("server/system_message", """{"message":{"message":{"literal":"Hi","translatable":"a.b","translatableParams":["x"]},"overlay":false}}""", translatable)

        assertFalse(call("false") { systemMessage(SystemMessage(ManagedMessage(), false)) }.first)
        val (nobody, empty) = call("false") { systemMessage(SystemMessage(ManagedMessage(literal = "Hi"), false, emptyList())) }
        assertRequest("server/system_message", """{"message":{"message":{"literal":"Hi"},"overlay":false,"receivingPlayers":[]}}""", empty)
        assertFalse(nobody)
        assertTrue(call("true") { systemMessage(SystemMessage(ManagedMessage(literal = "Hi"), false, listOf(ManagedPlayer(name = "Ghost")))) }.first)
        val invalid = assertFailsWith<ManagementException> { call("""{"code":-32602,"message":"Invalid params","data":"No key overlay"}""") { call("server/system_message", mapOf("message" to mapOf("literal" to "Hi"))) } }
        assertEquals(ManagementException.INVALID_PARAMS, invalid.code)
    }

    @Test
    fun `saves and stops`() {
        val (saving, save) = call("true") { save(true) }
        assertRequest("server/save", """{"flush":true}""", save)
        assertTrue(saving)
        val (stopping, stop) = call("true") { stop() }
        assertRequest("server/stop", null, stop)
        assertTrue(stopping)
    }

    @Test
    fun `reads and writes settings under their keys`() {
        val (max, request) = call("8") { set(Setting.MAX_PLAYERS, 8) }
        assertRequest("serversettings/max_players/set", """{"max":8}""", request)
        assertEquals(8, max.asInt())

        assertEquals("creative", call("\"creative\"") { get(Setting.GAME_MODE) }.first.asText())
        val (mode, modeRequest) = call("\"adventure\"") { set(Setting.GAME_MODE, "adventure") }
        assertRequest("serversettings/game_mode/set", """{"mode":"adventure"}""", modeRequest)
        assertEquals("adventure", mode.asText())
        val (hardcore, difficultyRequest) = call("\"hard\"") { set(Setting.DIFFICULTY, "peaceful") }
        assertRequest("serversettings/difficulty/set", """{"difficulty":"peaceful"}""", difficultyRequest)
        assertEquals("hard", hardcore.asText())
        assertEquals(ManagementException.INVALID_PARAMS, assertFailsWith<ManagementException> { call("""{"code":-32602,"message":"Invalid params","data":"Unknown difficulty"}""") { set(Setting.DIFFICULTY, "extreme") } }.code)
        assertEquals(listOf(10, 1000, 250), listOf(5 to "10", 5000 to "1000", 250 to "250").map { (value, answer) -> call(answer) { set(Setting.ENTITY_BROADCAST_RANGE, value) }.first.asInt() })
        val (_, range) = call("10") { set(Setting.ENTITY_BROADCAST_RANGE, 5) }
        assertRequest("serversettings/entity_broadcast_range/set", """{"percentage_points":5}""", range)
        assertEquals(listOf(4, 0), listOf(9 to "4", -1 to "0").map { (value, answer) -> call(answer) { set(Setting.OPERATOR_USER_PERMISSION_LEVEL, value) }.first.asInt() })
        val (_, idle) = call("5") { set(Setting.PLAYER_IDLE_TIMEOUT, 5) }
        assertRequest("serversettings/player_idle_timeout/set", """{"seconds":5}""", idle)
        assertEquals(100, call("100") { set(Setting.VIEW_DISTANCE, 100) }.first.asInt())
        assertEquals(4, ServerManagement.permissionLevel(7))
        assertEquals(0, ServerManagement.permissionLevel(-3))
    }

    @Test
    fun `sets the heartbeat interval and reads heartbeats`() {
        val answers = listOf(5 to "5", 10 to "10", 0 to "0", 5 to "0").map { (value, answer) ->
            val (seconds, request) = call(answer) { set(Setting.STATUS_HEARTBEAT_INTERVAL, value) }
            assertRequest("serversettings/status_heartbeat_interval/set", """{"seconds":$value}""", request)
            seconds.asInt()
        }
        assertEquals(listOf(5, 10, 0, 0), answers)
        val heartbeat = ManagementMessages.decode("""{"jsonrpc":"2.0","method":"minecraft:notification/server/status","params":[{"started":false,"version":{"name":"26.4","protocol":778}}]}""").single() as ManagementMessage.Notification
        assertEquals(ManagementSchema.Notification.SERVER_STATUS, ManagementSchema.Notification[heartbeat.name])
        assertEquals(ServerState(false, emptyList(), ServerVersion("26.4", 778)), ServerManagement.decode(heartbeat.params, ServerState::class.java))
    }

    @Test
    fun `edits operators`() {
        val steve = ManagedOperator(STEVE, 4, false)
        val (added, request) = call("""[{"player":{"id":"$U","name":"Steve"},"permissionLevel":4,"bypassesPlayerLimit":false}]""") { addOperators(listOf(ManagedOperator(ManagedPlayer(UUID.fromString(U)), 7))) }
        assertRequest("operators/add", """{"add":[{"player":{"id":"$U"},"permissionLevel":7}]}""", request)
        assertEquals(listOf(steve), added)
        val (_, keep) = call("""[{"player":{"id":"$U","name":"Steve"},"permissionLevel":4,"bypassesPlayerLimit":true}]""") { addOperators(listOf(ManagedOperator(ManagedPlayer(UUID.fromString(U))))) }
        assertRequest("operators/add", """{"add":[{"player":{"id":"$U"}}]}""", keep)
        val (set, setRequest) = call("""[{"player":{"id":"$U","name":"Steve"},"permissionLevel":2,"bypassesPlayerLimit":true}]""") { setOperators(listOf(ManagedOperator(ManagedPlayer(UUID.fromString(U)), 2, true))) }
        assertRequest("operators/set", """{"operators":[{"player":{"id":"$U"},"permissionLevel":2,"bypassesPlayerLimit":true}]}""", setRequest)
        assertEquals(listOf(ManagedOperator(STEVE, 2, true)), set)
        val (removed, removeRequest) = call("[]") { removeOperators(listOf(STEVE)) }
        assertRequest("operators/remove", """{"remove":[{"id":"$U","name":"Steve"}]}""", removeRequest)
        assertEquals(emptyList(), removed)
        assertRequest("operators/clear", null, call("[]") { clearOperators() }.second)
        assertRequest("operators", null, call("[]") { operators() }.second)
    }

    @Test
    fun `edits the allowlist`() {
        val (added, request) = call("""[{"id":"5e4a3a96-6ed4-3d3c-8a49-32df1f09c6b4","name":"steve"}]""") { addAllowlist(listOf(ManagedPlayer(name = "Steve"))) }
        assertRequest("allowlist/add", """{"add":[{"name":"Steve"}]}""", request)
        assertEquals("steve", added.single().name)
        assertEquals(emptyList(), call("[]") { addAllowlist(listOf(ManagedPlayer(UUID.fromString("00000000-0000-0000-0000-000000000001")))) }.first)
        assertRequest("allowlist/remove", """{"remove":[{"id":"$U"}]}""", call("[]") { removeAllowlist(listOf(ManagedPlayer(UUID.fromString(U)))) }.second)
        assertRequest("allowlist/set", """{"players":[]}""", call("[]") { setAllowlist(emptyList()) }.second)
        assertRequest("allowlist/clear", null, call("[]") { clearAllowlist() }.second)
        assertRequest("allowlist", null, call("[]") { allowlist() }.second)
    }

    @Test
    fun `edits bans and ip bans`() {
        val (bans, request) = call("""[{"player":{"id":"$U","name":"Steve"},"source":"Management server","expires":"2027-01-01T00:00:00.123Z"}]""") { addBans(listOf(UserBan(ManagedPlayer(UUID.fromString(U)), expires = "2027-01-01T00:00:00.123456Z"))) }
        assertRequest("bans/add", """{"add":[{"player":{"id":"$U"},"expires":"2027-01-01T00:00:00.123456Z"}]}""", request)
        assertEquals(listOf(UserBan(STEVE, null, ServerManagement.DEFAULT_BAN_SOURCE, "2027-01-01T00:00:00.123Z")), bans)
        assertEquals("2027-01-01T00:00:00Z", call("""[{"player":{"id":"$U","name":"Steve"},"source":"Management server","expires":"2027-01-01T00:00:00Z"}]""") { addBans(listOf(UserBan(STEVE, expires = "2027-01-01T00:00:00.000Z"))) }.first.single().expires)
        assertRequest("bans/remove", """{"remove":[{"name":"Steve"}]}""", call("[]") { removeBans(listOf(ManagedPlayer(name = "Steve"))) }.second)
        assertRequest("bans/set", """{"bans":[]}""", call("[]") { setBans(emptyList()) }.second)
        assertRequest("bans/clear", null, call("[]") { clearBans() }.second)
        assertRequest("bans", null, call("[]") { bans() }.second)

        val (ip, ipRequest) = call("""[{"ip":"10.0.0.5","reason":"r","source":"Management server"}]""") { addIpBans(listOf(IncomingIpBan(ManagedPlayer(name = "Steve"), "nonsense", "r"))) }
        assertRequest("ip_bans/add", """{"add":[{"player":{"name":"Steve"},"ip":"nonsense","reason":"r"}]}""", ipRequest)
        assertEquals(listOf(IpBan("10.0.0.5", "r", "Management server")), ip)
        assertEquals(emptyList(), call("[]") { addIpBans(listOf(IncomingIpBan(ManagedPlayer(name = "Steve")))) }.first)
        val (set, setRequest) = call("""[{"ip":"1.2.3.4","source":"Management server"}]""") { setIpBans(listOf(IpBan("1.2.3.4"), IpBan("x"))) }
        assertRequest("ip_bans/set", """{"banlist":[{"ip":"1.2.3.4"},{"ip":"x"}]}""", setRequest)
        assertNull(set.single().reason)
        assertRequest("ip_bans/remove", """{"ip":["1.2.3.4","5.6.7.8"]}""", call("[]") { removeIpBans(listOf("1.2.3.4", "5.6.7.8")) }.second)
        assertRequest("ip_bans/clear", null, call("[]") { clearIpBans() }.second)
        assertRequest("ip_bans", null, call("[]") { ipBans() }.second)
        assertRequest("players", null, call("[]") { players() }.second)
    }

    @Test
    fun `reads and updates game rules`() {
        val (rules, request) = call("""[{"type":"boolean","value":true,"key":"minecraft:pvp"},{"type":"integer","value":24,"key":"minecraft:max_entity_cramming"}]""") { gameRules() }
        assertRequest("gamerules", null, request)
        assertEquals(listOf(TypedGameRule("minecraft:pvp", true, "boolean"), TypedGameRule("minecraft:max_entity_cramming", 24, "integer")), rules)

        repeat(2) {
            val (rule, update) = call("""{"key":"minecraft:keep_inventory","type":"boolean","value":true}""") { updateGameRule("keep_inventory", true) }
            assertRequest("gamerules/update", """{"gamerule":{"key":"keep_inventory","value":true}}""", update)
            assertEquals(TypedGameRule("minecraft:keep_inventory", true, "boolean"), rule)
        }
        for (value in listOf<Any>(-1, 1)) {
            assertEquals(ManagementException.INVALID_PARAMS, assertFailsWith<ManagementException> { call("""{"code":-32602,"message":"Invalid params","data":"x"}""") { updateGameRule("minecraft:random_tick_speed", value) } }.code)
        }
        val internal = assertFailsWith<ManagementException> { call("""{"code":-32603,"message":"Internal error"}""") { updateGameRule("minecraft:max_minecart_speed", 20) } }
        assertEquals(ManagementException.INTERNAL_ERROR, internal.code)
        assertNull(internal.data)
    }

    @Test
    fun `requires the method's parameter`() {
        assertFailsWith<IllegalArgumentException> { management.call("players", 1) }
        assertFailsWith<IllegalArgumentException> { management.call("serversettings/max_players/set") }
        assertFailsWith<IllegalArgumentException> { management.call("nope") }
    }

    private companion object {
        const val U = "4566e69f-c907-48ee-8d71-d7ba5aa00d20"
        val STEVE = ManagedPlayer(UUID.fromString(U), "Steve")
    }
}
