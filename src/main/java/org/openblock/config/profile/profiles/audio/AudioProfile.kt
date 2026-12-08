/*
 * OpenBlock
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

package org.openblock.config.profile.profiles.audio

import org.openblock.config.profile.ProfileLock
import org.openblock.config.profile.ProfileType
import org.openblock.config.profile.delegate.primitive.BooleanDelegate
import org.openblock.config.profile.profiles.Profile
import org.openblock.config.profile.profiles.audio.gui.GuiC
import org.openblock.config.profile.profiles.audio.types.TypesC
import org.openblock.config.profile.profiles.audio.volume.VolumeC
import org.openblock.config.profile.storage.ProfileStorage
import org.openblock.data.registries.identified.Namespaces.openblock
import org.kordamp.ikonli.Ikon
import org.kordamp.ikonli.fontawesome5.FontAwesomeSolid

/**
 * Profile for audio
 */
class AudioProfile(
    override var storage: ProfileStorage? = null,
) : Profile {
    override val lock = ProfileLock()

    /**
     * Skips the loading od the AudioPlayer
     * Requires reloading of the whole audio subsystem to be applied
     */
    var skipLoading by BooleanDelegate(this, false)

    /**
     * Enabled or disables all audio playing
     * Does not skip loading of audio
     */
    var enabled by BooleanDelegate(this, false)

    val types = TypesC(this)
    val volume = VolumeC(this)

    val gui = GuiC(this)


    override fun toString(): String {
        return storage?.toString() ?: super.toString()
    }

    companion object : ProfileType<AudioProfile> {
        override val identifier = openblock("audio")
        override val clazz = AudioProfile::class.java
        override val icon: Ikon get() = FontAwesomeSolid.USER_CIRCLE

        override fun create(storage: ProfileStorage?) = AudioProfile(storage)
    }
}
