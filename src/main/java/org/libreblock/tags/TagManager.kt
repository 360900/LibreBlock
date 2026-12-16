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

package org.libreblock.tags

import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.registry.RegistryItem

class TagManager(
    private val tags: Map<ResourceLocation, TagList<RegistryItem>> = emptyMap(),
    /** Registry ids of every tag, by registry and tag; those of built-in registries without the ids out of range. */
    val ids: Map<ResourceLocation, Map<ResourceLocation, IntArray>> = emptyMap(),
) {

    operator fun get(type: ResourceLocation): TagList<RegistryItem>? {
        return tags[type]
    }

    /** The bound tag [name] of registry [type], or null. */
    fun tag(type: ResourceLocation, name: ResourceLocation): Tag<*>? = tags[type]?.get(name)

    /** Whether the registry [type] has the tag [name]. */
    fun bound(type: ResourceLocation, name: ResourceLocation): Boolean = tags[type]?.get(name) != null || ids[type]?.containsKey(name) == true

    fun isIn(type: ResourceLocation, name: ResourceLocation?, value: RegistryItem?): Boolean {
        return this[type]?.isIn(name, value) ?: false
    }

    /** This manager with the tags and tag ids of each registry in [tags] and [ids] replaced. */
    fun with(tags: Map<ResourceLocation, TagList<*>>, ids: Map<ResourceLocation, Map<ResourceLocation, IntArray>> = emptyMap()): TagManager {
        if (tags.isEmpty() && ids.isEmpty()) return this
        @Suppress("UNCHECKED_CAST")
        return TagManager(this.tags + (tags as Map<ResourceLocation, TagList<RegistryItem>>), this.ids + ids)
    }
}
