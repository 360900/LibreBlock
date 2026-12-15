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

package org.libreblock.singleplayer

import com.fasterxml.jackson.annotation.JsonInclude
import org.libreblock.config.profile.ProfileLock
import org.libreblock.config.profile.ProfileType
import org.libreblock.config.profile.delegate.types.list.ListDelegate
import org.libreblock.config.profile.profiles.Profile
import org.libreblock.config.profile.storage.ProfileStorage
import org.libreblock.config.profile.storage.StorageProfileManager
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.kordamp.ikonli.Ikon
import org.kordamp.ikonli.fontawesome5.FontAwesomeSolid
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

class SingleplayerProfile(
    override var storage: ProfileStorage? = null,
) : Profile {
    override val lock = ProfileLock()

    @get:JsonInclude(JsonInclude.Include.NON_EMPTY)
    var worlds: MutableList<SingleplayerWorld> by ListDelegate(this, mutableListOf())
        private set

    override fun toString(): String {
        return storage?.toString() ?: super.toString()
    }

    companion object : ProfileType<SingleplayerProfile> {
        override val identifier = libreblock("singleplayer")
        override val clazz = SingleplayerProfile::class.java
        override val icon: Ikon get() = FontAwesomeSolid.GLOBE

        override fun create(storage: ProfileStorage?) = SingleplayerProfile(storage)
    }
}

class SingleplayerProfileManager : StorageProfileManager<SingleplayerProfile>() {
    override val type get() = SingleplayerProfile
    override val latestVersion get() = 1

    override fun onLoadError(file: File, error: Throwable): Boolean {
        if (error !is IOException && error !is IllegalArgumentException) return false
        return try {
            Files.move(file.toPath(), File(file.parentFile, file.name + ".corrupt").toPath(), StandardCopyOption.REPLACE_EXISTING)
            true
        } catch (_: IOException) {
            false
        }
    }

    companion object {
        val INSTANCE = SingleplayerProfileManager()
    }
}