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
import org.libreblock.singleplayer.management.ManagementSchema.Setting
import java.util.UUID
import kotlin.time.Duration
import kotlin.time.TimeSource

data class ManagedPlayer(val id: UUID? = null, val name: String? = null)

data class ManagedOperator(val player: ManagedPlayer, val permissionLevel: Int? = null, val bypassesPlayerLimit: Boolean? = null)

data class ServerVersion(val name: String, val protocol: Int)

data class ServerState(val started: Boolean, val players: List<ManagedPlayer> = emptyList(), val version: ServerVersion? = null)

data class TypedGameRule(val key: String, val value: Any, val type: String)

data class UntypedGameRule(val key: String, val value: Any)

data class ManagedMessage(val literal: String? = null, val translatable: String? = null, val translatableParams: List<String>? = null)

data class SystemMessage(val message: ManagedMessage, val overlay: Boolean, val receivingPlayers: List<ManagedPlayer>? = null)

data class KickPlayer(val player: ManagedPlayer, val message: ManagedMessage? = null)

data class UserBan(val player: ManagedPlayer, val reason: String? = null, val source: String? = null, val expires: String? = null)

data class IpBan(val ip: String, val reason: String? = null, val source: String? = null, val expires: String? = null)

data class IncomingIpBan(val player: ManagedPlayer? = null, val ip: String? = null, val reason: String? = null, val source: String? = null, val expires: String? = null)

/** Typed calls of every method of the 26.4 management API (spec protocol/server-management G). */
class ServerManagement(val client: ManagementClient) : AutoCloseable {
    private val mapper = ManagementMessages.MAPPER

    fun call(method: String, value: Any? = null, timeout: Duration = ManagementClient.TIMEOUT): JsonNode {
        return call(method, value, TimeSource.Monotonic.markNow() + timeout)
    }

    /** A call that ends at [deadline], waiting for the connection included. */
    fun call(method: String, value: Any?, deadline: TimeSource.Monotonic.ValueTimeMark): JsonNode {
        val param = ManagementSchema.method(method).param
        require((param == null) == (value == null)) { "Method $method takes ${param?.name ?: "no parameter"}" }
        return client.request(method, param?.let { mapOf(it.name to value) }, deadline)
    }

    private inline fun <reified T> typed(method: String, value: Any? = null, deadline: TimeSource.Monotonic.ValueTimeMark = TimeSource.Monotonic.markNow() + ManagementClient.TIMEOUT): T =
        mapper.treeToValue(call(method, value, deadline), T::class.java)

    private inline fun <reified T> list(method: String, value: Any? = null, deadline: TimeSource.Monotonic.ValueTimeMark = TimeSource.Monotonic.markNow() + ManagementClient.TIMEOUT): List<T> =
        call(method, value, deadline).map { mapper.treeToValue(it, T::class.java) }

    fun discover(): JsonNode = client.request(ManagementMessages.DISCOVER)

    fun players(deadline: TimeSource.Monotonic.ValueTimeMark = TimeSource.Monotonic.markNow() + ManagementClient.TIMEOUT): List<ManagedPlayer> = list("players", deadline = deadline)
    fun kick(players: List<KickPlayer>, deadline: TimeSource.Monotonic.ValueTimeMark = TimeSource.Monotonic.markNow() + ManagementClient.TIMEOUT): List<ManagedPlayer> = list("players/kick", players, deadline)

    fun allowlist(): List<ManagedPlayer> = list("allowlist")
    fun setAllowlist(players: List<ManagedPlayer>): List<ManagedPlayer> = list("allowlist/set", players)
    fun addAllowlist(players: List<ManagedPlayer>): List<ManagedPlayer> = list("allowlist/add", players)
    fun removeAllowlist(players: List<ManagedPlayer>): List<ManagedPlayer> = list("allowlist/remove", players)
    fun clearAllowlist(): List<ManagedPlayer> = list("allowlist/clear")

    fun operators(): List<ManagedOperator> = list("operators")
    fun setOperators(operators: List<ManagedOperator>): List<ManagedOperator> = list("operators/set", operators)
    fun addOperators(operators: List<ManagedOperator>, deadline: TimeSource.Monotonic.ValueTimeMark = TimeSource.Monotonic.markNow() + ManagementClient.TIMEOUT): List<ManagedOperator> =
        list("operators/add", operators, deadline)
    fun removeOperators(players: List<ManagedPlayer>, deadline: TimeSource.Monotonic.ValueTimeMark = TimeSource.Monotonic.markNow() + ManagementClient.TIMEOUT): List<ManagedOperator> =
        list("operators/remove", players, deadline)
    fun clearOperators(): List<ManagedOperator> = list("operators/clear")

    fun bans(): List<UserBan> = list("bans")
    fun setBans(bans: List<UserBan>): List<UserBan> = list("bans/set", bans)
    fun addBans(bans: List<UserBan>): List<UserBan> = list("bans/add", bans)
    fun removeBans(players: List<ManagedPlayer>): List<UserBan> = list("bans/remove", players)
    fun clearBans(): List<UserBan> = list("bans/clear")

    fun ipBans(): List<IpBan> = list("ip_bans")
    fun setIpBans(bans: List<IpBan>): List<IpBan> = list("ip_bans/set", bans)
    fun addIpBans(bans: List<IncomingIpBan>): List<IpBan> = list("ip_bans/add", bans)
    fun removeIpBans(ips: List<String>): List<IpBan> = list("ip_bans/remove", ips)
    fun clearIpBans(): List<IpBan> = list("ip_bans/clear")

    fun status(): ServerState = typed("server/status")
    fun save(flush: Boolean, deadline: TimeSource.Monotonic.ValueTimeMark = TimeSource.Monotonic.markNow() + ManagementClient.TIMEOUT): Boolean = call("server/save", flush, deadline).asBoolean()
    fun stop(timeout: Duration = ManagementClient.TIMEOUT): Boolean = call("server/stop", timeout = timeout).asBoolean()
    fun systemMessage(message: SystemMessage): Boolean = call("server/system_message", message).asBoolean()

    fun get(setting: Setting): JsonNode = call(setting.getter)
    fun set(setting: Setting, value: Any): JsonNode = call(setting.setter, value)

    fun gameRules(): List<TypedGameRule> = list("gamerules")
    fun updateGameRule(key: String, value: Any, deadline: TimeSource.Monotonic.ValueTimeMark = TimeSource.Monotonic.markNow() + ManagementClient.TIMEOUT): TypedGameRule =
        typed("gamerules/update", UntypedGameRule(key, value), deadline)

    override fun close() = client.close()

    companion object {
        const val GAME_VERSION = "26.4"
        const val PROTOCOL = 778
        const val DEFAULT_BAN_SOURCE = "Management server"

        fun <T> decode(node: JsonNode?, type: Class<T>): T = ManagementMessages.MAPPER.treeToValue(node, type)

        /** Permission levels are clamped to 0 to 4 on input (statement 41). */
        fun permissionLevel(level: Int) = level.coerceIn(0, 4)
    }
}
