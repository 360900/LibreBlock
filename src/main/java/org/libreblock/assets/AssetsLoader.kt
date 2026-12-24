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
import org.libreblock.assets.pack.Pack
import org.libreblock.assets.pack.PackStackAssetsManager
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.properties.version.AssetsVersionProperties
import org.libreblock.assets.properties.version.AssetsVersionProperty
import org.libreblock.assets.resource.DefaultResourcePack
import org.libreblock.assets.resource.DownloadedAssetsManager
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.assets.sounds.DefaultSounds
import org.libreblock.client.resourcepack.PackService
import org.libreblock.config.profile.profiles.resources.ResourcesProfile
import org.libreblock.config.profile.profiles.resources.assets.packs.ResourcePack
import org.libreblock.config.profile.profiles.resources.assets.packs.ResourcePackType
import org.libreblock.protocol.versions.Version

internal fun orderedResourcePacks(packs: List<ResourcePack>, defaultPack: AssetsManager?, defaultSounds: AssetsManager?, defaults: AssetsManager? = null): List<AssetsManager> {
    return packs.reversed().map { it.type.creator(it) } + listOfNotNull(defaults, defaultPack, defaultSounds)
}

object AssetsLoader {

    private fun ResourcesProfile.createPackProperties(version: Version): AssetsManagerProperties {
        var packFormat = assets.packFormat
        if (packFormat < 0) {
            packFormat = version.packFormat
        }

        return AssetsManagerProperties(PackProperties(packFormat))
    }

    private fun PriorityAssetsManager.addResourcePacks(profile: ResourcesProfile, defaults: AssetsManager? = null) {
        val defaultPack = if (profile.assets.defaultResourcePack) {
            DownloadedAssetsManager { DefaultResourcePack.path()?.let { ResourcePack(ResourcePackType.ZIP, it.toString()) }?.let { it.type.creator(it) } }
        } else {
            null
        }
        val defaultSounds = if (profile.assets.defaultSounds) DownloadedAssetsManager(DefaultSounds::pack) else null
        for (pack in orderedResourcePacks(emptyList(), defaultPack, defaultSounds, defaults)) {
            this += pack
        }
    }

    fun create(profile: ResourcesProfile, version: Version, property: AssetsVersionProperty = AssetsVersionProperties[version] ?: throw IllegalAccessException("$version has no assets!"), progress: AssetsProgress? = null, packs: List<Pack> = PackService.selected(profile)): SessionAssetsManager {
        val properties = profile.createPackProperties(version)
        val manager = SessionAssetsManager(properties)
        val base = PriorityAssetsManager()
        val vanilla = PriorityAssetsManager()
        val legacy = LegacyOverrideAssets(IntegratedAssets.OVERRIDE, vanilla)
        base += legacy

        base.addResourcePacks(profile, IntegratedAssets.DEFAULTS)
        if (!profile.assets.disableIndexAssets) {
            base.addOptional(IndexAssetsManager(profile, property.indexVersion, property.indexHash, profile.assets.indexAssetsTypes.toSet(), version.packFormat, progress))
        }
        if (!profile.assets.disableJarAssets) {
            base.addOptional(JarAssetsManager(property.jarAssetsHash, property.clientJarHash, profile, version, property.jarAssetsTarBytes ?: JarAssetsManager.DEFAULT_TAR_BYTES, progress).also { vanilla += it })
        }
        base += IntegratedAssets.DEFAULT
        val plain = if (profile.assets.defaultResourcePack) PriorityAssetsManager(legacy, IntegratedAssets.DEFAULTS, vanilla, IntegratedAssets.DEFAULT) else null
        manager += PackStackAssetsManager(base, packs, plain).also { manager.packs = it; PackService.managers += it }

        return manager
    }

    fun createIntegrated(profile: ResourcesProfile, version: Version): SessionAssetsManager {
        val manager = SessionAssetsManager(profile.createPackProperties(version))
        manager.preReload = true

        manager += IntegratedAssets.OVERRIDE
        manager += IntegratedAssets.DEFAULTS
        manager.addResourcePacks(profile)
        manager += IntegratedAssets.DEFAULT

        return manager
    }
}
