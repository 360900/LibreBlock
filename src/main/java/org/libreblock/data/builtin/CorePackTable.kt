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
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.synced.SyncedRegistries
import java.util.concurrent.ConcurrentHashMap

/**
 * The built-in data pack of 26.4 for the synchronized registries (specs `data/core-pack-world`, `data/core-pack-items`, `data/core-pack-variants`, `data/core-pack-blocks`):
 * one table per registry, each entry in the data form its network schema reads. The tables are shared and must not be modified.
 */
object CorePackTable {
    private val REGISTRIES = SyncedRegistries.IDS.mapTo(HashSet()) { it.path }
    private val tables = ConcurrentHashMap<String, Map<String, Any?>>()
    private val packs: Map<String, Any> by lazy { BuiltinData.read("known_packs") }

    /** The built-in pack as (namespace, id, version); it holds every entry of the tables. */
    val core: List<String> get() = packs["core"].unsafeCast()

    /** The bundled feature packs, which hold no entry of a synchronized registry. */
    val features: List<List<String>> get() = packs["features"].unsafeCast()

    /** The entries of the registry with path [registry] by entry path, in ascending code-unit order of the paths. */
    fun entries(registry: String): Map<String, Any?> = if (registry in REGISTRIES) tables.computeIfAbsent(registry) { BuiltinData.read("core_pack/$it") } else emptyMap()

    /** The entry at `<entry namespace>:<registry path>/<entry path>`, or null when the pack has none. */
    operator fun get(registry: ResourceLocation, entry: ResourceLocation): Any? = if (entry.namespace == Namespaces.MINECRAFT) entries(registry.path)[entry.path] else null
}
