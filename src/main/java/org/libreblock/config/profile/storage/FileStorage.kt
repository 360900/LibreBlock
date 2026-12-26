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

import com.fasterxml.jackson.databind.node.ObjectNode
import org.libreblock.config.profile.profiles.Profile
import java.io.File
import java.io.IOException
import java.nio.file.Path

class FileStorage(
    override val name: String,
    val manager: StorageProfileManager<*>,
    val path: File,
) : ProfileStorage {
    @Volatile
    var profile: Profile? = null

    @Volatile
    private var updater: Thread? = null

    /** Whether this thread puts in the values of another profile or of the file, which are not to be saved; changes that others make meanwhile are. */
    var updating: Boolean
        get() = updater === Thread.currentThread()
        set(value) {
            updater = if (value) Thread.currentThread() else null
        }
    var invalid = false

    /** The file could not be read nor set aside: it is never written. */
    @Volatile
    var locked = false

    /** The last read left something out and the file could not be kept, which locked it. */
    @Volatile
    var unkept = false

    /** The last read left something out, and the file was kept. */
    @Volatile
    var dropped = false

    /** The file was changed to something that can not be read: the next save keeps it first. */
    @Volatile
    var unread = false

    /** Why the disk could not read the file: the next save tries again first. */
    @Volatile
    var unchecked: IOException? = null

    /** The file as it was read last, until a save replaces it. */
    @Volatile
    var loaded: ByteArray? = null

    /** The defaults a new profile has: what another client that created it too has different was changed there. */
    @Volatile
    var created: ByteArray? = null

    /** What the last save wrote, without what others changed: a change event that finds it is the program's own. */
    @Volatile
    var written: ByteArray? = null

    /** The [CarriedSettings] of the file; never changed, only replaced. */
    @Volatile
    var carried: ObjectNode? = null

    /** The damaged or newer file this one replaces, set aside under its own name. */
    var replaced: Path? = null

    override val url = path.toURI()

    override fun invalidate() {
        if (updating || invalid) return
        invalid = true
        ProfileIOManager.save(this)
    }

    /** The next save writes the whole profile, as if there never was a file. */
    internal fun renew() = synchronized(this) {
        loaded = null
        written = null
        created = null
        invalid = true
    }

    override fun toString(): String {
        return path.toString()
    }
}
