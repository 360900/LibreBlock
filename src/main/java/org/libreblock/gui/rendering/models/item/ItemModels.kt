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
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.text.formatting.color.Colored
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.models.block.BlockModel
import org.libreblock.gui.rendering.models.block.element.face.FaceUV
import org.libreblock.gui.rendering.models.block.state.apply.SingleBlockStateApply
import org.libreblock.gui.rendering.models.loader.ModelLoader.Companion.model
import org.libreblock.gui.rendering.models.raw.light.GUILights
import org.libreblock.gui.rendering.models.util.CuboidUtil
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType


/** The loaded item model definitions and the client side of their resolution. */
class ItemModels(private val context: RenderContext) : ItemModelEnvironment {
    private val definitions: MutableMap<ResourceLocation, ItemDefinition> = HashMap()
    private val models: MutableMap<ResourceLocation, Unbaked?> = HashMap()
    override var missing = BakedItemModel(emptyList(), null, GUILights.SIDE, null)
        private set

    val loaded get() = definitions.isNotEmpty()

    private class Unbaked(val model: BlockModel, val generated: Boolean, val layers: List<Texture>, val apply: SingleBlockStateApply?, val particle: Texture?, val faces: List<List<GeneratedItemModel.Face>> = emptyList(), val translucent: Boolean = false)

    fun load(assets: AssetsManager, registries: Registries) {
        for (item in registries.item) {
            val id = item.identifier
            val data = assets.getOrNull(ResourceLocation(id.namespace, "items/${id.path}.json"))?.readJsonObject() ?: continue
            val definition = try {
                ItemDefinition.parse(data)
            } catch (error: Exception) {
                Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Can not parse item model definition $id: $error" }
                continue
            }
            definitions[id] = definition
            collect(definition.model, assets)
        }
    }

    private fun collect(node: ItemModelNode, assets: AssetsManager) {
        when (node) {
            is ItemModelNode.Model -> models.getOrPut(node.model) { unbaked(node.model, assets) }
            is ItemModelNode.Special -> models.getOrPut(node.base) { unbaked(node.base, assets) }
            else -> Unit
        }
        for (child in node.children()) collect(child, assets)
    }

