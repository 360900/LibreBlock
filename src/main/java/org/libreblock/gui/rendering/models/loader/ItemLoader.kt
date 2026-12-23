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
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.item.items.block.BlockItem
import org.libreblock.data.registries.item.items.block.legacy.PixLyzerBlockItem
import org.libreblock.data.registries.registries.Registries
import org.libreblock.gui.rendering.chunk.entities.model.SpecialModel
import org.libreblock.gui.rendering.models.item.ItemDefinitionParseException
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

    private val cache: MutableMap<ResourceLocation, ItemModel> = HashMap()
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
    var assets = loader.context.environment.assets
    val version get() = loader.context.requireSession().version

    fun loadItem(name: ResourceLocation): ItemModel? {
        if (name.path.startsWith("builtin/")) return null // built-in models have no json file
        val file = name.model()
        cache[file]?.let { return it }
        val data = assets.getOrNull(file)?.readJsonObject()
        if (data == null) {
            Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Can not find item model $name" }
            return null
        }

        val parent = data["parent"]?.toString()?.let { loadItem(it.toResourceLocation()) }

        val model = try {
            ItemModel.deserialize(parent, data)
        } catch (error: Exception) {
            Log.log(LogMessageType.LOADING, LogLevels.ERROR) { "Can not read item model $name: $error" }
            return null
        }
        cache[file] = model
        return model
    }

    private fun loadItem(item: Item): ItemModel? {
        val file = (if (item is CustomModel) item.getModelName(version) else item.identifier.itemModel()) ?: return null

        return loadItem(file)
    }

    fun load(latch: AbstractLatch?) {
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
        models.load(assets, session.registries)
        val tints = HashMap<ResourceLocation, List<ItemTintSource>>()
        val renders = HashMap<Item, ItemRender>()
        for (item in session.registries.item) {
            loadItemDefinition(item, session.registries, tints)?.let { renders[item] = it; continue }
            if (!needsLegacyModel(item, models)) continue
            renders[item] = loadItem(item)?.load(loader.context.textures) ?: continue
        }
        loaded = Loaded(models, tints, renders)
    }

    private fun loadItemDefinition(item: Item, registries: Registries, tints: MutableMap<ResourceLocation, List<ItemTintSource>>): SpecialItemRender? {
        val file = ResourceLocation(item.identifier.namespace, "items/${item.identifier.path}.json")
        val data = assets.getOrNull(file)?.readJsonObject() ?: return null
        val modelData = data["model"]
        runCatching { ItemTintSource.ofDefinition(modelData) }.onSuccess { tints[item.identifier] = it }
        val node = try {
            ItemDefinitionNode.parse(modelData)
        } catch (error: ItemDefinitionParseException) {
            Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Dropping item definition $file: ${error.message}" }
            return null
        }
        val specials = node.all()
        if (specials.isEmpty()) return null
        val display = specials.firstNotNullOfOrNull { special -> special.base?.let { loadItem(it) }?.display }
        return SpecialItemRender(node, display, loader.context, registries)
    }

    fun bake(latch: AbstractLatch?) {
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
