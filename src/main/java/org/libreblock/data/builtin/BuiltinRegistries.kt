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

package org.libreblock.data.builtin

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.registry.ResourceLocationRegistry

/** The built-in registries whose ids are on the wire in 26.4 (specs `data/builtin-registries`, `data/sound-events`); the server never sends them. */
object BuiltinRegistries {
    /** Tables of registry -> `default` and `entries`; a later one adds to the registries of the earlier ones. */
    private val TABLES = listOf("builtin_registries", "sound_events")

    private val REGISTRIES: Map<String, BuiltinRegistry> by lazy {
        val registries = LinkedHashMap<String, Map<String, Any>>()
        for (table in TABLES) BuiltinData.read<Map<String, Map<String, Any>>>(table).forEach { (name, data) -> registries.merge(name, data) { old, new -> old + new } }
        registries.mapValues { (name, data) ->
            BuiltinRegistry(minecraft(name), data["entries"]?.unsafeCast<List<String>>()?.map { minecraft(it) }, data["default"]?.let { minecraft(it.toString()) })
        }
    }

    val names: Set<String> get() = REGISTRIES.keys

    /** Every built-in registry a tag payload can name: only these send numeric ids (spec `data/builtin-registries`, section 2). */
    val identifiers: Set<ResourceLocation> by lazy { names.mapTo(HashSet()) { minecraft(it) } }

    fun find(name: String): BuiltinRegistry? = REGISTRIES[name]

    operator fun get(name: String): BuiltinRegistry = find(name) ?: throw IllegalArgumentException("No built-in registry $name")
}

/** [entries] are in protocol id order; `null` when another spec tabulates them. [default] replaces an id out of range in a direct value lookup. */
class BuiltinRegistry(
    val name: ResourceLocation,
    private val table: List<ResourceLocation>?,
    val default: ResourceLocation?,
) {
    val entries: List<ResourceLocation> get() = table ?: throw IllegalStateException("$name has no table")
    val size: Int get() = entries.size

    /** `null` without a table. */
    val registry: ResourceLocationRegistry? by lazy { table?.let { ResourceLocationRegistry().apply { for ((id, entry) in it.withIndex()) addItem(entry, id) } } }

    operator fun get(id: Int): ResourceLocation? = entries.getOrNull(id)

    fun id(entry: ResourceLocation): Int = entries.indexOf(entry)
}