    private fun unbaked(id: ResourceLocation, assets: AssetsManager): Unbaked? {
        val (model, generated) = block(id, assets, 0) ?: return null.also { Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Can not find item model $id" } }
        val textures = context.textures
        if (generated && model.elements == null) {
            val layers = GeneratedItemModel.SLOTS.asSequence().map { model.getOrNullTexture("#$it", textures) }.takeWhile { it != null }.filterNotNull().toList()
            val frames = layers.map { texture -> texture.load(context); GeneratedItemModel.frames(texture) }
            val faces = layers.mapIndexed { index, texture -> GeneratedItemModel.faces(index, texture.size.x, texture.size.y, frames[index]) }
            val translucent = layers.withIndex().any { (index, texture) -> GeneratedItemModel.translucent(texture.size.x, texture.size.y, frames[index]) }
            return Unbaked(model, true, layers, null, model.getOrNullTexture("#particle", textures) ?: layers.firstOrNull(), faces, translucent)
        }
        val apply = SingleBlockStateApply(model).apply { load(textures) }
        return Unbaked(model, false, emptyList(), apply, model.getOrNullTexture("#particle", textures))
    }

    private fun block(id: ResourceLocation, assets: AssetsManager, depth: Int): Pair<BlockModel, Boolean>? {
        if (id == GENERATED) return Pair(BlockModel(GUILights.FRONT, null, null, null), true)
        if (depth > MAX_DEPTH) return null
        val data = assets.getOrNull(id.model())?.readJsonObject() ?: return null
        val parent = data["parent"]?.let { block(ResourceLocation.of(it.toString()), assets, depth + 1) ?: return null }
        return Pair(BlockModel.deserialize(parent?.first, data), parent?.second ?: false)
    }

    fun bake() {
        missing = bakeMissing()
        val baked = HashMap<ResourceLocation, BakedItemModel?>()
        for (definition in definitions.values) definition.bake { baked.getOrPut(it) { bake(it) } }
        models.clear()
    }

    /** A model that cannot be found is the missing model in its place (rendering/terrain 12); only a bake failure, null, breaks its definition (rendering/items 1). */
    private fun bake(id: ResourceLocation): BakedItemModel? {
        val unbaked = models[id] ?: return missing
        return try {
            if (unbaked.generated) generated(id, unbaked) else elements(id, unbaked)
        } catch (error: Exception) {
            Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Can not bake item model $id: $error" }
            null
        }
    }

    private fun generated(id: ResourceLocation, unbaked: Unbaked): BakedItemModel {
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
        val baked = unbaked.apply?.bake()
        val quads = ArrayList<ItemQuad>()
        var translucent = false
        if (baked != null) for ((index, faces) in baked.faces.withIndex()) {
            for (face in faces) {
                quads += ItemQuad(face.positions, face.uv.raw, Directions.VALUES[index], face.tintIndex, 0, face.texture)
                translucent = translucent || face.texture.transparency == TextureTransparencies.TRANSLUCENT
            }
        }
        val type = if (translucent) ItemLayerRenderType.TRANSLUCENT else ItemLayerRenderType.CUTOUT
        return BakedItemModel(quads, unbaked.model.display, unbaked.model.guiLight, unbaked.particle, type, quads.any { (it.texture as? Texture)?.animation != null }, id)
    }

    private fun bakeMissing(): BakedItemModel {
        val texture = context.textures.debugTexture
        val quads = Directions.VALUES.map { direction ->
            ItemQuad(CuboidUtil.positions(direction, Vec3f.EMPTY, Vec3f.ONE), atlas(FaceUV(0.0f, 0.0f, 1.0f, 1.0f).toArray(direction, 0).raw, texture), direction, -1, 0, texture)
        }
        return BakedItemModel(quads, null, GUILights.SIDE, texture, id = ItemModelResolver.MISSING)
    }

    fun clear() {
        definitions.clear()
        models.clear()
    }

    fun resolve(stack: ItemStack?, display: DisplayContext, owner: Entity?, seed: Int) = resolve(stack, display, owner?.let { EntityItemOwner(it) }, seed)

    fun resolve(stack: ItemStack?, display: DisplayContext, owner: ItemOwnerView?, seed: Int): ItemRenderState {
        return ItemModelResolver.resolve(stack, display, owner?.level ?: context.session?.world?.let { ClientItemLevel(it) }, owner, seed, this)
    }

    override val registries get() = context.session?.registries
    override val cameraPresent get() = context.session != null
    override val localPlayerPresent get() = context.session != null
    override val shiftDown get() = context.input.isKeyDown(ModifierKeys.SHIFT)

    override fun definition(id: ResourceLocation) = definitions[id]

    override fun keyDown(name: String) = KEYS[name]?.let { context.input.bindings.isDown(it) } ?: false

    override fun grass(temperature: Float, downfall: Float): Int {
        val t = temperature.coerceIn(0.0f, 1.0f).toDouble()
        val w = downfall.coerceIn(0.0f, 1.0f).toDouble() * t
        val column = ((1.0 - t) * 255.0).toInt()
        val row = ((1.0 - w) * 255.0).toInt()
        return context.tints.grass.getColor(row, column).rgb or (0xFF shl 24)
    }

    override fun potion(contents: Map<*, *>): Int? {
        val registry = registries?.statusEffect ?: return null
        val effects = (contents["custom_effects"] as? List<*>)?.mapNotNull { effect ->
            effect as? Map<*, *> ?: return@mapNotNull null
            val details = effect["details"] as? Map<*, *> ?: return@mapNotNull null
            if (details["show_particles"] == false) return@mapNotNull null
            val type = registry.getOrNull((effect["type_id"] as? Number)?.toInt() ?: return@mapNotNull null) ?: return@mapNotNull null
            Pair((type as? Colored ?: return@mapNotNull null).color.rgb, (details["amplifier"] as? Number)?.toInt() ?: 0)
        } ?: return null
        return ItemTintSource.mix(effects)
    }

    override fun specialExtents(type: ResourceLocation, data: de.bixilon.kutil.json.JsonObject, stack: ItemStack) = ItemStackDrawer.specialExtents(context, type, data, stack)

    companion object {
        val GENERATED = minecraft("builtin/generated")
        private const val MAX_DEPTH = 32

        private val KEYS = mapOf(
            "key.attack" to "attack", "key.use" to "use_item", "key.forward" to "move_forward", "key.left" to "move_left", "key.back" to "move_backwards",
            "key.right" to "move_right", "key.jump" to "move_jump", "key.sneak" to "move_sneak", "key.sprint" to "move_sprint", "key.drop" to "drop_item",
            "key.pickItem" to "pick_item", "key.swapOffhand" to "swap_items", "key.screenshot" to "take_screenshot", "key.fullscreen" to "toggle_fullscreen",
        ).mapValues { libreblock(it.value) }
    }
}
