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
package org.libreblock.assets.pack.server

import de.bixilon.kutil.json.JsonObject
import org.libreblock.assets.pack.ResourceFilter
import org.libreblock.assets.util.InputStreamUtil.readJson
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.gui.rendering.textures.atlas.SpriteSource
import org.libreblock.protocol.via.ViaTranslation

/**
 * The block and item files of a pack that were renamed after its release, as [steps], the oldest first; paths are those of the namespace `minecraft`.
 * The names come from the Minecraft Wiki: `util/data/renamed_files.py` builds both tables.
 * Files are read with today's names in them ([content]), as they also name textures of the default pack. The pack's own textures can be read under their old names too:
 * atlases make names of sprites from those of files.
 */
class RenamedFiles private constructor(private val steps: List<Step>) {
    val isEmpty get() = steps.isEmpty()

    /** [directories]: old to new, both with a slash at the end. [names]: new directory to old name to new name. */
    private class Step(private val directories: Map<String, String>, private val names: Map<String, Map<String, String>>) {
        private val sources = names.mapValues { (_, names) -> names.entries.groupBy({ it.value }, { it.key }) }

        fun current(path: String): String {
            val (old, new) = directories.entries.find { path.startsWith(it.key) } ?: return path
            val file = path.substring(old.length)
            val name = file.substringBefore('.')
            return new + (names.getValue(new)[name] ?: name) + file.substring(name.length)
        }

        /** Packs may have files where the directory is today as well, these come last. */
        fun old(paths: List<String>) = paths.flatMap(::old) + paths.filter { path -> directories.any { (old, new) -> old != new && path.startsWith(new) } }

        private fun old(path: String): List<String> {
            val (old, new) = directories.entries.find { path.startsWith(it.value) } ?: return listOf(path)
            val file = path.substring(new.length)
            val name = file.substringBefore('.')
            val previous = (sources.getValue(new)[name] ?: emptyList()) + listOfNotNull(name.takeIf { it !in names.getValue(new) })
            return previous.map { old + it + file.substring(name.length) }
        }

        /** Old to new path of every file, without extensions. */
        fun files() = directories.flatMap { (old, new) -> names.getValue(new).map { (name, today) -> old + name to new + today } }

        fun without(directory: String) = Step(directories - directory, names)
    }

    /** Where the pack's file [path] is today. */
    fun current(path: String) = steps.fold(path) { name, step -> step.current(name) }

    /** The names the file [path] may have in the pack, the likeliest first; [path] is a name of today, or for textures also an old one. */
    fun old(path: String): List<String> {
        val names = steps.foldRight(listOf(path)) { step, names -> step.old(names) }
        return (if (path.startsWith(TEXTURES)) names + path else names).distinct()
    }

    /** Old path to that of today of every renamed file, without extensions. */
    private val files by lazy { steps.flatMapIndexed { index, step -> step.files().map { (old, new) -> old to steps.drop(index + 1).fold(new) { name, next -> next.current(name) } } } }

    /** Matches today's names of the [names] (old to new) that [pattern] matches only by their old ones; null without any. */
    private fun today(pattern: Regex, names: List<Pair<String, String>>): String? {
        val missed = names.filter { (old, new) -> pattern.containsMatchIn(old) && !pattern.containsMatchIn(new) }
        return if (missed.isEmpty()) null else missed.joinToString("|", "^(", ")$") { it.second.replace(".", "\\.") }
    }

    /** The filter of the pack's `pack.mcmeta`, which also hides the renamed files by their names of today. */
    fun filter(filter: ResourceFilter): ResourceFilter {
        val names = files.flatMap { (old, new) -> (if (old.startsWith(TEXTURES)) listOf(".png", ".png.mcmeta") else listOf(".json")).map { old + it to new + it } }
        return ResourceFilter(filter.entries + filter.entries.mapNotNull { (namespace, path) ->
            if (path == null || namespace?.containsMatchIn(Namespaces.MINECRAFT) == false) return@mapNotNull null
            today(path, names)?.let { Regex(MINECRAFT) to Regex(it) }
        })
    }

    /** The JSON file [path] (its name of today) with today's names of the models and textures it uses; [has] knows the files of its pack. */
    @Suppress("UNCHECKED_CAST")
    fun content(path: String, json: JsonObject, has: (String) -> Boolean = { false }): JsonObject = when {
        path.startsWith("models/") -> model(json)
        path.startsWith("font/") -> each(json, "providers") { provider -> listOf(if (provider["type"] == "bitmap") rename(provider, "file") else provider) }
        path.startsWith("atlases/") -> each(json, "sources") { source(it, has) }
        path.startsWith("items/") || path.startsWith("blockstates/") -> definition(null, json) as JsonObject
        else -> json
    }

    private fun model(model: JsonObject): JsonObject {
        val result = HashMap(model)
        model["parent"]?.let { result["parent"] = reference(it, "models/") }
        (model["textures"] as? Map<*, *>)?.let { textures -> result["textures"] = textures.mapValues { (_, value) -> if (value is Map<*, *>) value.mapValues { if (it.key == "sprite") reference(it.value, "textures/") else it.value } else reference(value, "textures/") } }
        (model["overrides"] as? List<*>)?.let { overrides ->
            result["overrides"] = overrides.map { override -> (override as? Map<*, *>)?.mapValues { if (it.key == "model") reference(it.value, "models/") else it.value } ?: override }
        }
        return result
    }

