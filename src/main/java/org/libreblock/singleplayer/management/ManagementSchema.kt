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
import com.fasterxml.jackson.databind.node.JsonNodeFactory
import com.fasterxml.jackson.databind.node.ObjectNode

/** Methods, settings, notifications and schemas of the 26.4 management API and their discovery entries (spec protocol/server-management E, Data and identifiers). */
object ManagementSchema {
    const val OPEN_RPC = "1.3.2"
    const val API_VERSION = "3.1.0"
    private val json = JsonNodeFactory.instance

    sealed interface Type {
        fun node(): ObjectNode
    }

    data class Plain(val name: String) : Type {
        override fun node(): ObjectNode = json.objectNode().put("type", name)
    }

    data class Ref(val name: String) : Type {
        override fun node(): ObjectNode = json.objectNode().put("\$ref", "#/components/schemas/$name")
    }

    data class ArrayOf(val items: Type) : Type {
        override fun node(): ObjectNode = json.objectNode().put("type", "array").also { it.set<JsonNode>("items", items.node()) }
    }

    class Enum(vararg val values: String) : Type {
        override fun node(): ObjectNode = json.objectNode().put("type", "string").also { node -> node.putArray("enum").apply { values.forEach { add(it) } } }
    }

    object RuleValue : Type {
        override fun node(): ObjectNode = json.objectNode().also { it.putArray("type").add("boolean").add("integer") }
    }

    data class Named(val name: String, val type: Type)

    data class Method(val name: String, val param: Named?, val result: Named?) {
        val id get() = ManagementMessages.method(name)
    }

    val BOOLEAN = Plain("boolean")
    val INTEGER = Plain("integer")
    val NUMBER = Plain("number")
    val STRING = Plain("string")
    val PLAYER = Ref("player")
    private val PLAYERS = ArrayOf(PLAYER)
    private val RULE_VALUE = RuleValue

    val SCHEMAS: Map<String, ObjectNode> = linkedMapOf(
        "difficulty" to Enum("peaceful", "easy", "normal", "hard").node(),
        "game_type" to Enum("survival", "creative", "adventure", "spectator").node(),
        "player" to obj("id" to STRING, "name" to STRING),
        "version" to obj("name" to STRING, "protocol" to INTEGER),
        "server_state" to obj("started" to BOOLEAN, "players" to PLAYERS, "version" to Ref("version")),
        "typed_game_rule" to obj("key" to STRING, "value" to RULE_VALUE, "type" to Enum("integer", "boolean")),
        "untyped_game_rule" to obj("key" to STRING, "value" to RULE_VALUE),
        "message" to obj("literal" to STRING, "translatable" to STRING, "translatableParams" to ArrayOf(STRING)),
        "system_message" to obj("message" to Ref("message"), "overlay" to BOOLEAN, "receivingPlayers" to PLAYERS),
        "kick_player" to obj("player" to PLAYER, "message" to Ref("message")),
        "operator" to obj("player" to PLAYER, "bypassesPlayerLimit" to BOOLEAN, "permissionLevel" to INTEGER),
        "incoming_ip_ban" to obj("player" to PLAYER, "ip" to STRING, "reason" to STRING, "source" to STRING, "expires" to STRING),
        "ip_ban" to obj("ip" to STRING, "reason" to STRING, "source" to STRING, "expires" to STRING),
        "user_ban" to obj("player" to PLAYER, "reason" to STRING, "source" to STRING, "expires" to STRING),
    )

