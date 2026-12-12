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

import com.fasterxml.jackson.databind.node.JsonNodeFactory
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull

/** Spec protocol/server-management D and H: the frames the client writes and how it reads the server's. */
class ManagementMessagesTest {

    private fun error(text: String): ManagementMessage.Error = assertIs(ManagementMessages.decode(text).single())

    @Test
    fun `writes compact requests with the namespaced method and named params`() {
        assertEquals("""{"jsonrpc":"2.0","id":11,"method":"minecraft:serversettings/max_players/set","params":{"max":8}}""", ManagementMessages.request(11, "serversettings/max_players/set", mapOf("max" to 8)))
        assertEquals("""{"jsonrpc":"2.0","id":9,"method":"minecraft:players"}""", ManagementMessages.request(9, "players"))
        assertEquals("""{"jsonrpc":"2.0","id":null,"method":"minecraft:players"}""", ManagementMessages.request(null, "minecraft:players"))
        assertEquals("""{"jsonrpc":"2.0","id":15,"method":"rpc.discover"}""", ManagementMessages.request(15, "rpc.discover"))
    }

    @Test
    fun `reads the error answers of the message handling vectors`() {
        val parse = error("""{"jsonrpc":"2.0","id":null,"error":{"code":-32700,"message":"Parse error","data":"Unterminated object"}}""")
        assertNull(parse.id)
        assertEquals(ManagementException.PARSE_ERROR, parse.error.code)
        assertEquals("Parse error", parse.error.error)
        assertEquals("Unterminated object", parse.error.data)

        val invalid = error("""{"jsonrpc":"2.0","id":null,"error":{"code":-32600,"message":"Invalid Request"}}""")
        assertEquals(ManagementException.INVALID_REQUEST, invalid.error.code)
        assertNull(invalid.error.data)
        assertEquals(3, error("""{"jsonrpc":"2.0","id":3,"error":{"code":-32600,"message":"Invalid Request"}}""").id!!.asInt())
        assertEquals(ManagementException.METHOD_NOT_FOUND, error("""{"jsonrpc":"2.0","id":4,"error":{"code":-32601,"message":"Method not found","data":"nope"}}""").error.code)
        assertEquals(ManagementException.INVALID_REQUEST, error("""{"jsonrpc":"2.0","id":5,"error":{"code":-32600,"message":"Invalid Request","data":"Bad Method"}}""").error.code)
        assertEquals(ManagementException.INTERNAL_ERROR, error("""{"jsonrpc":"2.0","id":null,"error":{"code":-32603,"message":"Internal error","data":"null method"}}""").error.code)
        assertEquals(ManagementException.INVALID_PARAMS, error("""{"jsonrpc":"2.0","id":8,"error":{"code":-32602,"message":"Invalid params","data":"Expected no params, or an empty array"}}""").error.code)
        val internal = error("""{"jsonrpc":"2.0","id":20,"error":{"code":-32603,"message":"Internal error"}}""")
        assertEquals(20, internal.id!!.asInt())
        assertEquals("Internal error (-32603)", internal.error.message)
        assertEquals(ManagementException.INVALID_REQUEST, error("""{"jsonrpc":"2.0","id":14,"error":{"code":-32600,"message":"Invalid Request","data":"Server not started"}}""").error.code)
    }

    @Test
    fun `reads results with the echoed id`() {
        val string = assertIs<ManagementMessage.Result>(ManagementMessages.decode("""{"jsonrpc":"2.0","id":"a","result":[]}""").single())
        assertEquals("a", string.id!!.asText())
        assertEquals(JsonNodeFactory.instance.arrayNode(), string.result)
        assertNull(assertIs<ManagementMessage.Result>(ManagementMessages.decode("""{"jsonrpc":"2.0","id":null,"result":[]}""").single()).id)
        assertEquals(8, assertIs<ManagementMessage.Result>(ManagementMessages.decode("""{"jsonrpc":"2.0","id":11,"result":8}""").single()).result.asInt())
    }

    @Test
    fun `reads batch answers in element order`() {
        val batch = ManagementMessages.decode("""[{"jsonrpc":"2.0","id":1,"result":[]},{"jsonrpc":"2.0","id":2,"error":{"code":-32601,"message":"Method not found","data":"x"}}]""")
        assertEquals(1, assertIs<ManagementMessage.Result>(batch[0]).id!!.asInt())
        assertEquals(ManagementException.METHOD_NOT_FOUND, assertIs<ManagementMessage.Error>(batch[1]).error.code)
        assertEquals(emptyList(), ManagementMessages.decode("[]"))
    }

    @Test
    fun `reads notifications with their positional value`() {
        assertEquals(ManagementMessage.Notification("server/started", null), ManagementMessages.decode("""{"jsonrpc":"2.0","method":"minecraft:notification/server/started"}""").single())
        val joined = assertIs<ManagementMessage.Notification>(ManagementMessages.decode("""{"jsonrpc":"2.0","method":"minecraft:notification/players/joined","params":[{"id":"4566e69f-c907-48ee-8d71-d7ba5aa00d20","name":"Steve"}]}""").single())
        assertEquals("players/joined", joined.name)
        assertEquals(ManagedPlayer(java.util.UUID.fromString("4566e69f-c907-48ee-8d71-d7ba5aa00d20"), "Steve"), ServerManagement.decode(joined.params, ManagedPlayer::class.java))
        val removed = assertIs<ManagementMessage.Notification>(ManagementMessages.decode("""{"jsonrpc":"2.0","method":"minecraft:notification/ip_bans/removed","params":["1.2.3.4"]}""").single())
        assertEquals("1.2.3.4", removed.params!!.asText())
        val progress = assertIs<ManagementMessage.Notification>(ManagementMessages.decode("""{"jsonrpc":"2.0","method":"minecraft:notification/world/upgrade_progress","params":[0.25]}""").single())
        assertEquals(0.25, progress.params!!.asDouble())
        assertEquals(ManagementSchema.Notification.WORLD_UPGRADE_PROGRESS, ManagementSchema.Notification[progress.name])
    }

    @Test
    fun `rejects frames that are no answer or notification`() {
        assertFailsWith<ManagementProtocolException> { ManagementMessages.decode("""{"jsonrpc":"2.0","id":1,"method":"players"}""") }
        assertFailsWith<ManagementProtocolException> { ManagementMessages.decode("""{"id":3}""") }
        assertFailsWith<ManagementProtocolException> { ManagementMessages.decode("5") }
        assertFailsWith<ManagementProtocolException> { ManagementMessages.decode("""{"jsonrpc":"2.0","id":1,"method":"players"""") }
        assertFailsWith<ManagementProtocolException> { ManagementMessages.decode("") }
    }
}
