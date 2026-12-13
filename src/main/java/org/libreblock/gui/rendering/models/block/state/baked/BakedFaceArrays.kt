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

package org.libreblock.gui.rendering.models.block.state.baked

import java.util.concurrent.ConcurrentHashMap

/** One instance of each distinct (bit for bit) vertex array of the faces baked together; baked faces never write them. Forgotten with [clear] once a bake is done. */
object BakedFaceArrays {
    private val arrays = ConcurrentHashMap<Key, FloatArray>()

    private class Key(val array: FloatArray) {
        private val hash = array.contentHashCode()
        override fun hashCode() = hash
        override fun equals(other: Any?) = other is Key && other.array.contentEquals(array)
    }

    fun intern(array: FloatArray): FloatArray = arrays.putIfAbsent(Key(array), array) ?: array

    fun clear() = arrays.clear()
}
