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

package org.libreblock.gui.rendering.textures.atlas

import org.libreblock.assets.AssetsManager
import org.libreblock.assets.session.packRevision
import org.libreblock.config.profile.profiles.rendering.textures.TextureFiltering
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.particle.ParticleDefinitions
import org.libreblock.gui.rendering.particle.ParticleSprites

/** Atlases and particle lists made before the join that draws with them; they only [fit][fits] while packs and settings are the same. */
class EarlyAtlases internal constructor(private val settings: Settings, private val revision: Any, val registry: TextureAtlasRegistry, val particles: Map<ResourceLocation, ParticleSprites> = emptyMap()) {

    fun fits(settings: Settings, assets: AssetsManager) = this.settings == settings && current(assets)

    /** Whether the packs of [assets] were not reloaded since */
    fun current(assets: AssetsManager) = revision === assets.packRevision

    data class Settings(val mipmaps: Int, val filtering: TextureFiltering, val anisotropy: Int, val maxSide: Int) {
        fun build(assets: AssetsManager, memory: TextureMemory) = TextureAtlasRegistry.build(assets, mipmaps, filtering, anisotropy, maxSide, memory)
    }

    companion object {
        fun build(settings: Settings, assets: AssetsManager, memory: TextureMemory): EarlyAtlases {
            val revision = assets.packRevision // before the build: a reload meanwhile makes it stale
            val particles = ParticleDefinitions.read(assets) // first: a broken list fails at once
            return EarlyAtlases(settings, revision, settings.build(assets, memory), particles)
        }
    }
}
