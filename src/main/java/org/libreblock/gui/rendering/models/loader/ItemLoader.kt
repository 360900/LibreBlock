/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.models.loader

import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.assets.minecraft.MinecraftPackFormat
import org.libreblock.assets.pack.DefinitionAssets
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.item.items.block.BlockItem
import org.libreblock.data.registries.item.items.block.legacy.PixLyzerBlockItem
import org.libreblock.data.registries.registries.Registries
import org.libreblock.gui.rendering.chunk.entities.model.SpecialModel
import org.libreblock.gui.rendering.models.item.ItemModel
import org.libreblock.gui.rendering.models.item.ItemModelEnvironment
import org.libreblock.gui.rendering.models.item.ItemModelPrototype
import org.libreblock.gui.rendering.models.item.ItemModels
import org.libreblock.gui.rendering.models.item.ItemRender
import org.libreblock.gui.rendering.models.item.special.ItemDefinitionNode
import org.libreblock.gui.rendering.models.item.special.SpecialItemRender
import org.libreblock.gui.rendering.models.loader.ModelFixer.fixPrefix
import org.libreblock.gui.rendering.models.loader.ModelLoader.Companion.model
import org.libreblock.gui.rendering.models.loader.legacy.CustomModel
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.textures.atlas.MissingTexture
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.gui.rendering.tint.item.ItemTintSource
import org.libreblock.util.KUtil.toResourceLocation
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class ItemLoader(private val loader: ModelLoader) {
    private class Loaded(val models: ItemModels, val tints: Map<ResourceLocation, List<ItemTintSource>>, val renders: Map<Item, ItemRender>)

    private class ParentLoopException : Exception()

    private val cache: MutableMap<Pair<DefinitionAssets.Source, ResourceLocation>, ItemModel> = HashMap()
    private var loaded: Loaded? = null

    /** Replaced as a whole after a bake: drawing never sees half of a reload. */
    @Volatile
    var models = ItemModels(loader.context)
        private set

    @Volatile
    var tints: Map<ResourceLocation, List<ItemTintSource>> = emptyMap()
        private set
    var problems: Map<ResourceLocation, ModelTextureProblems> = emptyMap()
        private set
    val version get() = loader.context.requireSession().version

    private fun loadItem(name: ResourceLocation, definitions: DefinitionAssets) = loadItem(name, definitions[name.model()])

    /** Reads the model and its parents from [source]; null if there is none, it can not be read or its parents loop. */
    private fun loadItem(name: ResourceLocation, source: DefinitionAssets.Source): ItemModel? = try {
        loadItem(name, source, HashSet())
    } catch (_: ParentLoopException) {
        Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Item model $name has a parent loop" }
        null
    }

    private fun loadItem(name: ResourceLocation, source: DefinitionAssets.Source, children: MutableSet<ResourceLocation>): ItemModel? {
        if (name.path.startsWith("builtin/")) return null // built-in models have no json file
        val file = name.model()
        val key = Pair(source, file)
        cache[key]?.let { return it }
        if (!children.add(file)) throw ParentLoopException()

        val model = try {
            val data = source.json(file)
            if (data == null) {
                Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Can not find item model $name" }
                return null
            }
            val parent = data["parent"]?.toString()?.let { loadItem(it.toResourceLocation(), source, children) }
            ItemModel.deserialize(parent, data)
        } catch (error: ParentLoopException) {
            throw error
        } catch (error: InterruptedException) {
            throw error
        } catch (error: Exception) {
            Log.log(LogMessageType.LOADING, LogLevels.ERROR) { "Can not read item model $name: $error" }
            return null
        }
        cache[key] = model
        return model
    }

    private fun loadItem(item: Item, definitions: DefinitionAssets): ItemModel? {
        val file = (if (item is CustomModel) item.getModelName(version) else item.identifier.itemModel()) ?: return null

        return loadItem(file, definitions)
    }

    /** Nothing is loaded once it is not [active] any more */
    fun load(definitions: DefinitionAssets, latch: AbstractLatch?, active: () -> Boolean = { true }) {
        if (!active()) return
        val session = loader.context.requireSession()
        loader.context.textures.missing()
        for (type in listOf(TextureAtlasType.BANNER_PATTERNS, TextureAtlasType.DECORATED_POT, TextureAtlasType.SHIELD_PATTERNS)) {
            if (type != TextureAtlasType.DECORATED_POT) loader.context.textures.static.sprite(type, MissingTexture.ID)
            loader.context.textures.atlases?.get(type)?.sprites?.keys?.forEach { id ->
                if (id.path.startsWith("entity/")) loader.context.textures.static.sprite(type, id, file = id.texture())
            }
        }
        val models = ItemModels(loader.context)
        for (texture in SpecialModel.TEXTURES) models.registerSpecial(texture)
        loader.context.glint.register()
        models.load(definitions, session.registries)
        if (!active()) return
        val tints = HashMap<ResourceLocation, List<ItemTintSource>>()
        val renders = HashMap<Item, ItemRender>()
        for (item in session.registries.item) {
            if (!active()) return
            if (Thread.interrupted()) throw InterruptedException()
            loadItemDefinition(item, session.registries, definitions, tints)?.let { renders[item] = it; continue }
            if (!needsLegacyModel(item, models)) continue
            renders[item] = loadItem(item, definitions)?.load(loader.context.textures) ?: continue
        }
        loaded = Loaded(models, tints, renders)
    }

    private fun loadItemDefinition(item: Item, registries: Registries, definitions: DefinitionAssets, tints: MutableMap<ResourceLocation, List<ItemTintSource>>): SpecialItemRender? {
        val file = ResourceLocation(item.identifier.namespace, "items/${item.identifier.path}.json")
        val node = try {
            val data = definitions[file].json(file) ?: return null
            val modelData = data["model"]
            runCatching { ItemTintSource.ofDefinition(modelData) }.onSuccess { tints[item.identifier] = it }
            ItemDefinitionNode.parse(modelData)
        } catch (error: InterruptedException) {
            throw error
        } catch (error: Exception) {
            Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Dropping item definition $file: ${error.message}" }
            return null
        }
        val specials = node.all()
        if (specials.isEmpty()) return null
        val display = specials.firstNotNullOfOrNull { special -> special.base?.let { loadItem(it, definitions) }?.display }
        return SpecialItemRender(node, display, loader.context, registries)
    }

    fun bake(latch: AbstractLatch?) {
        cache.clear()
        val loaded = loaded ?: return
        this.loaded = null
        loaded.models.bake()
        for (item in loader.context.requireSession().registries.item) {
            item.model = loaded.renders[item]?.let { if (it is ItemModelPrototype) it.bake() else it }
        }
        models = loaded.models
        problems = loaded.models.problems
        loaded.models.problems = emptyMap()
        tints = loaded.tints
    }

    fun unload() {
        models = ItemModels(loader.context)
        tints = emptyMap()
    }

    fun cleanup() {
        cache.clear()
        loaded = null
        problems = emptyMap()
    }

    fun fixTexturePath(name: ResourceLocation): ResourceLocation {
        return ResourceLocation(name.namespace, name.path.fixPrefix(loader.packFormat, MinecraftPackFormat.FLATTENING, "items/", "item/"))
    }

    private fun ResourceLocation.itemModel(): ResourceLocation {
        return this.prefix("item/")
    }

    companion object {

        /** Items with an item model definition draw through it (rendering/items rules 1 and 4); only those without one, before item definitions existed, load `item/<name>`. */
        fun needsLegacyModel(item: Item, models: ItemModelEnvironment): Boolean {
            if (item is BlockItem<*> || item is PixLyzerBlockItem) return false // block models are loaded in a different step
            return models.definition(item.identifier) == null
        }
    }
}
