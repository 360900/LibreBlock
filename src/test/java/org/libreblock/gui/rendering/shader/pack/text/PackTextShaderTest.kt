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

package org.libreblock.gui.rendering.shader.pack.text

import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.shader.pack.PackProgramSource
import org.libreblock.gui.rendering.shader.pack.PackShaderSource
import org.lwjgl.util.shaderc.Shaderc.*
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The client's own halves of the text shader, which a pack can replace one of */
class PackTextShaderTest {
    private fun read(file: ResourceLocation) = PackTextShaderTest::class.java.getResourceAsStream("/assets/${file.namespace}/${file.path}")?.reader()?.use { PackShaderSource.File(it.readText(), false) }

    private fun compile(source: PackShaderSource, kind: Int): String? {
        val compiler = shaderc_compiler_initialize()
        val options = shaderc_compile_options_initialize()
        shaderc_compile_options_set_target_env(options, shaderc_target_env_opengl, shaderc_env_version_opengl_4_5)
        shaderc_compile_options_set_auto_map_locations(options, true)
        shaderc_compile_options_set_auto_bind_uniforms(options, true)
        val result = shaderc_compile_into_spv(compiler, source.plain, kind, "${source.file}", "main", options)
        try {
            return if (shaderc_result_get_compilation_status(result) == shaderc_compilation_status_success) null else shaderc_result_get_error_message(result)
        } finally {
            shaderc_result_release(result)
            shaderc_compile_options_release(options)
            shaderc_compiler_release(compiler)
        }
    }

    @TestFactory
    fun `every variant compiles`() = listOf(emptyMap(), mapOf("RENDERPEARL_DEPTH_IS_ZERO_TO_ONE" to "")).flatMap { device -> PackText.FAMILY.variants.map { Pair(device, it) } }.map { (device, variant) ->
        DynamicTest.dynamicTest("$variant $device") {
            val source = PackProgramSource.of(PackText.FAMILY, variant, device, ::read)
            assertEquals(null, compile(source.vertex, shaderc_vertex_shader))
            assertEquals(null, compile(source.fragment, shaderc_fragment_shader))
        }
    }

    @Test
    fun `defines of the variants`() {
        val affected = "AFFECTED_BY_FOG_AND_LIGHT"
        val solid = PackText.FAMILY.variants.filter { it.stage == 0 }.map { it.defines.keys }
        assertEquals(listOf(emptySet(), setOf("IS_GRAYSCALE"), setOf(affected), setOf(affected, "IS_GRAYSCALE")), solid)
        val transparent = PackText.FAMILY.variants.filter { it.stage != 0 }
        assertEquals(6, transparent.size)
        for (variant in transparent) {
            assertTrue(affected in variant.defines && "OIT" in variant.defines)
            assertEquals("8", variant.defines["OIT_NUMBER_OF_DEPTH_BINS"])
            assertEquals("2", variant.defines["OIT_TRANSMITTANCE_TARGET_COUNT"])
        }
        assertEquals(setOf("OIT_ALPHA_ONLY", "OIT_DEPTH_BOUNDS"), transparent[0].defines.keys.filter { it in PASSES }.toSet())
        assertEquals(setOf("OIT_ALPHA_ONLY", "OIT_TRANSMITTANCE"), transparent[1].defines.keys.filter { it in PASSES }.toSet())
        assertEquals(setOf("OIT_ACCUMULATE"), transparent[2].defines.keys.filter { it in PASSES }.toSet())
    }

    @Test
    fun `light, fog and the lightmap are only there in the world`() {
        for (variant in PackText.FAMILY.variants) {
            val affected = "AFFECTED_BY_FOG_AND_LIGHT" in variant.defines
            assertEquals(affected, variant.inputs.any { it.name == "UV2" })
            assertEquals(affected, variant.blocks.any { it.title == "Fog" })
            assertEquals(affected, "Sampler2" in variant.samplers)
            assertTrue(listOf("Position", "Color", "UV0").all { name -> variant.inputs.any { it.name == name } })
        }
    }

    @Test
    fun `vertex bytes`() {
        val vertices = PackTextVertices(1)
        repeat(8) { vertices.add(1.0f, 2.0f, 3.0f, 0.25f, 0.5f, 0x11223344, 0x00F000A0) }
        assertEquals(2, vertices.quads)
        assertEquals(listOf(1.0f, 2.0f, 3.0f, 0.25f, 0.5f).map { it.toRawBits() } + listOf(0x44332211, 0x00F000A0), vertices.data.slice(49 until 56))
    }

    private companion object {
        val PASSES = setOf("OIT_ALPHA_ONLY", "OIT_DEPTH_BOUNDS", "OIT_TRANSMITTANCE", "OIT_ACCUMULATE")
    }
}
