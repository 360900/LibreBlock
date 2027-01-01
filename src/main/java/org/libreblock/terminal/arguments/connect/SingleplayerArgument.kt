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

package org.libreblock.terminal.arguments.connect

import com.github.ajalt.clikt.parameters.groups.OptionGroup
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.validate
import org.libreblock.client.Client
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.data.accounts.Account
import org.libreblock.data.language.OwnText
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionPreload
import org.libreblock.protocol.versions.Version
import org.libreblock.protocol.versions.VersionLoader
import org.libreblock.protocol.versions.Versions
import org.libreblock.singleplayer.SingleplayerException
import org.libreblock.singleplayer.SingleplayerManager
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.singleplayer.WorldStore
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.UUID

class SingleplayerArgument : OptionGroup(), AutoConnectFactory {
    val world by option("--singleplayer", help = "Start the world with this id (UUID)").validate { if (parse(it) == null) fail("expected a world id (UUID), got \"$it\"") }

    val factory: AutoConnectFactory? get() = if (world == null) null else this

    override fun create(version: Version, account: Account): PlaySession {
        val raw = world ?: throw IllegalArgumentException("--singleplayer requires a world id")
        val id = parse(raw) ?: throw IllegalArgumentException("--singleplayer expects a world id (UUID), got '$raw'")

        val store = WorldStore()
        val world = store.get(id) ?: throw SingleplayerException(OwnText.plain("No singleplayer world with id $id"))
        Log.log(LogMessageType.AUTO_CONNECT, LogLevels.INFO) { "Starting singleplayer world \"${world.name}\" ($id)..." }

        val manager = SingleplayerManager(store)
        val profiles = SelectedProfiles()
        val vanilla = Versions[VersionLoader.VANILLA] ?: throw IllegalStateException("Version ${VersionLoader.VANILLA} is not loaded")
        val preload = Client.active?.preload?.take(profiles, vanilla) ?: SessionPreload(profiles, vanilla).start()
        val endpoint = try {
            manager.start(world, account, requireTerrainConsent = true)
        } catch (failure: Throwable) {
            preload.close()
            if (failure !is SingleplayerException) throw failure
            Log.log(LogMessageType.AUTO_CONNECT, LogLevels.FATAL) {
                buildString {
                    append(failure.message)
                    failure.hint?.let { append(". ").append(it.english) }
                    failure.report?.let { append(" Crash log: ").append(it.logFile) }
                }
            }
            throw failure
        }
        val play = try {
            PlaySession(
                connection = NetworkConnection(ServerAddress(endpoint.host, endpoint.port), native = true, local = true),
                account = account,
                version = preload.version,
                profiles = profiles,
                preload = preload,
            )
        } catch (failure: Throwable) {
            preload.close()
            manager.stop()
            throw failure
        }
        manager.attach(play)
        SingleplayerSessions.attach(play, manager)
        return play
    }

    private fun parse(id: String) = try {
        UUID.fromString(id)
    } catch (_: IllegalArgumentException) {
        null
    }
}
