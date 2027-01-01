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

package org.libreblock.singleplayer.runtime

import de.bixilon.kutil.file.PathUtil.div
import org.libreblock.config.profile.profiles.other.OtherProfileManager
import org.libreblock.data.language.OwnText
import org.libreblock.singleplayer.DiskSpaceFailure
import org.libreblock.singleplayer.process.ServerHandle
import org.libreblock.singleplayer.server.ClassArchive
import org.libreblock.singleplayer.server.FabricServer
import org.libreblock.singleplayer.server.ServerConfig
import org.libreblock.singleplayer.server.ServerMemory
import org.libreblock.terminal.RunConfiguration
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.nio.file.Path

interface SingleplayerRuntime {
    fun resolve(gameVersion: String): RuntimeManifest
    fun install(manifest: RuntimeManifest, progress: (OwnText) -> Unit = {}): InstalledRuntime
    fun server(directory: Path, config: ServerConfig, runtime: InstalledRuntime): ServerHandle
}

class FabricRuntime(
    private val root: Path = RunConfiguration.home / "singleplayer",
    private val http: RuntimeHttp = RuntimeHttp(),
    private val installer: RuntimeInstaller = RuntimeInstaller(root, http),
    private val resolver: RuntimeResolver = RuntimeResolver(http),
    private val updates: () -> Boolean = { OtherProfileManager.selected.updater.runtimes },
    private val clock: () -> Long = System::currentTimeMillis,
) : SingleplayerRuntime {

    override fun resolve(gameVersion: String): RuntimeManifest {
        val installed = RuntimeManifest.load(root, gameVersion)
        if (installed != null && (!updates() || clock() - installed.checked in 0 until DAY)) return recheck(installed)
        return try {
            resolver.resolve(gameVersion)
        } catch (error: Exception) {
            if (installed == null) throw error
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Singleplayer: runtime update check failed, keeping ${installed.serverVersion}: ${error.message}" }
            installed
        }
    }

    /** Looks again for the mods that had no release for the game version; offline the installed runtime stays. */
    private fun recheck(installed: RuntimeManifest): RuntimeManifest {
        if (installed.missing.isEmpty()) return installed
        return try {
            val (mods, missing) = resolver.mods(installed.gameVersion, installed.missing, installed.mods)
            if (missing == installed.missing) installed else installed.copy(mods = mods, missing = missing)
        } catch (error: Exception) {
            Log.log(LogMessageType.GENERAL, LogLevels.VERBOSE) { "Singleplayer: could not check ${installed.missing.joinToString()} again: ${error.message}" }
            installed
        }
    }

    override fun install(manifest: RuntimeManifest, progress: (OwnText) -> Unit): InstalledRuntime {
        val installed = RuntimeManifest.load(root, manifest.gameVersion)
        val runtime = try {
            installer.install(manifest, progress)
        } catch (error: Exception) {
            if (installed == null || installed == manifest || DiskSpaceFailure.causedBy(error)) throw error
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Singleplayer: runtime update failed, keeping ${installed.serverVersion}: ${error.message}" }
            installer.install(installed, progress)
        }
        if (runtime.manifest != installed) RuntimeManifest.save(runtime.manifest, root)
        for (project in runtime.manifest.missing) {
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Singleplayer: $project has no Fabric release for ${manifest.gameVersion}, starting without it" }
        }
        return runtime
    }

    override fun server(directory: Path, config: ServerConfig, runtime: InstalledRuntime): ServerHandle {
        val memory = ServerMemory.heap()
        return FabricServer(directory, config, runtime, memory, ClassArchive.of(runtime, FabricServer.options(runtime, memory)))
    }

    private companion object {
        const val DAY = 24L * 60 * 60 * 1000
    }
}
