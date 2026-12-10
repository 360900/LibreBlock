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

import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import org.libreblock.assets.AssetsLoader
import org.libreblock.assets.AssetsProgress
import org.libreblock.assets.properties.version.AssetsVersionProperties
import org.libreblock.assets.session.SessionAssetsManager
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

    fun loadVersion(profiles: SelectedProfiles, progress: AssetsProgress?): RenderEnvironment? {
        val version = AssetsVersionProperties.latest ?: return null
        var manager: SessionAssetsManager? = null
        try {
            manager = AssetsLoader.create(profiles.resources, version, progress = progress)
            manager.load()
            return environment(profiles, manager)
        } catch (error: Throwable) {
            manager?.let { ignoreAll { it.unload() } }
            Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Could not load assets for $version, using integrated assets: $error" }
            return null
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
