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

package org.openblock.config.profile.profiles.gui

import org.openblock.config.profile.ProfileLock
import org.openblock.config.profile.ProfileType
import org.openblock.config.profile.delegate.primitive.FloatDelegate
import org.openblock.config.profile.profiles.Profile
import org.openblock.config.profile.profiles.gui.chat.ChatC
import org.openblock.config.profile.profiles.gui.confirmation.ConfirmationC
import org.openblock.config.profile.profiles.gui.hud.HudC
import org.openblock.config.profile.profiles.gui.sign.SignC
import org.openblock.config.profile.storage.ProfileStorage
import org.openblock.data.registries.identified.Namespaces.openblock
import org.kordamp.ikonli.Ikon
import org.kordamp.ikonli.fontawesome5.FontAwesomeSolid

/**
 * Profile for gui (rendering)
 */
class GUIProfile(
    override var storage: ProfileStorage? = null,
) : Profile {
    override val lock = ProfileLock()

    /**
     * The scale of the hud
     * Must be non-negative
     */
    var scale by FloatDelegate(this, 2.0f, arrayOf(1.0f..10.0f))

    val chat = ChatC(this)
    val hud = HudC(this)
    val confirmation = ConfirmationC(this)
    val sign = SignC(this)


    override fun toString(): String {
        return storage?.toString() ?: super.toString()
    }

    companion object : ProfileType<GUIProfile> {
        override val identifier = openblock("gui")
        override val clazz = GUIProfile::class.java
        override val icon: Ikon get() = FontAwesomeSolid.TACHOMETER_ALT

        override fun create(storage: ProfileStorage?) = GUIProfile(storage)
    }
}
