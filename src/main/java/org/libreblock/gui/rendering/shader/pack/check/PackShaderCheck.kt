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

package org.libreblock.gui.rendering.shader.pack.check

import org.libreblock.gui.rendering.shader.pack.*
import org.libreblock.gui.rendering.shader.pack.check.SpirvModule.Base
import org.libreblock.gui.rendering.shader.pack.check.SpirvModule.UniformClass

/** Whether the files of a pair fit together and to what the client gives their variant */
class PackShaderCheck private constructor(private val source: PackProgramSource) {
    private val variant get() = source.variant
    private val vertexId = source.vertex.name
    private val fragmentId = source.fragment.name

    private fun fail(problem: String): Nothing = throw source.failure(problem)

    private fun compile(source: PackShaderSource, vertex: Boolean) = try {
        SpirvCompiler.compile(source, vertex)
    } catch (error: PackShaderException) {
        fail(error.message!!)
    }

    private fun check(): Pair<String, String> {
        val vertex = compile(source.vertex, true)
        val fragment = compile(source.fragment, false)
        stages(vertex, fragment)
        for (uniform in vertex.uniforms + fragment.uniforms) check(uniform)
        inputs(vertex)
        for (value in vertex.outputs) check(value, "vertex")
        for (value in fragment.inputs) check(value, "fragment")
        val inputs = if (source.vertex.older || source.fragment.older) named(vertex, fragment) else fragment.inputs
        interfaces(vertex.outputs, inputs)
        return translate(vertex, fragment, inputs)
    }

    /** The inputs of [fragment] at the locations of the outputs with their names: files without locations are matched by them */
    private fun named(vertex: SpirvModule, fragment: SpirvModule) = fragment.inputs.map { input ->
        val output = vertex.outputs.firstOrNull { it.name == input.name } ?: fail("Vertex shader ($vertexId) missing output ${input.name} consumed by Fragment shader ($fragmentId)")
        input.at(output.location)
    }

    private fun translate(vertex: SpirvModule, fragment: SpirvModule, inputs: List<SpirvModule.Value>): Pair<String, String> {
        val split = inputs.any { input -> vertex.outputs.none { it.location == input.location && it.type == input.type } }
        val prefix = (sequenceOf("libreblock_") + generateSequence(0) { it + 1 }.map { "libreblock${it}_" }).first { !vertex.usesNamePrefix(it) && !fragment.usesNamePrefix(it) }
        try {
            return Pair(
                SpirvTranslator.translate(vertex, vertex.outputs, prefix, split, vertex = true),
                SpirvTranslator.translate(fragment, inputs, prefix, split, vertex = false),
            )
        } catch (error: PackShaderException) {
            fail(error.message!!)
        }
    }

    private fun stages(vertex: SpirvModule, fragment: SpirvModule) {
        for (first in vertex.uniforms) {
            val second = fragment.uniforms.firstOrNull { it.name == first.name } ?: continue
            if (first.kind != second.kind) fail("Uniform type for ${first.name} does not match across all stages")
            if (first.dimension != second.dimension) fail("Uniform dimensions for ${first.name} does not match across all stages")
        }
    }

    private fun check(uniform: SpirvModule.Uniform) {
        val name = uniform.name
        if (uniform.kind == UniformClass.PUSH_CONSTANT) fail("Shader push constant size exceeds pipeline declared size")
        val expected = when {
            name in variant.otherBlocks || variant.blocks.any { it.title == name } -> UniformClass.BLOCK
            name in variant.samplers -> UniformClass.SAMPLER
            name in variant.attachments -> UniformClass.ATTACHMENT
            else -> fail("Unable to find shader defined uniform ($name)")
        }
        if (uniform.kind != expected) fail("Shader uniform type does not match the pipeline ($name)")
        if (expected == UniformClass.ATTACHMENT) {
            val index = uniform.attachment ?: 0
            if (index >= variant.attachmentCount) fail("Input attachment index $index out of range for subpass")
            if (PackShaderVariant.ATTACHMENTS.entries.none { it.value == index && it.key in variant.attachments }) fail("Input attachment $index defined as unused for subpass")
        }
        if (expected != UniformClass.SAMPLER) return
        if (uniform.dimension == SpirvModule.DIMENSION_1D) fail("1D textures not supported ($name)")
        if (uniform.dimension == SpirvModule.DIMENSION_3D) fail("3D textures not supported ($name)")
        val buffer = name in PackShaderVariant.BUFFERS
        if (buffer != (uniform.dimension == SpirvModule.DIMENSION_BUFFER)) fail("Shader uniform dimensions do not match the pipeline ($name)")
    }

    private fun inputs(vertex: SpirvModule) {
        for (value in vertex.inputs) {
            val input = variant.inputs.firstOrNull { it.name == value.name } ?: fail("vertex shader ($vertexId) attrib (${value.name}) does not have a matching vertex buffer element")
            if ((value.component ?: 0) != 0) fail("vertex shader ($vertexId) attrib (${value.name}) has component decoration, this is not permitted")
            val expected = if (input.type.integer) "int32" else "fp32"
            val type = value.numeric
            if (type == null || type.title != expected || type.columns != 1) fail("Unexpected base type for input attribute ${value.name} in vertex shader $vertexId, expected $expected got ${type?.title ?: "struct"}")
            if (type.components > input.type.components) fail("Not enough components for input attribute ${value.name} in vertex shader $vertexId, expected at least ${type.components} got ${input.type.components}")
        }
    }

    private fun check(value: SpirvModule.Value, stage: String) {
        if ((value.component ?: 0) != 0) fail("$stage shader ($vertexId) interface (${value.name}) has component decoration, this is not permitted")
        val type = value.numeric
        if (type == null || type.width != 32 || type.base == Base.OTHER) fail("Unsupported interface variable type ${type?.title ?: "struct"} in $stage shader ($vertexId) location ${value.location}")
    }

    private fun List<SpirvModule.Value>.locations(): Map<Int, SpirvModule.Value> {
        val locations = HashMap<Int, SpirvModule.Value>()
        for (value in this) for (index in 0 until value.length * value.numeric!!.columns) locations[value.location + index] = value
        return locations
    }

    private fun interfaces(outputs: List<SpirvModule.Value>, inputs: List<SpirvModule.Value>) {
        val outputs = outputs.locations()
        val pair = "Vertex shader ($vertexId) and Fragment shader ($fragmentId) have"
        for ((location, input) in inputs.locations().toSortedMap()) {
            val output = outputs[location] ?: fail("Vertex shader ($vertexId) missing output at location $location consumed by Fragment shader ($fragmentId)")
            val from = output.numeric!!
            val to = input.numeric!!
            if (from.base != to.base) fail("$pair base type mismatch at location $location of ${from.title} and ${to.title}.")
            if (from.components != to.components) fail("$pair vector length mismatch at location $location of ${from.components} and ${to.components}.")
            if (output.flat != input.flat) fail("$pair mismatched interpolation at location $location, flat in ${if (output.flat) "vertex" else "fragment"}")
        }
    }

    companion object {
        /** The code of both stages of [source] for OpenGL, or throws its first problem */
        fun check(source: PackProgramSource) = PackShaderCheck(source).check()
    }
}
