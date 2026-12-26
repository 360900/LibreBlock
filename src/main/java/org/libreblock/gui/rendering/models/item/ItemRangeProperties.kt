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
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.PerItemPredictions
import org.libreblock.data.world.positions.BlockPosition
import kotlin.math.PI
import kotlin.math.atan2

/** Rule 22a: a needle that eases towards its target once per game time. */
class ItemWobbler(val factor: Float, val wobble: Boolean) {
    var rotation = 0.0f
    var velocity = 0.0f
    var time = 0L

    fun due(gameTime: Long) = !wobble || time != gameTime

    fun update(gameTime: Long, target: Float) {
        time = gameTime
        if (!wobble) {
            rotation = target; return
        }
        val delta = posmod(target - rotation + 0.5f, 1.0f) - 0.5f
        velocity = (velocity + 0.1f * delta) * factor
        rotation = posmod(rotation + velocity, 1.0f)
    }

    companion object {
        fun posmod(value: Float, modulo: Float) = (value % modulo + modulo) % modulo
    }
}

sealed interface ItemRangeProperty {
    fun get(ctx: ItemResolveContext): Float

    data class CustomModelData(val index: Int = 0) : ItemRangeProperty {
        override fun get(ctx: ItemResolveContext): Float {
            val data = ItemStackComponents.get(ctx.stack, ItemStackComponents.CUSTOM_MODEL_DATA, ctx.registries) as? Map<*, *>
            return ((data?.get("floats") as? List<*>)?.getOrNull(index) as? Number)?.toFloat() ?: 0.0f
        }
    }

    data object BundleFullness : ItemRangeProperty {
        override fun get(ctx: ItemResolveContext) = ItemDecorations.bundleWeight(ctx.stack, ctx.registries)?.toFloat() ?: 0.0f
    }

    data class Damage(val normalize: Boolean = true) : ItemRangeProperty {
        override fun get(ctx: ItemResolveContext): Float {
            val max = ItemStackComponents.maxDamage(ctx.stack) ?: 0
            val damage = (ItemStackComponents.damage(ctx.stack) ?: 0).coerceIn(0, maxOf(max, 0))
            if (normalize) return (damage.toFloat() / max).coerceIn(0.0f, 1.0f)
            return damage.toFloat().coerceIn(0.0f, max.toFloat())
        }
    }

    data class Count(val normalize: Boolean = true) : ItemRangeProperty {
        override fun get(ctx: ItemResolveContext): Float {
            val max = ItemStackComponents.maxStackSize(ctx.stack)
            if (normalize) return (ctx.stack.count.toFloat() / max).coerceIn(0.0f, 1.0f)
            return ctx.stack.count.coerceIn(0, max).toFloat()
        }
    }

    data object Cooldown : ItemRangeProperty {
        override fun get(ctx: ItemResolveContext): Float {
            val owner = ctx.owner?.takeIf { it.player } ?: return 0.0f
            return owner.cooldown(ctx.stack, 0.0f)
        }
    }

    data object CrossbowPull : ItemRangeProperty {
        override fun get(ctx: ItemResolveContext): Float {
            val owner = ctx.owner ?: return 0.0f
            val random = owner.livingRandom ?: return 0.0f
            if ((ItemStackComponents.get(ctx.stack, ItemStackComponents.CHARGED_PROJECTILES, ctx.registries) as? List<*>)?.isNotEmpty() == true) return 0.0f
            return PerItemPredictions.chargeFraction((CROSSBOW_USE_DURATION - owner.remainingUseTicks).toFloat(), PerItemPredictions.crossbowChargeDuration(ctx.stack, random, ctx.registries))
        }
    }

    data class UseDuration(val remaining: Boolean = false) : ItemRangeProperty {
        override fun get(ctx: ItemResolveContext): Float {
            val owner = ctx.livingOwner ?: return 0.0f
            if (owner.useStack !== ctx.stack) return 0.0f
            return (if (remaining) owner.remainingUseTicks else owner.useDuration - owner.remainingUseTicks).toFloat()
        }
    }

    data class UseCycle(val period: Float = 1.0f) : ItemRangeProperty {
        override fun get(ctx: ItemResolveContext): Float {
            val owner = ctx.livingOwner ?: return 0.0f
            if (owner.useStack !== ctx.stack) return 0.0f
            return owner.remainingUseTicks % period
        }
    }

    class Time(val wobble: Boolean = true, val source: String, private val random: () -> Float = java.util.Random()::nextFloat) : ItemRangeProperty {
        val wobbler = ItemWobbler(0.9f, wobble)

        override fun get(ctx: ItemResolveContext): Float {
            val owner = ctx.owner ?: return 0.0f
            val level = ctx.level ?: owner.level ?: return 0.0f
            val target = when (source) {
                "daytime" -> level.sunAngle(owner.position) / 360.0f
                "moon_phase" -> level.moonPhase(owner.position) / 8.0f
                else -> random()
            }
            if (wobbler.due(level.gameTime)) wobbler.update(level.gameTime, target)
            return wobbler.rotation
        }
    }

