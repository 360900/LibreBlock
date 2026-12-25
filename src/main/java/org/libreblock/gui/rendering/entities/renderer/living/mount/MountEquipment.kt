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

import de.bixilon.kmath.mat.mat4.f.MMat4f
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.synced.SyncedData
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.factory.RegisteredEntityModelFactory
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.retexture
import org.libreblock.gui.rendering.entities.model.code.EntityModels
import org.libreblock.gui.rendering.entities.model.code.EntityModels.Textured
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic
import org.libreblock.gui.rendering.entities.model.code.EquipmentLayers
import org.libreblock.gui.rendering.entities.model.code.LivingModelRenderer
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.glint.ItemGlint
import org.libreblock.gui.rendering.models.loader.ModelLoader
import org.libreblock.gui.rendering.reload.ReloadFrames
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Behavior 155: equipment asset layers of a layer type drawn on a posed model, with the trim and the enchantment glint. Layer models are
 * registered at load time for the assets found under `equipment/` (or an explicit list), whose files `<namespace>:equipment/<path>.json` are
 * read then, and by a resource reload for the assets new to it; the trim and the trimmed armor glint pass are drawn with the model of the first layer.
 */
object MountEquipment {
    private val EQUIPPABLE = minecraft("equippable")
    private const val OPAQUE = 0xFF000000.toInt()
    private val COLORS = listOf("white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black")
    val ASSETS = listOf(minecraft("saddle")) + COLORS.map { minecraft("${it}_carpet") }

    /** A model that draws the layers of [type]: model key and mesh. */
    class Use(val type: String, val model: String, val mesh: BlockEntityModel)

    class Layer(val texture: ResourceLocation, val dyeable: Boolean, val undyed: Int?, val player: Boolean = false) {
        val layer get() = EquipmentLayers.Layer(texture, dyeable, undyed, player)
    }

    /** A trim image [base] recoloured to [palette], drawn in place of the texture file [layer] of the model. */
    class TrimTexture(val base: ResourceLocation, val palette: ResourceLocation?, val layer: ResourceLocation)

    /**
     * One submission: a layer ([player] layers take the player texture override when one is given) with its inline [glint] mode, the trim
     * ([trim], a [decal] passes at equal depth only) or the trimmed armor glint pass ([ItemGlint.OVERLAY], never outlined), drawn in order bucket [order].
     */
    class Draw(val name: ResourceLocation, val tint: RGBColor, val player: Boolean = false, val glint: Int = 0, val trim: TrimTexture? = null, val decal: Boolean = false, val outline: Boolean = true, val order: Int = 1)

    private val loaded: MutableMap<ResourceLocation, Map<String, List<Layer>>> = ConcurrentHashMap()
    private val overrides: MutableMap<ResourceLocation, List<EquipmentLayers.TrimOverride>> = ConcurrentHashMap()
    private val revisions = AtomicInteger()

    /** Changes with the loaded assets: draws resolved before are outdated. */
    val revision: Int get() = revisions.get()

    /** The equipment assets of the loaded asset ids, read off the render thread. */
    class Reloaded(
        val layers: Map<ResourceLocation, Map<String, List<Layer>>>,
        val overrides: Map<ResourceLocation, List<EquipmentLayers.TrimOverride>>,
    )

    fun prepareReload(assets: AssetsManager): Reloaded {
        val layers = HashMap<ResourceLocation, Map<String, List<Layer>>>()
        val trims = HashMap<ResourceLocation, List<EquipmentLayers.TrimOverride>>()
        val keys = linkedSetOf<ResourceLocation>()
        keys += loaded.keys
        keys += discover(assets)
        for (asset in keys) {
            val (parsed, trimOverrides) = read(assets, asset)
            layers[asset] = parsed
            if (trimOverrides != null) trims[asset] = trimOverrides
        }
        return Reloaded(layers, trims)
    }

    fun applyReload(reloaded: Reloaded) {
        clear()
        loaded.putAll(reloaded.layers)
        overrides.putAll(reloaded.overrides)
        revisions.incrementAndGet()
    }

