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
import org.libreblock.assets.pack.PackResources
import org.libreblock.assets.pack.PackSource
import org.libreblock.assets.pack.PackSourceProvider
import org.libreblock.assets.pack.PackSources
import org.libreblock.assets.pack.PackText
import org.libreblock.assets.pack.PackType
import org.libreblock.data.registries.FeatureFlags
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.synced.SyncedRegistries
import org.libreblock.singleplayer.creation.WorldCreation.DataConfiguration
import org.libreblock.util.json.Jackson
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile

/** The data pack repository of world creation (spec ui/world-create statements 52, 57 to 63 and 77): vanilla, the feature packs and the temporary folder's packs. */
class CreationPacks(val folder: Path?, detector: PackDetector? = null) {
    private val unreadableEntries = ConcurrentHashMap.newKeySet<Pair<Path, String>>()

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
    fun biomes(enabled: List<String>): List<ResourceLocation> {
        val biomes = LinkedHashSet<ResourceLocation>()
        if (vanilla(enabled)) biomes += FlatSettings.biomes
        for (pack in folderPacks(enabled)) scanPack(pack) { name, _ -> entryId(name, "worldgen/biome") }?.filterNotNullTo(biomes)
        return biomes.toList()
    }

    /**
     * Checks the registry files and the references needed to keep the current world settings.
     * Registry schemas are checked by the server when it loads the packs.
     */
    fun valid(enabled: List<String>, biome: ResourceLocation? = null, structureSets: List<String> = emptyList()): Boolean {
        val entries = HashMap<String, Boolean>()
        val sets = HashSet<String>()
        for (pack in folderPacks(enabled)) {
            scanPack(pack) { name, bytes ->
                if (registryEntry(name)) entries[name] = validEntry(name, bytes)
                entryId(name, STRUCTURE_SETS)?.let { sets += it.toString() }
                entryId(name, "tags/$STRUCTURE_SETS")?.let { sets += "#$it" }
            } ?: return false
        }
        // the vanilla structure sets are not listed, any id of their namespace passes
        if (structureSets.map(FlatSettings::structureSet).any { it !in sets && !(vanilla(enabled) && it.removePrefix("#").startsWith("minecraft:")) }) return false
        if (false in entries.values) return false
        if (!vanilla(enabled) && entries.keys.none { entryId(it, PRESETS) != null }) return false
        val biomes = biomes(enabled)
        return biomes.isNotEmpty() && (biome == null || biome in biomes)
    }

    /** The world types of the enabled packs: the presets of the tags `normal` and `extended`, with every preset and the normal list in place of a missing or empty tag. */
    fun worldTypes(enabled: List<String>): WorldCreation.Types {
        val presets = LinkedHashSet<ResourceLocation>()
        val tags = HashMap<ResourceLocation, List<TagEntry>>()
        if (vanilla(enabled)) {
            presets += WorldCreation.ALTERNATE_TYPES // the vanilla registry order is not known, the tag order stands in
            tags[NORMAL_TAG] = WorldCreation.DEFAULT_TYPES.map { TagEntry(it) }
            tags[EXTENDED_TAG] = listOf(TagEntry(NORMAL_TAG, tag = true), TagEntry(WorldCreation.DEBUG))
        }
        val added = HashSet<ResourceLocation>()
        scanRegistry(enabled, PRESETS, tags) { id, _, _, _ -> added += id }
        presets += added.sortedBy { it.toString() }
        val normal = resolve(NORMAL_TAG, tags, presets).orEmpty().ifEmpty { presets }.toList()
        return WorldCreation.Types(normal, resolve(EXTENDED_TAG, tags, presets).orEmpty().ifEmpty { normal }.toList())
    }

    /** The superflat presets of the enabled packs in the order of the tag `visible`. */
    fun flatPresets(enabled: List<String>): List<FlatSettings.Preset> {
        val presets = LinkedHashMap<ResourceLocation, FlatSettings.Preset?>()
        val tags = HashMap<ResourceLocation, List<TagEntry>>()
        if (vanilla(enabled)) {
            FlatSettings.PRESETS.associateByTo(presets) { it.id }
            tags[VISIBLE_TAG] = presets.keys.map { TagEntry(it) }
        }
        scanRegistry(enabled, FLAT_PRESETS, tags) { id, pack, name, bytes ->
            // Keep the id for tag resolution even when the screen cannot display the preset.
            presets.putIfAbsent(id, null)
            readEntry(pack, name, bytes) { preset ->
                val display = FlatSettings.readIdentifier(preset["display"]) ?: return@readEntry null
                val settings = preset["settings"] as? Map<*, *> ?: return@readEntry null
                FlatSettings.Preset(id, display, flatSettings(pack, name, settings))
            }?.let { presets[id] = it }
        }
        return resolve(VISIBLE_TAG, tags, presets.keys).orEmpty().mapNotNull(presets::get)
    }

