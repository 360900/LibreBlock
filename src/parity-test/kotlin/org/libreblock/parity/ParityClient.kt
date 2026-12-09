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

package org.libreblock.parity

import de.bixilon.kutil.concurrent.worker.tree.TaskTreeBuilder
import de.bixilon.kutil.concurrent.worker.tree.TreeWorker
import de.bixilon.kutil.file.PathUtil.div
import java.nio.file.Files
import java.nio.file.Path
import org.libreblock.assets.IntegratedAssets
import org.libreblock.assets.minecraft.index.IndexAssetsType
import org.libreblock.config.profile.ProfileOptions
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.config.profile.profiles.resources.ResourcesProfile
import org.libreblock.data.accounts.types.offline.OfflineAccount
import org.libreblock.data.world.World
import org.libreblock.gui.eros.ErosOptions
import org.libreblock.gui.rendering.RenderingOptions
import org.libreblock.main.BootTasks
import org.libreblock.main.LibreBlockBoot
import org.libreblock.modding.loader.ModOptions
import org.libreblock.parity.ParityUtil.await
import org.libreblock.protocol.address.ServerAddress
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.PlaySessionStates.Companion.disconnected
import org.libreblock.protocol.versions.Version
import org.libreblock.protocol.versions.Versions
import org.libreblock.terminal.RunConfiguration
import org.libreblock.util.KUtil
import org.libreblock.util.collections.MemoryOptions
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogOptions

/** Headless LibreBlock session (no eros, no rendering) connected to [server] with an offline account. */
class ParityClient(server: VanillaServer, val version: Version = version(server.version.name), name: String = "Parity") : AutoCloseable {
    val session = PlaySession(
        connection = NetworkConnection(ServerAddress(server.host, server.port), false),
        account = OfflineAccount(name, null),
        version = version,
        profiles = SelectedProfiles(resources = ResourcesProfile().apply { assets.indexAssetsTypes -= IndexAssetsType.SOUNDS; verify = false }),
    )
    val world: World get() = session.world

    init {
        session.connect()
        await(JOIN, { "Client did not join (state=${session.state})" }) {
            check(!session.state.disconnected) { "Client disconnected (state=${session.state}, error=${session.error})" }
            session.state == PlaySessionStates.PLAYING
        }
    }

    override fun close() {
        session.terminate()
        await(5_000L, { "Client did not disconnect" }) { !session.connection.active }
    }

    companion object {
        private const val JOIN = 60_000L
        private var booted = false

        /** Boots the client like `--headless --connect` does, minus cli, lan and mods. */
        @Synchronized
        fun boot() {
            if (booted) return
            val home = Path.of(System.getProperty("libreblock.parity.home") ?: Files.createTempDirectory("libreblock-parity-").toString())
            LogOptions.async = false
            LogOptions.verbose = System.getenv("LIBREBLOCK_PARITY_VERBOSE") != null
            RunConfiguration.APPLICATION_NAME = "LibreBlock Parity Test"
            RunConfiguration.home = ParityUtil.CACHE / "client"
            ProfileOptions.path = home.resolve("config")
            ProfileOptions.hotReloading = false
            ErosOptions.disabled = true
            RenderingOptions.disabled = true
            ModOptions.disabled = true
            MemoryOptions.native = false
            Log.init()

            IntegratedAssets.DEFAULT.load()
            KUtil.init()

            val builder = TaskTreeBuilder()
            LibreBlockBoot.register(builder)
            builder -= BootTasks.LAN_SERVERS
            builder -= BootTasks.CLI
            TreeWorker(builder.build()).work(LibreBlockBoot.LATCH)
            LibreBlockBoot.LATCH.dec()
            LibreBlockBoot.LATCH.await()
            KUtil.initPlayClasses()
            booted = true
        }

        fun version(name: String): Version {
            boot()
            return Versions[name] ?: throw IllegalArgumentException("Client does not know version $name")
        }
    }
}
