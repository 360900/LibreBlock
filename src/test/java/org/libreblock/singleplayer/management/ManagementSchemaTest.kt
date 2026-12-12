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
import com.fasterxml.jackson.databind.node.ArrayNode
import com.fasterxml.jackson.databind.node.ObjectNode
import com.fasterxml.jackson.databind.node.JsonNodeFactory
import org.junit.jupiter.api.Test
import org.libreblock.singleplayer.management.ManagementSchema.Notification
import org.libreblock.singleplayer.management.ManagementSchema.Setting
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Spec protocol/server-management E and the tables of Data and identifiers. */
class ManagementSchemaTest {
    private fun json(text: String): JsonNode = ManagementMessages.MAPPER.readTree(text)

    private fun entry(name: String) = ManagementSchema.entry(ManagementSchema.method(name))

    private fun document(): JsonNode {
        val node = JsonNodeFactory.instance.objectNode().put("openrpc", "1.3.2")
        node.putObject("info").put("title", "LibreBlock server").put("version", "3.1.0")
        val methods = node.putArray("methods")
        for (method in ManagementSchema.METHODS) methods.add(ManagementSchema.entry(method).put("description", "A method"))
        for (notification in Notification.entries) methods.add(ManagementSchema.entry(notification).put("description", "A notification"))
        val schemas = node.putObject("components").putObject("schemas")
        for ((name, schema) in ManagementSchema.SCHEMAS) schemas.set<JsonNode>(name, schema)
        return node
    }

    @Test
    fun `lists 68 methods, 21 notifications and 14 schemas`() {
        assertEquals(68, ManagementSchema.METHODS.size)
        assertEquals(21, Notification.entries.size)
        assertEquals(89, document()["methods"].size())
        assertEquals(14, ManagementSchema.SCHEMAS.size)
        assertEquals(40, ManagementSchema.METHODS.count { it.name.startsWith("serversettings/") })
        assertEquals("minecraft:allowlist", ManagementSchema.METHODS.first().id)
        assertEquals("minecraft:gamerules/update", ManagementSchema.METHODS.last().id)
        assertEquals(emptyList(), ManagementSchema.compare(document()))
    }

    @Test
    fun `writes the discovery entries of the test vectors`() {
        assertEquals(json("""{"name":"minecraft:allowlist","params":[],"result":{"name":"allowlist","schema":{"type":"array","items":{"${'$'}ref":"#/components/schemas/player"}}}}"""), entry("allowlist"))
        assertEquals(
            json("""{"name":"minecraft:allowlist/set","params":[{"name":"players","schema":{"type":"array","items":{"${'$'}ref":"#/components/schemas/player"}},"required":true}],"result":{"name":"allowlist","schema":{"type":"array","items":{"${'$'}ref":"#/components/schemas/player"}}}}"""),
            entry("allowlist/set"),
        )
        assertEquals(json("""[{"name":"ip","schema":{"type":"array","items":{"type":"string"}},"required":true}]"""), entry("minecraft:ip_bans/remove")["params"])
        assertEquals(json("""[{"name":"flush","schema":{"type":"boolean"},"required":true}]"""), entry("server/save")["params"])
        assertEquals(json("""{"name":"saving","schema":{"type":"boolean"}}"""), entry("server/save")["result"])
        assertEquals(json("""{"name":"minecraft:notification/server/started","params":[]}"""), (document()["methods"][68] as ObjectNode).apply { remove("description") })
        val progress = ManagementSchema.entry(Notification.WORLD_UPGRADE_PROGRESS)
        assertEquals(json("""[{"name":"progress","schema":{"type":"number"},"required":true}]"""), progress["params"])
        assertTrue(!progress.has("result"))
        assertEquals<JsonNode?>(json("""{"type":"string","enum":["peaceful","easy","normal","hard"]}"""), ManagementSchema.SCHEMAS["difficulty"])
        assertEquals<JsonNode?>(
            json("""{"type":"object","properties":{"key":{"type":"string"},"value":{"type":["boolean","integer"]},"type":{"type":"string","enum":["integer","boolean"]}}}"""),
            ManagementSchema.SCHEMAS["typed_game_rule"],
        )
    }

    @Test
    fun `names the setting getters and setters with their keys`() {
        assertEquals(20, Setting.entries.size)
        assertEquals("serversettings/max_players/set", Setting.MAX_PLAYERS.setter)
        assertEquals(json("""[{"name":"max","schema":{"type":"integer"},"required":true}]"""), entry(Setting.MAX_PLAYERS.setter)["params"])
        assertEquals(json("""{"name":"difficulty","schema":{"${'$'}ref":"#/components/schemas/difficulty"}}"""), entry(Setting.DIFFICULTY.getter)["result"])
        assertEquals(json("""{"name":"percentage_points","schema":{"type":"integer"}}"""), entry(Setting.ENTITY_BROADCAST_RANGE.setter)["result"])
        assertEquals("op-permission-level", Setting.OPERATOR_USER_PERMISSION_LEVEL.property)
        assertEquals(null, Setting.AUTOSAVE.property)
    }

    @Test
    fun `reports a discovery document that differs`() {
        val document = document()
        (document["info"] as ObjectNode).put("version", "4.0.0")
        (document["methods"] as ArrayNode).remove(0)
        (document["components"]["schemas"] as ObjectNode).remove("player")

        assertEquals(listOf("version \"4.0.0\"", "method minecraft:allowlist", "schema player"), ManagementSchema.compare(document))
    }
}
