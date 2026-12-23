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

package org.libreblock.singleplayer.creation

import org.libreblock.assets.pack.PackResource
import org.libreblock.assets.pack.PackStack
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.synced.SyncedRegistries
import org.libreblock.util.json.Jackson
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

/** The registry and tag files of opened data packs, bottom to top; [vanilla] tells whether the vanilla pack lies below them. */
class DataPacks(private val stack: PackStack, val vanilla: Boolean, private val unreadable: MutableSet<Pair<String, String>> = HashSet()) {
    class TagEntry(val id: ResourceLocation, val tag: Boolean = false, val required: Boolean = true)

    private val namespaces get() = stack.namespaces.orEmpty()

    /** The topmost file of each entry of [registry]. */
    fun entries(registry: String): Map<ResourceLocation, PackResource> = namespaces.flatMap { stack.list(it, registry) { path -> path.endsWith(JSON) }.values }.associateBy { id(it, registry) }

    /** The tags of [registry], those of the vanilla pack given in [vanilla]; broken files are skipped. */
    fun tags(registry: String, vanilla: Map<ResourceLocation, List<TagEntry>> = emptyMap()): Map<ResourceLocation, List<TagEntry>> {
        val directory = "tags/$registry"
        val result = HashMap(vanilla.filterKeys { !hidden(directory, it) })
        for (files in namespaces.flatMap { stack.listStacks(it, directory) { path -> path.endsWith(JSON) }.values }) for (file in files) {
            val (replace, entries) = read(file, ::tagFile) ?: continue
            val id = id(file, directory)
            result[id] = if (replace) entries else result[id].orEmpty() + entries
        }
        return result
    }

    /** Whether a pack's filter removes the vanilla file of [id] in [directory]. */
    fun hidden(directory: String, id: ResourceLocation) = stack.packs.any { it.filter?.let { filter -> filter.coversNamespace(id.namespace) && filter.coversPath("$directory/${id.path}$JSON") } == true }

    /** Whether the vanilla pack may hold the file of [id] in [directory]; it is not known for every directory which ones do. */
    fun mayHold(directory: String, id: ResourceLocation) = vanilla && id.namespace == Namespaces.MINECRAFT && !hidden(directory, id)

    /** The first registry file that is not strict JSON; entries that do not decode are left to the server. */
    fun unreadable(): PackResource? = REGISTRIES.firstNotNullOfOrNull { registry ->
        entries(registry).values.firstOrNull { file ->
            try {
                json(file)
                false
            } catch (error: Exception) {
                warn(file, error.message ?: error.javaClass.simpleName)
                true
            }
        }
    }

    fun <T : Any> read(file: PackResource, decode: (Map<*, *>) -> T?): T? = try {
        val value = json(file) as? Map<*, *> ?: throw IllegalArgumentException("Expected a JSON object")
        decode(value) ?: throw IllegalArgumentException("Missing or unsupported fields")
    } catch (error: Exception) {
        warn(file, error.message ?: error.javaClass.simpleName)
        null
    }

    fun warn(file: PackResource, reason: String) {
        val pack = file.pack.resources.name
        if (unreadable.add(pack to file.location.toString())) Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "Could not read all of ${file.location} in $pack: $reason" }
    }

    companion object {
        private const val JSON = ".json"
        const val BIOMES = "worldgen/biome"
        const val PRESETS = "worldgen/world_preset"
        const val FLAT_PRESETS = "worldgen/flat_level_generator_preset"
        const val STRUCTURE_SETS = "worldgen/structure_set"
        const val DIMENSIONS = "dimension"
        const val DIMENSION_TYPES = "dimension_type"

        /** The registries a world is created from, those of its dimensions included. */
        val WORLD = SyncedRegistries.IDS.map { it.path } + listOf("trial_spawner", "enchantment_provider", "villager_trade", "trade_set", BIOMES, PRESETS, FLAT_PRESETS, STRUCTURE_SETS, DIMENSIONS) + listOf(
            "carver", "feature", "placed_feature", "structure", "processor_list", "template_pool", "noise_settings", "noise", "density_function", "material_rule",
            "material_condition", "multi_noise_biome_source_parameter_list",
        ).map { "worldgen/$it" }
        private val REGISTRIES = (WORLD + listOf("loot_table", "predicate", "context_float_provider", "context_int_provider", "item_modifier", "slot_source", "advancement", "recipe")).distinct()

        fun json(file: PackResource): Any? = Jackson.STRICT.readValue(file.read(), Any::class.java)

        private fun id(file: PackResource, directory: String) = ResourceLocation(file.location.namespace, file.location.path.removePrefix("$directory/").removeSuffix(JSON))

        /** Whether a tag file replaces the entries of earlier packs, and its own entries; null when it is not a tag. */
        private fun tagFile(file: Map<*, *>): Pair<Boolean, List<TagEntry>>? {
            val values = file["values"] as? List<*> ?: return null
            return (file["replace"] == true) to values.map { value ->
                val entry = value as? Map<*, *>
                val name = (entry?.get("id") ?: value) as? String ?: return null
                val id = FlatSettings.readIdentifier(name.removePrefix("#")) ?: return null
                TagEntry(id, name.startsWith('#'), entry?.get("required") != false)
            }
        }
    }
}
