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

package org.libreblock.gui.rendering.models.item.special

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.chunk.entities.model.rotateAxisAssign
import org.libreblock.gui.rendering.models.item.ItemDefinitionParseException
import org.libreblock.gui.rendering.models.item.ItemSelectProperty
import org.libreblock.util.MonotonicClock

/** A node of an item model definition (`items/<name>.json`), reduced to the special models it selects. */
sealed interface ItemDefinitionNode {

    fun resolve(stack: ItemStack): List<Special>

    /** Every special model of every branch. */
    fun all(): List<Special> = when (this) {
        is Special -> listOf(this)
        is Empty -> emptyList()
        is Composite -> models.flatMap { it.all() }
        is Select -> cases.flatMap { it.second.all() } + fallback.all()
    }

    /** A special model: its type, its data object, the base model and the transformation in blocks. */
    data class Special(val type: String, val data: JsonObject, val base: ResourceLocation?, val transformation: Mat4f) : ItemDefinitionNode {
        override fun resolve(stack: ItemStack) = listOf(this)
    }

    data object Empty : ItemDefinitionNode {
        override fun resolve(stack: ItemStack) = emptyList<Special>()
    }

    data class Composite(val models: List<ItemDefinitionNode>) : ItemDefinitionNode {
        override fun resolve(stack: ItemStack) = models.flatMap { it.resolve(stack) }
    }

    /** Selects by a value of the stack or the client; unsupported properties use the fallback. */
    data class Select(val value: (ItemStack) -> String?, val cases: List<Pair<Set<String>, ItemDefinitionNode>>, val fallback: ItemDefinitionNode) : ItemDefinitionNode {
        override fun resolve(stack: ItemStack): List<Special> {
            val value = value(stack) ?: return fallback.resolve(stack)
            return (cases.firstOrNull { value in it.first }?.second ?: fallback).resolve(stack)
        }
    }

    companion object {

        /** Parses a definition; [wallClock] is the system wall clock of `minecraft:local_time` (spec other/gaps-8 statement 30). */
        fun parse(data: Any?, wallClock: () -> Long = System::currentTimeMillis, monotonicClock: () -> Long = { MonotonicClock.millis }): ItemDefinitionNode {
            if (data !is Map<*, *>) return Empty
            @Suppress("UNCHECKED_CAST")
            data as JsonObject
            return when (data["type"]?.toString()?.substringAfter(':')) {
                "special" -> {
                    val model = data["model"] as? Map<*, *> ?: return Empty
                    @Suppress("UNCHECKED_CAST")
                    Special(model["type"].toString().substringAfter(':'), model as JsonObject, data["base"]?.let { ResourceLocation.of(it.toString()) }, transformation(data["transformation"]))
                }

                "composite" -> Composite((data["models"] as? List<*>)?.map { parse(it, wallClock, monotonicClock) } ?: emptyList())
                "overrides" -> parse(data["fallback"], wallClock, monotonicClock)
                "condition" -> parse(data["on_false"], wallClock, monotonicClock)
                "select" -> select(data, wallClock, monotonicClock)
                "range_dispatch" -> parse(data["fallback"], wallClock, monotonicClock)
                else -> Empty
            }
        }

        private fun select(data: JsonObject, wallClock: () -> Long, monotonicClock: () -> Long): ItemDefinitionNode {
            val fallback = parse(data["fallback"], wallClock, monotonicClock)
            val cases = (data["cases"] as? List<*>)?.mapNotNull { case ->
                val case = case as? Map<*, *> ?: return@mapNotNull null
                val values = when (val values = case["when"]) {
                    is List<*> -> values.map { it.toString() }.toSet()
                    null -> return@mapNotNull null
                    else -> setOf(values.toString())
                }
                Pair(values, parse(case["model"], wallClock, monotonicClock))
            } ?: emptyList()
            val value: (ItemStack) -> String? = when (data["property"]?.toString()?.substringAfter(':')) {
                "local_time" -> localTime(ItemSelectProperty.LocalTime(data["pattern"]?.toString() ?: throw ItemDefinitionParseException("Missing local_time.pattern"), data["locale"]?.toString() ?: "", data["time_zone"]?.toString(), wallClock, monotonicClock), wallClock, monotonicClock)
                "block_state" -> blockState(data["block_state_property"]?.toString() ?: return fallback)
                else -> return fallback
            }
            return Select(value, cases, fallback)
        }

        private fun localTime(property: ItemSelectProperty.LocalTime, wallClock: () -> Long, monotonicClock: () -> Long): (ItemStack) -> String? = { property.getAt(monotonicClock(), wallClock()) }

        private fun blockState(property: String): (ItemStack) -> String? = { stack ->
            (stack.components[BLOCK_STATE] as? List<*>)?.firstNotNullOfOrNull { entry ->
                val entry = entry as? Map<*, *> ?: return@firstNotNullOfOrNull null
                if (entry["name"] == property) entry["value"]?.toString() else null
            }
        }

        /** A transformation in blocks: 16 row-major numbers, or translation, left rotation, scale and right rotation. */
        fun transformation(data: Any?): Mat4f {
            val matrix = MMat4f()
            when (data) {
                is List<*> -> if (data.size == 16) {
                    for (index in 0 until 16) matrix[index / 4, index % 4] = (data[index] as Number).toFloat()
                }

                is Map<*, *> -> {
                    vector(data["translation"])?.let { matrix.translateAssign(it) }
                    rotation(data["left_rotation"])?.let { matrix *= it }
                    vector(data["scale"])?.let { matrix.scaleAssign(it) }
                    rotation(data["right_rotation"])?.let { matrix *= it }
                }
            }
            return matrix.unsafe
        }

        private fun vector(data: Any?): Vec3f? {
            val list = data as? List<*> ?: return null
            if (list.size != 3) return null
            return Vec3f((list[0] as Number).toFloat(), (list[1] as Number).toFloat(), (list[2] as Number).toFloat())
        }

        /** A quaternion as x, y, z, w, or an axis and an angle in radians. */
        fun rotation(data: Any?): Mat4f? {
            val matrix = MMat4f()
            when (data) {
                is List<*> -> {
                    if (data.size != 4) return null
                    val x = (data[0] as Number).toFloat()
                    val y = (data[1] as Number).toFloat()
                    val z = (data[2] as Number).toFloat()
                    val w = (data[3] as Number).toFloat()
                    matrix[0, 0] = 1 - 2 * (y * y + z * z); matrix[0, 1] = 2 * (x * y - z * w); matrix[0, 2] = 2 * (x * z + y * w)
                    matrix[1, 0] = 2 * (x * y + z * w); matrix[1, 1] = 1 - 2 * (x * x + z * z); matrix[1, 2] = 2 * (y * z - x * w)
                    matrix[2, 0] = 2 * (x * z - y * w); matrix[2, 1] = 2 * (y * z + x * w); matrix[2, 2] = 1 - 2 * (x * x + y * y)
                }

                is Map<*, *> -> matrix.rotateAxisAssign(vector(data["axis"]) ?: return null, (data["angle"] as? Number)?.toFloat() ?: return null)
                else -> return null
            }
            return matrix.unsafe
        }

        private val BLOCK_STATE = ResourceLocation.of("minecraft:block_state")
    }
}
