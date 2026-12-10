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

package org.libreblock.assets

import org.libreblock.assets.minecraft.JarAssetsManager
import org.libreblock.assets.minecraft.MinecraftPackFormat.packFormat
import org.libreblock.assets.minecraft.index.IndexAssetsManager
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.properties.version.AssetsVersionProperties
import org.libreblock.assets.properties.version.AssetsVersionProperty
import org.libreblock.assets.resource.DefaultResourcePack
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.assets.sounds.DefaultSounds
import org.libreblock.config.profile.profiles.resources.ResourcesProfile
import org.libreblock.config.profile.profiles.resources.assets.packs.ResourcePack
import org.libreblock.config.profile.profiles.resources.assets.packs.ResourcePackType
import org.libreblock.protocol.versions.Version

internal fun orderedResourcePacks(packs: List<ResourcePack>, defaultPack: ResourcePack?, defaultSounds: AssetsManager?, defaults: AssetsManager? = null): List<AssetsManager> {
    return packs.reversed().map { it.type.creator(it) } + listOfNotNull(defaults, defaultPack?.let { it.type.creator(it) }, defaultSounds)
}

object AssetsLoader {

    private fun ResourcesProfile.createPackProperties(version: Version): AssetsManagerProperties {
        var packFormat = assets.packFormat
        if (packFormat < 0) {
            packFormat = version.packFormat
        }

        return AssetsManagerProperties(PackProperties(packFormat))
    }

    private fun SessionAssetsManager.addResourcePacks(profile: ResourcesProfile, defaults: AssetsManager) {
        val defaultPack = if (profile.assets.defaultResourcePack) {
            DefaultResourcePack.path()?.let { ResourcePack(ResourcePackType.ZIP, it.toString()) }
        } else {
            null
        }
        val defaultSounds = if (profile.assets.defaultSounds) DefaultSounds.pack() else null
        for (pack in orderedResourcePacks(profile.assets.resourcePacks, defaultPack, defaultSounds, defaults)) {
            this += pack
        }
    }

    fun create(profile: ResourcesProfile, version: Version, property: AssetsVersionProperty = AssetsVersionProperties[version] ?: throw IllegalAccessException("$version has no assets!"), progress: AssetsProgress? = null): SessionAssetsManager {
        val properties = profile.createPackProperties(version)

        val manager = SessionAssetsManager(properties)
        val vanilla = PriorityAssetsManager()

        manager += LegacyOverrideAssets(IntegratedAssets.OVERRIDE, vanilla)

        manager.addResourcePacks(profile, IntegratedAssets.DEFAULTS)

        if (!profile.assets.disableIndexAssets) {
            manager += IndexAssetsManager(profile, property.indexVersion, property.indexHash, profile.assets.indexAssetsTypes.toSet(), version.packFormat, progress)
        }
        if (!profile.assets.disableJarAssets) {
            manager += JarAssetsManager(property.jarAssetsHash, property.clientJarHash, profile, version, property.jarAssetsTarBytes ?: JarAssetsManager.DEFAULT_TAR_BYTES, progress).also { vanilla += it }
        }
        manager += IntegratedAssets.DEFAULT

        return manager
    }

    fun createIntegrated(profile: ResourcesProfile, version: Version): SessionAssetsManager {
        val manager = SessionAssetsManager(profile.createPackProperties(version))

        manager += IntegratedAssets.OVERRIDE
        manager += IntegratedAssets.DEFAULTS
        manager += IntegratedAssets.DEFAULT

        return manager
    }
}
