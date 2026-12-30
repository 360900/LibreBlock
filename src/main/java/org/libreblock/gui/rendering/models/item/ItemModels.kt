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

package org.libreblock.gui.rendering.models.item

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.pack.DefinitionAssets
import org.libreblock.config.options.OptionKeys
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.renderer.skull.ProfileSkins
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.gui.mesh.DrawnState
import org.libreblock.gui.rendering.chunk.entities.model.SpecialModel
import org.libreblock.gui.rendering.models.block.BlockModel
import org.libreblock.gui.rendering.models.block.element.face.FaceUV
import org.libreblock.gui.rendering.models.block.state.apply.SingleBlockStateApply
import org.libreblock.gui.rendering.models.block.state.baked.BakedFace
import org.libreblock.gui.rendering.models.block.state.baked.SoftValue
import org.libreblock.gui.rendering.models.item.special.SpecialItemModels
import org.libreblock.gui.rendering.models.loader.ModelLoader.Companion.model
import org.libreblock.gui.rendering.models.loader.ModelTextureProblems
import org.libreblock.gui.rendering.models.raw.light.GUILights
import org.libreblock.gui.rendering.models.util.CuboidUtil
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureState
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.TextureUtil.sprite
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.concurrent.ConcurrentHashMap


/** The loaded item model definitions and the client side of their resolution. */
class ItemModels(private val context: RenderContext) : ItemModelEnvironment {
    /** Drawing reads it while more items load. */
    private val definitions: MutableMap<ResourceLocation, ItemDefinition> = ConcurrentHashMap()
    /** Loaded, but not baked yet. */
    private val pending: MutableList<ItemDefinition> = ArrayList()
    private val models: MutableMap<ResourceLocation, Unbaked?> = HashMap()
    override var missing = BakedItemModel(emptyList(), null, GUILights.SIDE, null)
        private set

    /** Rises whenever models are baked. */
    @Volatile
    private var revision = 0

    /** The GUI drawings of these models. */
    val gui = GuiItemQuads { context.textures.static.revision }

    /** What the models of the last [bake] ask for and do not find. */
    var problems: Map<ResourceLocation, ModelTextureProblems> = emptyMap()

    val loaded get() = definitions.isNotEmpty()

    private class Unbaked(val model: BlockModel, val generated: Boolean, val layers: List<Texture>, val apply: SingleBlockStateApply?, val particle: Texture?, val faces: List<List<GeneratedItemModel.Face>> = emptyList(), val translucent: Boolean = false) {
        val names get() = if (generated) GeneratedItemModel.SLOTS.take(layers.size) else model.bakedTextures
    }

    fun load(assets: AssetsManager, registries: Registries) = load(DefinitionAssets(assets), registries)

    fun load(definitions: DefinitionAssets, registries: Registries) {
        val ids = registries.item.mapTo(linkedSetOf()) { it.identifier }
        for (path in definitions.assets.listAssets("items/", ".json")) ids += ResourceLocation(path.namespace, path.path.removePrefix("items/").removeSuffix(".json"))
        load(definitions, ids)
    }

    /** Loads the definitions of [ids] besides those already loaded; the next [bake] bakes only them. */
    fun load(assets: AssetsManager, ids: Collection<ResourceLocation>) = load(DefinitionAssets(assets), ids)

    private fun load(assets: DefinitionAssets, ids: Collection<ResourceLocation>) {
        for (id in ids) {
            if (Thread.interrupted()) throw InterruptedException()
            val definition = try {
                val file = ResourceLocation(id.namespace, "items/${id.path}.json")
                val data = assets[file].json(file) ?: continue
                ItemDefinition.parse(data).also { collect(it.model, assets) }
            } catch (error: InterruptedException) {
                throw error
            } catch (error: Exception) {
                Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Can not parse item model definition $id: $error" }
                continue
            }
            definitions[id] = definition
            pending += definition
        }
    }

    private fun collect(node: ItemModelNode, assets: DefinitionAssets) {
        when (node) {
            is ItemModelNode.Model -> models.getOrPut(node.model) { unbaked(node.model, assets[node.model.model()]) }
            is ItemModelNode.Special -> {
                models.getOrPut(node.base) { unbaked(node.base, assets[node.base.model()]) }
                for (texture in SpecialItemModels.textures(node.type.path, node.data)) registerSpecial(texture)
            }
            else -> Unit
        }
        for (child in node.children()) collect(child, assets)
    }

