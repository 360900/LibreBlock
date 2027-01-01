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

package org.libreblock.singleplayer.creation

import org.libreblock.assets.pack.FormatRange
import org.libreblock.assets.pack.KnownPack
import org.libreblock.assets.pack.Pack
import org.libreblock.assets.pack.PackDetector
import org.libreblock.assets.pack.PackMetadata
import org.libreblock.assets.pack.PackPosition
import org.libreblock.assets.pack.PackRepository
import org.libreblock.assets.pack.PackResource
import org.libreblock.assets.pack.PackResources
import org.libreblock.assets.pack.PackResourcesOpener
import org.libreblock.assets.pack.PackSource
import org.libreblock.assets.pack.PackSourceProvider
import org.libreblock.assets.pack.PackSources
import org.libreblock.assets.pack.PackStack
import org.libreblock.assets.pack.PackText
import org.libreblock.assets.pack.PackType
import org.libreblock.assets.pack.StackedPack
import org.libreblock.data.registries.FeatureFlags
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.singleplayer.WorldGenSettings
import org.libreblock.singleplayer.creation.DataPacks.Companion.BIOMES
import org.libreblock.singleplayer.creation.DataPacks.Companion.DIMENSIONS
import org.libreblock.singleplayer.creation.DataPacks.Companion.DIMENSION_TYPES
import org.libreblock.singleplayer.creation.DataPacks.Companion.FLAT_PRESETS
import org.libreblock.singleplayer.creation.DataPacks.Companion.PRESETS
import org.libreblock.singleplayer.creation.DataPacks.Companion.STRUCTURE_SETS
import org.libreblock.singleplayer.creation.DataPacks.TagEntry
import org.libreblock.singleplayer.creation.WorldCreation.DataConfiguration
import java.io.IOException
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap

/** The data pack repository of world creation (spec ui/world-create statements 52, 57 to 63 and 77): vanilla, the feature packs and the temporary folder's packs. */
class CreationPacks(val folder: Path?, detector: PackDetector? = null) {
    private val unreadableEntries = ConcurrentHashMap.newKeySet<Pair<String, String>>()

    val repository = PackRepository(listOf(PackSourceProvider { consumer ->
        consumer(builtIn(WorldCreation.VANILLA, PackText("dataPack.vanilla.name"), PackText("dataPack.vanilla.description"), PackSource.BUILT_IN, PackPosition.BOTTOM, FeatureFlags.VANILLA))
        for (id in WorldCreation.FEATURE_PACKS) consumer(builtIn(id, id, PackText("dataPack.$id.description"), PackSource.FEATURE, PackPosition.TOP, minecraft(id)))
        if (folder != null && detector != null) PackSources.scan(folder, detector) { name, path ->
            PackSources.filePack(PackSources.FOLDER_PREFIX + name, name, path, PackSource.WORLD, false, PackPosition.TOP, false, null, PackType.DATA)?.let(consumer)
        }
    })).apply { refresh() }

    /** Every available id, in id order. */
    val ids: List<String> get() = repository.available.keys.toList()

    fun features(id: String): Set<ResourceLocation> = repository[id]?.metadata?.features?.mapTo(LinkedHashSet()) { ResourceLocation.of(it) }.orEmpty()

    /** Built-in and folder packs join the enabled list automatically, feature packs do not (statement 62). */
    private fun automatic(id: String) = repository[id]?.source != PackSource.FEATURE

    /** Statement 59: the new configuration from a new enabled list, features unchanged. */
    fun select(enabled: List<String>, current: DataConfiguration) = DataConfiguration(enabled.filter { it in repository.available }, ids.filter { it !in enabled }, current.features)

    /** Statement 52: the feature packs in id order. */
    val featurePacks: List<Pack> get() = repository.available.values.filter { it.source == PackSource.FEATURE }

    /** Statement 55: [enabled] without feature packs, then the switched-on ones ([on]) in reverse listing order. */
    fun experiments(enabled: List<String>, on: Set<String>): List<String> {
        val features = featurePacks.map { it.id }
        return enabled.filter { it !in features } + features.filter { it in on }.reversed()
    }