    class Compass(val wobble: Boolean = true, val target: String, private val random: () -> Float = java.util.Random()::nextFloat) : ItemRangeProperty {
        val wobbler = ItemWobbler(0.8f, wobble)
        val noTarget = ItemWobbler(0.8f, wobble)

        override fun get(ctx: ItemResolveContext): Float {
            val owner = ctx.owner ?: return 0.0f
            val level = ctx.level ?: owner.level ?: return 0.0f
            val time = level.gameTime
            val target = target(ctx, level)
            if (target == null || target.first != level.dimension || distance2(owner, target.second) < 1.0E-5f) {
                if (noTarget.due(time)) noTarget.update(time, random())
                return ItemWobbler.posmod(noTarget.rotation + hash(ctx.seed), 1.0f)
            }
            val position = target.second
            val angle = (atan2(position.z + 0.5 - owner.position.z, position.x + 0.5 - owner.position.x) / (2.0 * PI).toFloat()).toFloat()
            val yaw = ItemWobbler.posmod(owner.visualYaw / 360.0f, 1.0f)
            if (ctx.livingOwner?.localPlayer == true && level.runsNormally) {
                if (wobbler.due(time)) wobbler.update(time, 0.5f - (yaw - 0.25f))
                return ItemWobbler.posmod(angle + wobbler.rotation, 1.0f)
            }
            return ItemWobbler.posmod(0.5f - (yaw - 0.25f - angle), 1.0f)
        }

        private fun target(ctx: ItemResolveContext, level: ItemLevelView): Pair<ResourceLocation?, BlockPosition>? = when (target) {
            "lodestone" -> lodestone(ItemStackComponents.get(ctx.stack, ItemStackComponents.LODESTONE_TRACKER, ctx.registries) as? Map<*, *>)
            "spawn" -> level.spawnPosition?.let { Pair(level.spawnDimension, it) }
            "recovery" -> ctx.livingOwner?.takeIf { it.player }?.let { owner -> owner.lastDeathPosition?.let { Pair(owner.lastDeathDimension, it) } }
            else -> null
        }

        private fun lodestone(tracker: Map<*, *>?): Pair<ResourceLocation?, BlockPosition>? {
            if (tracker == null || tracker["has_global_position"] == false) return null
            val position = when (val raw = tracker["position"]) {
                is BlockPosition -> raw
                is Long -> BlockPosition((raw shr 38).toInt(), (raw shl 52 shr 52).toInt(), (raw shl 26 shr 38).toInt())
                else -> return null
            }
            return Pair(tracker["dimension"]?.let { ResourceLocation.of(it.toString()) }, position)
        }

        private fun distance2(owner: ItemOwnerView, position: BlockPosition): Double {
            val x = position.x + 0.5 - owner.position.x
            val y = position.y + 0.5 - owner.position.y
            val z = position.z + 0.5 - owner.position.z
            return x * x + y * y + z * z
        }

        companion object {
            fun hash(seed: Int) = (seed * 1327217883).toFloat() / 2.1474836E9f
        }
    }

    companion object {
        const val CROSSBOW_USE_DURATION = 72000

        private fun bool(data: JsonObject, key: String, default: Boolean) = data[key] as? Boolean ?: default

        fun parse(data: JsonObject): ItemRangeProperty {
            val property = ResourceLocation.of(data["property"]?.toString() ?: throw ItemDefinitionParseException("Missing range property"))
            if (property.namespace != Namespaces.MINECRAFT) throw ItemDefinitionParseException("Unknown range property: $property")
            return when (property.path) {
                "custom_model_data" -> CustomModelData(ItemConditionProperty.index(data))
                "bundle/fullness" -> BundleFullness
                "damage" -> Damage(bool(data, "normalize", true))
                "count" -> Count(bool(data, "normalize", true))
                "cooldown" -> Cooldown
                "crossbow/pull" -> CrossbowPull
                "use_duration" -> UseDuration(bool(data, "remaining", false))
                "use_cycle" -> {
                    val period = (data["period"] as? Number)?.toFloat() ?: 1.0f
                    if (period <= 0.0f) throw ItemDefinitionParseException("Use cycle period must be positive: $period")
                    UseCycle(period)
                }

                "time" -> Time(bool(data, "wobble", true), enum(data["source"], "source", "random", "daytime", "moon_phase"))
                "compass" -> Compass(bool(data, "wobble", true), enum(data["target"], "target", "none", "lodestone", "spawn", "recovery"))
                else -> throw ItemDefinitionParseException("Unknown range property: $property")
            }
        }

        private fun enum(value: Any?, name: String, vararg values: String): String {
            val string = value?.toString() ?: throw ItemDefinitionParseException("Missing $name")
            if (string !in values) throw ItemDefinitionParseException("Invalid $name: $string")
            return string
        }
    }
}
