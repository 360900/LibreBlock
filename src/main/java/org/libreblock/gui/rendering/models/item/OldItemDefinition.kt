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

import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation

/**
 * The item definition of an item model with `overrides` (before 1.21.4). The last case whose predicates all match is drawn.
 * Without a match the definition below it applies, which knows what the game draws by code; if it is a plain model, the pack's model replaces that.
 */
object OldItemDefinition {
    val TYPE = libreblock("overrides")

    /** [special]: the model [id] is drawn by code. A case is `predicate`, `model` and `own`, whether the pack has a shape for the model. */
    fun of(id: ResourceLocation, cases: List<Map<String, Any?>>, special: Boolean): JsonObject = mapOf("model" to mapOf("type" to TYPE.toString(), "base" to id.toString(), "special" to special, "cases" to cases))

    fun isUnlinked(definition: JsonObject?): Boolean {
        val model = definition?.get("model") as? Map<*, *> ?: return false
        return model["type"] == TYPE.toString() && "fallback" !in model
    }

    /** Puts [definition] over the definition [below] it. */
    fun link(definition: JsonObject, below: JsonObject?): JsonObject {
        val model = definition["model"] as Map<*, *>
        val base = mapOf("type" to "minecraft:model", "model" to model["base"])
        val lower = below?.get("model") as? Map<*, *>
        val special = model["special"] == true
        val fallback = when {
            lower == null -> if (special) mapOf("type" to "minecraft:empty") else base
            !special && lower["type"].toString().removePrefix("minecraft:") == "model" -> lower + base
            else -> lower
        }
        val tints = tints(lower)
        val known = HashSet<String>().also { models(lower, it) }
        val cases = (model["cases"] as List<*>).map { case ->
            case as Map<*, *>
            val name = case["model"].toString()
            // What the definition below draws in a state of its own, such as a pulled bow, it draws itself.
            val target = if (case["own"] != true && name in known) fallback else mapOf("type" to "minecraft:model", "model" to name) + (tints?.let { mapOf("tints" to it) } ?: emptyMap())
            mapOf("predicate" to case["predicate"], "model" to target)
        }
        val linked = if (cases.isEmpty()) fallback else mapOf("type" to TYPE.toString(), "cases" to cases, "fallback" to fallback)
        return (below ?: emptyMap()) + mapOf("model" to linked)
    }

    private fun tints(node: Any?): Any? = when (node) {
        is Map<*, *> -> node["tints"] ?: node.values.firstNotNullOfOrNull(::tints)
        is List<*> -> node.firstNotNullOfOrNull(::tints)
        else -> null
    }

    private fun models(node: Any?, result: MutableSet<String>) {
        when (node) {
            is Map<*, *> -> for ((key, value) in node) if (value is String && (key == "model" || key == "base")) result += ResourceLocation.of(value).toString() else models(value, result)
            is List<*> -> for (child in node) models(child, result)
        }
    }

    fun parse(data: JsonObject): ItemModelNode.Overrides {
        val values = Values()
        val cases = (data["cases"] as? List<*> ?: throw ItemDefinitionParseException("Missing cases")).map { case ->
            case as? Map<*, *> ?: throw ItemDefinitionParseException("Invalid case: $case")
            val predicates = (case["predicate"] as? Map<*, *> ?: emptyMap<Any, Any>()).map { (name, value) ->
                val threshold = (value as? Number)?.toFloat() ?: throw ItemDefinitionParseException("Invalid predicate value: $value")
                ItemModelNode.Overrides.Predicate(values[name.toString().removePrefix("minecraft:")], threshold)
            }
            Pair(predicates, ItemModelNode.parse(case["model"]))
        }
        return ItemModelNode.Overrides(cases, ItemModelNode.parse(data["fallback"]))
    }

    /** The values the predicates compare; null for one the stack does not have, which never matches. */
    private class Values {
        private val time by lazy { ItemRangeProperty.Time(source = "daytime") }
        private val spawn by lazy { ItemRangeProperty.Compass(target = "spawn") }
        private val lodestone by lazy { ItemRangeProperty.Compass(target = "lodestone") }
        private val recovery by lazy { ItemRangeProperty.Compass(target = "recovery") }

        operator fun get(name: String): (ItemResolveContext) -> Float? = when (name) {
            "custom_model_data" -> ItemRangeProperty.CustomModelData()::get
            "damage" -> { ctx -> if (ItemStackComponents.maxDamage(ctx.stack) == null) null else DAMAGE.get(ctx) }
            "damaged" -> { ctx -> if (ItemStackComponents.maxDamage(ctx.stack) == null) null else flag(ItemConditionProperty.Damaged.test(ctx)) }
            "broken" -> { ctx -> flag(ItemConditionProperty.Broken.test(ctx)) }
            "lefthanded" -> { ctx -> flag(ctx.livingOwner?.mainArm == Arms.LEFT) }
            "cooldown" -> ItemRangeProperty.Cooldown::get
            "cast" -> { ctx -> flag(ItemConditionProperty.FishingRodCast.test(ctx)) }
            "blocking", "throwing", "tooting" -> { ctx -> flag(using(ctx)) }
            "pulling" -> { ctx -> flag(using(ctx) && !charged(ctx)) }
            "pull" -> { ctx -> if (!using(ctx)) 0.0f else if (ctx.stack.item.identifier == CROSSBOW) ItemRangeProperty.CrossbowPull.get(ctx) else ItemRangeProperty.UseDuration().get(ctx) / BOW_TICKS }
            "charged" -> { ctx -> flag(charged(ctx)) }
            "firework" -> { ctx -> flag(ItemSelectProperty.ChargeType.get(ctx) == "rocket") }
            "brushing" -> { ctx -> ItemRangeProperty.UseCycle(BRUSH_TICKS).get(ctx) / BRUSH_TICKS }
            "filled" -> ItemRangeProperty.BundleFullness::get
            "level" -> { ctx -> state(ctx, "level", 15.0f) }
            "honey_level" -> { ctx -> state(ctx, "honey_level", 5.0f) }
            "time" -> { ctx -> time.get(ctx) }
            "angle" -> { ctx -> compass(ctx.stack).get(ctx) }
            else -> { _ -> null }
        }

        private fun compass(stack: ItemStack) = when {
            stack.item.identifier == RECOVERY_COMPASS -> recovery
            ItemStackComponents.has(stack, ItemStackComponents.LODESTONE_TRACKER) -> lodestone
            else -> spawn
        }

        private fun flag(value: Boolean) = if (value) 1.0f else 0.0f

        private fun using(ctx: ItemResolveContext) = ItemConditionProperty.UsingItem.test(ctx)

        private fun charged(ctx: ItemResolveContext) = ItemSelectProperty.ChargeType.get(ctx) != "none"

        private fun state(ctx: ItemResolveContext, name: String, max: Float) = ItemSelectProperty.BlockState(name).get(ctx)?.toFloatOrNull()?.div(max)

        private companion object {
            val DAMAGE = ItemRangeProperty.Damage()
            val CROSSBOW = minecraft("crossbow")
            val RECOVERY_COMPASS = minecraft("recovery_compass")
            const val BOW_TICKS = 20.0f
            const val BRUSH_TICKS = 10.0f
        }
    }
}
