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

package org.libreblock.config.profile.storage

import org.libreblock.config.profile.profiles.Profile
import java.io.File

class FileStorage(
    override val name: String,
    val manager: StorageProfileManager<*>,
    val path: File,
) : ProfileStorage {
    var profile: Profile? = null

    var updating = false
    var invalid = false

    /** The file could not be read nor set aside: it is never written. */
    @Volatile
    var locked = false

    /** What the last save wrote: a change event that finds it is the program's own. */
    @Volatile
    var written: ByteArray? = null

    override val url = path.toURI()

    override fun invalidate() {
        if (updating || invalid) return
        invalid = true
        ProfileIOManager.save(this)
    }

    override fun toString(): String {
        return path.toString()
    }
}
