/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.protocol.buffers

import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.registry.AbstractRegistry
import org.libreblock.data.registries.registries.registry.Registry
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import it.unimi.dsi.fastutil.ints.IntArrayList

/** The wire lookup forms of registry ids (spec `data/builtin-registries`, section 1). */
object RegistryLookups {
    private const val HOLDER_SET_PREALLOCATION = 65536

    private fun unknown(id: Int): Nothing = throw IllegalArgumentException("Registry id $id out of range")

    /** Direct value lookup: an id out of range reads as [default], and fails without one. */
    fun <T> InByteBuffer.readValue(registry: AbstractRegistry<T>, default: T? = null): T {
        val id = readVarInt()
        return registry.getOrNull(id) ?: default ?: (registry as? Registry<T>)?.default ?: unknown(id)
    }

    /** [readValue] as an id. */
    fun InByteBuffer.readValueId(registry: AbstractRegistry<*>, default: Int? = null): Int {
        val id = readVarInt()
        return if (registry.contains(id)) id else default ?: unknown(id)
    }

    /** Direct holder lookup: an id out of range fails, also in a registry with a default. */
    fun <T> InByteBuffer.readHolder(registry: AbstractRegistry<T>): T {
        val id = readVarInt()
        return registry.getOrNull(id) ?: unknown(id)
    }

    /** [readHolder] as an id. */
    fun InByteBuffer.readHolderId(registry: AbstractRegistry<*>): Int = readValueId(registry)

    /** Inline-or-id holder lookup: 0 reads the inline value, anything else is a holder id plus one. Without [registry] only negative ids fail. */
    fun <T> InByteBuffer.readHolderOr(registry: AbstractRegistry<*>?, inline: InByteBuffer.() -> T): Codecs.IdOr<T> {
        val value = readVarInt()
        if (value == 0) return Codecs.IdOr(-1, inline())
        if (value < 0 || registry?.contains(value - 1) == false) unknown(value - 1)
        return Codecs.IdOr(value - 1, null)
    }

    /**
     * Holder set lookup: 0 reads a tag, anything else is the number of holder ids plus one.
     * Without [registry] the ids are not looked up, without [bound] the tag is not.
     */
    fun InByteBuffer.readHolderSet(registry: AbstractRegistry<*>? = null, bound: ((ResourceLocation) -> Boolean)? = null, tagSet: ((ResourceLocation) -> Any?)? = null): Codecs.IdSet {
        val count = readVarInt() - 1 // wraps for the lowest value, which then runs out of bytes
        if (count == -1) {
            val tag = readResourceLocation()
            require(bound == null || bound(tag)) { "Unbound tag $tag" }
            return Codecs.IdSet(tag.toString(), null, tagSet?.invoke(tag))
        }
        require(count >= 0) { "Negative holder set size" }
        val ids = IntArrayList(minOf(count, HOLDER_SET_PREALLOCATION))
        repeat(count) { ids.add(if (registry == null) readVarInt() else readHolderId(registry)) }
        return Codecs.IdSet(null, ids.toIntArray())
    }

    /** Tag id list: ids out of range are dropped, also in a registry with a default; repeated ids stay. */
    fun <T : Any> AbstractRegistry<T>.tag(ids: IntArray): List<T> = ids.asList().mapNotNull { getOrNull(it) }

    /** [tag] as ids. */
    fun AbstractRegistry<*>.tagIds(ids: IntArray): IntArray = ids.filter { contains(it) }.toIntArray()
}
