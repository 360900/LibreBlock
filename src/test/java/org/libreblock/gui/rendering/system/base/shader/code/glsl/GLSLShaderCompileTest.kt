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
import org.libreblock.gui.rendering.chunk.entities.shader.SignTextShader
import org.libreblock.gui.rendering.chunk.outline.BlockOutlineLogic
import org.libreblock.gui.rendering.chunk.mesh.types.ChunkMeshTypes
import org.libreblock.gui.rendering.chunk.transparency.ImprovedTransparency
import org.libreblock.gui.rendering.entities.feature.item.ItemShader
import org.libreblock.gui.rendering.post.PostShaderSource
import org.libreblock.gui.rendering.skeletal.SkeletalManager
import org.libreblock.gui.rendering.system.base.shader.NativeShader
import org.libreblock.gui.rendering.system.base.shader.NativeShader.Companion.shader
import org.libreblock.gui.rendering.system.base.texture.TextureUnits
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.lwjgl.system.MemoryUtil
import org.lwjgl.util.shaderc.Shaderc.*
import java.lang.reflect.Proxy
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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

    private fun code(file: ResourceLocation, source: String, defines: Map<String, Any>): Pair<Int, String> {
        val (kind, type) = when (file.path.substringAfterLast('.')) {
            "vsh" -> shaderc_vertex_shader to "VERTEX"
            "gsh" -> shaderc_geometry_shader to "GEOMETRY"
            else -> shaderc_fragment_shader to "FRAGMENT"
        }
        val code = GLSLShaderCode(assets, source, file)
        code.defines["VENDOR_OTHER"] = ""
        code.defines += TextureUnits().defines()
        code.defines["TRANSFORMS"] = SkeletalManager.MAX_TRANSFORMS
        code.defines["LAYERING"] = "${BlockOutlineLogic.LAYERING}f"
        code.defines += defines
        code.defines["SHADER_TYPE_$type"] = ""
        if (assets.getOrNull(ResourceLocation(file.namespace, file.path.substringBeforeLast('.') + ".gsh")) != null) {
            code.defines["HAS_GEOMETRY_SHADER"] = " "
        }
        return kind to code.code
    }

    private fun compile(file: ResourceLocation, source: String, defines: Map<String, Any> = emptyMap()): String? {
        val (kind, code) = code(file, source, defines)
        val result = shaderc_compile_into_spv(compiler, code, kind, file.toString(), "main", options)
        try {
            if (shaderc_result_get_compilation_status(result) == shaderc_compilation_status_success) return null
            return shaderc_result_get_error_message(result) ?: "unknown error"
        } finally {
            shaderc_result_release(result)
        }
    }

    private fun preprocess(file: ResourceLocation, source: String, defines: Map<String, Any> = emptyMap()): String {
        val (kind, code) = code(file, source, defines)
        val result = shaderc_compile_into_preprocessed_text(compiler, code, kind, file.toString(), "main", options)
        try {
            if (shaderc_result_get_compilation_status(result) != shaderc_compilation_status_success) fail("$file does not preprocess:\n${shaderc_result_get_error_message(result)}")
            return MemoryUtil.memUTF8(shaderc_result_get_bytes(result)!!)
        } finally {
            shaderc_result_release(result)
        }
    }

    /** The outputs [code] reads before assigning them: Mesa's GLSL compiler warns "used uninitialized" for a read of an output before the first assignment to it in source order, functions included, the right side of that assignment still counting as before it */
    private fun uninitializedReads(code: String, declarations: Regex = OUTPUT): List<String> {
        val reads = ArrayList<String>()
        for (declaration in declarations.findAll(code)) {
            val name = declaration.groups[1]!!
            var assigned = Int.MAX_VALUE
            for (use in Regex("\\b${name.value}\\b").findAll(code)) {
                val start = use.range.first
                if (start > assigned) break
                if (start == name.range.first) continue
                if (ASSIGNMENT.matchAt(code, use.range.last + 1) != null) {
                    if (assigned == Int.MAX_VALUE) assigned = code.indexOf(';', start)
                    continue
                }
                reads += "${name.value} at line ${code.substring(0, start).count { it == '\n' } + 1}: ${code.substring(code.lastIndexOf('\n', start) + 1, code.indexOf('\n', start).takeIf { it >= 0 } ?: code.length).trim()}"
            }
        }
        return reads
    }

    @TestFactory
    fun `no shader stage reads an output before assigning it`(): List<DynamicTest> {
        val shaders = assets.list("rendering/shader").filter { it.path.substringAfterLast('.') in STAGES }.sortedBy { it.toString() }
        return shaders.map { file ->
            DynamicTest.dynamicTest(file.toString()) {
                val reads = uninitializedReads(preprocess(file, assets[file].readAsString()))
                assertTrue(reads.isEmpty(), "$file reads outputs before assigning them:\n${reads.joinToString("\n")}")
            }
        } + ChunkMeshTypes.entries.map { type ->
            DynamicTest.dynamicTest("terrain $type") {
                val file = ResourceLocation("libreblock", "rendering/shader/terrain/terrain.fsh")
                val reads = uninitializedReads(preprocess(file, assets[file].readAsString(), ChunkRenderer.layerDefines(type)))
                assertTrue(reads.isEmpty(), "$file ($type) reads outputs before assigning them:\n${reads.joinToString("\n")}")
            }
        }
    }

    @Test
    fun `an output read in an include before the shader assigns it is found`() {
        val file = ResourceLocation("libreblock", "rendering/shader/test/output.fsh")
        val read = "#version 330 core\nout lowp vec4 foutColor;\nvoid discard_clear() {\nif (foutColor.a <= 0.0f) discard;\n}\nvoid main() {\nfoutColor = vec4(1.0f);\ndiscard_clear();\n}\n"
        val reads = uninitializedReads(preprocess(file, read))
        assertEquals(1, reads.size, reads.toString())
        assertTrue(reads.single().startsWith("foutColor at line ") && "discard" in reads.single(), reads.single())
        val mixed = "#version 330 core\nout lowp vec4 foutColor;\nvoid fog() {\nfoutColor.rgb = mix(foutColor.rgb, vec3(1.0f), 0.5f);\n}\nvoid main() {\nfoutColor = vec4(1.0f);\nfog();\n}\n"
        assertEquals(1, uninitializedReads(preprocess(file, mixed)).size)
        assertEquals(emptyList<String>(), uninitializedReads(preprocess(file, mixed.replace("foutColor.rgb = mix(foutColor.rgb, vec3(1.0f), 0.5f);", "foutColor.rgb *= 0.5f;\nfoutColor.rgb += vec3(1.0f) * 0.5f;"))))
        assertEquals(emptyList<String>(), uninitializedReads(preprocess(file, "#version 330 core\nout lowp vec4 foutColor;\n#define discard_clear() if (foutColor.a <= 0.0f) discard\nvoid main() {\nfoutColor = vec4(1.0f);\ndiscard_clear();\n}\n")))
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

    private fun fragments() = assets.list("rendering/shader").filter { it.path.endsWith(".fsh") }.sortedBy { it.toString() }

    /** llvmpipe needs the extension to index the samplers, and a directive behind any code is an error */
    @Test
    fun `extensions stand in front of the defines`() {
        val code = GLSLShaderCode(assets, "#version 330 core\nvoid main() {}")
        code.defines["TEST"] = ""
        code.extensions += OpenGlRenderSystem.GPU_SHADER5
        assertEquals(listOf("#version 330 core", "#extension GL_ARB_gpu_shader5 : require", "#define TEST "), code.code.lines().take(3))
    }

    /** With UNIFORM_ARRAY_AS_ARRAY the samplers are indexed: an index that differs between the fragments of a triangle reads a wrong texture. */
    @Test
    fun `sampler indices are uniforms or flat inputs`() {
        val call = Regex("""\b(?:getTexture|texture_(?:lod|sample|size|fetch|bytes|terrain|grad|texels|clamp|period))\(\s*(\w+)""")
        var calls = 0
        for (file in fragments()) {
            val code = preprocess(file, assets[file].readAsString())
            for (match in call.findAll(code)) {
                val name = match.groupValues[1]
                if (name in setOf("uint", "handle", "array", "texture", "tex")) continue // declarations and the parameters of the include functions
                if (name == "unit" && "uint unit = tap == 0 ? uFogSky : (tap == 1 ? uFogCloudDepth : uFogClouds);" in code) continue
                calls++
                assertTrue(Regex("""\b(?:uniform|flat\s+in)\s+u(?:int|vec2)\s+$name\b""") in code, "$file samples with $name")
            }
        }
        assertTrue(calls > 20, "$calls calls")
    }

    /** The sampler switches a driver that inlines every function compiles for main of [code] */
    private fun samplerSwitches(code: String): Int {
        val bodies = HashMap<String, MutableList<String>>() // overloads are counted as their sum
        for (function in Regex("""\b\w+\s+(\w+)\s*\([^()]*\)\s*\{""").findAll(code)) {
            if (function.groupValues[1] in KEYWORDS) continue
            var depth = 1
            var end = function.range.last + 1
            while (depth > 0) when (code[end++]) { '{' -> depth++; '}' -> depth-- }
            bodies.getOrPut(function.groupValues[1]) { ArrayList() } += code.substring(function.range.last + 1, end)
        }
        val counts = HashMap<String, Int>()
        fun count(name: String): Int = counts.getOrPut(name) {
            bodies.getValue(name).sumOf { body -> Regex("""\b(\w+)\s*\(""").findAll(body).sumOf { call -> call.groupValues[1].let { if (it == "switch") 1 else if (it != name && it in bodies) count(it) else 0 } } }
        }
        return count("main")
    }

    @Test
    fun `sampling a texture inlines few sampler switches`() {
        fun count(path: String): Int {
            val file = ResourceLocation("libreblock", "rendering/shader/$path")
            return samplerSwitches(preprocess(file, assets[file].readAsString()))
        }
        val texture = count("generic/texture/texture.fsh")
        assertTrue(texture in 1..12, "texture: $texture")
        val glint = count("skeletal/lightmap/lightmap.fsh")
        assertTrue(glint in texture..28, "texture and glint: $glint")
    }

    /** llvmpipe compiles the terrain shader at the first draw of each layer, in the middle of the game. */
    @Test
    fun `terrain samples through one lookup on llvmpipe`() {
        val file = ResourceLocation("libreblock", "rendering/shader/terrain/terrain.fsh")
        val defines = ChunkRenderer.layerDefines(ChunkMeshTypes.CUTOUT)
        fun count(defines: Map<String, Any>) = samplerSwitches(preprocess(file, assets[file].readAsString(), defines))
        assertEquals(5, count(defines) - count(defines + ("LLVMPIPE" to "")))
    }

    @Test
    fun `terrain fog samples the background once`() {
        val file = ResourceLocation("libreblock", "rendering/shader/terrain/terrain.fsh")
        val code = preprocess(file, assets[file].readAsString(), ChunkRenderer.layerDefines(ChunkMeshTypes.OPAQUE))
        val fog = code.substringAfter("void fog_terrain(").substringBefore("void main")
        assertEquals(1, Regex("""\bfog_terrain_background\(""").findAll(fog).count(), fog)
    }

    @Test
    fun `sky shaders with one input do not dispatch through every texture unit`() {
        for (path in listOf("sky/environment/environment.fsh", "sky/blit/blit.fsh")) {
            val file = ResourceLocation("libreblock", "rendering/shader/$path")
            val source = assets[file].readAsString()
            assertNull(compile(file, source))
            assertEquals(0, samplerSwitches(preprocess(file, source)), path)
        }
    }

    @Test
    fun `single array draws keep separate fog samplers and omit unused glint`() {
        val terrain = ResourceLocation("libreblock", "rendering/shader/terrain/terrain.fsh")
        val opaque = ChunkRenderer.layerDefines(ChunkMeshTypes.OPAQUE) + ("SINGLE_TEXTURE" to "")
        val terrainSource = assets[terrain].readAsString()
        assertNull(compile(terrain, terrainSource, opaque))
        val fog = preprocess(terrain, terrainSource, opaque)
        assertEquals(setOf("uImage", "uFogSkyImage", "uFogCloudImage", "uFogCloudDepthImage"), samplers(fog))
        assertEquals(0, samplerSwitches(fog))

        val skeletal = ResourceLocation("libreblock", "rendering/shader/skeletal/lightmap/lightmap.fsh")
        val noGlint = mapOf("INSTANCED" to "", "SINGLE_TEXTURE" to "", "NO_GLINT" to "")
        val skeletalSource = assets[skeletal].readAsString()
        assertNull(compile(skeletal, skeletalSource, noGlint))
        val lightmap = preprocess(skeletal, skeletalSource, noGlint)
        assertEquals(setOf("uImage"), samplers(lightmap))
        assertEquals(0, samplerSwitches(lightmap))
        val skeletalVertex = ResourceLocation("libreblock", "rendering/shader/skeletal/lightmap/lightmap.vsh")
        assertNull(compile(skeletalVertex, assets[skeletalVertex].readAsString(), noGlint))
    }

    @Test
    fun `plain gui stages do not depend on glint or portal samplers`() {
        val defines = mapOf("GUI_BASIC" to "", "SINGLE_TEXTURE" to "")
        val vertex = ResourceLocation("libreblock", "rendering/shader/gui/gui.vsh")
        val fragment = ResourceLocation("libreblock", "rendering/shader/gui/gui.fsh")
        val source = assets[fragment].readAsString()
        assertNull(compile(vertex, assets[vertex].readAsString(), defines))
        assertNull(compile(fragment, source, defines))
        assertEquals(setOf("uImage"), samplers(preprocess(fragment, source, defines)))
    }

    @Test
    fun `hardware gui uses the same array of samplers for textures and effects`() {
        val fragment = ResourceLocation("libreblock", "rendering/shader/gui/gui.fsh")
        val source = assets[fragment].readAsString()
        val code = preprocess(fragment, source)
        assertNull(compile(fragment, source))
        assertEquals(setOf("uTextures"), samplers(code))
        assertTrue("glint_overlay();" in code.substringAfter("void main"))
        assertTrue("end_portal(finScreen" in code.substringAfter("void main"))
    }

    /** The world item shader: the held item vertex stage with the block fragment stage and the item defines, in every transparency stage. */
    @TestFactory
    fun `item shader compiles with its defines`(): List<DynamicTest> {
        val defines = HashMap<String, Any>()
        ItemShader.defines(Proxy.newProxyInstance(NativeShader::class.java.classLoader, arrayOf(NativeShader::class.java)) { _, method, _ -> if (method.name == "getDefines") defines else throw UnsupportedOperationException(method.name) } as NativeShader)
        val vertex = ResourceLocation("libreblock", "rendering/shader/entities/player/held_item/held_item.vsh")
        val fragment = ResourceLocation("libreblock", "rendering/shader/entities/features/block/block.fsh")
        return listOf(DynamicTest.dynamicTest("vertex") { compile(vertex, assets[vertex].readAsString(), defines)?.let { fail("$vertex does not compile:\n$it") } }) +
            (listOf(emptyMap<String, Any>()) + (0 until ImprovedTransparency.STAGES).map { ImprovedTransparency.defines(it, BOUNDS_UNIT, BINS_UNIT) }).mapIndexed { index, stage ->
                DynamicTest.dynamicTest("fragment $index") {
                    compile(fragment, assets[fragment].readAsString(), defines + stage)?.let { fail("$fragment does not compile:\n$it") }
                    assertEquals(emptyList<String>(), uninitializedReads(preprocess(fragment, assets[fragment].readAsString(), defines + stage)))
                }
            }
    }

    @TestFactory
    fun `terrain shader compiles for every terrain layer`(): List<DynamicTest> = ChunkMeshTypes.entries.flatMap { type ->
        listOf("vsh", "fsh").map { stage ->
            DynamicTest.dynamicTest("$type $stage") {
                val file = ResourceLocation("libreblock", "rendering/shader/terrain/terrain.$stage")
                for (driver in listOf(emptyMap(), mapOf("LLVMPIPE" to ""))) compile(file, assets[file].readAsString(), ChunkRenderer.layerDefines(type) + driver)?.let { fail("$file ($type) does not compile:\n$it") }
            }
        }
    }

    /** rendering/terrain rules 94 to 101: every translucent pass draws in the three geometry stages with its shader's variants */
    @TestFactory
    fun `translucent shaders compile for every improved transparency stage`(): List<DynamicTest> {
        val shaders = assets.list("rendering/shader").filter { it.path.endsWith(".fsh") && "\"libreblock:transparency\"" in assets[it].readAsString() }.sortedBy { it.toString() }
        assertEquals(TRANSPARENT.map { ResourceLocation("libreblock", "rendering/shader/$it") }.sortedBy { it.toString() }, shaders)
        return shaders.flatMap { file ->
            (0 until ImprovedTransparency.STAGES).map { stage ->
                DynamicTest.dynamicTest("$file stage ${stage + 1}") {
                    val defines = (if (file.path.endsWith("terrain.fsh")) ChunkRenderer.layerDefines(ChunkMeshTypes.TRANSLUCENT) else emptyMap()) + ImprovedTransparency.defines(stage, BOUNDS_UNIT, BINS_UNIT)
                    compile(file, assets[file].readAsString(), defines)?.let { fail("$file (stage ${stage + 1}) does not compile:\n$it") }
                    val code = preprocess(file, assets[file].readAsString(), defines)
                    assertEquals(emptyList<String>(), uninitializedReads(code) + uninitializedReads(code, TRANSPARENCY_INPUTS))
                    if (file.path.endsWith("transparency/clouds/clouds.fsh")) {
                        assertTrue(Regex("""transparency_write\(\s*foutColor\s*,\s*gl_FragDepth\s*\)""").containsMatchIn(code.substringAfter("void main")))
                    }
                    if (file.path.endsWith("generic/color/color.fsh") || file.path.endsWith("generic/line/line.fsh")) {
                        val main = code.substringAfter("void main")
                        val write = main.indexOf("transparency_write(foutColor, gl_FragCoord.z)")
                        assertTrue(main.indexOf("foutColor = ") in 0 until write, main)
                    }
                    val base = samplers(preprocess(file, assets[file].readAsString()))
                    val pass = if ("uTextures" in base) setOf("uTextures") else setOf("uTextures", "uOitBounds", "uOitBins")
                    assertEquals(emptySet(), samplers(code) - base - pass)
                }
            }
        }
    }

    /** rendering/shaders-core 35 and 40, rendering/terrain rule 98: additive surfaces add no absorbance; the world border's alpha-only stages skip its tint */
    @Test
    fun `additive surfaces discard in the transmittance stage`() {
        for (path in listOf("entities/lightning/lightning.fsh", "entities/rays/rays.fsh", "world/border/border.fsh")) {
            val file = ResourceLocation("libreblock", "rendering/shader/$path")
            val code = preprocess(file, assets[file].readAsString(), ImprovedTransparency.defines(1, BOUNDS_UNIT, BINS_UNIT))
            assertTrue(Regex("""void transparency_write\(vec4 color,\s*float depth\)\s*\{[^}]*discard;\s*}""").containsMatchIn(code), path)
            assertTrue("foutBins0" !in code.substringAfter("void transparency_write"), path)
        }
        val border = ResourceLocation("libreblock", "rendering/shader/world/border/border.fsh")
        assertTrue("uTintColor" !in preprocess(border, assets[border].readAsString(), ImprovedTransparency.defines(0, BOUNDS_UNIT, BINS_UNIT)).substringAfter("void main"))
        assertTrue("uTintColor" in preprocess(border, assets[border].readAsString(), ImprovedTransparency.defines(2, BOUNDS_UNIT, BINS_UNIT)).substringAfter("void main"))
    }

    private fun samplers(code: String) = Regex("""\buniform\s+\w*sampler\w*\s+(\w+)""").findAll(code).map { it.groupValues[1] }.toSet()

    /** rendering/terrain 101: use the cloud target's depth, not the depth of the full-screen triangle. */
    @Test
    fun `clouds supply colour and depth from the same array layer before transparency output`() {
        val file = ResourceLocation("libreblock", "rendering/shader/transparency/clouds/clouds.fsh")
        val source = assets[file].readAsString()
        fun checkInputs(code: String, output: String) {
            val main = code.substringAfter("void main")
            val pixel = main.indexOf("ivec3 pixel = ivec3(ivec2(gl_FragCoord.xy), 0)")
            val sample = main.indexOf("texelFetch(uCloudColor, pixel, 0)")
            val discard = main.indexOf("if (color.a <= 0.0f) discard;")
            val depth = main.indexOf("gl_FragDepth = texelFetch(uCloudDepth, pixel, 0).r")
            val color = main.indexOf("foutColor = vec4(color.rgb / color.a, color.a)")
            val write = main.indexOf(output)
            assertTrue(pixel in 0 until sample && sample < discard && discard < color && color < write, main)
            assertTrue(depth in pixel until write, main)
        }
        val cloudSamplers = setOf("uCloudColor", "uCloudDepth")
        assertEquals(cloudSamplers, samplers(preprocess(file, source)))
        checkInputs(source, "transparency_output")
        for (stage in 0 until ImprovedTransparency.STAGES) {
            val defines = ImprovedTransparency.defines(stage, BOUNDS_UNIT, BINS_UNIT)
            val indexed = preprocess(file, source, defines)
            val direct = preprocess(file, source, defines + ("SINGLE_TEXTURE" to ""))
            assertEquals(cloudSamplers + "uTextures", samplers(indexed))
            assertEquals(cloudSamplers + setOf("uOitBounds", "uOitBins"), samplers(direct))
            checkInputs(indexed, "transparency_write(foutColor, gl_FragDepth)")
            checkInputs(direct, "transparency_write(foutColor, gl_FragDepth)")
        }
    }

    @Test
    fun `non terrain lightmap sampling offsets and clamps the signed light levels`() {
        val file = ResourceLocation("libreblock", "rendering/shader/includes/light.glsl")
        val light = assets[file].readAsString()
        assertFalse("uLightMap[light]" in light)
        assertTrue("getLight(float((light & 0xFu) * 16u), float(((light >> 4u) & 0xFu) * 16u))" in light)
        assertTrue("clamp(vec2(block, sky) * (16.0f / 255.0f), 0.0f, 15.0f)" in light)
        for (path in listOf("skeletal/lightmap/lightmap.vsh", "entities/player/held_item/held_item.vsh")) {
            val shader = ResourceLocation("libreblock", "rendering/shader/$path")
            val code = preprocess(shader, assets[shader].readAsString())
            assertTrue("uLightMap[light]" !in code, code)
        }
    }

    @Test
    fun `depth integration shader writes nonzero source depth and discards zero`() {
        val file = ResourceLocation("minecraft", "rendering/shader/post/integrate_depth.fsh")
        val shipped = PostShaderSource.resolve(ResourceLocation("minecraft", "shaders/post/integrate_depth.fsh"), HashSet()) { path ->
            javaClass.getResourceAsStream("/assets/${path.namespace}/${path.path}")?.reader()?.readText()
        }
        assertNull(compile(file, shipped))
        val main = shipped.substringAfter("void main")
        assertTrue("float depth = texelFetch(InSampler, ivec2(gl_FragCoord.xy), 0).r;" in main, main)
        assertTrue("if (depth == 0.0f) discard;" in main, main)
        assertTrue("gl_FragDepth = depth;" in main, main)
        assertTrue("fragColor = vec4(0.0f);" in main, main)
    }

    @Test
    fun `inline glint affects coverage and colour before transparency output`() {
        fun checkOrder(code: String, call: String) {
            val main = code.substringAfter("void main")
            val output = main.indexOf(call)
            assertTrue(output > 0 && main.indexOf("glint_alpha") in 0 until output && main.indexOf("glint_apply") in 0 until output, main)
        }
        for (path in listOf("skeletal/lightmap/lightmap.fsh", "entities/features/block/block.fsh")) {
            val file = ResourceLocation("libreblock", "rendering/shader/$path")
            val source = assets[file].readAsString()
            checkOrder(source, "transparency_output")
            checkOrder(preprocess(file, source), "transparency_output")
            for (stage in 0 until ImprovedTransparency.STAGES) {
                val code = preprocess(file, source, ImprovedTransparency.defines(stage, BOUNDS_UNIT, BINS_UNIT))
                checkOrder(code, "transparency_write")
                assertTrue(Regex("""transparency_write\(\s*foutColor\s*,\s*gl_FragCoord\.z\s*\)""").containsMatchIn(code.substringAfter("void main")))
            }
        }
    }

    @Test
    fun `energy swirl caps texture alpha at 0 point 99 and adds no absorbance`() {
        val file = ResourceLocation("libreblock", "rendering/shader/skeletal/lightmap/lightmap.fsh")
        val source = assets[file].readAsString()
        val cap = "texel.a = min(texel.a, 0.99f)"
        val swirl = mapOf("OIT_ADDITIVE" to "") // SkeletalManager.swirlShader
        for (stage in 0 until ImprovedTransparency.STAGES) {
            val defines = ImprovedTransparency.defines(stage, BOUNDS_UNIT, BINS_UNIT) + swirl
            compile(file, source, defines)?.let { fail("$file (swirl stage ${stage + 1}) does not compile:\n$it") }
            val code = preprocess(file, source, defines)
            val main = code.substringAfter("void main")
            assertTrue(main.indexOf(cap) in 0 until main.indexOf("if (texel.a <"), main)
            if (stage == 1) assertTrue(Regex("""void transparency_write\(vec4 color,\s*float depth\)\s*\{[^}]*discard;\s*}""").containsMatchIn(code), main)
        }
        assertTrue(cap !in preprocess(file, source, swirl))
    }

    /** The background is the sky target's pixel at the fragment, with the clouds laid over it */
    @Test
    fun `terrain fog and section fade both use the sky and cloud targets`() {
        val file = ResourceLocation("libreblock", "rendering/shader/terrain/terrain.fsh")
        val code = preprocess(file, assets[file].readAsString(), ChunkRenderer.layerDefines(ChunkMeshTypes.OPAQUE))
        val background = code.substringAfter("vec3 fog_terrain_background()").substringBefore("\n}")
        assertTrue("ivec3(ivec2(gl_FragCoord.xy), 0)" in background, background)
        assertTrue("vec3 background = uFogColor.rgb" in background, background)
        assertTrue("tap == 0 ? uFogSky : (tap == 1 ? uFogCloudDepth : uFogClouds)" in background, background)
        assertTrue("tap == 1 && value.r > gl_FragCoord.z) break" in background, background)
        assertEquals(1, Regex("""\btexture_fetch\(""").findAll(background).count(), background)
        assertFalse("direction" in background || "uFogSkyColor" in code, background)
        val fog = code.substringAfter("void fog_terrain(float fade)")
        assertTrue("improved ? fog_terrain_background() : uFogColor.rgb" in fog)
        assertTrue("improved ? mix(uFogColor.rgb, background, blend) : uFogColor.rgb" in fog)
        assertTrue("if (fade < 1.0f) foutColor.rgb = mix(background, foutColor.rgb, fade)" in fog)
        val main = code.substringAfter("void main")
        assertTrue("fog_terrain(finFade)" in main, main)
        assertTrue("foutColor.a = 1.0f" in main, main)
    }

    /** The sky blit reads the sky target itself at the fragment's pixel of layer 0. */
    @Test
    fun `sky blit reads the sky target through its sampler`() {
        val file = ResourceLocation("libreblock", "rendering/shader/sky/blit/blit.fsh")
        val source = assets[file].readAsString()
        assertNull(compile(file, source))
        val main = preprocess(file, source).substringAfter("void main")
        assertTrue("foutColor = texelFetch(uSky, ivec3(ivec2(gl_FragCoord.xy), 0), 0);" in main, main)
        assertTrue("uniform sampler2DArray uSky;" in source, source)
    }

    /** Terrain fog ramps read distances computed per vertex and interpolated across the face */
    @Test
    fun `terrain fog uses per-vertex distances`() {
        for (path in listOf("chunk/chunk", "terrain/terrain")) {
            val fragment = ResourceLocation("libreblock", "rendering/shader/$path.fsh")
            val code = preprocess(fragment, assets[fragment].readAsString(), ChunkRenderer.layerDefines(ChunkMeshTypes.OPAQUE))
            assertTrue("fog_ramp(finFogSpherical, uFogStart, uFogEnd)" in code.substringAfter("float fog_environmental()").substringBefore("}"), path)
            assertTrue("fog_ramp(finFogCylindrical, uFogRenderStart, uFogRenderEnd)" in code.substringAfter("float fog_render()").substringBefore("}"), path)
            val vertex = ResourceLocation("libreblock", "rendering/shader/$path.vsh")
            val main = preprocess(vertex, assets[vertex].readAsString()).substringAfter("void main")
            assertTrue("finFogSpherical = length(fogPosition)" in main && "finFogCylindrical = max(length(fogPosition.xz), abs(fogPosition.y))" in main, main)
        }
    }

    /** rendering/shaders-core 33, rendering/sky 39a: the sign body is terrain, its lightmapped glyphs are world text. */
    @Test
    fun `sign text uses plain fog even where the terrain blends towards clouds`() {
        val vertex = SignTextShader.VERTEX.shader()
        val source = assets[vertex].readAsString()
        val sign = mapOf(SignTextShader.ORIGIN_DEFINE to "")
        assertNull(compile(vertex, source, sign))
        val main = preprocess(vertex, source, sign).substringAfter("void main")
        assertTrue("getLight(" in main && "finFragmentPosition = position" in main, main)
        assertTrue(main.indexOf("position += uSignOrigin") in 0 until main.indexOf("gl_Position"), main)
        assertTrue("fogPosition = position - uCameraPosition" in main, main)
        assertFalse("uSignOrigin" in preprocess(vertex, source))

        val (calls, code) = fogCalls(SignTextShader.FRAGMENT.shader().path)
        assertEquals(1, calls.size)
        val fog = code.substringAfter("void fog_set()").substringBefore("}")
        assertTrue("max(environmental, render)" in fog && "fog_mix(uFogColor.rgb, amount * uFogColor.a)" in fog, fog)
        assertTrue("uFogCloud" !in code && "fog_terrain_background" !in fog && "fog_fade_background" !in code.substringAfter("void main"))
        assertTrue("if (foutColor.a < 0.1f) discard;" in code.substringAfter("void main"))
    }

    private fun fogCalls(path: String): Pair<List<String>, String> {
        val file = ResourceLocation("libreblock", path)
        val code = preprocess(file, assets[file].readAsString())
        return Regex("""\bfog_set\s*\([^)]*\)\s*;""").findAll(code).map { it.value }.toList() to code
    }

    /** rendering/text 34, rendering/shaders-core 33 and other/gaps-14 statements 6 to 8: the normal display mode is fogged once, the see-through mode not at all, as uFogged selects */
    @Test
    fun `world text is fogged only when uFogged is set, and once`() {
        val (calls, code) = fogCalls("rendering/shader/entities/features/text/text.fsh")
        assertEquals(1, calls.size, calls.toString())
        assertTrue(Regex("""if\s*\(\s*uFogged\s*!=\s*0u\s*\)\s*fog_set\s*\(\s*\)\s*;""").containsMatchIn(code), code.substringAfter("void main"))
        val main = code.substringAfter("void main")
        assertTrue(main.indexOf("applyTexel()") in 0 until main.indexOf("if (foutColor.a < 0.1f) discard;"), main)
    }

    /** GUI glyph fragments with alpha below 0.1 are discarded after texturing, on any of the texture units of the glyph pages; other GUI quads keep theirs */
    @Test
    fun `gui glyphs discard alpha below 0 point 1`() {
        val file = ResourceLocation("libreblock", "rendering/shader/gui/gui.fsh")
        val main = preprocess(file, assets[file].readAsString()).substringAfter("void main")
        val discard = main.indexOf("if ( ( (1u << (finTextureArray & 31u)) & uFontArrays) != 0u && foutColor.a < 0.1f) discard;")
        assertTrue(main.indexOf("applyTexel()") in 0 until discard, main)
    }

    /** rendering/shaders-core beacon beam: beams have no alpha cutout, so fully transparent texels are kept */
    @Test
    fun `beacon beam keeps fully transparent texels`() {
        val file = ResourceLocation("libreblock", "rendering/shader/block_entities/beam/beam.fsh")
        val main = preprocess(file, assets[file].readAsString()).substringAfter("void main")
        assertFalse("discard" in main, main)
    }

    /** rendering/first-person-light 11, rendering/entity-models 18: the arm is lit by the level light directions on its world-axis pose, like the player's own model */
    @Test
    fun `first-person arm takes the diffuse light of world entities`() {
        val file = ResourceLocation("libreblock", "rendering/shader/entities/player/arm/arm.vsh")
        val code = preprocess(file, assets[file].readAsString()).substringAfter("void run_skeletal")
        assertTrue(Regex("""transformNormal\([^;]*uFogTransform\)""").containsMatchIn(code), code)
        assertTrue("cardinalLight(normal)" in code && "getShade(" !in code, code)
    }

    @Test
    fun `player outline draws only the shown parts with their textures`() {
        fun main(name: String): String {
            val file = ResourceLocation("libreblock", "rendering/shader/entities/player/$name")
            return preprocess(file, assets[file].readAsString()).substringAfter("void main")
        }
        val hidden = main("player.vsh").substringBefore("finTintColor.a").trim()
        val outline = main("outline/outline.vsh")
        assertTrue(hidden in outline, outline)
        assertTrue("(skinPart == 1u || skinPart == 11u) ? uCapeLayer : uIndexLayer" in outline, outline)
        assertTrue("a == 0.0f) discard" in main("outline/outline.fsh"))
    }

    @Test
    fun `skeletal models light back faces with the reversed normal`() {
        for (name in listOf("skeletal/lightmap/lightmap", "skeletal/normal/normal", "entities/player/player", "entities/player/arm/arm")) {
            val vertex = ResourceLocation("libreblock", "rendering/shader/$name.vsh")
            val lit = preprocess(vertex, assets[vertex].readAsString())
            assertTrue(Regex("""finBackTintColor\s*=\s*vec4\(vec3\(cardinalLight\(\s*-\s*normal\s*\)\)""").containsMatchIn(lit), "$name:\n$lit")
            val fragment = ResourceLocation("libreblock", "rendering/shader/$name.fsh")
            val code = preprocess(fragment, assets[fragment].readAsString())
            assertTrue(Regex("""gl_FrontFacing\s*\?\s*finTintColor\s*:\s*finBackTintColor""").containsMatchIn(code) && "vec4(finTintColor.rgb" !in code, "$name:\n$code")
        }
        val vertex = ResourceLocation("libreblock", "rendering/shader/skeletal/lightmap/lightmap.vsh")
        val lit = preprocess(vertex, assets[vertex].readAsString())
        assertTrue("uniform bool uPerFaceLight;" in lit && Regex("""if\s*\(\s*!\s*uCardinalLight\s*\|\|\s*!\s*uPerFaceLight\s*\)\s*finBackTintColor\s*=\s*finTintColor;""").containsMatchIn(lit), "default-lit materials light back faces by the normal:\n$lit")
        assertTrue(lit.indexOf("finBackTintColor = finTintColor;") < lit.indexOf("finBackTintColor *= tint;"), lit)
    }

    /** rendering/shaders-core 27: entity shading applies the standard fog once, the first-person arm included */
    @Test
    fun `first-person arm is fogged once`() {
        val (calls, _) = fogCalls("rendering/shader/entities/player/arm/arm.fsh")
        assertEquals(1, calls.size, calls.toString())
        val armV = preprocess(ResourceLocation("libreblock", "rendering/shader/entities/player/arm/arm.vsh"), assets[ResourceLocation("libreblock", "rendering/shader/entities/player/arm/arm.vsh")].readAsString()).substringAfter("void run_skeletal")
        assertTrue("finFogSpherical = length(" in armV && "finFogCylindrical = max(length(" in armV, armV)
        val held = ResourceLocation("libreblock", "rendering/shader/entities/player/held_item/held_item.vsh")
        val heldV = preprocess(held, assets[held].readAsString()).substringAfter("void main")
        assertTrue("finFogSpherical = length(" in heldV && "finFogCylindrical = max(length(" in heldV, heldV)
        val arm = ResourceLocation("libreblock", "rendering/shader/entities/player/arm/arm.fsh")
        val armCode = preprocess(arm, assets[arm].readAsString())
        assertTrue("finFogSpherical" in armCode.substringAfter("float fog_environmental()").substringBefore("float fog_render()"))
        assertTrue("finFogCylindrical" in armCode.substringAfter("float fog_render()").substringBefore("float fog_calculate_alpha"))
    }

    /** The fog distances of maps, in-hand maps included, are computed per vertex and interpolated */
    @Test
    fun `map fog distances are computed per vertex`() {
        val vertex = ResourceLocation("libreblock", "rendering/shader/map/map.vsh")
        val code = preprocess(vertex, assets[vertex].readAsString()).substringAfter("void main")
        assertTrue("finFogSpherical = length(" in code && "finFogCylindrical = max(length(" in code, code)
        val fragment = ResourceLocation("libreblock", "rendering/shader/map/map.fsh")
        val fog = preprocess(fragment, assets[fragment].readAsString()).substringAfter("float fog_environmental()").substringBefore("float fog_calculate_alpha")
        assertTrue("finFogSpherical" in fog && "finFogCylindrical" in fog && "length(" !in fog, fog)
    }

    /** Debug colour fragments discard zero alpha and multiply by the colour modulator. */
    @Test
    fun `debug colour shader discards transparent fragments and applies the modulator`() {
        val file = ResourceLocation("libreblock", "rendering/shader/generic/color/color.fsh")
        val code = preprocess(file, assets[file].readAsString()).substringAfter("void main")
        assertTrue("if (finTintColor.a == 0.0f) discard;" in code, code)
        assertTrue("foutColor = finTintColor * uColorModulator;" in code, code)
    }

    /** Crumbling multiplies texture by vertex colour and by the modulator except in OIT depth bounds. */
    @Test
    fun `crumbling shader uses vertex colour and skips the modulator in depth bounds`() {
        val file = ResourceLocation("libreblock", "rendering/shader/chunk/breaking/breaking.fsh")
        val source = assets[file].readAsString()
        val classic = preprocess(file, source).substringAfter("void main")
        assertTrue("foutColor = texel * finTintColor;" in classic, classic)
        assertTrue("if (foutColor.a < 0.1f) discard;" in classic, classic)
        assertTrue("foutColor *= uColorModulator;" in classic, classic)
        val depthBounds = preprocess(file, source, ImprovedTransparency.defines(0, BOUNDS_UNIT, BINS_UNIT)).substringAfter("void main")
        assertTrue("foutColor = texel * finTintColor;" in depthBounds, depthBounds)
        assertTrue("foutColor *= uColorModulator;" !in depthBounds, depthBounds)
        for (stage in 1 until ImprovedTransparency.STAGES) {
            val code = preprocess(file, source, ImprovedTransparency.defines(stage, BOUNDS_UNIT, BINS_UNIT)).substringAfter("void main")
            assertTrue("foutColor *= uColorModulator;" in code, code)
        }
    }

    /** Additive effects and standalone glint multiply by the colour modulator. */
    @Test
    fun `additive and glint shaders apply the colour modulator`() {
        for (path in listOf("entities/lightning/lightning.fsh", "entities/rays/rays.fsh")) {
            val file = ResourceLocation("libreblock", "rendering/shader/$path")
            val code = preprocess(file, assets[file].readAsString()).substringAfter("void main")
            assertTrue("uColorModulator" in code && "* (1.0f - amount)" in code, code)
        }
        val glint = ResourceLocation("libreblock", "rendering/shader/skeletal/lightmap/lightmap.fsh")
        val code = preprocess(glint, assets[glint].readAsString())
        val pass = code.substringAfter("void glint_pass(vec4 sampleColor)", "").substringBefore("}")
        assertTrue("vec4 texel = sampleColor * uColorModulator;" in pass, pass)
        val main = code.substringAfter("void main")
        val sample = main.indexOf("glintColor = finGlint != 0u ? glint_texel(glint_uv())")
        assertTrue(sample in 0 until main.indexOf("glint_pass(glintColor);"), main)
    }

    /** Fullscreen and GUI clip-space triangles map to window depth 0.0 in both depth ranges. */
    @Test
    fun `fullscreen clip depth follows the depth range`() {
        val paths = listOf(
            "framebuffer/gui/gui.vsh", "framebuffer/world/world.vsh", "generic/texture_2d/texture_2d.vsh", "gui/gui.vsh", "sky/occluder/occluder.vsh",
            "transparency/blit/blit.vsh", "transparency/clouds/clouds.vsh", "transparency/composite/composite.vsh", "transparency/cull/cull.vsh",
        )
        for (path in paths) {
            val file = ResourceLocation("libreblock", "rendering/shader/$path")
            val source = assets[file].readAsString()
            val zeroToOne = preprocess(file, source, mapOf("ZERO_TO_ONE_DEPTH" to "")).substringAfter("void main")
            val negative = preprocess(file, source).substringAfter("void main")
            assertTrue(Regex(""",\s*0\.0f,\s*1\.0f\);""").containsMatchIn(zeroToOne) && "CLIP_Z" !in zeroToOne, "$path zero-to-one:\n$zeroToOne")
            assertTrue(Regex(""",\s*-\s*1\.0f,\s*1\.0f\);""").containsMatchIn(negative) && "CLIP_Z" !in negative, "$path negative:\n$negative")
        }
    }

    /** Only shaders including the clip helper use CLIP_Z, so the depth-range define must not invalidate every other shader's cache key. */
    @Test
    fun `zero-to-one depth define is only needed by clip shaders`() {
        val clip = ResourceLocation("libreblock", "rendering/shader/framebuffer/world/world.vsh")
        assertTrue(GLSLShaderCode(assets, assets[clip].readAsString(), clip).usesClip)
        val plain = ResourceLocation("libreblock", "rendering/shader/terrain/terrain.vsh")
        assertFalse(GLSLShaderCode(assets, assets[plain].readAsString(), plain).usesClip)
    }

    /** The depth-bounds cull copy is a fullscreen triangle sampling the bounds texture. */
    @Test
    fun `OIT depth bounds copy uses a fullscreen triangle`() {
        val vertex = ResourceLocation("libreblock", "rendering/shader/transparency/blit/blit.vsh")
        val vertexCode = preprocess(vertex, assets[vertex].readAsString()).substringAfter("void main")
        assertTrue("gl_VertexID" in vertexCode, vertexCode)
        val fragment = ResourceLocation("libreblock", "rendering/shader/transparency/blit/blit.fsh")
        val fragmentCode = preprocess(fragment, assets[fragment].readAsString()).substringAfter("void main")
        assertTrue("foutColor = texelFetch(uBounds, ivec2(gl_FragCoord.xy), 0);" in fragmentCode, fragmentCode)
    }

    @Test
    fun `undefined symbol from an include fails`() {
        val source = "#version 330 core\nout lowp vec4 foutColor;\n#include \"libreblock:fog\"\nvoid main() {\nfoutColor = vec4(1.0f);\nif ((uFogFlags & FOG_USE_COLOR) != 0u) fog_set();\n}\n"
        val error = compile(ResourceLocation("libreblock", "rendering/shader/test/broken.fsh"), source)
        assertTrue(error != null && "'FOG_USE_COLOR' : undeclared identifier" in error, error)
        assertNull(compile(ResourceLocation("libreblock", "rendering/shader/test/fixed.fsh"), source.replace("FOG_USE_COLOR", "FOG_ENABLE")))
    }

    private companion object {
        val KEYWORDS = setOf("if", "for", "while", "switch", "return")
        val STAGES = setOf("vsh", "gsh", "fsh")
        const val BOUNDS_UNIT = 14
        const val BINS_UNIT = 15
        val OUTPUT = Regex("""(?m)^\s*(?:flat\s+|smooth\s+|noperspective\s+)?(?:layout\s*\([^)]*\)\s*)?out\s+(?:(?:lowp|mediump|highp)\s+)?\w+\s+(\w+)\s*;""")
        val TRANSPARENCY_INPUTS = Regex("""(?m)^\s*(?:lowp\s+)?(?:vec4|float)\s+(foutColor|fragmentDepth)\s*;""")
        val ASSIGNMENT = Regex("""(?:\.\w+|\[[^\]]*])*\s*[-+*/]?=(?!=)""")

        /** The fragment stages of the passes improved transparency draws: translucent terrain, entity shadows and translucent entity features, particles, weather, the world border, outlines, breaking overlays and the cloud target */
        val TRANSPARENT = listOf(
            "terrain/terrain.fsh", "skeletal/normal/normal.fsh", "skeletal/lightmap/lightmap.fsh", "entities/player/player.fsh", "entities/features/block/block.fsh", "entities/features/block/flashing/flashing.fsh",
            "entities/features/text/text.fsh", "entities/shadow/shadow.fsh", "entities/lightning/lightning.fsh", "entities/rays/rays.fsh", "particle/particle.fsh", "sky/weather/weather.fsh", "world/border/border.fsh",
            // rendering/shaders-core 38–39: translucent gizmo lines and filled debug quads.
            "generic/line/line.fsh", "generic/color/color.fsh", "block_entities/beam/beam.fsh", "chunk/breaking/breaking.fsh", "map/map.fsh", "transparency/clouds/clouds.fsh",
        )
    }
}