    private fun each(json: JsonObject, key: String, rename: (Map<*, *>) -> List<Any?>): JsonObject {
        val list = json[key] as? List<*> ?: return json
        return json + (key to list.flatMap { if (it is Map<*, *>) rename(it) else listOf(it) })
    }

    private fun rename(json: Map<*, *>, vararg keys: String) = json.mapValues { (key, value) -> if (key in keys) reference(value, TEXTURES) else value }

    /** The sprites get the names the models then ask for. */
    private fun source(source: Map<*, *>, has: (String) -> Boolean): List<Map<*, *>> = when (source["type"].toString().removePrefix("minecraft:")) {
        "single" -> listOf(rename(source, "resource", "sprite"))
        "unstitch" -> listOf(rename(source, "resource") + ("regions" to (source["regions"] as? List<*>)?.map { if (it is Map<*, *>) rename(it, "sprite") else it }))
        // Its sprites are named after the texture, models ask for those by the old name.
        "paletted_permutations" -> {
            val names = (source["textures"] as? List<*>)?.map { it to reference(it, TEXTURES) }
            val renamed = names?.filter { (old, today) -> old != today }?.toMap() ?: emptyMap()
            listOf(source + ("textures" to names?.flatMap { (old, today) -> listOf(today, old).distinct() }) + if (renamed.isEmpty()) emptyMap() else mapOf(SpriteSource.PalettedPermutations.RENAMED to renamed))
        }
        "directory" -> listOf(source) + moved(source, has)
        "filter" -> listOfNotNull(source, hidden(source["pattern"] as? Map<*, *>)?.let { mapOf("type" to "minecraft:filter", "pattern" to mapOf("namespace" to MINECRAFT, "path" to it)) })
        else -> listOf(source)
    }

    /** The files of a directory whose sprites get renamed names only from its prefix, once more under the names of today. */
    private fun moved(source: Map<*, *>, has: (String) -> Boolean): List<Map<*, *>> {
        val directory = "${source["source"] as? String ?: return emptyList()}/"
        val prefix = source["prefix"] as? String ?: return emptyList()
        if (prefix == directory) return emptyList()
        fun file(sprite: String) = sprite.startsWith(prefix) && has("$TEXTURES$directory${sprite.removePrefix(prefix)}.png")
        return files.mapNotNull { (old, new) ->
            if (!old.startsWith(TEXTURES)) return@mapNotNull null
            val sprite = old.removePrefix(TEXTURES)
            val today = new.removePrefix(TEXTURES)
            if (file(sprite) && !file(today)) mapOf("type" to "minecraft:single", "resource" to directory + sprite.removePrefix(prefix), "sprite" to today) else null
        }
    }

    private fun hidden(pattern: Map<*, *>?): String? {
        val path = pattern?.get("path") as? String ?: return null
        if ((pattern["namespace"] as? String)?.let { Regex(it).containsMatchIn(Namespaces.MINECRAFT) } == false) return null
        return today(Regex(path), files.filter { it.first.startsWith(TEXTURES) }.map { (old, new) -> old.removePrefix(TEXTURES) to new.removePrefix(TEXTURES) })
    }

    private fun definition(key: Any?, value: Any?): Any? = when (value) {
        is Map<*, *> -> value.mapValues { definition(it.key, it.value) }
        is List<*> -> value.map { definition(null, it) }
        else -> if (key == "model" || key == "base") reference(value, "models/") else value
    }

    private fun reference(name: Any?, type: String): Any? {
        if (name !is String) return name
        val path = name.removePrefix("minecraft:")
        if (':' in path || path.startsWith('#')) return name
        val today = current(type + path).removePrefix(type)
        return if (today == path) name else today
    }

    companion object {
        private const val FLATTENING = "1.13"
        private const val BLOCK_STATES = "blockstates/"
        private const val TEXTURES = "textures/"
        private const val MINECRAFT = "^minecraft$"

        /** 1.13 also moved the directories of the textures. */
        private val flattening by lazy {
            step(read("flattened_files"), mapOf("textures/block/" to "textures/blocks/", "textures/item/" to "textures/items/"))
        }
        private val later by lazy { read<Map<String, Map<String, Map<String, String>>>>("renamed_files").mapValues { step(it.value) } }

        private inline fun <reified T> read(name: String): T = RenamedFiles::class.java.getResourceAsStream("/assets/libreblock/mapping/$name.json")!!.readJson()

        private fun step(names: Map<String, Map<String, String>>, moved: Map<String, String> = emptyMap()): Step {
            val directories = names.mapKeys { "${it.key}/" }
            return Step(directories.keys.associateBy { moved[it] ?: it }, directories)
        }

        /** What was renamed after the release a server speaking [protocol] runs. Block states of before 1.13 have another format, they stay as they are. */
        fun since(protocol: Int): RenamedFiles {
            if (!ViaTranslation.supports(protocol)) return RenamedFiles(emptyList())
            fun older(release: String) = protocol < ViaTranslation.protocol(release)!!
            val steps = later.filterKeys(::older).values
            return RenamedFiles(if (older(FLATTENING)) listOf(flattening) + steps.map { it.without(BLOCK_STATES) } else steps.toList())
        }
    }
}
