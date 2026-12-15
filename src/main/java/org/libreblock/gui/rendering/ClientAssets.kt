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

package org.libreblock.gui.rendering

import org.libreblock.assets.AssetsLoader
import org.libreblock.assets.AssetsProgress
import org.libreblock.assets.properties.version.AssetsVersionProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.client.resourcepack.PackService
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.protocol.versions.Versions
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

object ClientAssets {

    fun create(profiles: SelectedProfiles): RenderEnvironment {
        return loadVersion(profiles, null) ?: createIntegrated(profiles)
    }

    fun createIntegrated(profiles: SelectedProfiles): RenderEnvironment {
        val version = AssetsVersionProperties.latest ?: Versions.AUTOMATIC
        return environment(profiles, AssetsLoader.createIntegrated(profiles.resources, version).also { it.load() })
    }

    fun loadVersion(profiles: SelectedProfiles, progress: AssetsProgress?) = loadVersion(profiles, progress, PackService.Startup(profiles.resources))

    internal fun loadVersion(profiles: SelectedProfiles, progress: AssetsProgress?, startup: PackService.Startup): RenderEnvironment? {
        val version = AssetsVersionProperties.latest ?: return null
        var manager: SessionAssetsManager? = null
        try {
            val packs = startup.prepare() ?: return null
            manager = AssetsLoader.create(profiles.resources, version, progress = progress, packs = packs)
            val stack = checkNotNull(manager.packs)
            if (!stack.loadStartup()) {
                val required = startup.recover()
                if (required == null) {
                    discard(manager, "Could not discard failed startup assets for $version")
                    return null
                }
                stack.reload(required)
            }
            return environment(profiles, manager)
        } catch (error: Throwable) {
            startup.markRecoveryFailed()
            manager?.let { discard(it, "Could not discard failed startup assets for $version") }
            Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Could not load assets for $version, using integrated assets: $error" }
            for (suppressed in error.suppressed) {
                Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Could not close startup assets for $version: $suppressed" }
            }
            return null
        }
    }

    private fun discard(manager: SessionAssetsManager, message: String) {
        try {
            manager.unload()
        } catch (error: Throwable) {
            Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "$message: $error" }
            for (suppressed in error.suppressed) {
                Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "$message: $suppressed" }
            }
        }
    }

    private fun environment(profiles: SelectedProfiles, assets: SessionAssetsManager): RenderEnvironment {
        return RenderEnvironment(
            profiles = profiles,
            assets = assets,
            account = profiles.account.selected,
        )
    }
}
