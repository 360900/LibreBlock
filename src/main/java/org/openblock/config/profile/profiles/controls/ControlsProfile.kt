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

package org.openblock.config.profile.profiles.controls

import org.openblock.config.key.KeyBinding
import org.openblock.config.profile.ProfileLock
import org.openblock.config.profile.ProfileType
import org.openblock.config.profile.delegate.types.map.MapDelegate
import org.openblock.config.profile.profiles.Profile
import org.openblock.config.profile.profiles.controls.interaction.InteractionC
import org.openblock.config.profile.profiles.controls.mouse.MouseC
import org.openblock.config.profile.storage.ProfileStorage
import org.openblock.data.registries.identified.Namespaces.openblock
import org.openblock.data.registries.identified.ResourceLocation
import org.kordamp.ikonli.Ikon
import org.kordamp.ikonli.fontawesome5.FontAwesomeSolid

/**
 * Profile for controls
 */
class ControlsProfile(
    override var storage: ProfileStorage? = null,
) : Profile {
    override val lock = ProfileLock()

    var bindings: MutableMap<ResourceLocation, KeyBinding> by MapDelegate(this, mutableMapOf())
        private set

    val mouse = MouseC(this)
    val interaction = InteractionC(this)


    override fun toString(): String {
        return storage?.toString() ?: super.toString()
    }

    companion object : ProfileType<ControlsProfile> {
        override val identifier = openblock("controls")
        override val clazz = ControlsProfile::class.java
        override val icon: Ikon get() = FontAwesomeSolid.KEYBOARD

        override fun create(storage: ProfileStorage?) = ControlsProfile(storage)
    }
}
