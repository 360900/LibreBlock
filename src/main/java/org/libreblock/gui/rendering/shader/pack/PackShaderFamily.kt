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

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.post.UniformType
import org.libreblock.gui.rendering.post.UniformValue
import org.libreblock.gui.rendering.shader.pack.check.PackShaderCheck

enum class PackInputType(val components: Int, val integer: Boolean = false) { FLOAT(1), VEC2(2), VEC3(3), VEC4(4), IVEC2(2, true), NORMAL(4) }

/** A vertex input, which the shader finds by its [name]; [offset] is its place in the bytes of a vertex */
class PackInput(val name: String, val type: PackInputType, val offset: Int, val normalized: Boolean = false)

/** A std140 uniform block with members of [types] */
enum class PackBlock(val title: String, vararg types: UniformType) {
    GLOBALS("Globals", UniformType.IVEC3, UniformType.FLOAT, UniformType.VEC3, UniformType.FLOAT, UniformType.VEC2, UniformType.INT, UniformType.INT),
    PROJECTION("Projection", UniformType.MATRIX4X4),
    TRANSFORMS("DynamicTransforms", UniformType.MATRIX4X4, UniformType.MATRIX4X4, UniformType.VEC4, UniformType.VEC3),
    FOG("Fog", UniformType.VEC4, UniformType.FLOAT, UniformType.FLOAT, UniformType.FLOAT, UniformType.FLOAT, UniformType.FLOAT, UniformType.FLOAT),
    LIGHTING("Lighting", UniformType.VEC3, UniformType.VEC3),
    TERRAIN("TerrainUniform", UniformType.MATRIX4X4, UniformType.IVEC2),
    SECTION("ChunkSection", UniformType.IVEC3, UniformType.FLOAT, UniformType.IVEC2),
    CLOUDS("CloudInfo", UniformType.VEC4, UniformType.VEC3, UniformType.VEC3),
    SKY_OCCLUDER("SkyOccluderInfo", UniformType.FLOAT, UniformType.FLOAT),
    LIGHTMAP("LightmapInfo", UniformType.FLOAT, UniformType.FLOAT, UniformType.FLOAT, UniformType.FLOAT, UniformType.FLOAT, UniformType.FLOAT, UniformType.VEC3, UniformType.VEC3, UniformType.VEC3, UniformType.VEC3),
    SPRITE("SpriteAnimationInfo", UniformType.MATRIX4X4, UniformType.MATRIX4X4, UniformType.FLOAT, UniformType.FLOAT, UniformType.INT),
    ;

    /** In bytes, rounded up as the size of a block is */
    val size = (UniformValue.size(types.toList()) + 15) / 16 * 16
}

/** The options that decide which variants a reload compiles */
data class PackShaderOptions(val transparency: Boolean, val improvedFog: Boolean = false, val fancyClouds: Boolean = true)

/**
 * What a shader compiled with [defines] can use; anything else in it is an error. [stage] is the one of the improved transparency pass it is for, 0 for none.
 * [colorDefines] and [colorSamplers] are not there in the two stages that only read the alpha, [passDefines] only in the pass. [otherBlocks] are blocks whose members are not known here. [attachments] are the results of earlier stages it can read.
 * A reload compiles it when [required], otherwise its first use does. [pipelines] is how many pipelines with its name there are, for targets with and without depth; each fails on its own.
 * [stride] is the size of its vertices in bytes if it is not that of its family.
 */