    /** Registers the special model texture file [texture], as a sprite if an atlas has it. */
    internal fun registerSpecial(texture: ResourceLocation) {
        val static = context.textures.static
        val id = if (texture.path.startsWith("textures/") && texture.path.endsWith(".png")) {
            ResourceLocation(texture.namespace, texture.path.removePrefix("textures/").removeSuffix(".png"))
        } else {
            null
        }
        val type = id?.let { context.textures.atlases?.spriteAtlas(it) }
        if (id != null && type != null) {
            static.sprite(type, id, file = texture)
        } else {
            static.create(texture)
        }
    }

    private fun unbaked(id: ResourceLocation, source: DefinitionAssets.Source): Unbaked? = try {
        read(id, source)
    } catch (error: InterruptedException) {
        throw error
    } catch (error: Exception) {
        Log.log(LogMessageType.LOADING, LogLevels.ERROR) { "Can not load item model $id: $error" }
        null
    }

    private fun read(id: ResourceLocation, source: DefinitionAssets.Source): Unbaked? {
        val (model, generated) = block(id, source, 0) ?: return null
        val textures = context.textures
        if (generated && model.elements == null) {
            val layers = GeneratedItemModel.SLOTS.asSequence().map { model.getOrNullTexture(it, textures) }.takeWhile { it != null }.filterNotNull().toList()
            val frames = layers.map { texture -> texture.load(context); GeneratedItemModel.frames(texture) }
            val faces = layers.mapIndexed { index, texture -> GeneratedItemModel.faces(index, texture.size.x, texture.size.y, frames[index]) }
            val translucent = layers.withIndex().any { (index, texture) -> GeneratedItemModel.translucent(texture.size.x, texture.size.y, frames[index]) }
            val particle = model.getTexture(BlockModel.PARTICLE, textures)
            return Unbaked(model, true, layers, null, particle.takeUnless { layers.isNotEmpty() && it === textures.debugTextureOrNull }, faces, translucent)
        }
        val particle = model.getTexture(BlockModel.PARTICLE, textures).takeUnless { it === textures.debugTextureOrNull }
        val apply = SingleBlockStateApply(model, blockAtlasOnly = false).apply { load(textures) }
        return Unbaked(model, false, emptyList(), apply, particle)
    }

    /** A parent that cannot be found is the missing model, its children keep what they set themselves; null without a model [id] or for a loop. */
    private fun block(id: ResourceLocation, source: DefinitionAssets.Source, depth: Int): Pair<BlockModel, Boolean>? {
        if (id == GENERATED) return Pair(BlockModel(GUILights.FRONT, null, null, mapOf(BlockModel.PARTICLE to GeneratedItemModel.SLOTS[0])), true)
        if (depth > MAX_DEPTH) {
            Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Item model $id has a parent loop" }
            return null
        }
        val data = source.json(id.model())
        if (data == null) {
            Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Can not find item model $id" }
            return if (depth == 0) null else Pair(BlockModel.MISSING, false)
        }
        val parent = data["parent"]?.let { block(ResourceLocation.of(it.toString()), source, depth + 1) ?: return null }
        return Pair(BlockModel.deserialize(parent?.first, data), parent?.second ?: false)
    }

    fun bake() {
        gui.clear()
        revision++
        missing = bakeMissing()
        val baked = HashMap<ResourceLocation, BakedItemModel?>()
        val problems = HashMap<ResourceLocation, ModelTextureProblems>()
        // what a model was baked from is let go before the next one
        fun take(id: ResourceLocation) = models.remove(id)?.also { problems[id] = ModelTextureProblems.of(it.model, it.names, context.textures.atlases) }
        for (definition in pending) {
            if (Thread.interrupted()) throw InterruptedException()
            definition.bake { id ->
                if (id !in baked) baked[id] = bake(id, take(id))
                baked[id]
            }
        }
        for (id in models.keys.toList()) take(id)
        this.problems = problems
        pending.clear()
        models.clear()
    }