    /** Statement 61: the selected packs request a feature beyond vanilla. */
    fun experimental(enabled: List<String>) = enabled.flatMap { features(it) }.any { it != FeatureFlags.VANILLA }

    /** The configuration the packs load with in creation mode. */
    fun reload(selection: DataConfiguration): DataConfiguration {
        val enabled = selection.enabled.filter { it in repository.available }.toMutableList()
        for (id in ids) if (id !in enabled && id !in selection.disabled && automatic(id)) enabled += id
        if (enabled.isEmpty()) enabled += WorldCreation.VANILLA
        return DataConfiguration(enabled, ids.filter { it !in enabled }, enabled.flatMapTo(LinkedHashSet()) { features(it) })
    }

    private fun vanilla(enabled: List<String>) = enabled.isEmpty() || WorldCreation.VANILLA in enabled

    /** The biomes of the enabled packs. */
    fun biomes(enabled: List<String>): List<ResourceLocation> = read(enabled) { packs ->
        val biomes = LinkedHashSet<ResourceLocation>()
        if (packs.vanilla) FlatSettings.biomes.filterTo(biomes) { !packs.hidden(BIOMES, it) }
        biomes += packs.entries(BIOMES).keys
        biomes.toList()
    }

    /** Whether the enabled packs can be read, hold a world preset, a biome and usable dimensions, and keep the [biome], [structureSets] and [dimensions] of the current world settings. */
    fun valid(enabled: List<String>, biome: ResourceLocation? = null, structureSets: List<String> = emptyList(), dimensions: Map<String, Map<*, *>> = emptyMap()): Boolean {
        if (enabled.any { missing(it) }) return false
        val biomes = biomes(enabled)
        if (biomes.isEmpty() || biome != null && biome !in biomes) return false
        return read(enabled) { packs ->
            if (packs.unreadable() != null) return@read false
            if (packs.entries(PRESETS).isEmpty() && WorldCreation.ALTERNATE_TYPES.none { packs.mayHold(PRESETS, it) }) return@read false
            if (packs.entries(DIMENSIONS).values.any { packs.read(it) { dimension -> dimension.takeIf(::hasGenerator) } == null }) return@read false
            val types = packs.entries(DIMENSION_TYPES).keys
            if (!packs.typed(dimensions, types)) return@read false
            if (packs.entries(PRESETS).values.any { file -> packs.read(file) { preset -> packs.typed(preset["dimensions"], types) } == false }) return@read false
            val sets = packs.entries(STRUCTURE_SETS).keys
            val tags = packs.tags(STRUCTURE_SETS).keys
            structureSets.map(FlatSettings::structureSet).all { set ->
                val id = ResourceLocation.of(set.removePrefix("#"))
                if (set.startsWith('#')) id in tags || packs.mayHold("tags/$STRUCTURE_SETS", id) else id in sets || packs.mayHold(STRUCTURE_SETS, id)
            }
        }
    }

    /** Whether every type in [dimensions] is an inline dimension type or the id of one of the [types] or of a vanilla one; other mistakes are left to the server. */
    private fun DataPacks.typed(dimensions: Any?, types: Set<ResourceLocation>) = (dimensions as? Map<*, *>)?.values.orEmpty().all { dimension ->
        val type = (dimension as? Map<*, *>)?.get("type") ?: return@all true
        type is Map<*, *> || FlatSettings.readIdentifier(type)?.let { it in types || it.namespace == Namespaces.MINECRAFT && !hidden(DIMENSION_TYPES, it) } == true
    }

    /** The world types of the enabled packs: the presets of the tags `normal` and `extended`, with every preset and the normal list in place of a missing or empty tag. */
    fun worldTypes(enabled: List<String>): WorldCreation.Types = read(enabled) { packs ->
        val presets = LinkedHashSet<ResourceLocation>()
        val vanilla = HashMap<ResourceLocation, List<TagEntry>>()
        if (packs.vanilla) {
            WorldCreation.ALTERNATE_TYPES.filterTo(presets) { !packs.hidden(PRESETS, it) } // the vanilla registry order is not known, the tag order stands in
            vanilla[NORMAL_TAG] = WorldCreation.DEFAULT_TYPES.map { TagEntry(it) }
            vanilla[EXTENDED_TAG] = listOf(TagEntry(NORMAL_TAG, tag = true), TagEntry(WorldCreation.DEBUG))
        }
        presets += packs.entries(PRESETS).keys.sortedBy { it.toString() }
        val tags = packs.tags(PRESETS, vanilla)
        val normal = resolve(NORMAL_TAG, tags, presets).orEmpty().ifEmpty { presets }.toList()
        WorldCreation.Types(normal, resolve(EXTENDED_TAG, tags, presets).orEmpty().ifEmpty { normal }.toList())
    }

