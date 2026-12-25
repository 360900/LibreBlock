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

package org.libreblock.gui.rendering.shader.pack

import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.post.UniformType
import org.libreblock.gui.rendering.post.UniformValue

enum class PackInputType(val components: Int, val integer: Boolean = false) { VEC2(2), VEC3(3), VEC4(4), IVEC2(2, true) }

/** A vertex input, which the shader finds by its [name]; [offset] is its place in the bytes of a vertex */
class PackInput(val name: String, val type: PackInputType, val offset: Int, val normalized: Boolean = false)

/** A std140 uniform block with members of [types] */
enum class PackBlock(val title: String, vararg types: UniformType) {
    GLOBALS("Globals", UniformType.IVEC3, UniformType.FLOAT, UniformType.VEC3, UniformType.FLOAT, UniformType.VEC2, UniformType.INT, UniformType.INT),
    PROJECTION("Projection", UniformType.MATRIX4X4),
    TRANSFORMS("DynamicTransforms", UniformType.MATRIX4X4, UniformType.MATRIX4X4, UniformType.VEC4, UniformType.VEC3),
    FOG("Fog", UniformType.VEC4, UniformType.FLOAT, UniformType.FLOAT, UniformType.FLOAT, UniformType.FLOAT, UniformType.FLOAT, UniformType.FLOAT),
    ;

    /** In bytes, rounded up as the size of a block is */
    val size = (UniformValue.size(types.toList()) + 15) / 16 * 16
}

/** What a shader compiled with [defines] can use; anything else in it is an error. [stage] is the one of the improved transparency pass it is for, 0 for none. */
class PackShaderVariant(
    val name: String,
    val defines: Map<String, String>,
    val inputs: List<PackInput>,
    val blocks: List<PackBlock>,
    val samplers: List<String>,
    val stage: Int = 0,
) {

    /** This variant in [stage] of the improved transparency pass */
    fun transparent(stage: Int) = PackShaderVariant("$name, ${STAGES[stage - 1].first}", defines + TRANSPARENT + STAGES[stage - 1].second.associateWith { "" }, inputs, blocks, samplers, stage)

    override fun toString() = name

    companion object {
        private val TRANSPARENT = mapOf("OIT" to "", "OIT_NUMBER_OF_DEPTH_BINS" to "8", "OIT_TRANSMITTANCE_TARGET_COUNT" to "2")
        private val STAGES = listOf(
            "depth bounds" to listOf("OIT_ALPHA_ONLY", "OIT_DEPTH_BOUNDS"),
            "transmittance" to listOf("OIT_ALPHA_ONLY", "OIT_TRANSMITTANCE"),
            "accumulate" to listOf("OIT_ACCUMULATE"),
        )
    }
}

/** A [vertex] and a [fragment] file that packs can replace, compiled once for each of the [variants]; [stride] is the size of a vertex in bytes */
class PackShaderFamily(val name: String, val vertex: ResourceLocation, val fragment: ResourceLocation, val stride: Int, val variants: List<PackShaderVariant>)

/** Both stages of [variant] */
class PackProgramSource(val family: PackShaderFamily, val variant: PackShaderVariant, val vertex: PackShaderSource, val fragment: PackShaderSource) {
    /** The file and line of [name] in the first stage that has it */
    fun find(name: String) = vertex.find(name) ?: fragment.find(name) ?: vertex.file

    /** [message] with the variant it is about */
    fun failure(message: String) = PackShaderException("Can not use the ${family.name} shader (variant $variant): $message")

    companion object {
        /** [defines] are those of the device */
        fun of(family: PackShaderFamily, variant: PackShaderVariant, defines: Map<String, String> = emptyMap(), read: (ResourceLocation) -> PackShaderSource.File?): PackProgramSource {
            fun stage(file: ResourceLocation) = try {
                PackShaderSource.resolve(file, defines + variant.defines, read)
            } catch (error: PackShaderException) {
                throw PackShaderException("Can not use the ${family.name} shader (variant $variant): ${error.message}")
            }
            return PackProgramSource(family, variant, stage(family.vertex), stage(family.fragment))
        }
    }
}