    /** The settings table, in discovery order. */
    enum class Setting(val id: String, val result: String, val param: String, val type: Type, val property: String?) {
        AUTOSAVE("autosave", "enabled", "enable", BOOLEAN, null),
        DIFFICULTY("difficulty", "difficulty", "difficulty", Ref("difficulty"), "difficulty"),
        ENFORCE_ALLOWLIST("enforce_allowlist", "enforced", "enforce", BOOLEAN, "enforce-whitelist"),
        USE_ALLOWLIST("use_allowlist", "used", "use", BOOLEAN, "white-list"),
        MAX_PLAYERS("max_players", "max", "max", INTEGER, "max-players"),
        PAUSE_WHEN_EMPTY_SECONDS("pause_when_empty_seconds", "seconds", "seconds", INTEGER, "pause-when-empty-seconds"),
        PLAYER_IDLE_TIMEOUT("player_idle_timeout", "seconds", "seconds", INTEGER, "player-idle-timeout"),
        ALLOW_FLIGHT("allow_flight", "allowed", "allow", BOOLEAN, "allow-flight"),
        MOTD("motd", "message", "message", STRING, "motd"),
        SPAWN_PROTECTION_RADIUS("spawn_protection_radius", "radius", "radius", INTEGER, "spawn-protection"),
        FORCE_GAME_MODE("force_game_mode", "forced", "force", BOOLEAN, "force-gamemode"),
        GAME_MODE("game_mode", "mode", "mode", Ref("game_type"), "gamemode"),
        VIEW_DISTANCE("view_distance", "distance", "distance", INTEGER, "view-distance"),
        SIMULATION_DISTANCE("simulation_distance", "distance", "distance", INTEGER, "simulation-distance"),
        ACCEPT_TRANSFERS("accept_transfers", "accepted", "accept", BOOLEAN, "accepts-transfers"),
        STATUS_HEARTBEAT_INTERVAL("status_heartbeat_interval", "seconds", "seconds", INTEGER, "status-heartbeat-interval"),
        OPERATOR_USER_PERMISSION_LEVEL("operator_user_permission_level", "level", "level", INTEGER, "op-permission-level"),
        HIDE_ONLINE_PLAYERS("hide_online_players", "hidden", "hide", BOOLEAN, "hide-online-players"),
        STATUS_REPLIES("status_replies", "enabled", "enable", BOOLEAN, "enable-status"),
        ENTITY_BROADCAST_RANGE("entity_broadcast_range", "percentage_points", "percentage_points", INTEGER, "entity-broadcast-range-percentage"),
        ;

        val getter get() = "serversettings/$id"
        val setter get() = "serversettings/$id/set"
    }

    /** The notification table, in discovery order; names follow `minecraft:notification/`. */
    enum class Notification(val id: String, val param: Named?) {
        SERVER_STARTED("server/started", null),
        SERVER_STOPPING("server/stopping", null),
        SERVER_SAVING("server/saving", null),
        SERVER_SAVED("server/saved", null),
        SERVER_ACTIVITY("server/activity", null),
        WORLD_UPGRADE_STARTED("world/upgrade_started", null),
        WORLD_UPGRADE_PROGRESS("world/upgrade_progress", Named("progress", NUMBER)),
        WORLD_UPGRADE_FINISHED("world/upgrade_finished", null),
        WORLD_UPGRADE_FAILED("world/upgrade_failed", Named("reason", STRING)),
        PLAYERS_JOINED("players/joined", Named("player", PLAYER)),
        PLAYERS_LEFT("players/left", Named("player", PLAYER)),
        OPERATORS_ADDED("operators/added", Named("player", Ref("operator"))),
        OPERATORS_REMOVED("operators/removed", Named("player", Ref("operator"))),
        ALLOWLIST_ADDED("allowlist/added", Named("player", PLAYER)),
        ALLOWLIST_REMOVED("allowlist/removed", Named("player", PLAYER)),
        IP_BANS_ADDED("ip_bans/added", Named("player", Ref("ip_ban"))),
        IP_BANS_REMOVED("ip_bans/removed", Named("player", STRING)),
        BANS_ADDED("bans/added", Named("player", Ref("user_ban"))),
        BANS_REMOVED("bans/removed", Named("player", PLAYER)),
        GAMERULES_UPDATED("gamerules/updated", Named("gamerule", Ref("typed_game_rule"))),
        SERVER_STATUS("server/status", Named("status", Ref("server_state"))),
        ;

        companion object {
            private val BY_ID = entries.associateBy { it.id }

            operator fun get(id: String) = BY_ID[id]
        }
    }

