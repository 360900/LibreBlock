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

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.gui.rendering.chunk.entities.model.SpecialModel
import org.libreblock.gui.rendering.models.item.special.SpecialItemModels
import org.libreblock.gui.rendering.models.raw.light.GUILights
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate

/** An item model definition (`assets/<namespace>/items/<path>.json`). */
class ItemDefinition(
    val model: ItemModelNode,
    val handAnimationOnSwap: Boolean = true,
    val oversizedInGui: Boolean = false,
    val swapAnimationScale: Float = 1.0f,
) {
    var broken = false

    /** Whether the drawing of a stack depends on the stack alone, not on time, input, its holder or a texture that is still loading. */
    val fixed by lazy { fixed(model) }

    private fun fixed(node: ItemModelNode): Boolean = when (node) {
        is ItemModelNode.Empty -> true
        is ItemModelNode.Model -> node.tints.none { it is ItemTintSource.Team }
        is ItemModelNode.Composite -> node.models.all(::fixed)
        is ItemModelNode.Special -> node.type.path != "player_head"
        else -> false
    }

    /**
     * Bakes every model node through [models]; a `minecraft:model` that fails (null) breaks the definition, a special one only its node (rules 1 and 14).
     * A model baked as the missing model, one that cannot be found (rendering/terrain 12), is the missing model of rule 15 in its node only.
     */
    fun bake(models: (ResourceLocation) -> BakedItemModel?) {
        broken = false
        fun found(model: BakedItemModel?) = model?.takeUnless { it.id == ItemModelResolver.MISSING }
        fun visit(node: ItemModelNode) {
            when (node) {
                is ItemModelNode.Model -> node.baked = found(models(node.model).also { if (it == null) broken = true })
                is ItemModelNode.Special -> node.baked = if (SpecialItemModels.valid(node.type, node.data)) found(models(node.base)) else null
                else -> Unit
            }
            node.children().forEach(::visit)
        }
        visit(model)
    }

    companion object {

        fun parse(data: JsonObject) = ItemDefinition(
            ItemModelNode.parse(data["model"] ?: throw ItemDefinitionParseException("Missing model")),
            data["hand_animation_on_swap"] as? Boolean ?: true,
            data["oversized_in_gui"] as? Boolean ?: false,
            (data["swap_animation_scale"] as? Number)?.toFloat() ?: 1.0f,
        )
    }
}

sealed interface ItemModelNode {

    fun resolve(state: ItemRenderState, ctx: ItemResolveContext, transform: Mat4f)

    fun children(): List<ItemModelNode> = emptyList()

    data object Empty : ItemModelNode {
        override fun resolve(state: ItemRenderState, ctx: ItemResolveContext, transform: Mat4f) {
            state.identity += this
        }
    }

    class Model(val model: ResourceLocation, val tints: List<ItemTintSource>, val transformation: Mat4f) : ItemModelNode {
        var baked: BakedItemModel? = null

        override fun resolve(state: ItemRenderState, ctx: ItemResolveContext, transform: Mat4f) {
            state.identity += this
            val transform = ItemTransform.compose(transform, transformation)
            val baked = baked ?: return ItemModelResolver.missing(state, ctx, transform)
            val geometry = baked.geometry
            val colors = IntArray(tints.size) { tints[it].calculate(ctx) }
            for (color in colors) state.identity += color
            val layer = ItemRenderState.Layer(
                quads = geometry.quads,
                tints = colors,
                glint = ItemGlint.kindForModel(ctx.stack, ctx.environment::compass),
                display = ctx.context.toPosition()?.let { baked.display?.get(it) },
                localTransform = transform,
                guiLight = baked.guiLight,
                particle = baked.particle,
                renderType = geometry.renderType,
                extents = geometry.extents,
                model = model,
            )
            state.add(layer, geometry.animated)
        }
    }

    class Composite(val models: List<ItemModelNode>, val transformation: Mat4f) : ItemModelNode {
        override fun resolve(state: ItemRenderState, ctx: ItemResolveContext, transform: Mat4f) {
            state.identity += this
            val transform = ItemTransform.compose(transform, transformation)
            for (model in models) model.resolve(state, ctx, transform)
        }

        override fun children() = models
    }