class PackShaderVariant(
    val name: String,
    defines: Map<String, String>,
    val inputs: List<PackInput>,
    val blocks: List<PackBlock>,
    samplers: List<String>,
    val stage: Int = 0,
    private val colorDefines: Map<String, String> = emptyMap(),
    private val colorSamplers: List<String> = emptyList(),
    private val passDefines: Map<String, String> = emptyMap(),
    val attachments: Set<String> = emptySet(),
    val otherBlocks: Set<String> = emptySet(),
    val pipelines: Int = 1,
    val stride: Int? = null,
    val required: (PackShaderOptions) -> Boolean = { true },
) {
    private val shared = defines
    private val sharedSamplers = samplers
    private val color get() = stage == 0 || stage == STAGES.size
    val defines = if (color) defines + colorDefines else defines
    val samplers = if (color) samplers + colorSamplers else samplers

    /** The number of attachments its pass provides, used or not */
    val attachmentCount = attachments.maxOfOrNull { ATTACHMENTS.getValue(it) + 1 } ?: 0

    /** This variant in [stage] of the improved transparency pass */
    fun transparent(stage: Int): PackShaderVariant {
        val (name, defines, attachments) = STAGES[stage - 1]
        val blocks = (listOf(PackBlock.GLOBALS, PackBlock.PROJECTION) + blocks).distinct()
        return PackShaderVariant(
            "oit_${name}_${this.name}", shared + passDefines + TRANSPARENT + defines.associateWith { "" }, inputs, blocks, sharedSamplers, stage, colorDefines,
            colorSamplers, attachments = attachments, pipelines = pipelines, stride = stride,
        ) { it.transparency && required(it) }
    }

    override fun toString() = name

    companion object {
        /** The defines of everything that belongs to the improved transparency pass */
        val TRANSPARENT = mapOf("OIT" to "", "OIT_NUMBER_OF_DEPTH_BINS" to "8", "OIT_TRANSMITTANCE_TARGET_COUNT" to "2")
        private val STAGES = listOf(
            Triple("depth_bounds", listOf("OIT_ALPHA_ONLY", "OIT_DEPTH_BOUNDS"), emptySet()),
            Triple("transmittance", listOf("OIT_ALPHA_ONLY", "OIT_TRANSMITTANCE"), setOf("DepthBoundsSampler")),
            Triple("accumulate", listOf("OIT_ACCUMULATE"), setOf("DepthBoundsSampler", "Bins0", "Bins1")),
        )

        /** The input attachments and their indices */
        val ATTACHMENTS = mapOf("DepthBoundsSampler" to 0, "AccumulateSampler" to 1, "Bins0" to 2, "Bins1" to 3)

        /** The samplers that read a buffer, all others read a texture */
        val BUFFERS = setOf("TerrainVertexBuffer", "CloudFaces")
    }
}

/** A [vertex] and a [fragment] file that packs can replace, compiled once for each of the [variants]; [stride] is the size of a vertex in bytes, unless a variant has its own */
class PackShaderFamily(val name: String, val vertex: ResourceLocation, val fragment: ResourceLocation, val stride: Int, val variants: List<PackShaderVariant>) {
    constructor(
        name: String, stride: Int, variants: List<PackShaderVariant>, vertex: String = name, fragment: String = name,
    ) : this(name, minecraft("shaders/core/$vertex.vsh"), minecraft("shaders/core/$fragment.fsh"), stride, variants)
}

/** Both stages of [variant] */
class PackProgramSource(val family: PackShaderFamily, val variant: PackShaderVariant, val vertex: PackShaderSource, val fragment: PackShaderSource) {
    /** Whether a selected pack supplies a file of it */
    val pack = vertex.pack || fragment.pack

    /** The size of a vertex in bytes */
    val stride get() = variant.stride ?: family.stride

    /** Both stages for OpenGL. Those with a file of a pack are checked first and throw the same again at every use if they can not be used. */
    val code: Pair<String, String> by lazy { if (pack) PackShaderCheck.check(this) else Pair(vertex.plain, fragment.plain) }

    /** [message] with the variant it is about */
    fun failure(message: String) = failure(variant, message)

    companion object {
        /** What logs call [variant] */
        fun pipeline(variant: PackShaderVariant) = "minecraft:pipeline/${variant.name}"

        fun failure(variant: PackShaderVariant, message: String) = PackShaderException("Couldn't compile pipeline (${pipeline(variant)}): $message", pipeline(variant))

        /** [defines] are those of the device */
        fun of(family: PackShaderFamily, variant: PackShaderVariant, defines: Map<String, String> = emptyMap(), read: (ResourceLocation) -> PackShaderSource.File?): PackProgramSource {
            fun stage(file: ResourceLocation) = try {
                PackShaderSource.resolve(file, defines + variant.defines, read = read)
            } catch (error: PackShaderException) {
                throw if (error.missing) PackShaderException(error.message!!, pipeline(variant), missing = true) else failure(variant, error.message!!)
            }
            return PackProgramSource(family, variant, stage(family.vertex), stage(family.fragment))
        }
    }
}