    /** A model that cannot be found is the missing model in its place (rendering/terrain 12); only a bake failure, null, breaks its definition (rendering/items 1). */
    private fun bake(id: ResourceLocation, unbaked: Unbaked?): BakedItemModel? {
        if (unbaked == null) return missing
        return try {
            if (unbaked.generated) generated(id, unbaked) else elements(id, unbaked)
        } catch (error: InterruptedException) {
            throw error
        } catch (error: Exception) {
            Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Can not bake item model $id: $error" }
            null
        }
    }

    private fun generated(id: ResourceLocation, unbaked: Unbaked): BakedItemModel {
        val baked = unbaked.layers.indices.filter { unbaked.faces[it].isNotEmpty() }.map { GeneratedItemModel.SLOTS[it] }
        checkAtlases(id, unbaked.model, baked)
        val quads = ArrayList<ItemQuad>()
        for ((index, texture) in unbaked.layers.withIndex()) {
            for (face in unbaked.faces[index]) quads += quad(face, index, texture)
        }
        val type = if (unbaked.translucent) ItemLayerRenderType.TRANSLUCENT else ItemLayerRenderType.CUTOUT
        return BakedItemModel(quads, unbaked.model.display, unbaked.model.guiLight, unbaked.particle, type, unbaked.layers.any { it.animation != null }, id)
    }

    private fun quad(face: GeneratedItemModel.Face, tint: Int, texture: Texture): ItemQuad {
        return ItemQuad(FloatArray(face.positions.size) { face.positions[it] / 16.0f }, atlas(face.uvs, texture), face.direction, tint, 0, texture)
    }

    private fun atlas(uv: FloatArray, texture: Texture): FloatArray {
        val out = FloatArray(uv.size)
        for (index in 0 until uv.size / 2) {
            val transformed = texture.transformUV(Vec2f(uv[index * 2], uv[index * 2 + 1]))
            out[index * 2] = transformed.x; out[index * 2 + 1] = transformed.y
        }
        return out
    }

    private fun elements(id: ResourceLocation, unbaked: Unbaked): BakedItemModel {
        unbaked.apply?.model?.let { checkAtlases(id, it, it.bakedTextures) }
        val baked = unbaked.apply?.bake()
        val geometry: () -> BakedItemModel.Geometry = if (baked?.deferred == true) SoftValue { geometry(baked.faces) }::get else geometry(baked?.faces ?: emptyArray()).let { { it } }
        return BakedItemModel(unbaked.model.display, unbaked.model.guiLight, unbaked.particle, id, geometry)
    }

    private fun geometry(faces: Array<Array<BakedFace>>): BakedItemModel.Geometry {
        val translucent = faces.any { side -> side.any { it.texture.transparency == TextureTransparencies.TRANSLUCENT } }
        val animated = faces.any { side -> side.any { it.texture.animation != null } }
        val quads = faces.withIndex().flatMap { (index, side) ->
            side.map { face -> ItemQuad(face.positions, face.uv.raw, Directions.VALUES[index], face.tintIndex, face.lightEmission, face.texture) }
        }
        return BakedItemModel.Geometry(quads, if (translucent) ItemLayerRenderType.TRANSLUCENT else ItemLayerRenderType.CUTOUT, animated)
    }

    /** A model whose baked quads sample both the items and the blocks atlas fails to bake. */
    private fun checkAtlases(id: ResourceLocation, model: BlockModel, textures: List<String>) {
        val items = context.textures.atlases?.get(TextureAtlasType.ITEMS) ?: return
        if (mixedAtlases(model, textures) { it in items.sprites }) throw IllegalArgumentException("Model $id samples more than one atlas")
    }

    private fun bakeMissing(): BakedItemModel {
        val texture = context.textures.debugTexture
        val quads = Directions.VALUES.map { direction ->
            ItemQuad(CuboidUtil.positions(direction, Vec3f.EMPTY, Vec3f.ONE), atlas(FaceUV(0.0f, 0.0f, 1.0f, 1.0f).toArray(direction, 0).raw, texture), direction, -1, 0, texture)
        }
        return BakedItemModel(quads, null, GUILights.SIDE, null, id = ItemModelResolver.MISSING)
    }

    fun clear() {
        gui.clear()
        definitions.clear()
        pending.clear()
        models.clear()
    }