    class Condition(val property: ItemConditionProperty, val onTrue: ItemModelNode, val onFalse: ItemModelNode, val transformation: Mat4f) : ItemModelNode {
        override fun resolve(state: ItemRenderState, ctx: ItemResolveContext, transform: Mat4f) {
            state.identity += this
            (if (property.test(ctx)) onTrue else onFalse).resolve(state, ctx, ItemTransform.compose(transform, transformation))
        }

        override fun children() = listOf(onTrue, onFalse)
    }

    class Select(
        val property: ItemSelectProperty,
        val cases: Map<Any, ItemModelNode>,
        val fallback: ItemModelNode?,
        val transformation: Mat4f,
        val rawCases: List<Pair<Any?, ItemModelNode>> = emptyList(),
    ) : ItemModelNode {
        private val decoded = ItemLevelCache<Map<Any, ItemModelNode>>()

        private fun casesFor(ctx: ItemResolveContext): Map<Any, ItemModelNode> {
            val level = ctx.level ?: return cases
            if (!property.registryDependent || rawCases.isEmpty()) return cases
            return decoded.get(level, ctx.registries) {
                val result = LinkedHashMap<Any, ItemModelNode>()
                for ((raw, model) in rawCases) {
                    val value = try {
                        property.decodeCaseValue(raw, ctx.registries)
                    } catch (_: Exception) {
                        continue
                    }
                    if (value != null) result[value] = model
                }
                result
            }
        }

        override fun resolve(state: ItemRenderState, ctx: ItemResolveContext, transform: Mat4f) {
            state.identity += this
            val transform = ItemTransform.compose(transform, transformation)
            val node = property.get(ctx)?.let { casesFor(ctx)[it] } ?: fallback ?: return ItemModelResolver.missing(state, ctx, transform)
            node.resolve(state, ctx, transform)
        }

        override fun children() = cases.values.toList() + listOfNotNull(fallback)
    }

    class RangeDispatch(val property: ItemRangeProperty, val scale: Float, val thresholds: FloatArray, val models: List<ItemModelNode>, val fallback: ItemModelNode?, val transformation: Mat4f) : ItemModelNode {

        /** Rule 13: the last entry whose threshold is at most [value], or -1. */
        fun index(value: Float): Int {
            if (value.isNaN()) return -1
            if (thresholds.size < LINEAR_LIMIT) {
                for ((index, threshold) in thresholds.withIndex()) {
                    if (threshold > value) return index - 1
                }
                return thresholds.size - 1
            }
            val index = thresholds.binarySearch(value)
            return if (index < 0) -index - 2 else index
        }

        override fun resolve(state: ItemRenderState, ctx: ItemResolveContext, transform: Mat4f) {
            state.identity += this
            val transform = ItemTransform.compose(transform, transformation)
            val index = index(property.get(ctx) * scale)
            val node = (if (index >= 0) models[index] else fallback) ?: return ItemModelResolver.missing(state, ctx, transform)
            node.resolve(state, ctx, transform)
        }

        override fun children() = models + listOfNotNull(fallback)

        companion object {
            const val LINEAR_LIMIT = 16
        }
    }

    /** See [OldItemDefinition]. */
    class Overrides(val cases: List<Pair<List<Predicate>, ItemModelNode>>, val fallback: ItemModelNode) : ItemModelNode {

        class Predicate(val value: (ItemResolveContext) -> Float?, val threshold: Float) {
            fun matches(ctx: ItemResolveContext) = value(ctx)?.let { it >= threshold } ?: false
        }

        override fun resolve(state: ItemRenderState, ctx: ItemResolveContext, transform: Mat4f) {
            state.identity += this
            val node = cases.lastOrNull { (predicates, _) -> predicates.all { it.matches(ctx) } }?.second ?: fallback
            node.resolve(state, ctx, transform)
        }

        override fun children() = cases.map { it.second } + fallback
    }

    class Special(val base: ResourceLocation, val type: ResourceLocation, val data: JsonObject, val transformation: Mat4f) : ItemModelNode {
        var baked: BakedItemModel? = null

        private var cachedComponents: ItemComponents? = null
        private var cachedRegistries: Registries? = null
        private var cachedRevision = -1
        private var cachedModel: SpecialModel? = null
        private var hasCachedModel = false

