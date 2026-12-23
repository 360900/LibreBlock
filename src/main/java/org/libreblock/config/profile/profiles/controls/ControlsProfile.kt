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

package org.libreblock.config.profile.profiles.controls

import org.libreblock.config.key.KeyBinding
import org.libreblock.config.profile.ProfileLock
import org.libreblock.config.profile.ProfileType
import org.libreblock.config.profile.delegate.primitive.BooleanDelegate
import org.libreblock.config.profile.delegate.primitive.IntDelegate
import org.libreblock.config.profile.delegate.types.map.MapDelegate
import org.libreblock.config.profile.profiles.Profile
import org.libreblock.config.profile.profiles.controls.interaction.InteractionC
import org.libreblock.config.profile.profiles.controls.mouse.MouseC
import org.libreblock.config.profile.profiles.controls.toggle.ToggleC
import org.libreblock.config.profile.storage.ProfileStorage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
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

    /** The key lines of the options file, by binding id, kept while another controls profile uses it */
    var keys: MutableMap<String, String> by MapDelegate(this, mutableMapOf())
        private set

    val mouse = MouseC(this)
    val interaction = InteractionC(this)
    val toggle = ToggleC(this)

    /**
     * Pause the game when the window has been unfocused for more than 500 ms
     */
    var pauseOnLostFocus by BooleanDelegate(this, true)

    /** Jump automatically onto one block high steps (options line `autoJump`) */
    var autoJump by BooleanDelegate(this, false)

    /** Ticks after a forward tap in which a second tap starts sprinting, 0 disables it (options line `sprintWindow`) */
    var sprintWindow by IntDelegate(this, 7, arrayOf(0..10))

    /** Turns the view with a ridden minecart (options line `rotateWithMinecart`) */
    var rotateWithMinecart by BooleanDelegate(this, false)


    override fun toString(): String {
        return storage?.toString() ?: super.toString()
    }

    companion object : ProfileType<ControlsProfile> {
        override val identifier = libreblock("controls")
        override val clazz = ControlsProfile::class.java
        override val icon: Ikon get() = FontAwesomeSolid.KEYBOARD

        override fun create(storage: ProfileStorage?) = ControlsProfile(storage)
    }
}
