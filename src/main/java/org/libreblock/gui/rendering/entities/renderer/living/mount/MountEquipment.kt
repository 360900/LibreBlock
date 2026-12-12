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

package org.libreblock.gui.rendering.entities.renderer.living.mount

import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.factory.RegisteredEntityModelFactory
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.retexture
import org.libreblock.gui.rendering.entities.model.code.EntityModels
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.models.loader.ModelLoader
import java.util.concurrent.ConcurrentHashMap

/**
 * Behavior 155 without trims and glint: equipment asset layers of a layer type drawn on a posed model. Models are registered at load
 * time for the known assets [ASSETS], whose files `<namespace>:equipment/<path>.json` are read then.
 */
object MountEquipment {
    private val EQUIPPABLE = minecraft("equippable")
    private const val OPAQUE = 0xFF000000.toInt()
    private val COLORS = listOf("white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black")
    val ASSETS = listOf(minecraft("saddle")) + COLORS.map { minecraft("${it}_carpet") }

    /** A model that draws the layers of [type]: model key and mesh. */
    class Use(val type: String, val model: String, val mesh: BlockEntityModel)

    class Layer(val texture: ResourceLocation, val dyeable: Boolean, val undyed: Int?, val player: Boolean = false)

    /** One drawn layer; [player] layers take the player texture override when one is given. */
    class Draw(val name: ResourceLocation, val tint: RGBColor, val player: Boolean = false)

    private val loaded: MutableMap<ResourceLocation, Map<String, List<Layer>>> = ConcurrentHashMap()

    fun parse(json: Map<*, *>): Map<String, List<Layer>> {
        val layers = json["layers"] as? Map<*, *> ?: return emptyMap()
        return layers.entries.associate { (type, list) -> type.toString() to (list as? List<*>).orEmpty().mapNotNull { (it as? Map<*, *>)?.let(::layer) } }
    }

    private fun layer(data: Map<*, *>): Layer? {
        val texture = data["texture"]?.toString()?.let { ResourceLocation.of(it) } ?: return null
        val dyeable = data["dyeable"] as? Map<*, *>
        return Layer(texture, dyeable != null || "dyeable" in data, (dyeable?.get("color_when_undyed") as? Number)?.toInt(), data["use_player_texture"] == true)
    }

    /** The texture `<namespace>:textures/entity/equipment/<type>/<path>.png` of a layer. */
    fun texture(type: String, texture: ResourceLocation) = ResourceLocation(texture.namespace, "entity/equipment/$type/${texture.path}")

    fun name(model: String, type: String, texture: ResourceLocation) = EntityModels.name(model, "equipment/$type/${texture.namespace}.${texture.path}")

    /** A fixed equipment layer of the spec (trader llama decor) as a plain textured model. */
    fun fixed(type: String, model: String, mesh: BlockEntityModel, path: String) = Textured(model, mesh, "equipment/$type/$path")

    fun register(loader: ModelLoader, uses: Collection<Use>, assets: Collection<ResourceLocation> = ASSETS) {
        if (uses.isEmpty()) return
        for (asset in assets) {
            val layers = load(loader, asset)
            for (use in uses) for (layer in layers[use.type].orEmpty()) {
                EntityModels.register(loader, name(use.model, use.type, layer.texture), use.mesh.retexture(texture(use.type, layer.texture)))
            }
        }
    }

    private fun load(loader: ModelLoader, asset: ResourceLocation) = loaded.getOrPut(asset) {
        try {
            loader.context.environment.assets.getOrNull(ResourceLocation(asset.namespace, "equipment/${asset.path}.json"))?.readJsonObject()?.let(::parse) ?: emptyMap()
        } catch (error: Exception) {
            emptyMap()
        }
    }

    /** The equippable asset id of [stack]; an item without an equippable patch uses its own id. */
    fun asset(stack: ItemStack?): ResourceLocation? {
        stack ?: return null
        val equippable = stack.components[EQUIPPABLE] as? Map<*, *>
        return equippable?.get("asset_id")?.toString()?.let { ResourceLocation.of(it) } ?: stack.item.identifier
    }

    /** Step 3: the opaque dyed colour, or 0. */
    fun dye(stack: ItemStack?) = stack?.components?.dyedColor?.let { it or OPAQUE } ?: 0

    /** Step 4: the layer colour; 0 skips the layer. */
    fun color(layer: Layer, dye: Int) = when {
        !layer.dyeable -> -1
        dye != 0 -> dye
        layer.undyed != null -> layer.undyed or OPAQUE
        else -> 0
    }

    /** The layers of [type] that [asset] draws on [model], in list order. */
    fun draws(asset: ResourceLocation?, type: String, model: String, dye: Int = 0): List<Draw> {
        val layers = loaded[asset ?: return emptyList()]?.get(type) ?: return emptyList()
        return layers.mapNotNull { layer -> color(layer, dye).takeIf { it != 0 }?.let { Draw(name(model, type, layer.texture), RGBColor(it and 0xFFFFFF), layer.player) } }
    }

    fun draws(stack: ItemStack?, use: Use) = if (stack == null) emptyList() else draws(asset(stack), use.type, use.model, dye(stack))
}

/** A factory that also registers the equipment layer models of its [equipment] uses. */
class MountFactory<E : Entity>(
    override val identifier: ResourceLocation,
    private val models: () -> Collection<Textured>,
    private val equipment: () -> Collection<MountEquipment.Use> = { emptyList() },
    private val extra: (ModelLoader) -> Unit = {},
    private val factory: (EntitiesRenderer, E) -> EntityRenderer<E>,
) : RegisteredEntityModelFactory<E> {
    override fun create(renderer: EntitiesRenderer, entity: E) = factory(renderer, entity)

    override fun register(loader: ModelLoader) {
        for (model in models()) model.register(loader)
        MountEquipment.register(loader, equipment())
        extra(loader)
    }
}
