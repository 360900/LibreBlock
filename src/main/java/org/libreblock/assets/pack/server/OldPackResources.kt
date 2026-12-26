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
import org.libreblock.assets.pack.PackResource
import org.libreblock.assets.pack.PackResources
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.models.item.OldItemDefinition
import org.libreblock.util.json.Jackson
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

/**
 * The pack of a server of an older release in today's layout: [renamed] files have their names of today. With [overrides] (before 1.21.4) its item models choose
 * other models with their `overrides`: each gets an item definition (see [OldItemDefinition]), and the textures of the item models join the items atlas,
 * wherever the pack keeps them. [namedModels]: whether stacks can name any item model of the pack (1.21.2).
 */
class OldPackResources(private val pack: PackResources, private val renamed: RenamedFiles, private val overrides: Boolean, private val namedModels: Boolean, private var bytesLeft: Long = MAX_BYTES, private var overridesLeft: Int = MAX_OVERRIDES, private var texturesLeft: Int = MAX_TEXTURES) : PackResources {
    /** Every model that was asked for, null for one the pack does not have or that is unreadable. */
    private val models = HashMap<ResourceLocation, Model?>()
    private var warned = false

    override val name get() = pack.name
    override val namespaces get() = pack.namespaces?.let { if (atlas == null) it else it + Namespaces.MINECRAFT }

    override fun root(file: String) = pack.root(file)

    override fun close() = pack.close()

    override fun has(namespace: String, path: String) = stored(namespace, path) != null || when {
        !overrides -> false
        isAtlas(namespace, path) -> atlas != null
        else -> definitionModel(namespace, path)?.let(::model) != null
    }

    override fun read(namespace: String, path: String): ByteArray? {
        val stored = stored(namespace, path) ?: return when {
            !overrides -> null
            isAtlas(namespace, path) -> atlas
            else -> definitionModel(namespace, path)?.let(::definition)
        }
        val data = pack.read(namespace, stored) ?: return null
        if (renamed.isEmpty || !path.endsWith(JSON) || REFERRING.none(path::startsWith)) return data
        return try {
            val json = data.inputStream().readJsonObject()
            val content = renamed.content(path, json) { pack.has(namespace, it) }
            if (content == json) data else Jackson.MAPPER.writeValueAsBytes(content)
        } catch (_: Exception) {
            data // the loader reports it
        }
    }

    override fun list(namespace: String, directory: String): List<String> {
        val files = LinkedHashSet<String>()
        if (renamed.isEmpty || namespace != Namespaces.MINECRAFT) {
            files += pack.list(namespace, directory)
        } else {
            val start = if (directory.isEmpty()) "" else "$directory/"
            for (file in pack.list(namespace, directory.substringBefore('/'))) {
                val today = renamed.current(file)
                files += today
                if (file.startsWith(TEXTURES) && file.substringBeforeLast('/') == today.substringBeforeLast('/')) files += file
            }
            files.removeIf { !it.startsWith(start) || (it.endsWith(PackResource.METADATA) && !has(namespace, it)) }
        }
        if (overrides && (directory == "items" || directory.startsWith(ITEMS))) files += definitions(namespace, directory)
        return files.toList()
    }

    private fun definitions(namespace: String, directory: String): List<String> {
        if (!namedModels && namespace != Namespaces.MINECRAFT) return emptyList()
        return list(namespace, ITEM_MODELS.removeSuffix("/")).filter { it.endsWith(JSON) }.map { ITEMS + it.removePrefix(ITEM_MODELS) }.filter {
            it.startsWith("$directory/") && (namedModels || it.indexOf('/', ITEMS.length) < 0)
        }
    }

    /** The name of [path] in the pack; metadata belongs to the image that is used. */
    private fun stored(namespace: String, path: String) = named(namespace, path) ?: legacyPalette(namespace, path)

    internal fun isPaletteAlias(namespace: String, path: String) = legacyPalette(namespace, path) != null && named(namespace, path) == null

    private fun legacyPalette(namespace: String, path: String) =
        if (renamed.isEmpty || !path.startsWith(PALETTES)) null else named(namespace, TEXTURES + path.removePrefix(PALETTES))

    private fun named(namespace: String, path: String): String? {
        if (renamed.isEmpty || namespace != Namespaces.MINECRAFT) return path.takeIf { pack.has(namespace, it) }
        if (path.endsWith(PackResource.METADATA)) {
            named(namespace, path.removeSuffix(PackResource.METADATA))?.let { image -> return (image + PackResource.METADATA).takeIf { pack.has(namespace, it) } }
        }
        return renamed.old(path).firstOrNull { pack.has(namespace, it) }
    }

    private fun isAtlas(namespace: String, path: String) = namespace == Namespaces.MINECRAFT && path == ATLAS

    /** The item model the item definition [path] is made of. */
    private fun definitionModel(namespace: String, path: String) = if (path.startsWith(ITEMS) && path.endsWith(JSON)) ResourceLocation(namespace, "item/" + path.removePrefix(ITEMS).removeSuffix(JSON)) else null

    private class Override(val predicate: Map<*, *>, val model: ResourceLocation)