    fun resolve(stack: ItemStack?, display: DisplayContext, owner: Entity?, seed: Int) = resolve(stack, display, owner?.let { EntityItemOwner(it) }, seed)

    fun resolve(stack: ItemStack?, display: DisplayContext, owner: ItemOwnerView?, seed: Int): ItemRenderState {
        return ItemModelResolver.resolve(stack, display, owner?.level ?: context.session?.world?.let { ClientItemLevel(it) }, owner, seed, this)
    }

    /** Whether equal stacks have the same model regardless of their owner and seed. */
    fun fixed(stack: ItemStack) = ItemStackComponents.itemModel(stack)?.let { definitions[it]?.fixed } == true

    /** Adds what the GUI drawing of [stack] held by [owner] depends on to [state]. */
    fun drawn(state: DrawnState, stack: ItemStack?, owner: Entity?, seed: Int) {
        state.add(stack)
        if (stack == null) return
        state.add(stack.popTime)
        state.add(stack.bundleSelectedIndex)
        state.add(revision)
        state.add(tags)
        val definition = ItemStackComponents.itemModel(stack)?.let { definitions[it] }
        state.same(if (definition == null || definition.fixed) definition else resolve(stack, DisplayContext.GUI, owner, seed).identity)
    }

    override val registries get() = context.session?.registries
    override val tags get() = context.session?.tags
    override val cameraPresent get() = context.session != null
    override val localPlayerPresent get() = context.session != null
    override val shiftDown get() = context.input.isKeyDown(ModifierKeys.SHIFT)

    override fun definition(id: ResourceLocation) = definitions[id]

    override fun playerHeadSkin(profile: Any?): DynamicTexture? = ProfileSkins.resolve(context, profile)?.takeIf { it.state == DynamicTextureState.LOADED }

    /** Whether [stack]'s client model animates when swapped into a hand. */
    fun handAnimationOnSwap(stack: ItemStack?): Boolean = stack?.let { ItemStackComponents.itemModel(it) }?.let { definitions[it]?.handAnimationOnSwap } ?: true

    /** [stack]'s swap animation scale from its client model, defaulting to 1. */
    fun swapAnimationScale(stack: ItemStack?): Float = stack?.let { ItemStackComponents.itemModel(it) }?.let { definitions[it]?.swapAnimationScale } ?: 1.0f

    override fun keyDown(name: String) = OptionKeys.BINDINGS[name]?.let { context.input.bindings.isDown(it) } ?: false

    override fun grass(temperature: Float, downfall: Float) = ItemTintSource.opaque(context.tints.grass.lookupClamped(temperature, downfall))

    /** The geometry of special models by model, until a texture gains or loses its layer: a model without its texture has none. */
    private val extents = object : LinkedHashMap<SpecialModel, FloatArray>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<SpecialModel, FloatArray>) = size > EXTENTS
    }
    private var extentsRevision = -1

    override fun specialExtents(type: ResourceLocation, data: de.bixilon.kutil.json.JsonObject, stack: ItemStack, model: SpecialModel?): FloatArray {
        if (model == null) return ItemStackDrawer.specialExtents(context, type, data, stack, null)
        val revision = context.textures.static.revision
        synchronized(extents) {
            if (extentsRevision != revision) {
                extents.clear()
                extentsRevision = revision
            }
            extents[model]?.let { return it }
        }
        val made = ItemStackDrawer.specialExtents(context, type, data, stack, model)
        synchronized(extents) { if (extentsRevision == revision) extents[model] = made }
        return made
    }

    companion object {
        val GENERATED = minecraft("builtin/generated")
        private const val MAX_DEPTH = 32
        private const val EXTENTS = 128

        /**
         * Whether the [textures] of [model] sample both the items and the blocks atlas.
         * A texture is looked up in the items atlas first, else in the blocks atlas; one that resolves nowhere is the blocks atlas missing sprite.
         */
        fun mixedAtlases(model: BlockModel, textures: List<String>, inItems: (ResourceLocation) -> Boolean): Boolean {
            return textures.map { name -> model.resolve(name)?.let { inItems(it.sprite()) } ?: false }.distinct().size > 1
        }
    }
}
