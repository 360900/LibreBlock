/*
 * OpenBlock
 * Copyright (C) 2020-2024 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.openblock.config.profile.profiles.session

import org.openblock.config.profile.ProfileLock
import org.openblock.config.profile.ProfileType
import org.openblock.config.profile.delegate.primitive.BooleanDelegate
import org.openblock.config.profile.delegate.types.EnumDelegate
import org.openblock.config.profile.delegate.types.LanguageDelegate
import org.openblock.config.profile.profiles.Profile
import org.openblock.config.profile.profiles.session.signature.SignatureC
import org.openblock.config.profile.profiles.session.skin.SkinC
import org.openblock.config.profile.storage.ProfileStorage
import org.openblock.data.entities.entities.player.Arms
import org.openblock.data.registries.identified.Namespaces.openblock
import org.kordamp.ikonli.Ikon
import org.kordamp.ikonli.fontawesome5.FontAwesomeSolid

/**
 * Profile for session
 */
class SessionProfile(
    override var storage: ProfileStorage? = null,
) : Profile {
    override val lock = ProfileLock()

    /**
     * LanguageFile for language files.
     * Will be sent to the server
     * If unset (null), uses eros language
     */
    var language: String? by LanguageDelegate(this, null)

    /**
     * If false, the server should not list us the ping player list
     * Will be sent to the server
     */
    var playerListing by BooleanDelegate(this, true)

    /**
     * Main arm to use
     */
    var mainArm by EnumDelegate(this, Arms.RIGHT, Arms)

    val skin = SkinC(this)
    val signature = SignatureC(this)

    var autoRespawn by BooleanDelegate(this, false)

    /**
     * If set, the client will respond with "vanilla" as brand and not "openblock"
     */
    var fakeBrand by BooleanDelegate(this, false)


    override fun toString(): String {
        return storage?.toString() ?: super.toString()
    }

    companion object : ProfileType<SessionProfile> {
        override val identifier = openblock("session")
        override val clazz = SessionProfile::class.java
        override val icon: Ikon get() = FontAwesomeSolid.NETWORK_WIRED

        override fun create(storage: ProfileStorage?) = SessionProfile(storage)
    }
}