    /** Forgets the assets read so far, before a session with other packs loads its own. */
    fun clear() {
        loaded.clear()
        overrides.clear()
        revisions.incrementAndGet()
    }

    /** Adds the layer models of the reloaded assets that [loader] does not have yet, once the textures are reloaded. */
    fun addReloaded(loader: ModelLoader, frames: ReloadFrames = ReloadFrames(), reload: ModelLoader.Reload = loader.Reload()) {
        val models = LinkedHashMap<ResourceLocation, BlockEntityModel>()
        for (layers in loaded.values) for (use in loader.equipment) for (layer in layers[use.type].orEmpty()) {
            val name = name(use.model, use.type, layer.texture)
            if (name in models || loader.skeletal[name] != null) continue
            models[name] = use.mesh.retexture(texture(use.type, layer.texture))
        }
        EntityModels.add(loader, models, frames, reload)
    }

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

    fun register(loader: ModelLoader, uses: Collection<Use>, assets: Collection<ResourceLocation>? = null) {
        if (uses.isEmpty()) return
        loader.equipment += uses
        val ids = assets ?: discover(loader.context.environment.assets).ifEmpty { ASSETS }
        for (asset in ids) {
            val layers = load(loader, asset)
            for (use in uses) for (layer in layers[use.type].orEmpty()) {
                EntityModels.register(loader, name(use.model, use.type, layer.texture), use.mesh.retexture(texture(use.type, layer.texture)))
            }
        }
    }

    /** Registers the layer models of all assets found for the uses registered so far, which may have named only the assets of their items. */
    fun registerFound(loader: ModelLoader) = register(loader, loader.equipment.toList())

    private fun discover(assets: AssetsManager): List<ResourceLocation> = assets.list("equipment").mapNotNull { path ->
        val prefix = "equipment/"
        if (!path.path.startsWith(prefix) || !path.path.endsWith(".json")) return@mapNotNull null
        ResourceLocation(path.namespace, path.path.removePrefix(prefix).removeSuffix(".json"))
    }

    private fun load(loader: ModelLoader, asset: ResourceLocation): Map<String, List<Layer>> {
        loaded[asset]?.let { return it }
        val (parsed, trimOverrides) = read(loader.context.environment.assets, asset)
        if (trimOverrides != null) overrides[asset] = trimOverrides
        loaded[asset] = parsed
        revisions.incrementAndGet()
        return parsed
    }

    private fun read(assets: AssetsManager, asset: ResourceLocation): Pair<Map<String, List<Layer>>, List<EquipmentLayers.TrimOverride>?> = try {
        val json = assets.getOrNull(ResourceLocation(asset.namespace, "equipment/${asset.path}.json"))?.readJsonObject()
        if (json == null) emptyMap<String, List<Layer>>() to null else parse(json) to EquipmentLayers.parseAsset(json).trimOverrides
    } catch (error: Exception) {
        emptyMap<String, List<Layer>>() to null
    }