        private fun modelFor(ctx: ItemResolveContext): SpecialModel? {
            val components = ctx.stack.components
            val registries = ctx.registries
            val revision = registries?.revision ?: -1
            synchronized(this) {
                if (hasCachedModel && cachedComponents == components && cachedRegistries === registries && cachedRevision == revision) return cachedModel
                val model = SpecialItemModels.create(type.path, data, components, registries)
                cachedComponents = components
                cachedRegistries = registries
                cachedRevision = revision
                cachedModel = model
                hasCachedModel = true
                return model
            }
        }

        override fun resolve(state: ItemRenderState, ctx: ItemResolveContext, transform: Mat4f) {
            state.identity += this
            val transform = ItemTransform.compose(transform, transformation)
            val baked = baked ?: return ItemModelResolver.missing(state, ctx, transform)
            val model = modelFor(ctx)
            model?.let { state.identity += SpecialItemModels.arguments(type, it, ctx.stack, ctx.environment) }
            val layer = ItemRenderState.Layer(
                special = type,
                specialData = data,
                specialModel = model,
                glint = ItemGlint.kindForSpecial(ctx.stack, type, ctx.environment::compass),
                display = ctx.context.toPosition()?.let { baked.display?.get(it) },
                localTransform = transform,
                guiLight = baked.guiLight,
                particle = baked.particle,
                extents = if (model != null) ctx.environment.specialExtents(type, data, ctx.stack, model) else ItemRenderState.EMPTY_FLOATS,
                model = base,
            )
            state.add(layer)
        }
    }

    data object BundleSelectedItem : ItemModelNode {
        override fun resolve(state: ItemRenderState, ctx: ItemResolveContext, transform: Mat4f) {
            state.identity += this
            val index = ctx.stack.bundleSelectedIndex
            if (index == -1) return
            val selected = selected(ctx, index) ?: return
            ItemModelResolver.append(state, ctx.with(selected), true)
        }

        private fun selected(ctx: ItemResolveContext, index: Int): ItemStack? {
            val contents = ItemStackComponents.get(ctx.stack, ItemStackComponents.BUNDLE_CONTENTS, ctx.registries) as? List<*> ?: return null
            return when (val entry = contents.getOrNull(index)) {
                is ItemStack -> entry.copy(count = entry.count)
                is ItemStackTemplate -> ctx.registries?.item?.getOrNull(entry.item)?.let { ItemStack(it, entry.count, components = entry.components) }
                else -> null
            }
        }
    }

