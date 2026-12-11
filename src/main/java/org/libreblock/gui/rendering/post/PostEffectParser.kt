/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.post

import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import org.libreblock.data.registries.identified.ResourceLocation
import kotlin.math.floor

object PostEffectParser {
    private val MAPPER = ObjectMapper().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)

    fun parse(json: String): PostEffectDefinition {
        val root = try {
            MAPPER.readTree(json)
        } catch (error: Exception) {
            throw PostEffectException("Invalid json: ${error.message}")
        }
        if (root == null || !root.isObject) throw PostEffectException("Not an object")
        val targets = root.opt("targets")?.let { node ->
            if (!node.isObject) throw PostEffectException("targets is not an object")
            node.properties().associate { (key, value) -> id(key) to target(value) }
        } ?: emptyMap()
        val passes = root.opt("passes")?.let { node -> node.list("passes").map { pass(it) } } ?: emptyList()
        return PostEffectDefinition(targets, passes)
    }

    private fun JsonNode.opt(key: String): JsonNode? = get(key)?.takeUnless { it.isNull }

    private fun JsonNode.need(key: String): JsonNode = opt(key) ?: throw PostEffectException("Missing $key")

    private fun JsonNode.list(name: String): List<JsonNode> {
        if (!isArray) throw PostEffectException("$name is not a list")
        return toList()
    }

    private fun id(value: String): ResourceLocation = try {
        ResourceLocation.of(value)
    } catch (error: Exception) {
        throw PostEffectException("Invalid id $value")
    }

    private fun JsonNode.id(): ResourceLocation {
        if (!isTextual) throw PostEffectException("Not an id: $this")
        return id(asText())
    }

    private fun JsonNode.string(): String {
        if (!isTextual) throw PostEffectException("Not a string: $this")
        return asText()
    }

    private fun JsonNode.boolean(): Boolean {
        if (!isBoolean) throw PostEffectException("Not a boolean: $this")
        return asBoolean()
    }

    private fun JsonNode.number(): Double {
        if (!isNumber) throw PostEffectException("Not a number: $this")
        return asDouble()
    }

    private fun JsonNode.integer(): Int? {
        if (!isNumber) return null
        val value = asDouble()
        if (value != floor(value) || value < Int.MIN_VALUE || value > Int.MAX_VALUE) return null
        return value.toInt()
    }

    private fun JsonNode.int(): Int = integer() ?: throw PostEffectException("Not an integer: $this")

    private fun JsonNode.positive(): Int = int().also { if (it < 1) throw PostEffectException("Size must be at least 1: $it") }

    private fun JsonNode.numbers(count: Int): DoubleArray {
        val list = list("value")
        if (list.size != count) throw PostEffectException("Expected $count numbers, got ${list.size}")
        return DoubleArray(count) { list[it].number() }
    }

    fun clearColor(node: JsonNode): Int {
        node.integer()?.let { return it }
        if (!node.isArray) throw PostEffectException("Invalid clear color: $node")
        val rgba = node.numbers(4)
        fun channel(value: Double) = floor(value * 255.0).toInt() and 0xFF
        return (channel(rgba[3]) shl 24) or (channel(rgba[0]) shl 16) or (channel(rgba[1]) shl 8) or channel(rgba[2])
    }

    private fun target(node: JsonNode): PostTarget {
        if (!node.isObject) throw PostEffectException("Target is not an object")
        return PostTarget(
            width = node.opt("width")?.positive(),
            height = node.opt("height")?.positive(),
            persistent = node.opt("persistent")?.boolean() ?: false,
            clearColor = node.opt("clear_color")?.let { clearColor(it) } ?: 0,
        )
    }

    private fun input(node: JsonNode): PostInput {
        if (!node.isObject) throw PostEffectException("Input is not an object")
        val texture = runCatching {
            PostInput.Texture(node.need("sampler_name").string(), node.need("location").id(), node.need("width").positive(), node.need("height").positive(), node.opt("bilinear")?.boolean() ?: false)
        }.getOrNull()
        val target = runCatching {
            PostInput.Target(node.need("sampler_name").string(), node.need("target").id(), node.opt("use_depth_buffer")?.boolean() ?: false, node.opt("bilinear")?.boolean() ?: false)
        }.getOrNull()
        if (texture != null && target != null) throw PostEffectException("Input is both a texture and a target: $node")
        return texture ?: target ?: throw PostEffectException("Invalid input: $node")
    }

    fun uniform(node: JsonNode): UniformValue {
        if (!node.isObject) throw PostEffectException("Uniform is not an object")
        val type = UniformType.NAMES[node.need("type").string()] ?: throw PostEffectException("Unknown uniform type: ${node["type"]}")
        val value = node.need("value")
        val values = when (type) {
            UniformType.INT -> doubleArrayOf(value.int().toDouble())
            UniformType.FLOAT -> doubleArrayOf(value.number())
            UniformType.IVEC3 -> value.list("value").also { if (it.size != 3) throw PostEffectException("Expected 3 integers") }.map { it.int().toDouble() }.toDoubleArray()
            else -> value.numbers(type.components)
        }
        return UniformValue(type, values)
    }

    private fun pass(node: JsonNode): PostPass {
        if (!node.isObject) throw PostEffectException("Pass is not an object")
        val inputs = node.opt("inputs")?.list("inputs")?.map { input(it) } ?: emptyList()
        val samplers = HashSet<String>()
        for (input in inputs) {
            if (!samplers.add(input.sampler)) throw PostEffectException("Duplicated sampler ${input.sampler}")
        }
        val uniforms = node.opt("uniforms")?.let { uniforms ->
            if (!uniforms.isObject) throw PostEffectException("uniforms is not an object")
            uniforms.properties().associate { (key, value) -> key to value.list(key).map { uniform(it) } }
        } ?: emptyMap()
        return PostPass(
            vertex = node.need("vertex_shader").id(),
            fragment = node.need("fragment_shader").id(),
            inputs = inputs,
            output = node.need("output").id(),
            uniforms = uniforms,
        )
    }
}

class PostEffectException(message: String) : Exception(message)
