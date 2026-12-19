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
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipFile
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile

/** The data pack repository of world creation (spec ui/world-create statements 52, 57 to 63 and 77): vanilla, the feature packs and the temporary folder's packs. */
class CreationPacks(val folder: Path?, detector: PackDetector? = null) {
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
    fun select(enabled: List<String>, current: DataConfiguration) = DataConfiguration(enabled, ids.filter { it !in enabled }, current.features)

    /** Statement 52: the feature packs in id order. */
    val featurePacks: List<Pack> get() = repository.available.values.filter { it.source == PackSource.FEATURE }

    /** Statement 55: [enabled] without feature packs, then the switched-on ones ([on]) in reverse listing order. */
    fun experiments(enabled: List<String>, on: Set<String>): List<String> {
        val features = featurePacks.map { it.id }
        return enabled.filter { it !in features } + features.filter { it in on }.reversed()
    }

    /** Statement 61: the selected packs request a feature beyond vanilla. */
    fun experimental(enabled: List<String>) = enabled.flatMap { features(it) }.any { it != FeatureFlags.VANILLA }

    /** Statement 62: the configuration the packs load with in creation mode; LibreBlock does not load them, so validation always succeeds. */
    fun reload(selection: DataConfiguration): DataConfiguration {
        val enabled = selection.enabled.filter { it in repository.available }.toMutableList()
        for (id in ids) if (id !in enabled && id !in selection.disabled && automatic(id)) enabled += id
        if (enabled.isEmpty()) enabled += WorldCreation.VANILLA
        return DataConfiguration(enabled, ids.filter { it !in enabled }, enabled.flatMapTo(LinkedHashSet()) { features(it) })
    }

    /** The dimension definitions of the enabled packs, later packs overriding earlier ones. */
    fun dimensions(enabled: List<String>): Map<String, Map<*, *>> {
        val result = LinkedHashMap<String, Map<*, *>>()
        for (pack in folderPacks(enabled)) readDimensions(pack)?.let { result.putAll(it) }
        return result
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

    companion object {
        private val REGISTRIES = SyncedRegistries.IDS.map { it.path }.toSet() + setOf("dimension", "dimension_type")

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
        fun registryEntry(path: String): Boolean {
            val parts = path.removePrefix("/").split('/')
            if (parts.size < 4 || parts[0] != "data" || !path.endsWith(".json")) return false
            return parts[2] == "worldgen" || parts[2] in REGISTRIES
        }

        fun registryEntries(pack: Path): Boolean = scanPack(pack) { name, _ -> registryEntry(name) }?.any { it } ?: false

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
                        read(entry.name) { zip.getInputStream(entry).readBytes() }
                    }.toList()
                }
            } else {
                emptyList()
            }
        } catch (_: Exception) {
            null
        }

        private fun dimensionId(path: String): String? {
            val parts = path.removePrefix("/").split('/')
            if (parts.size != 5 || parts[0] != "data" || parts[2] != "worldgen" || parts[3] != "dimension" || !parts[4].endsWith(".json")) return null
            return "${parts[1]}:${parts[4].removeSuffix(".json")}"
        }

        private fun readDimensions(pack: Path): Map<String, Map<*, *>>? = scanPack(pack) { name, bytes ->
            val id = dimensionId(name) ?: return@scanPack null
            val value = Jackson.MAPPER.readValue(bytes(), Map::class.java) as? Map<*, *> ?: return@scanPack null
            id to value
        }?.let { entries ->
            val result = LinkedHashMap<String, Map<*, *>>()
            for (entry in entries) if (entry != null) result[entry.first] = entry.second
            result
        }
    }
}