    val METHODS: List<Method> by lazy {
        buildList {
        list("allowlist", "allowlist", PLAYERS, "players", PLAYERS, "add" to PLAYERS, "remove" to PLAYERS)
        list("bans", "banlist", ArrayOf(Ref("user_ban")), "bans", ArrayOf(Ref("user_ban")), "add" to ArrayOf(Ref("user_ban")), "remove" to PLAYERS)
        list("ip_bans", "banlist", ArrayOf(Ref("ip_ban")), "banlist", ArrayOf(Ref("ip_ban")), "add" to ArrayOf(Ref("incoming_ip_ban")), "ip" to ArrayOf(STRING))
        add(Method("players", null, Named("players", PLAYERS)))
        add(Method("players/kick", Named("kick", ArrayOf(Ref("kick_player"))), Named("kicked", PLAYERS)))
        list("operators", "operators", ArrayOf(Ref("operator")), "operators", ArrayOf(Ref("operator")), "add" to ArrayOf(Ref("operator")), "remove" to PLAYERS)
        add(Method("server/status", null, Named("status", Ref("server_state"))))
        add(Method("server/save", Named("flush", BOOLEAN), Named("saving", BOOLEAN)))
        add(Method("server/stop", null, Named("stopping", BOOLEAN)))
        add(Method("server/system_message", Named("message", Ref("system_message")), Named("sent", BOOLEAN)))
        for (setting in Setting.entries) {
            add(Method(setting.getter, null, Named(setting.result, setting.type)))
            add(Method(setting.setter, Named(setting.param, setting.type), Named(setting.result, setting.type)))
        }
        add(Method("gamerules", null, Named("gamerules", ArrayOf(Ref("typed_game_rule")))))
        add(Method("gamerules/update", Named("gamerule", Ref("untyped_game_rule")), Named("gamerule", Ref("typed_game_rule"))))
        }
    }

    private val BY_NAME by lazy { METHODS.associateBy { it.name } }

    fun method(name: String): Method = BY_NAME[name.removePrefix("${ManagementMessages.NAMESPACE}:")] ?: throw IllegalArgumentException("Unknown management method $name")

    private fun MutableList<Method>.list(name: String, result: String, type: Type, setParam: String, setType: Type, add: Pair<String, Type>, remove: Pair<String, Type>) {
        val named = Named(result, type)
        add(Method(name, null, named))
        add(Method("$name/set", Named(setParam, setType), named))
        add(Method("$name/add", Named(add.first, add.second), named))
        add(Method("$name/remove", Named(remove.first, remove.second), named))
        add(Method("$name/clear", null, named))
    }

    /** A method entry of the discovery document without its description (statement 25). */
    fun entry(method: Method): ObjectNode = entry(method.id, method.param, method.result, true)

    fun entry(notification: Notification): ObjectNode = entry(ManagementMessages.NOTIFICATION + notification.id, notification.param, null, false)

    private fun entry(name: String, param: Named?, result: Named?, request: Boolean): ObjectNode {
        val node = json.objectNode().put("name", name)
        val params = node.putArray("params")
        if (param != null) params.addObject().put("name", param.name).also { it.set<JsonNode>("schema", param.type.node()) }.put("required", true)
        if (request && result != null) node.putObject("result").put("name", result.name).set<JsonNode>("schema", result.type.node())
        return node
    }

    /** Differences between a server's discovery document and this table, ignoring descriptions; empty when they agree. */
    fun compare(discovery: JsonNode): List<String> {
        val differences = mutableListOf<String>()
        if (discovery["openrpc"]?.asText() != OPEN_RPC) differences += "openrpc ${discovery["openrpc"]}"
        if (discovery["info"]?.get("version")?.asText() != API_VERSION) differences += "version ${discovery["info"]?.get("version")}"
        val entries = discovery["methods"]?.associateBy { it["name"]?.asText() } ?: emptyMap()
        val expected = METHODS.map(::entry) + Notification.entries.map(::entry)
        for (entry in expected) {
            val actual = entries[entry["name"].asText()]?.deepCopy<ObjectNode>()?.apply { remove("description") }
            if (actual != entry) differences += "method ${entry["name"].asText()}"
        }
        val schemas = discovery["components"]?.get("schemas")
        for ((name, schema) in SCHEMAS) if (schemas?.get(name) != schema) differences += "schema $name"
        return differences
    }

    private fun obj(vararg properties: Pair<String, Type>): ObjectNode = json.objectNode().put("type", "object").also { node ->
        val target = node.putObject("properties")
        for ((key, type) in properties) target.set<JsonNode>(key, type.node())
    }
}
