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

package org.libreblock.data.world.container.palette.palettes

import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer

interface Palette<T> {
    val bits: Int
    val isEmpty: Boolean

    fun read(buffer: PlayInByteBuffer)

    /** The entry at [id], `null` only for an air-like entry the registry knows. Unknown ids are a lookup error. */
    fun getEntry(id: Int): T?

    /** Whether [id] is an entry index this palette holds. */
    fun contains(id: Int): Boolean = true

    /** Whether this palette has any entries at all; a zero-length palette fails every lookup instead of holding invalid ids. */
    val hasEntries: Boolean get() = true

    fun get(id: Int): T {
        return getEntry(id) ?: throw NullPointerException("Can not get entry with id $id")
    }
}