    /** The equippable asset id of [stack], or null when the item has no equippable asset id. */
    fun equippableAsset(stack: ItemStack?): ResourceLocation? {
        stack ?: return null
        val equippable = ItemData[stack, EQUIPPABLE.toString()] as? Map<*, *> ?: return null
        return equippable["asset_id"]?.toString()?.takeIf { it.isNotEmpty() }?.let(ResourceLocation::of)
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

    /** The trim of [stack] with its pattern and material entries (data/synced-registries 5.10); an inline entry has no name to match an override. */
    fun trim(stack: ItemStack?, registries: Registries): EquipmentLayers.Trim? {
        val trim = ItemData[stack ?: return null, "minecraft:trim"] as? Map<*, *> ?: return null
        val pattern = SyncedData.entry(registries, PATTERNS, trim["pattern"]) ?: return null
        val material = SyncedData.entry(registries, MATERIALS, trim["material"]) ?: return null
        val asset = pattern["asset_id"]?.toString()?.let { ResourceLocation.of(it) } ?: return null
        val palette = material["palette_id"]?.toString()?.let { ResourceLocation.of(it) } ?: return null
        val decal = pattern["decal"].let { it == true || (it is Number && it.toInt() != 0) }
        return EquipmentLayers.Trim(SyncedData.identifier(registries, PATTERNS, trim["pattern"]) ?: INLINE, asset, SyncedData.identifier(registries, MATERIALS, trim["material"]) ?: INLINE, palette, decal)
    }

    /** The submissions of [asset] for [type] on [model] in order: the drawn layers, then the trim and its glint pass, from order [start] up. */
    fun draws(asset: ResourceLocation?, type: String, model: String, dye: Int = 0, foil: Boolean = false, trim: EquipmentLayers.Trim? = null, start: Int = 1): List<Draw> {
        val layers = loaded[asset ?: return emptyList()]?.get(type) ?: return emptyList()
        return draws(layers, overrides[asset].orEmpty(), type, model, dye, foil, trim, start)
    }

    fun draws(layers: List<Layer>, overrides: List<EquipmentLayers.TrimOverride>, type: String, model: String, dye: Int = 0, foil: Boolean = false, trim: EquipmentLayers.Trim? = null, start: Int = 1): List<Draw> {
        if (layers.isEmpty()) return emptyList()
        val plan = EquipmentLayers.resolve(EquipmentLayers.Asset(mapOf(type to layers.map { it.layer }), overrides), type, if (dye == 0) null else dye and 0xFFFFFF, foil, trim, startOrder = start)
        val first = layers.first().texture
        return plan.submissions.map {
            when (it.kind) {
                EquipmentLayers.PassKind.LAYER -> Draw(name(model, type, it.layer!!.texture), RGBColor(it.color and 0xFFFFFF), it.layer.usePlayerTexture, if (it.glint) GLINT else 0, order = it.order)
                EquipmentLayers.PassKind.TRIM, EquipmentLayers.PassKind.TRIM_DECAL -> Draw(name(model, type, first), WHITE, trim = TrimTexture(it.texture!!, it.palette, texture(type, first).texture()), decal = it.kind == EquipmentLayers.PassKind.TRIM_DECAL, order = it.order)
                EquipmentLayers.PassKind.TRIM_GLINT -> Draw(name(model, type, first), WHITE, glint = GLINT or ItemGlint.OVERLAY, outline = false, order = it.order)
            }
        }
    }

    /** The submissions of [stack] on [use] from order [start] up: its dye, its foil and, with [registries], its trim. */
    fun draws(stack: ItemStack?, use: Use, registries: Registries? = null, asset: ResourceLocation? = equippableAsset(stack), start: Int = 1): List<Draw> {
        if (stack == null) return emptyList()
        return draws(asset, use.type, use.model, dye(stack), ItemGlint.hasFoil(stack), registries?.let { trim(stack, it) }, start)
    }

    /**
     * Submits [draw] on [mesh] with the standard Z-offset layering of the armor, armor decal and trimmed armor glint pipelines (rendering/shaders-core 5 and 30);
     * a trim is left out until its texture is there.
     */
    fun LivingModelRenderer<*>.submit(draw: Draw, mesh: BlockEntityModel, pose: ModelPose?, base: MMat4f, translucent: Boolean = state.ghost) {
        val texture = draw.trim?.let { renderer.trims.override(it) ?: return }
        submit(draw.name, mesh, pose, layer(base, EntityRenderLogic.Z_OFFSET), tint = draw.tint, translucent = translucent, glint = draw.glint, texture = texture, decal = draw.decal, outline = draw.outline, order = draw.order)
    }

    private val PATTERNS = minecraft("trim_pattern")
    private val MATERIALS = minecraft("trim_material")
    private val INLINE = ResourceLocation("libreblock", "inline")
    private val WHITE = RGBColor(0xFFFFFF)

    /** The inline armor glint (rendering/item-glint-dye rules 4 and 6). */
    const val GLINT = ItemGlint.STANDARD or ItemGlint.ARMOR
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
