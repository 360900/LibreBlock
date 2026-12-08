/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.assets.properties.version

import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.assets.IntegratedAssets
import org.libreblock.assets.util.InputStreamUtil.readJson
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.protocol.versions.Version
import org.libreblock.protocol.versions.Versions
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

object AssetsVersionProperties {
    private val ASSETS_PROPERTIES_FILE = libreblock("mapping/assets_properties.json")
    private val PROPERTIES: MutableMap<Version, AssetsVersionProperty> = mutableMapOf()

    fun load(latch: AbstractLatch?) {
        if (PROPERTIES.isNotEmpty()) {
            throw IllegalStateException("Already loaded!")
        }
        Log.log(LogMessageType.OTHER, LogLevels.VERBOSE) { "Loading assets properties..." }
        val assetsProperties: Map<String, AssetsVersionProperty> = IntegratedAssets.DEFAULT[ASSETS_PROPERTIES_FILE].readJson()
        for ((versionName, property) in assetsProperties) {
            PROPERTIES[Versions[versionName] ?: continue] = property
        }
        Log.log(LogMessageType.OTHER, LogLevels.VERBOSE) { "Loaded assets properties!" }
    }

    operator fun get(version: Version): AssetsVersionProperty? {
        if (!version.flattened) {
            return PROPERTIES[Versions[PreFlattening.VERSION]]
        }
        return PROPERTIES[version]
    }
}