    /** The superflat presets of the enabled packs in the order of the tag `visible`. */
    fun flatPresets(enabled: List<String>): List<FlatSettings.Preset> = read(enabled) { packs ->
        val presets = LinkedHashMap<ResourceLocation, FlatSettings.Preset?>()
        val vanilla = HashMap<ResourceLocation, List<TagEntry>>()
        if (packs.vanilla) {
            FlatSettings.PRESETS.filter { !packs.hidden(FLAT_PRESETS, it.id) }.associateByTo(presets) { it.id }
            vanilla[VISIBLE_TAG] = FlatSettings.PRESETS.map { TagEntry(it.id) }
        }
        for ((id, file) in packs.entries(FLAT_PRESETS)) {
            // Keep the id for tag resolution even when the screen cannot display the preset.
            presets[id] = packs.read(file) { preset ->
                val display = FlatSettings.readIdentifier(preset["display"]) ?: return@read null
                val settings = preset["settings"] as? Map<*, *> ?: return@read null
                FlatSettings.Preset(id, display, flatSettings(packs, file, settings))
            }
        }
        resolve(VISIBLE_TAG, packs.tags(FLAT_PRESETS, vanilla), presets.keys).orEmpty().mapNotNull(presets::get)
    }

    /** The settings of the world preset `flat`, a pack's own in place of the vanilla one. */
    fun flat(enabled: List<String>): FlatSettings = read(enabled) { packs ->
        val file = packs.entries(PRESETS)[WorldCreation.FLAT] ?: return@read null
        packs.read(file) { preset ->
            val overworld = (preset["dimensions"] as? Map<*, *>)?.get(WorldCreation.OVERWORLD) as? Map<*, *>
            val generator = overworld?.get("generator") as? Map<*, *>
            flatSettings(packs, file, generator?.get("settings") as? Map<*, *> ?: return@read null)
        }
    } ?: FlatSettings.default()

    /** The dimensions of the customizable world presets the enabled packs replace. */
    fun presets(enabled: List<String>): Map<ResourceLocation, Map<String, Map<*, *>>> = read(enabled) { packs ->
        val files = packs.entries(PRESETS)
        val presets = HashMap<ResourceLocation, Map<String, Map<*, *>>>()
        for (id in listOf(WorldCreation.FLAT, WorldCreation.SINGLE_BIOME)) packs.read(files[id] ?: continue) { WorldGenSettings.dimensions(it["dimensions"]) }?.let { presets[id] = it }
        presets
    }

    private fun flatSettings(packs: DataPacks, file: PackResource, settings: Map<*, *>) = WorldCreation.flat(settings) { packs.warn(file, "Some flat generator settings could not be read") }

    fun data(enabled: List<String>) = Data(worldTypes(enabled), biomes(enabled), flatPresets(enabled), flat(enabled), presets(enabled))

    /** The dimension definitions of the enabled packs. */
    fun dimensions(enabled: List<String>): Map<String, Map<*, *>> = read(enabled) { packs ->
        val result = LinkedHashMap<String, Map<*, *>>()
        for ((id, file) in packs.entries(DIMENSIONS)) packs.read(file) { dimension -> dimension.takeIf(::hasGenerator) }?.let { result[id.toString()] = it }
        result
    }

    fun defaultDimensions(enabled: List<String>): Map<String, Map<*, *>> {
        val preset = read(enabled) { packs ->
            packs.entries(PRESETS)[WorldCreation.NORMAL]?.let { file -> packs.read(file) { WorldGenSettings.dimensions(it["dimensions"]) } }
        }
        return (preset ?: CreationFiles.normal) + dimensions(enabled)
    }

