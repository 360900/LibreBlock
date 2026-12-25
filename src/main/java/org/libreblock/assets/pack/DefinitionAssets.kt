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


package org.libreblock.assets.pack

import de.bixilon.kutil.json.JsonObject
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.minecraft.MinecraftPackFormat
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.models.item.OldItemDefinition
import org.libreblock.gui.rendering.models.loader.BlockLoader.Companion.blockId
import org.libreblock.gui.rendering.models.loader.ModelBudget
import org.libreblock.gui.rendering.models.loader.ModelElements
import org.libreblock.gui.rendering.models.loader.ModelFiles
import org.libreblock.gui.rendering.models.loader.ModelLoader.Companion.model
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.util.KUtil.toResourceLocation
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Where block states, item definitions and models are read from, for one load of [assets]; every file is parsed once.
 * The default pack's definitions use variants, models and textures of its own. Once a selected pack replaces or hides something the plain
 * definition uses, the plain one applies: the replacement would show on some variants only, or not at all.
 */
class DefinitionAssets(val assets: AssetsManager) {
    private val budget = ModelBudget()
    val own = Source(assets, budget)

    private val selected = (assets as? SessionAssetsManager)?.packs?.plain?.takeIf { it.replacesAny }?.let { PlainSource(it) }

    private val packFormat = (assets as? SessionAssetsManager)?.properties?.pack?.format ?: MinecraftPackFormat.FLATTENING

    /** Null while no selected pack replaces a definition or texture. */
    val plain: Source? get() = selected
    private val replaced = ConcurrentHashMap<ResourceLocation, Boolean>()
    private val textures = ConcurrentHashMap<ResourceLocation, Boolean>()

    operator fun get(file: ResourceLocation): Source = if (selected != null && isReplaced(file)) selected else own

    fun isReplaced(file: ResourceLocation): Boolean {
        val plain = selected ?: return false
        replaced[file]?.let { return it }
        val result = plain.view.replaces(file) || if (file.isModel) hasReplacedTexture(plain, file, 0) || losesParent(plain, file) else hasReplacedModel(plain, file)
        replaced[file] = result
        return result
    }

    private fun hasReplacedModel(plain: PlainSource, file: ResourceLocation): Boolean {
        val models = HashSet<String>()
        if (!file.path.startsWith("blockstates/")) {
            collectModels(plain.read(file).getOrNull(), models)
            return models.any { name -> isReplaced(id(name)?.model() ?: return@any false) }
        }
        for (copy in plain.copies(file)) collectModels(copy.getOrNull(), models)
        return models.any { name -> isReplaced(id(name)?.blockId(packFormat)?.model() ?: return@any false) }
    }

    /** Null for an invalid name: the loader reports it where the file is used. */
    private fun id(name: String): ResourceLocation? = try {
        name.toResourceLocation()
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun collectModels(node: Any?, models: MutableSet<String>) {
        when (node) {
            is Map<*, *> -> for ((key, value) in node) if (value is String && (key == "model" || key == "base")) models += value else collectModels(value, models)
            is Collection<*> -> for (child in node) collectModels(child, models)
        }
    }

    private fun hasReplacedTexture(plain: PlainSource, file: ResourceLocation, depth: Int): Boolean {
        if (depth > MAX_DEPTH) return false
        textures[file]?.let { return it }
        val data = plain.read(file).getOrNull() ?: return false // an unreadable file is reported by the loader too
        val own = (data["textures"] as? Map<*, *>)?.values?.any { value ->
            val name = ((value as? Map<*, *>)?.get("sprite") ?: value).toString()
            !name.startsWith('#') && id(name)?.let { plain.view.replaces(it.texture()) } == true
        } ?: false
        val result = own || data["parent"]?.toString()?.let(::id)?.let { hasReplacedTexture(plain, it.model(), depth + 1) } ?: false
        textures[file] = result
        return result
    }

    /** Whether a replaced parent of the plain model is none of the default pack's model: there the replacement would not show. */
    private fun losesParent(plain: PlainSource, file: ResourceLocation): Boolean {
        val replaced = plain.parents(file).filter { plain.view.replaces(it) }
        return replaced.isNotEmpty() && !own.parents(file).containsAll(replaced)
    }

    private fun Source.parents(file: ResourceLocation): Set<ResourceLocation> {
        val parents = LinkedHashSet<ResourceLocation>()
        var next = file
        while (true) {
            next = read(next).getOrNull()?.get("parent")?.toString()?.let(::id)?.model() ?: return parents
            if (!parents.add(next)) return parents
        }
    }

    /** The parsed files of [assets]; readers share them and must not change them. */
    open class Source(private val assets: AssetsManager, private val budget: ModelBudget = ModelBudget()) {
        private val files = ConcurrentHashMap<ResourceLocation, Result<JsonObject?>>()
        private val copies = ConcurrentHashMap<ResourceLocation, List<Result<JsonObject>>>()

        /** The topmost copy of [file], null without one; throws if it is unreadable. */
        fun json(file: ResourceLocation): JsonObject? = read(file).getOrThrow()

        /** Like [json], but holds the error of an unreadable copy. */
        open fun read(file: ResourceLocation): Result<JsonObject?> = files.computeIfAbsent(file) {
            try {
                val stream = assets.getOrNull(it)
                if (it.isModel) return@computeIfAbsent Result.success(stream?.let(ModelFiles::read)?.also { model -> (model[ModelFiles.ELEMENTS] as? ModelElements)?.count(budget) })
                Result.success(stream?.readJsonObject()?.let { json -> if (OldItemDefinition.isUnlinked(json)) link(file, json) else json })
            } catch (error: Exception) {
                Result.failure(error)
            }
        }

        /** Every copy of [file], the topmost first. */
        open fun copies(file: ResourceLocation): List<Result<JsonObject>> = copies.computeIfAbsent(file) { assets.getAllOrNull(it)?.map(::parse) ?: emptyList() }

        /** A pack replaces whole files: the [definition] of an old pack applies over the nearest one of today's format, those of other old packs between them are gone. */
        private fun link(file: ResourceLocation, definition: JsonObject) = OldItemDefinition.link(definition, copies(file).firstNotNullOfOrNull { copy -> copy.getOrNull()?.takeUnless(OldItemDefinition::isUnlinked) })

        private fun parse(stream: InputStream): Result<JsonObject> = try {
            Result.success(stream.readJsonObject())
        } catch (error: Exception) {
            Result.failure(error)
        }
    }

    /** Files the default pack does not have are the same in [own], and so are the models of a selected pack. */
    private inner class PlainSource(val view: PackStackAssetsManager.PlainView) : Source(view, budget) {
        override fun copies(file: ResourceLocation) = if (view.differs(file)) super.copies(file) else own.copies(file)
        override fun read(file: ResourceLocation) = if (view.differs(file) && !(file.isModel && view.supplies(file))) super.read(file) else own.read(file)
    }

    private companion object {
        const val MAX_DEPTH = 64
        val ResourceLocation.isModel get() = path.startsWith("models/")
    }
}
