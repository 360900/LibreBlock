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

package org.libreblock.data.dialog

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation

/** The synced minecraft:dialog registry: its entries in network id order and its tags */
class DialogRegistry {
    @Volatile
    var entries: List<Pair<ResourceLocation, Any?>> = emptyList()

    @Volatile
    var tags: Map<ResourceLocation, IntArray> = emptyMap()

    operator fun get(id: ResourceLocation) = entries.firstOrNull { it.first == id }?.second

    fun tag(tag: ResourceLocation): List<Any?>? {
        val entries = entries
        return tags[tag]?.map { entries.getOrNull(it)?.second }
    }

    val lookup = DialogCodec.Lookup { reference ->
        if (reference.startsWith('#')) tag(ResourceLocation.of(reference.substring(1))) else entries.firstOrNull { it.first.toString() == reference }?.let { listOf(it.second) }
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
