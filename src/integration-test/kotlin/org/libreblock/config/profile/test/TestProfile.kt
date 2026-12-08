/*
 * LibreBlock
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

package org.libreblock.config.profile.test

import org.libreblock.config.profile.ProfileLock
import org.libreblock.config.profile.ProfileType
import org.libreblock.config.profile.delegate.primitive.IntDelegate
import org.libreblock.config.profile.profiles.Profile
import org.libreblock.config.profile.storage.ProfileStorage
import org.libreblock.config.profile.test.config.ConfigC
import org.libreblock.data.registries.identified.Namespaces.libreblock

class TestProfile(
    override var storage: ProfileStorage? = null,
) : Profile {
    override val lock = ProfileLock()
    val config = ConfigC(this)

    var key by IntDelegate(this, 1)


    companion object : ProfileType<TestProfile> {
        override val identifier = libreblock("test")
        override val clazz = TestProfile::class.java

        override fun create(storage: ProfileStorage?) = TestProfile(storage)
    }
}