    /** What the definitions and the atlas need of a model file. [builtin]: drawn by code, it has no shape of its own. */
    private class Model(val parent: ResourceLocation?, val builtin: Boolean, val textures: List<ResourceLocation>, val overrides: List<Override>) {
        /** Set together, for the model with its parents. */
        var resolved = false
        var special = false
        var mixed = false
    }

    /** [id] with [Model.special] and [Model.mixed] set; every file is read once. */
    @Synchronized
    private fun model(id: ResourceLocation): Model? {
        val chain = LinkedHashSet<Model>()
        var next: Model? = load(id) ?: return null
        while (next != null && !next.resolved && chain.add(next)) next = next.parent?.let(::load)
        var parent = next?.takeIf { it.resolved }
        for (model in chain.toList().asReversed()) {
            model.special = model.builtin || parent?.special == true
            model.mixed = parent?.mixed == true || model.textures.any { !it.path.startsWith("block/") }
            model.resolved = true
            parent = model
        }
        return load(id)
    }

    private fun load(id: ResourceLocation): Model? {
        if (id in models) return models[id]
        return parse(id).also { models[id] = it }
    }

    private fun parse(id: ResourceLocation): Model? {
        val path = "$MODELS${id.path}$JSON"
        if (stored(id.namespace, path) == null) return null
        if (bytesLeft <= 0) return exceeded()
        val json = try {
            val data = read(id.namespace, path) ?: return null
            bytesLeft -= data.size
            data.inputStream().readJsonObject()
        } catch (_: Exception) {
            return null
        }
        val named = (json["textures"] as? Map<*, *>)?.values?.filter { !it.toString().startsWith('#') } ?: emptyList()
        val textures = if (named.size > texturesLeft) emptyList<ResourceLocation>().also { exceeded() } else named.mapNotNull(::id)
        texturesLeft -= textures.size
        val overrides = (json["overrides"] as? List<*>)?.mapNotNull { override ->
            override as? Map<*, *> ?: return@mapNotNull null
            Override(override["predicate"] as? Map<*, *> ?: emptyMap<Any, Any>(), id(override["model"]) ?: return@mapNotNull null)
        } ?: emptyList()
        val kept = if (overrides.size > overridesLeft) emptyList<Override>().also { exceeded() } else overrides
        overridesLeft -= kept.size
        val parent = json["parent"]
        return Model(id(parent), parent?.toString()?.removePrefix("minecraft:") == "builtin/entity", textures, kept)
    }

    private fun exceeded(): Model? {
        if (!warned) Log.log(LogMessageType.ASSETS, LogLevels.WARN) { "The item models of $name are too large, some keep their plain look" }
        warned = true
        return null
    }

    private fun definition(id: ResourceLocation): ByteArray? {
        val model = model(id) ?: return null
        val cases = model.overrides.map { override ->
            mapOf("predicate" to override.predicate, "model" to override.model.toString(), "own" to (model(override.model)?.special == false))
        }
        return Jackson.MAPPER.writeValueAsBytes(OldItemDefinition.of(id, cases, special = model.special))
    }

    /** Before 1.19.3 every texture a model named was usable, and items had no atlas of their own before 1.21.11. */
    private val atlas: ByteArray? by lazy {
        if (!overrides) return@lazy null
        val textures = LinkedHashSet<ResourceLocation>()
        val taken = HashSet<Model>()
        for (namespace in pack.namespaces ?: emptySet()) for (file in list(namespace, ITEM_MODELS.removeSuffix("/"))) {
            if (!file.endsWith(JSON)) continue
            val model = model(ResourceLocation(namespace, file.removePrefix(MODELS).removeSuffix(JSON))) ?: continue
            take(model, taken, textures)
            for (override in model.overrides) take(model(override.model) ?: continue, taken, textures)
        }
        if (textures.isEmpty()) return@lazy null
        Jackson.MAPPER.writeValueAsBytes(mapOf("sources" to textures.map { mapOf("type" to "minecraft:single", "resource" to it.toString()) }))
    }

    /** A model must not mix atlases: once it uses anything besides block textures, all of them and those of its parents are [taken]. */
    private fun take(model: Model, taken: MutableSet<Model>, result: MutableSet<ResourceLocation>) {
        if (!model.mixed) return
        var next: Model? = model
        while (next != null && taken.add(next)) {
            next.textures.filterTo(result) { !it.path.startsWith("item/") && (it.namespace == Namespaces.MINECRAFT || stored(it.namespace, "textures/${it.path}.png") != null) }
            next = next.parent?.let(::model)
        }
    }

    private fun id(name: Any?): ResourceLocation? = try {
        name?.let { ResourceLocation.of(it.toString()) }
    } catch (_: IllegalArgumentException) {
        null
    }

    companion object {
        private const val JSON = ".json"
        private const val MODELS = "models/"
        private const val ITEM_MODELS = "models/item/"
        private const val ITEMS = "items/"
        private const val TEXTURES = "textures/"
        private const val PALETTES = "textures/palettes/"
        private const val ATLAS = "atlases/items.json"

        /** The files that name models or textures. */
        private val REFERRING = listOf(MODELS, ITEMS, "blockstates/", "font/", "atlases/")

        /** What the models of one pack may cost in all: the text that is parsed, and what is kept of it. */
        const val MAX_BYTES = 128L shl 20
        internal const val MAX_OVERRIDES = 250_000
        internal const val MAX_TEXTURES = 500_000
    }
}
