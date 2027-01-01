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

package org.libreblock.client.crash

import de.bixilon.kutil.exception.ExceptionUtil.catchAll
import org.libreblock.client.quickplay.QuickPlay
import org.libreblock.config.profile.profiles.account.AccountProfileManager
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.singleplayer.SingleplayerProfileManager
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.util.crash.ReportNames
import java.util.concurrent.ConcurrentHashMap

/** The names the client knows when it crashes, for [ReportNames]. */
object CrashNames {
    /** A thread that hangs may hold what guards the players of a session. */
    private const val LIMIT_MS = 2_000L
    private val PLAYERS = setOf("--account", "--username")
    private val WORLDS = setOf("--quickPlaySingleplayer")
    private val SERVERS = setOf("--address", "--quickPlayMultiplayer")

    /** The dimensions of every world: these names tell nothing. */
    private val DIMENSIONS = setOf("overworld", "the_nether", "the_end")

    private class Found {
        val players: MutableSet<String> = ConcurrentHashMap.newKeySet()
        val worlds: MutableSet<String> = ConcurrentHashMap.newKeySet()
        val addresses: MutableSet<String> = ConcurrentHashMap.newKeySet()

        fun address(address: String) {
            addresses += address
            addresses += address.substringBeforeLast(':')
        }

        fun dimension(name: ResourceLocation) {
            if (name.namespace == Namespaces.MINECRAFT && name.path in DIMENSIONS) return
            worlds += name.toString()
            if (name.path !in DIMENSIONS) worlds += name.path
        }

        fun names() = ReportNames(players.toSet(), worlds.toSet(), addresses.toSet())
    }

    /** Never fails; what can not be had in time is left out. */
    fun collect() = collect(Restart.arguments.orEmpty())

    internal fun collect(arguments: List<String>): ReportNames {
        val found = Found()
        catchAll { arguments(arguments, found) }
        catchAll {
            Thread({
                catchAll { AccountProfileManager.selected.entries.values.mapTo(found.players) { it.username } }
                catchAll { for (world in SingleplayerProfileManager.INSTANCE.selected.worlds.toList()) found.worlds += listOf(world.name, world.directoryName) }
                catchAll { for (session in PlaySession.collectSessions()) session(session, found) }
            }, "Crash names").apply { isDaemon = true; start() }.join(LIMIT_MS)
        }
        return found.names()
    }

    private fun arguments(arguments: List<String>, found: Found) {
        for ((index, argument) in arguments.withIndex()) {
            val name = argument.substringBefore('=')
            val value = if ('=' in argument) argument.substringAfter('=') else arguments.getOrNull(index + 1) ?: continue
            if (value.startsWith("--")) continue
            when (name) {
                in PLAYERS -> found.players += value
                in WORLDS -> found.worlds += listOf(value, catchAll { QuickPlay.unescape(value) } ?: value)
                in SERVERS -> found.address(value)
            }
        }
    }

    private fun session(session: PlaySession, found: Found) {
        catchAll { found.players += session.account.username }
        catchAll { found.address(session.connection.identifier) }
        catchAll {
            val world = session.world
            found.dimension(world.name ?: world.dimension.effects.identifier)
        }
        catchAll { session.knownDimensions.forEach(found::dimension) }
        catchAll { SingleplayerSessions.manager(session)?.world?.let { found.worlds += listOf(it.name, it.directoryName) } }
        catchAll { session.tabList.exclusive { found.players += session.tabList.name.keys + session.tabList.seen.keys } }
        catchAll { session.world.entities.snapshot().filterIsInstance<PlayerEntity>().mapTo(found.players) { it.additional.name } }
    }
}