    companion object {
        private val NO_TRANSFORMATION = setOf("empty", "bundle/selected_item")

        fun parse(data: Any?): ItemModelNode {
            if (data !is Map<*, *>) throw ItemDefinitionParseException("Model node must be an object: $data")
            @Suppress("UNCHECKED_CAST")
            data as JsonObject
            val type = ResourceLocation.of(data["type"]?.toString() ?: throw ItemDefinitionParseException("Missing model type"))
            if (type == OldItemDefinition.TYPE) return OldItemDefinition.parse(data)
            if (type.namespace != Namespaces.MINECRAFT) throw ItemDefinitionParseException("Unknown model type: $type")
            val transformation = if (type.path in NO_TRANSFORMATION) ItemTransform.IDENTITY else ItemTransform.parseTransformation(data["transformation"])
            return when (type.path) {
                "empty" -> Empty
                "model" -> Model(id(data["model"], "model"), (data["tints"] as? List<*>)?.map { ItemTintSource.parse(it) } ?: emptyList(), transformation)
                "composite" -> composite(list(data["models"], "models").map { parse(it) }, transformation)
                "condition" -> Condition(ItemConditionProperty.parse(data), parse(data["on_true"] ?: throw ItemDefinitionParseException("Missing on_true")), parse(data["on_false"] ?: throw ItemDefinitionParseException("Missing on_false")), transformation)
                "select" -> select(data, transformation)
                "range_dispatch" -> range(data, transformation)
                "special" -> {
                    @Suppress("UNCHECKED_CAST")
                    val model = data["model"] as? JsonObject ?: throw ItemDefinitionParseException("Missing special model")
                    Special(id(data["base"], "base"), id(model["type"], "special model type"), model, transformation)
                }

                "bundle/selected_item" -> BundleSelectedItem
                else -> throw ItemDefinitionParseException("Unknown model type: $type")
            }
        }

        private fun composite(models: List<ItemModelNode>, transformation: Mat4f) = when {
            models.isEmpty() && transformation._0 === ItemTransform.IDENTITY._0 -> Empty
            else -> Composite(models, transformation)
        }

        private fun select(data: JsonObject, transformation: Mat4f): Select {
            val property = ItemSelectProperty.parse(data)
            val cases = list(data["cases"], "cases")
            if (cases.isEmpty()) throw ItemDefinitionParseException("Empty select cases")
            val map = LinkedHashMap<Any, ItemModelNode>()
            val raw = if (property.registryDependent) ArrayList<Pair<Any?, ItemModelNode>>() else null
            for (case in cases) {
                val case = case as? Map<*, *> ?: throw ItemDefinitionParseException("Invalid select case: $case")
                val values = when (val value = case["when"]) {
                    null -> throw ItemDefinitionParseException("Missing select case value")
                    is List<*> -> value.ifEmpty { throw ItemDefinitionParseException("Empty select case value list") }
                    else -> listOf(value)
                }
                val model = parse(case["model"])
                for (value in values) {
                    val decoded = property.decodeCaseValue(value) ?: throw ItemDefinitionParseException("Invalid select case value: $value")
                    if (map.put(decoded, model) != null) throw ItemDefinitionParseException("Duplicate select case value: $value")
                    raw?.add(value to model)
                }
            }
            return Select(property, map, data["fallback"]?.let { parse(it) }, transformation, raw ?: emptyList())
        }

        private fun range(data: JsonObject, transformation: Mat4f): RangeDispatch {
            val property = ItemRangeProperty.parse(data)
            val entries = list(data["entries"], "entries").map {
                val entry = it as? Map<*, *> ?: throw ItemDefinitionParseException("Invalid range entry: $it")
                val threshold = (entry["threshold"] as? Number)?.toFloat() ?: throw ItemDefinitionParseException("Missing range threshold")
                Pair(threshold, parse(entry["model"]))
            }.sortedBy { it.first }
            return RangeDispatch(property, (data["scale"] as? Number)?.toFloat() ?: 1.0f, FloatArray(entries.size) { entries[it].first }, entries.map { it.second }, data["fallback"]?.let { parse(it) }, transformation)
        }

        private fun id(value: Any?, name: String) = ResourceLocation.of(value?.toString() ?: throw ItemDefinitionParseException("Missing $name"))

        private fun list(value: Any?, name: String) = value as? List<*> ?: throw ItemDefinitionParseException("Missing $name")
    }
}

object ItemModelResolver {

    fun resolve(stack: ItemStack?, context: DisplayContext, level: ItemLevelView?, owner: ItemOwnerView?, seed: Int, environment: ItemModelEnvironment): ItemRenderState {
        val state = ItemRenderState(context)
        if (ItemStackComponents.isEmpty(stack)) return state
        append(state, ItemResolveContext(stack!!, context, level, owner, seed, environment))
        return state
    }

    fun append(state: ItemRenderState, ctx: ItemResolveContext, nested: Boolean = false) {
        val id = ItemStackComponents.itemModel(ctx.stack) ?: return
        val definition = ctx.environment.definition(id) ?: return missing(state, ctx, ItemTransform.IDENTITY)
        state.oversizedInGui = definition.oversizedInGui
        if (!nested) {
            state.handAnimationOnSwap = definition.handAnimationOnSwap
            state.swapAnimationScale = definition.swapAnimationScale
        }
        if (definition.broken) return missing(state, ctx, ItemTransform.IDENTITY)
        definition.model.resolve(state, ctx, ItemTransform.IDENTITY)
    }

    /** Rule 15: the missing cube without display transforms. */
    fun missing(state: ItemRenderState, ctx: ItemResolveContext, transform: Mat4f) {
        val missing = ctx.environment.missing
        state.identity += missing
        state.add(ItemRenderState.Layer(quads = missing.quads, localTransform = transform, guiLight = GUILights.SIDE, particle = missing.particle, extents = missing.geometry.extents, model = MISSING))
    }

    val MISSING = minecraft("builtin/missing")
}