    /** A data-driven registry entry from a non-vanilla/non-feature pack, or dimensions that are not vanilla-like. */
    fun unstable(enabled: List<String>, dimensions: Map<String, Map<*, *>>? = null): Boolean {
        val registry = read(enabled.filter { it != PackSources.FOLDER_PREFIX + CreationFiles.BIOME_PACK }) { packs -> DataPacks.WORLD.any { packs.entries(it).isNotEmpty() } }
        return registry || (dimensions != null && !WorldCreation.vanillaLike(dimensions))
    }

    /** The file of a folder pack, null for other packs. */
    private fun file(id: String): Path? {
        val root = folder ?: return null
        if (!id.startsWith(PackSources.FOLDER_PREFIX)) return null
        val source = repository[id]?.source
        if (source == PackSource.BUILT_IN || source == PackSource.FEATURE) return null
        return root.resolve(id.removePrefix(PackSources.FOLDER_PREFIX))
    }

    private fun missing(id: String) = file(id)?.let { PackSources.readMetadata(it, PackType.DATA) == null } == true

    /** Opens the folder packs of [enabled] with their overlays and filters for [read]; one that does not open is left out. */
    private fun <T> read(enabled: List<String>, read: (DataPacks) -> T): T {
        val stack = PackStack(enabled.mapNotNull { id ->
            val file = file(id) ?: return@mapNotNull null
            val metadata = PackSources.readMetadata(file, PackType.DATA) ?: PackMetadata("", FormatRange.UNKNOWN, type = PackType.DATA)
            try {
                StackedPack(PackResourcesOpener.open(file, metadata), metadata.filter)
            } catch (_: IOException) {
                null
            }
        })
        try {
            return read(DataPacks(stack, vanilla(enabled), unreadableEntries))
        } finally {
            stack.close()
        }
    }

    /** The world generation data the screens offer. */
    class Data(
        val types: WorldCreation.Types = WorldCreation.Types.DEFAULT,
        val biomes: List<ResourceLocation> = FlatSettings.biomes,
        val flatPresets: List<FlatSettings.Preset> = FlatSettings.PRESETS,
        val flat: FlatSettings = FlatSettings.default(),
        val presets: Map<ResourceLocation, Map<String, Map<*, *>>> = emptyMap(),
    )

    companion object {
        private val NORMAL_TAG = minecraft("normal")
        private val EXTENDED_TAG = minecraft("extended")
        private val VISIBLE_TAG = minecraft("visible")

        private fun builtIn(id: String, title: Any, description: Any, source: PackSource, position: PackPosition, feature: ResourceLocation) =
            Pack(id, title, source, false, position, false, KnownPack("minecraft", id, PackSources.GAME_VERSION), PackMetadata(description, FormatRange(PackType.DATA.game, PackType.DATA.game), features = setOf(feature.toString()), type = PackType.DATA)) { EMPTY }

        private val EMPTY = object : PackResources {
            override val name get() = "builtin"
            override val namespaces get() = emptySet<String>()
            override fun root(file: String): ByteArray? = null
            override fun read(namespace: String, path: String): ByteArray? = null
            override fun list(namespace: String, directory: String) = emptyList<String>()
        }

        private fun hasGenerator(dimension: Map<*, *>?) =
            FlatSettings.readIdentifier((dimension?.get("generator") as? Map<*, *>)?.get("type")) != null

        /** The [presets] of [tag] in tag order; null when the tag is missing, contains itself or lacks a required entry. */
        private fun resolve(tag: ResourceLocation, tags: Map<ResourceLocation, List<TagEntry>>, presets: Set<ResourceLocation>, parents: Set<ResourceLocation> = emptySet()): Set<ResourceLocation>? {
            if (tag in parents) return null
            val result = LinkedHashSet<ResourceLocation>()
            for (entry in tags[tag] ?: return null) {
                val found = if (entry.tag) resolve(entry.id, tags, presets, parents + tag) else setOf(entry.id).takeIf { entry.id in presets }
                if (found != null) result += found else if (entry.required) return null
            }
            return result
        }
    }
}
