/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.config.profile.profiles.particle

import org.libreblock.config.profile.ProfileLock
import org.libreblock.config.profile.ProfileType
import org.libreblock.config.profile.delegate.primitive.BooleanDelegate
import org.libreblock.config.profile.delegate.primitive.IntDelegate
import org.libreblock.config.profile.delegate.types.EnumDelegate
import org.libreblock.config.profile.profiles.Profile
import org.libreblock.config.profile.profiles.particle.types.TypesC
import org.libreblock.config.profile.storage.ProfileStorage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.particle.ParticleRenderer
import org.libreblock.protocol.packets.c2s.common.SettingsC2SP.ParticleStatuses
import org.kordamp.ikonli.Ikon
import org.kordamp.ikonli.fontawesome5.FontAwesomeSolid

/**
 * Profile for particle
 */
class ParticleProfile(
    override var storage: ProfileStorage? = null,
) : Profile {
    override val lock = ProfileLock()

    /**
     * Skips the loading of the particle render. Requires to reload the renderer!
     */
    var skipLoading by BooleanDelegate(this, false)

    /**
     * Enabled or disables particle renderer
     * Does not skip loading of particles
     */
    var enabled by BooleanDelegate(this, true)

    /**
     * View distance for particles
     * This is limited by the block simulation distance
     *
     * @see org.libreblock.config.profile.profiles.block.BlockProfile.viewDistance
     */
    var viewDistance by IntDelegate(this, 10, arrayOf(0..128))

    /**
     * Limits the number of particles.
     * Particles that exceed that count will be ignored
     * Must not be negative or exceed $RenderConstants.MAXIMUM_PARTICLE_AMOUNT
     * @see ParticleRenderer.MAXIMUM_AMOUNT
     */
    var maxAmount by IntDelegate(this, ParticleRenderer.MAXIMUM_AMOUNT, arrayOf(0..ParticleRenderer.MAXIMUM_AMOUNT))

    /** The particle visibility setting; limits ordinary spawned particles. */
    var status by EnumDelegate(this, ParticleStatuses.ALL, ParticleStatuses)
    val types = TypesC(this)


    override fun toString(): String {
        return storage?.toString() ?: super.toString()
    }

    companion object : ProfileType<ParticleProfile> {
        override val identifier = libreblock("particle")
        override val clazz = ParticleProfile::class.java
        override val icon: Ikon get() = FontAwesomeSolid.BIRTHDAY_CAKE

        override fun create(storage: ProfileStorage?) = ParticleProfile(storage)
    }
}