    /** The settings of the world preset `flat`, a pack's own in place of the vanilla one. */
    fun flat(enabled: List<String>): FlatSettings {
        var flat = FlatSettings.default()
        for (pack in folderPacks(enabled)) scanPack(pack) { name, bytes ->
            if (entryId(name, PRESETS) != WorldCreation.FLAT) return@scanPack
            readEntry(pack, name, bytes) { preset ->
                val overworld = (preset["dimensions"] as? Map<*, *>)?.get(WorldCreation.OVERWORLD) as? Map<*, *>
                val generator = overworld?.get("generator") as? Map<*, *>
                val settings = generator?.get("settings") as? Map<*, *> ?: return@readEntry null
                flatSettings(pack, name, settings)
            }?.let { flat = it }
        }
        return flat
    }

    private fun flatSettings(pack: Path, name: String, settings: Map<*, *>) =
        WorldCreation.flat(settings) { warnUnreadable(pack, name, "Some flat generator settings could not be read") }

    fun data(enabled: List<String>) = Data(worldTypes(enabled), biomes(enabled), flatPresets(enabled), flat(enabled))

    /** Passes the entries of [registry] in the enabled folder packs to [entry] and adds its tags to [tags]. */
    private fun scanRegistry(enabled: List<String>, registry: String, tags: MutableMap<ResourceLocation, List<TagEntry>>, entry: (ResourceLocation, Path, String, () -> ByteArray) -> Unit) {
        for (pack in folderPacks(enabled)) scanPack(pack) { name, bytes ->
            entryId(name, registry)?.let { entry(it, pack, name, bytes) }
            val tag = entryId(name, "tags/$registry") ?: return@scanPack
            val (replace, entries) = readEntry(pack, name, bytes, ::tagFile) ?: return@scanPack
            tags[tag] = if (replace) entries else tags[tag].orEmpty() + entries
        }
    }

    /** The dimension definitions of the enabled packs, later packs overriding earlier ones. */
    fun dimensions(enabled: List<String>): Map<String, Map<*, *>> {
        val result = LinkedHashMap<String, Map<*, *>>()
        for (pack in folderPacks(enabled)) scanPack(pack) { name, bytes ->
            val id = entryId(name, DIMENSIONS) ?: return@scanPack
            readEntry(pack, name, bytes) { dimension -> dimension.takeIf(::hasGenerator) }?.let { result[id.toString()] = it }
        }
        return result
    }

    private fun <T : Any> readEntry(pack: Path, name: String, bytes: () -> ByteArray, decode: (Map<*, *>) -> T?): T? = try {
        val value = json(bytes) as? Map<*, *> ?: throw IllegalArgumentException("Expected a JSON object")
        decode(value) ?: throw IllegalArgumentException("Missing or unsupported fields")
    } catch (error: Exception) {
        warnUnreadable(pack, name, error.message ?: error.javaClass.simpleName)
        null
    }

    private fun warnUnreadable(pack: Path, name: String, reason: String) {
        if (unreadableEntries.add(pack to name)) Log.log(LogMessageType.ASSETS, LogLevels.WARN) {
            "Could not read all world creation data from $name in ${pack.fileName}: $reason"
        }
    }

    /** A data-driven registry entry from a non-vanilla/non-feature pack, or dimensions that are not vanilla-like. */
    fun unstable(enabled: List<String>, dimensions: Map<String, Map<*, *>>? = null): Boolean {
        val registry = folderPacks(enabled, skipBiomePack = true).any(::registryEntries)
        return registry || (dimensions != null && !WorldCreation.vanillaLike(dimensions))
    }

