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
package org.libreblock.data.dialog

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation

/** The synced `minecraft:dialog` registry (entries in network id order) and its tags; entries decode on first use. */
class DialogRegistry(private val decoder: (Any?, DialogCodec.DialogLookup) -> Dialog) : DialogCodec.DialogLookup {
    private var index: Map<ResourceLocation, Int> = emptyMap()
    private val cache: MutableMap<ResourceLocation, Dialog> = HashMap()

    @Volatile
    var entries: List<Pair<ResourceLocation, Any?>> = emptyList()
        @Synchronized set(value) {
            field = value.toList()
            index = field.withIndex().associate { it.value.first to it.index }
            cache.clear()
        }

    @Volatile
    var tags: Map<ResourceLocation, IntArray> = emptyMap()

    override fun contains(id: ResourceLocation) = id in index

    fun id(index: Int): ResourceLocation? = entries.getOrNull(index)?.first

    fun tag(id: ResourceLocation): List<ResourceLocation>? {
        val entries = entries
        return tags[id]?.asList()?.mapNotNull { entries.getOrNull(it)?.first }
    }

    @Synchronized
    operator fun get(id: ResourceLocation): Dialog? {
        cache[id]?.let { return it }
        val data = entries[index[id] ?: return null].second
        return decoder(data, this).also { cache[id] = it }
    }

    fun resolve(holder: DialogHolder): Dialog? = when (holder) {
        is DialogHolder.Inline -> holder.dialog
        is DialogHolder.Reference -> this[holder.id]
    }

    fun resolve(set: DialogSet): List<Dialog> = when (set) {
        is DialogSet.Direct -> set.dialogs.mapNotNull { runCatching { resolve(it) }.getOrNull() }
        is DialogSet.Tag -> tag(set.id).orEmpty().mapNotNull { runCatching { this[it] }.getOrNull() }
    }

    /** The dialog the pause screen button opens (spec ui/dialogs statement 42). */
    fun pauseScreenDialog(hasServerLinks: Boolean): ResourceLocation? {
        val additions = tag(PAUSE_SCREEN_ADDITIONS_TAG).orEmpty()
        return when {
            additions.size == 1 -> additions.first()
            additions.size > 1 -> CUSTOM_OPTIONS.takeIf { contains(it) }
            hasServerLinks -> SERVER_LINKS.takeIf { contains(it) }
            else -> null
        }
    }

    /** The dialog the quick actions key opens (spec ui/dialogs statement 43). */
    fun quickActionsDialog(): ResourceLocation? {
        val actions = tag(QUICK_ACTIONS_TAG).orEmpty()
        return when {
            actions.size == 1 -> actions.first()
            actions.size > 1 -> QUICK_ACTIONS.takeIf { contains(it) }
            else -> null
        }
    }

    companion object {
        val REGISTRY = minecraft("dialog")
        val SERVER_LINKS = minecraft("server_links")
        val CUSTOM_OPTIONS = minecraft("custom_options")
        val QUICK_ACTIONS = minecraft("quick_actions")
        val PAUSE_SCREEN_ADDITIONS_TAG = minecraft("pause_screen_additions")
        val QUICK_ACTIONS_TAG = minecraft("quick_actions")
    }
}
