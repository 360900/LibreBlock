/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.system.base.shader.code.glsl

import de.bixilon.kutil.stream.InputStreamUtil.readAsString
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.TestInstance
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.file.ResourcesAssetsUtil
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.chunk.ChunkRenderer
import org.libreblock.gui.rendering.chunk.mesh.types.ChunkMeshTypes
import org.libreblock.gui.rendering.skeletal.SkeletalManager
import org.libreblock.gui.rendering.system.base.texture.TextureUnits
import org.lwjgl.util.shaderc.Shaderc.*
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/** Compiles every shader stage the way OpenGlNativeShader does, so a symbol no include defines fails without a GPU. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class GLSLShaderCompileTest {
    private lateinit var assets: AssetsManager
    private var compiler = 0L
    private var options = 0L

    @BeforeAll
    fun setup() {
        assets = ResourcesAssetsUtil.create(GLSLShaderCode::class.java, canUnload = false).apply { load() }
        compiler = shaderc_compiler_initialize()
        options = shaderc_compile_options_initialize()
        shaderc_compile_options_set_target_env(options, shaderc_target_env_opengl, shaderc_env_version_opengl_4_5)
        shaderc_compile_options_set_auto_map_locations(options, true)
        shaderc_compile_options_set_auto_bind_uniforms(options, true)
    }

    @AfterAll
    fun cleanup() {
        shaderc_compile_options_release(options)
        shaderc_compiler_release(compiler)
    }

    private fun compile(file: ResourceLocation, source: String, defines: Map<String, Any> = emptyMap()): String? {
        val (kind, type) = when (file.path.substringAfterLast('.')) {
            "vsh" -> shaderc_vertex_shader to "VERTEX"
            "gsh" -> shaderc_geometry_shader to "GEOMETRY"
            else -> shaderc_fragment_shader to "FRAGMENT"
        }
        val code = GLSLShaderCode(assets, source, file)
        code.defines["VENDOR_OTHER"] = ""
        code.defines += TextureUnits().defines()
        code.defines["TRANSFORMS"] = SkeletalManager.MAX_TRANSFORMS
        code.defines += defines
        code.defines["SHADER_TYPE_$type"] = ""
        if (assets.getOrNull(ResourceLocation(file.namespace, file.path.substringBeforeLast('.') + ".gsh")) != null) {
            code.defines["HAS_GEOMETRY_SHADER"] = " "
        }
        val result = shaderc_compile_into_spv(compiler, code.code, kind, file.toString(), "main", options)
        try {
            if (shaderc_result_get_compilation_status(result) == shaderc_compilation_status_success) return null
            return shaderc_result_get_error_message(result) ?: "unknown error"
        } finally {
            shaderc_result_release(result)
        }
    }

    @TestFactory
    fun `every shader stage compiles`(): List<DynamicTest> {
        val shaders = assets.list("rendering/shader").filter { it.path.substringAfterLast('.') in STAGES }.sortedBy { it.toString() }
        assertTrue(shaders.size > 50)
        return shaders.flatMap { file ->
            mapOf(
                "{}" to emptyMap(),
                "{DISABLE_MIPMAPS=}" to mapOf("DISABLE_MIPMAPS" to ""),
                "{TEXTURE_UNITS=${TextureUnits.MAX}}" to TextureUnits(TextureUnits.MAX).defines(),
            ).map { (name, defines) ->
                DynamicTest.dynamicTest("$file $name") {
                    compile(file, assets[file].readAsString(), defines)?.let { fail("$file does not compile:\n$it") }
                }
            }
        }
    }

    @TestFactory
    fun `terrain shader compiles for every terrain layer`(): List<DynamicTest> = ChunkMeshTypes.entries.flatMap { type ->
        listOf("vsh", "fsh").map { stage ->
            DynamicTest.dynamicTest("$type $stage") {
                val file = ResourceLocation("libreblock", "rendering/shader/terrain/terrain.$stage")
                compile(file, assets[file].readAsString(), ChunkRenderer.layerDefines(type))?.let { fail("$file ($type) does not compile:\n$it") }
            }
        }
    }

    @Test
    fun `undefined symbol from an include fails`() {
        val source = "#version 330 core\nout lowp vec4 foutColor;\n#include \"libreblock:fog\"\nvoid main() {\nfoutColor = vec4(1.0f);\nif ((uFogFlags & FOG_USE_COLOR) != 0u) fog_set();\n}\n"
        val error = compile(ResourceLocation("libreblock", "rendering/shader/test/broken.fsh"), source)
        assertTrue(error != null && "'FOG_USE_COLOR' : undeclared identifier" in error, error)
        assertNull(compile(ResourceLocation("libreblock", "rendering/shader/test/fixed.fsh"), source.replace("FOG_USE_COLOR", "FOG_ENABLE")))
    }

    private companion object {
        val STAGES = setOf("vsh", "gsh", "fsh")
    }
}