    private fun folderPacks(enabled: List<String>, skipBiomePack: Boolean = false): Sequence<Path> {
        val root = folder ?: return emptySequence()
        return enabled.asSequence().mapNotNull { id ->
            if (!id.startsWith(PackSources.FOLDER_PREFIX)) return@mapNotNull null
            val source = repository[id]?.source
            if (source == PackSource.BUILT_IN || source == PackSource.FEATURE) return@mapNotNull null
            if (skipBiomePack && id == PackSources.FOLDER_PREFIX + CreationFiles.BIOME_PACK) return@mapNotNull null
            root.resolve(id.removePrefix(PackSources.FOLDER_PREFIX))
        }
    }

    /** The world generation data the screens offer. */
    class Data(
        val types: WorldCreation.Types = WorldCreation.Types.DEFAULT,
        val biomes: List<ResourceLocation> = FlatSettings.biomes,
        val flatPresets: List<FlatSettings.Preset> = FlatSettings.PRESETS,
        val flat: FlatSettings = FlatSettings.default(),
    )

    private class TagEntry(val id: ResourceLocation, val tag: Boolean = false, val required: Boolean = true)

    companion object {
        private const val PRESETS = "worldgen/world_preset"
        private const val FLAT_PRESETS = "worldgen/flat_level_generator_preset"
        private const val STRUCTURE_SETS = "worldgen/structure_set"
        private const val DIMENSIONS = "dimension"
        private val NORMAL_TAG = minecraft("normal")
        private val EXTENDED_TAG = minecraft("extended")
        private val VISIBLE_TAG = minecraft("visible")
        private val REGISTRIES = SyncedRegistries.IDS.map { it.path }.toSet() + DIMENSIONS

        private fun builtIn(id: String, title: Any, description: Any, source: PackSource, position: PackPosition, feature: ResourceLocation) =
            Pack(id, title, source, false, position, false, KnownPack("minecraft", id, PackSources.GAME_VERSION), PackMetadata(description, FormatRange(PackType.DATA.game, PackType.DATA.game), features = setOf(feature.toString()), type = PackType.DATA)) { EMPTY }

        private val EMPTY = object : PackResources {
            override val name get() = "builtin"
            override val namespaces get() = emptySet<String>()
            override fun root(file: String): ByteArray? = null
            override fun read(namespace: String, path: String): ByteArray? = null
            override fun list(namespace: String, directory: String) = emptyList<String>()
        }

        /** Whether an entry path names a file of a data-driven registry: `data/<namespace>/<registry>/…​.json`. */
        private fun registryEntry(path: String): Boolean {
            val parts = path.removePrefix("/").split('/', limit = 4)
            return parts.size == 4 && parts[0] == "data" && path.endsWith(".json") && (parts[2] == "worldgen" || parts[2] in REGISTRIES)
        }

        private fun registryEntries(pack: Path): Boolean = scanPack(pack) { name, _ -> registryEntry(name) }?.any { it } ?: false

        private fun <T> scanPack(pack: Path, read: (name: String, bytes: () -> ByteArray) -> T): List<T>? = try {
            if (pack.isDirectory()) {
                Files.walk(pack).use { files ->
                    files.filter { it.isRegularFile() }.map { file ->
                        read(pack.relativize(file).toString().replace('\\', '/')) { Files.readAllBytes(file) }
                    }.toList()
                }
            } else if (Files.isRegularFile(pack)) {
                ZipFile(pack.toFile()).use { zip ->
                    zip.entries().asSequence().filter { !it.isDirectory }.map { entry ->
                        read(entry.name) { zip.getInputStream(entry).use { it.readBytes() } }
                    }.toList()
                }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }

        /** The id of the entry of [registry] in the file `data/<namespace>/<registry>/<path>.json`, null for other files. */
        private fun entryId(file: String, registry: String): ResourceLocation? {
            val parts = file.split('/', limit = 3)
            if (parts.size < 3 || parts[0] != "data" || !parts[2].startsWith("$registry/") || !file.endsWith(".json")) return null
            return FlatSettings.readIdentifier("${parts[1]}:${parts[2].removePrefix("$registry/").removeSuffix(".json")}")
        }

        private fun json(bytes: () -> ByteArray): Any? = Jackson.STRICT.readValue(bytes(), Any::class.java)

        private fun validEntry(file: String, bytes: () -> ByteArray): Boolean = try {
            val value = json(bytes)
            entryId(file, DIMENSIONS) == null || hasGenerator(value as? Map<*, *>)
        } catch (_: Exception) {
            false
        }

        private fun hasGenerator(dimension: Map<*, *>?) =
            FlatSettings.readIdentifier((dimension?.get("generator") as? Map<*, *>)?.get("type")) != null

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
