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

package org.libreblock.client.quickplay

import org.libreblock.client.server.ServerConnector
import org.libreblock.client.server.ServerData
import org.libreblock.client.server.ServerList
import org.libreblock.client.server.ServerPinger
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.account.AccountsScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.connect.DisconnectedScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.multiplayer.MultiplayerScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.SelectWorldScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.WorldFlows
import org.libreblock.singleplayer.SingleplayerWorld
import org.libreblock.singleplayer.WorldStore
import org.libreblock.singleplayer.WorldSummary
import org.libreblock.singleplayer.server.LevelData
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicBoolean

/** Runs quick play once per process where the title screen would follow the first load (spec ui/world-options-remote statements 27 to 30). */
object QuickPlayJoin {
    private val ran = AtomicBoolean(false)

    /** Whether quick play ran instead of the title screen. */
    fun run(guiRenderer: GUIRenderer, variant: QuickPlay.Variant, servers: ServerList = ServerList(), worlds: WorldStore = WorldStore()): Boolean {
        if (variant == QuickPlay.Variant.Off || !ran.compareAndSet(false, true)) return false
        when (variant) {
            is QuickPlay.Variant.Multiplayer -> multiplayer(guiRenderer, variant.address, servers)
            is QuickPlay.Variant.Singleplayer -> singleplayer(guiRenderer, variant.world, worlds)
            else -> {
                Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Realms quick play is not supported" }
                return false
            }
        }
        return true
    }

    /** Statement 28: the entry with that address, or a new hidden one, joined as from the server list. */
    fun multiplayer(guiRenderer: GUIRenderer, address: String, servers: ServerList = ServerList()) {
        servers.load()
        val server = servers[address] ?: ServerData(ServerPinger.defaultName(), address, ServerData.Kinds.OTHER).also {
            servers.add(it, true)
            servers.save()
        }
        guiRenderer.gui.open(TitleScreen)
        MultiplayerScreen.open(guiRenderer)
        if (guiRenderer.environment.profiles.account.selected == null) return AccountsScreen.open(guiRenderer)
        ServerConnector.connect(guiRenderer, server, quickPlay = true, fromList = true)
    }

    /** Statement 29: a blank id picks the most recently played world; a missing folder shows the invalid identifier error. */
    fun singleplayer(guiRenderer: GUIRenderer, id: String, store: WorldStore = WorldStore()) {
        val worlds = try {
            store.load()
            store.adopt()
            store.summaries()
        } catch (error: Throwable) {
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Could not load the worlds: $error" }
            emptyList()
        }
        val recent = worlds.filter { summary ->
            val world = summary.world ?: return@filter false
            Files.isDirectory(store.directory(world))
        }.map { it.folder to it.lastPlayed }
        val folder = if (QuickPlay.blank(id)) QuickPlay.mostRecent(recent) else id
        val summary = folder?.takeUnless { QuickPlay.blank(it) }?.let { find(store, it, worlds) }
        if (summary != null) return WorldFlows(guiRenderer, store).open(summary)
        guiRenderer.gui.open(TitleScreen)
        DisconnectedScreen.open(guiRenderer, ScreenText.tr(guiRenderer.context, "quickplay.error.title"), ScreenText.tr(guiRenderer.context, "quickplay.error.invalid_identifier"), ScreenText.tr(guiRenderer.context, "gui.toWorld")) {
            guiRenderer.gui.open(TitleScreen)
            SelectWorldScreen.open(guiRenderer)
        }
    }

    private fun find(store: WorldStore, id: String, summaries: List<WorldSummary>): WorldSummary? {
        val existing = summaries.firstOrNull { it.folder == id }
        if (existing != null) {
            val world = existing.world
            if (world != null) return if (Files.isDirectory(store.directory(world))) existing else null
        }
        if (store.folder(id)?.let(Files::isDirectory) != true) return null
        val world = SingleplayerWorld(directory = id)
        world.name = LevelData.name(store.saveFolder(world)) ?: id
        return store.summary(world) ?: WorldSummary(world, id, store.directory(world), store.saveFolder(world))
    }
}
