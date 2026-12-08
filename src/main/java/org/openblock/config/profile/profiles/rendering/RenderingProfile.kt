/*
 * OpenBlock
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

package org.openblock.config.profile.profiles.rendering

import org.openblock.config.profile.ProfileLock
import org.openblock.config.profile.ProfileType
import org.openblock.config.profile.profiles.Profile
import org.openblock.config.profile.profiles.rendering.advanced.AdvancedC
import org.openblock.config.profile.profiles.rendering.animations.AnimationsC
import org.openblock.config.profile.profiles.rendering.biome.BiomeC
import org.openblock.config.profile.profiles.rendering.camera.CameraC
import org.openblock.config.profile.profiles.rendering.chunkborder.ChunkBorderC
import org.openblock.config.profile.profiles.rendering.experimental.ExperimentalC
import org.openblock.config.profile.profiles.rendering.fog.FogC
import org.openblock.config.profile.profiles.rendering.light.LightC
import org.openblock.config.profile.profiles.rendering.movement.MovementC
import org.openblock.config.profile.profiles.rendering.overlay.OverlayC
import org.openblock.config.profile.profiles.rendering.performance.PerformanceC
import org.openblock.config.profile.profiles.rendering.quality.QualityC
import org.openblock.config.profile.profiles.rendering.sky.SkyC
import org.openblock.config.profile.profiles.rendering.textures.TexturesC
import org.openblock.config.profile.storage.ProfileStorage
import org.openblock.data.registries.identified.Namespaces.openblock
import org.kordamp.ikonli.Ikon
import org.kordamp.ikonli.fontawesome5.FontAwesomeSolid

/**
 * Profile for general rendering
 */
class RenderingProfile(
    override var storage: ProfileStorage? = null,
) : Profile {
    override val lock = ProfileLock()

    val advanced = AdvancedC(this)
    val animations = AnimationsC(this)
    val camera = CameraC(this)
    val chunkBorder = ChunkBorderC(this)
    val experimental = ExperimentalC(this)
    val fog = FogC(this)
    val light = LightC(this)
    val movement = MovementC(this)
    val performance = PerformanceC(this)
    val overlay = OverlayC(this)
    val sky = SkyC(this)
    val textures = TexturesC(this)
    val quality = QualityC(this)
    val biome = BiomeC(this)


    override fun toString(): String {
        return storage?.toString() ?: super.toString()
    }

    companion object : ProfileType<RenderingProfile> {
        override val identifier = openblock("rendering")
        override val clazz = RenderingProfile::class.java
        override val icon: Ikon get() = FontAwesomeSolid.VECTOR_SQUARE

        override fun create(storage: ProfileStorage?) = RenderingProfile(storage)
    }
}
