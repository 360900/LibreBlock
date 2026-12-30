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

import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.shader.pack.check.PackShaderCheck
import org.libreblock.gui.rendering.shader.pack.check.SpirvCompiler
import org.lwjgl.BufferUtils
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What a reload makes of the shaders of a pack */
class PackShaderContractTest {
    private fun shipped(file: ResourceLocation) = PackShaderContractTest::class.java.getResourceAsStream("/assets/${file.namespace}/${file.path}")?.reader()?.use { it.readText() }
    private fun shipped(path: String) = shipped(minecraft("shaders/$path")) ?: error("No $path")

    private fun reload(vararg files: Pair<String, String>, transparency: Boolean = false, fog: Boolean = false): PackShaderSet {
        val pack = files.associate { (path, text) -> (if (':' in path) ResourceLocation.of(path) else minecraft("shaders/$path")) to text }
        return PackShaderSet.read(PackShaderFiles(), PackShaderFamilies.ALL, PackShaderOptions(transparency, fog), emptyMap()) { file -> pack[file]?.let { PackShaderSource.File(it, true) } ?: shipped(file)?.let { PackShaderSource.File(it, false) } }
    }

    private val PackShaderSet.failed get() = errors.map { it.pipeline!!.removePrefix("minecraft:pipeline/") }.toSet()
    private val PackShaderSet.message get() = errors.first().message!!
    private fun works(set: PackShaderSet) = assertEquals(emptyList(), set.errors.map { it.message })

    private fun changed(path: String, vararg changes: Pair<String, String>): Pair<String, String> {
        var text = shipped(path)
        for ((old, new) in changes) {
            check(old in text) { "$path has no $old" }
            text = text.replace(old, new)
        }
        return path to text
    }

    /** [path] with [lines] after its extension line */
    private fun with(path: String, lines: String) = changed(path, EXTENSION to "$EXTENSION\n$lines")

    @TestFactory
    fun `the client's own files fit every variant`() = listOf(emptyMap(), mapOf("RENDERPEARL_DEPTH_IS_ZERO_TO_ONE" to "")).flatMap { device -> PackShaderFamilies.ALL.flatMap { family -> family.variants.map { Triple(device, family, it) } } }.map { (device, family, variant) ->
        DynamicTest.dynamicTest("${family.name} $variant ${variant.defines.keys} ${device.keys}") {
            val source = PackProgramSource.of(family, variant, device) { file -> shipped(file)?.let { PackShaderSource.File(it, false) } }
            for (code in PackShaderCheck.check(source).toList()) assertTrue(code.startsWith("#version 330\n") && "#extension GL_ARB_separate" !in code, code)
        }
    }

    /** The compiler of the check knows the words of Vulkan GLSL only, drivers refuse these as names */
    @TestFactory
    fun `no file uses a reserved word of OpenGL as a name`() = PackShaderFamilies.ALL.flatMap { listOf(it.vertex, it.fragment) }.distinct().map { file ->
        DynamicTest.dynamicTest("$file") {
            val family = PackShaderFamilies.ALL.first { it.vertex == file || it.fragment == file }
            for (variant in family.variants) {
                val source = PackProgramSource.of(family, variant) { path -> shipped(path)?.let { PackShaderSource.File(it, false) } }
                for (stage in listOf(source.vertex, source.fragment)) {
                    val code = stage.plain.replace(COMMENT, "").lines().filter { !it.startsWith("#") }.joinToString("\n") { it.substringBefore("//") }
                    assertEquals(emptyList(), RESERVED.findAll(code).map { it.value }.toList(), "${stage.name} of $variant")
                }
            }
        }
    }

    @Test
    fun `files that the client does not name change nothing`() {
        assertTrue(reload("core/position.fsh" to "red", "core/rendertype_solid.vsh" to "syntax error").sources.isEmpty())
    }

    @Test
    fun `a block that the pair does not have`() {
        val gui = reload(with("core/gui.fsh", "#include <fog.glsl>"))
        assertTrue("Unable to find shader defined uniform (Fog)" in gui.message)
        assertEquals(setOf("gui", "gui_invert", "gui_text_highlight"), gui.failed)
        val crumbling = reload(with("core/rendertype_crumbling.fsh", "#include <minecraft:globals.glsl>"))
        assertEquals("Couldn't compile pipeline (minecraft:pipeline/crumbling): Unable to find shader defined uniform (Globals)", crumbling.message)
        assertEquals(setOf("crumbling"), crumbling.failed)
        assertTrue("(Projection)" in reload(with("core/screentriangle.vsh", "#include <projection.glsl>")).message)
    }

    @Test
    fun `fog in the interface variants of text`() {
        val open = changed("core/text.fsh", "#ifdef AFFECTED_BY_FOG_AND_LIGHT\n#include <minecraft:fog.glsl>" to "#include <minecraft:fog.glsl>\n#ifdef AFFECTED_BY_FOG_AND_LIGHT")
        val set = reload(open)
        assertEquals(setOf("text_interface", "text_interface_intensity"), set.failed)
        assertTrue("Unable to find shader defined uniform (Fog)" in set.message)
        works(reload("core/text.fsh" to shipped("core/text.fsh")))
        works(reload(open.first to open.second.replace(EXTENSION, "$EXTENSION\n#define MINECRAFT_FOG_GLSL\n#ifdef AFFECTED_BY_FOG_AND_LIGHT\n#undef MINECRAFT_FOG_GLSL\n#endif")))
    }

    @Test
    fun `the cloud copy is only compiled with improved transparency`() {
        val open = with("core/blit_clouds.fsh", "#include <globals.glsl>")
        val set = reload(open, transparency = true)
        assertTrue("Unable to find shader defined uniform (Globals)" in set.message)
        assertEquals(setOf("blit_clouds"), set.failed)
        works(reload(open))
        works(reload(with("core/blit_clouds.fsh", "#ifdef OIT\n#include <globals.glsl>\n#endif"), transparency = true))
    }

    @Test
    fun `values between the stages`() {
        assertTrue("have vector length mismatch at location 3 of 4 and 3." in reload(changed("core/particle.fsh", "in vec4 vertexColor" to "in vec3 vertexColor", "* vertexColor" to "* vec4(vertexColor, 1.0)")).message)
        works(reload("core/particle.fsh" to "#version 330\n$EXTENSION\nlayout(location = 2) in vec2 place;\nlayout(location = 3) in vec4 tint;\nlayout(location = 0) out vec4 color;\nvoid main() { color = vec4(place, 0.0, 1.0) * tint; }"))
        assertTrue("have mismatched interpolation at location 2, flat in vertex" in reload(changed("core/rendertype_leash.fsh", "flat in" to "in")).message)
        assertTrue("missing output at location 9 consumed by" in reload(with("core/stars.fsh", "layout(location = 9) in vec4 none;")).message)
        assertTrue("base type mismatch at location 0 of fp32 and int32." in reload(changed("core/position_tex.fsh", "in vec2 texCoord0" to "flat in ivec2 texCoord0", "Sampler0, texCoord0" to "Sampler0, vec2(texCoord0)")).message)
    }

    @Test
    fun `vertex inputs`() {
        assertTrue("expected at least 4 got 3" in reload(changed("core/block.vsh", "in vec3 Position" to "in vec4 Position", "= Position + ModelOffset" to "= Position.xyz + ModelOffset")).message)
        assertTrue("expected int32 got fp32" in reload(changed("core/block.vsh", "in ivec2 UV2" to "in vec2 UV2", "Sampler2, UV2" to "Sampler2, ivec2(UV2)")).message)
        works(reload(changed("core/entity.vsh", "in vec3 Normal" to "in vec4 Normal", "Light1_Direction, Normal)" to "Light1_Direction, Normal.xyz)")))
        assertTrue("attrib (UV9) does not have a matching vertex buffer element" in reload(with("core/stars.vsh", "layout(location = 5) in vec2 UV9;")).message)
    }

    @Test
    fun `component qualifiers`() {
        val version = "#version 330 core" to "#version 440 core"
        val zero = changed("core/entity.vsh", version, "(location = 0) in vec3 Position" to "(location = 0, component = 0) in vec3 Position", "(location = 0) out" to "(location = 0, component = 0) out")
        works(reload(zero))
        val one = changed("core/entity.vsh", version, "(location = 2) in vec2 UV0" to "(location = 2, component = 1) in float UV0", "vec4(UV0, 0.0, 1.0)" to "vec4(UV0, 0.0, 0.0, 1.0)", "texCoord0 = UV0" to "texCoord0 = vec2(UV0)")
        assertTrue("attrib (UV0) has component decoration, this is not permitted" in reload(one).message)
        assertTrue("vertex shader (minecraft:core/stars) interface (extra) has component decoration, this is not permitted" in reload(changed("core/stars.vsh", version, EXTENSION to "$EXTENSION\nlayout(location = 3, component = 1) out vec2 extra;")).message)
    }

    @Test
    fun `forbidden kinds of uniforms`() {
        assertTrue("Shader push constant size exceeds pipeline declared size" in reload(with("core/stars.fsh", "layout(push_constant) uniform Push { float amount; };")).message)
        assertTrue("Couldn't parse GLSL: " in reload(with("core/stars.fsh", "uniform float amount;")).message)
        assertTrue("(Sampler1)" in reload(with("core/stars.fsh", "uniform sampler2D Sampler1;")).message)
    }

    @Test
    fun `dimensions of samplers`() {
        val declaration = "uniform sampler2D Sampler0"
        val sample = "texture(Sampler0, texCoord0)"
        works(reload(changed("core/position_tex.fsh", declaration to "uniform samplerCube Sampler0", sample to "texture(Sampler0, vec3(texCoord0, 1.0))")))
        val buffer = reload(changed("core/position_tex.fsh", declaration to "uniform samplerBuffer Sampler0", sample to "texelFetch(Sampler0, 0)")).message
        assertTrue("dimensions" in buffer && "(Sampler0)" in buffer)
        assertTrue("3D textures not supported (Sampler0)" in reload(changed("core/position_tex.fsh", declaration to "uniform sampler3D Sampler0", sample to "texture(Sampler0, vec3(texCoord0, 1.0))")).message)
        assertTrue("1D textures not supported (Sampler0)" in reload(changed("core/position_tex.fsh", declaration to "uniform sampler1D Sampler0", sample to "texture(Sampler0, texCoord0.x)")).message)
        works(reload(changed("core/clouds.vsh", "isamplerBuffer" to "usamplerBuffer", "texelFetch(CloudFaces, face).r" to "int(texelFetch(CloudFaces, face).r)", "face + 1).r" to "face + 1).r - 0u", "face + 2).r" to "face + 2).r - 0u").let { (path, text) -> path to text.replace("int cellZ = texelFetch(CloudFaces, face + 1).r - 0u", "int cellZ = int(texelFetch(CloudFaces, face + 1).r)").replace("int flags = texelFetch(CloudFaces, face + 2).r - 0u", "int flags = int(texelFetch(CloudFaces, face + 2).r)") }))
        val flat = reload(changed("core/clouds.vsh", "isamplerBuffer" to "isampler2D", "texelFetch(CloudFaces, face)" to "texelFetch(CloudFaces, ivec2(face), 0)", "texelFetch(CloudFaces, face + 1)" to "texelFetch(CloudFaces, ivec2(face + 1), 0)", "texelFetch(CloudFaces, face + 2)" to "texelFetch(CloudFaces, ivec2(face + 2), 0)")).message
        assertTrue("dimensions" in flat && "(CloudFaces)" in flat)
        val stages = reload(changed("core/position_tex.fsh", declaration to "uniform samplerCube Sampler0", sample to "texture(Sampler0, vec3(texCoord0, 1.0))"), with("core/position_tex.vsh", "$declaration;"))
        assertTrue("Uniform dimensions for Sampler0 does not match across all stages" in stages.message)
    }

    @Test
    fun `the class of a uniform`() {
        val block = reload(with("core/stars.fsh", "uniform sampler2D Globals;")).message
        assertTrue("type" in block && "(Globals)" in block)
        val name = reload(changed("core/position_tex.fsh", "uniform sampler2D Sampler0;" to "layout(std140) uniform Sampler0 { vec4 value; };", "texture(Sampler0, texCoord0)" to "value")).message
        assertTrue("type" in name && "(Sampler0)" in name)
        assertTrue("Uniform type for Fog does not match across all stages" in reload(changed("core/clouds.fsh", "#include <minecraft:fog.glsl>" to "uniform sampler2D Fog;", "linear_fog_value(sphericalDistance, 0.0, FogCloudsEnd)" to "0.0")).message)
    }

    @Test
    fun `what is compiled at its first use fails later`() {
        works(reload("core/debug_point.vsh" to "syntax error"))
        val pass = with("core/particle.fsh", "#ifdef OIT\nsyntax error\n#endif")
        works(reload(pass))
        assertEquals(setOf("translucent", "weather").flatMap { name -> listOf("depth_bounds", "transmittance", "accumulate").map { "oit_${it}_particles_$name" } }.toSet(), reload(pass, transparency = true).failed)
    }

    @Test
    fun `constants of the transparency includes`() {
        val composite = changed("core/oit_composite.fsh", "#include <minecraft:oit_common.glsl>" to "#include <minecraft:oit.glsl>")
        for (transparency in listOf(true, false)) works(reload(composite, transparency = transparency))

        val total = changed("include/oit_common.glsl", "const float OIT_FULLY_OPAQUE_TOTAL_TRANSMITTANCE = 0.02;\n" to "")
        for (transparency in listOf(true, false)) {
            val set = reload(total, transparency = transparency)
            assertEquals(setOf("oit_composite"), set.failed)
            assertTrue("Couldn't parse GLSL: " in set.message)
        }

        val alpha = changed("include/oit_common.glsl", "const float OIT_FULLY_OPAQUE_ALPHA = 0.99;\n" to "")
        val expected = PackShaderFamilies.ALL.flatMap { it.variants }.filter { it.stage == 1 && it.required(PackShaderOptions(true)) }.map { it.name }.toSet()
        assertEquals(expected, reload(alpha, transparency = true).failed)
        works(reload(alpha))
    }

    @Test
    fun `a second result in the depth bounds pass`() {
        val set = reload(changed("core/particle.fsh", "#ifndef OIT_ALPHA_ONLY\nlayout(location = 0) out vec4 fragColor;\n#endif" to "layout(location = 0) out vec4 fragColor;"), transparency = true)
        assertTrue("oit_depth_bounds_particles_translucent" in set.failed)
        assertTrue("redefinition" in set.errors.first { "depth_bounds" in it.pipeline!! }.message!!)
    }

    @Test
    fun `an include without its functions fails every pair that calls them`() {
        val fog = shipped("include/fog.glsl")
        val failed = reload("include/fog.glsl" to fog.substring(0, fog.indexOf("float fog_spherical_distance")) + "#endif\n").failed
        assertTrue(failed.containsAll(listOf("terrain_solid", "entity_cutout", "item_cutout", "sky_disc", "clouds", "particles_opaque", "text_world", "leash")))
        assertTrue(failed.none { it in listOf("gui", "stars", "celestial", "text_interface") })
    }

    @Test
    fun `includes of any namespace`() {
        works(reload(with("core/terrain.vsh", "#include <mypack:a/wave.glsl>"), "mypack:shaders/include/a/wave.glsl" to "float wave() { return 0.0; }"))
        assertTrue("not found" in reload(with("core/stars.fsh", "#include <fog>")).message)
        assertTrue("malformed id" in reload(with("core/stars.fsh", "#include <Not A:Path>")).message)
    }

    @Test
    fun `a syntax error names its file and line`() {
        val lines = shipped("include/fog.glsl").substringAfter("*/").trimStart().lines()
        val set = reload("include/fog.glsl" to (List(3) { "" } + lines.take(3) + "syntax error;" + lines.drop(3)).joinToString("\n"))
        assertTrue(set.errors.size > 30)
        for (error in set.errors) assertTrue("minecraft:fog.glsl:7:" in error.message!!, error.message)
        val main = reload(changed("core/stars.fsh", "fragColor = ColorModulator" to "fragColor = Missing")).message
        val line = shipped("core/stars.fsh").lines().indexOfFirst { "fragColor = ColorModulator" in it } + 1
        assertTrue("minecraft:core/stars:$line:" in main, main)
    }

    @Test
    fun `what an include gives twice`() {
        assertTrue("Couldn't parse GLSL: minecraft:fullscreen_triangle.glsl:" in reload(with("core/screentriangle.vsh", "#include <fullscreen_triangle.glsl>")).message)
        works(reload(with("core/stars.fsh", "#include <dynamictransforms.glsl>")))
    }

    @Test
    fun `entity variants without cardinal lighting`() {
        val set = reload(changed("core/entity.vsh", "#ifndef NO_CARDINAL_LIGHTING\n#include <minecraft:light.glsl>\n#endif" to "#include <minecraft:light.glsl>"))
        assertEquals(setOf("entity_breeze_wind", "entity_eyes", "entity_energy_swirl"), set.failed)
        assertTrue("(Lighting)" in set.message)
    }

    @Test
    fun `terrain that needs draws of many sections`() {
        val terrain = changed("core/terrain.vsh", "#ifdef MULTIDRAW_TERRAIN\nlayout" to "#if 1\nlayout", "#ifndef MULTIDRAW_TERRAIN\n#include <minecraft:chunksection.glsl>\n#endif" to "")
        val message = reload(terrain).message
        assertTrue("does not have a matching vertex buffer element" in message, message)
    }

    @Test
    fun `terrain is compiled for the fog option`() {
        val broken = with("core/terrain.fsh", "#ifdef IMPROVED_FOG\nsyntax error\n#endif")
        works(reload(broken))
        assertEquals(setOf("terrain_solid_improved_fog", "terrain_cutout_improved_fog", "terrain_translucent_improved_fog"), reload(broken, fog = true).failed)
        assertEquals(listOf("terrain_solid_with_clouds"), PackShaderFamilies.TERRAIN.variants.filter { it.required(PackShaderOptions(true, false)) && "solid" in it.name }.map { it.name })
    }

    /** The client does not draw these with the shaders of a pack */
    @Test
    fun `what is not drawn yet does not fail a reload`() {
        val vertex = with("core/entity.vsh", "#if defined(PER_FACE_LIGHTING) && defined(NO_OVERLAY) && !defined(GLINT)\nsyntax error\n#endif")
        assertEquals(setOf("entity_armor_cutout_no_cull", "entity_armor_decal_cutout_no_cull"), reload(vertex).failed)
        val names = PackShaderFamilies.ENTITIES.variants.filter { !it.required(PackShaderOptions(true)) }.map { it.name }
        assertEquals(listOf("entity_wolf_armor_cracks", "entity_end_crystal_beam"), names)
    }

    @Test
    fun `terrain in the wireframe view is compiled at its first use`() {
        val broken = with("core/terrain.fsh", "syntax error")
        for (set in listOf(reload(broken), reload(broken, transparency = true, fog = true))) assertTrue(set.failed.none { "wireframe" in it })
        val variants = PackShaderFamilies.TERRAIN.variants.filter { "wireframe" in it.name }
        assertEquals(listOf("terrain_solid_wireframe", "terrain_solid_improved_fog_wireframe"), variants.map { it.name }.take(2))
        assertEquals(8, variants.size)
        assertTrue(variants.all { it.stage == 0 && "CLOUDS_IN_FOG" !in it.defines })
    }

    @Test
    fun `defines and samplers of the entity variants`() {
        val solid = PackShaderFamilies.ENTITIES.variants.filter { it.stage == 0 }.associateBy { it.name.removePrefix("entity_") }
        assertEquals(17, solid.size)
        assertEquals(18, PackShaderFamilies.ENTITIES.variants.count { it.stage != 0 })
        assertEquals(setOf("PER_FACE_LIGHTING", "ALPHA_CUTOUT", "DISSOLVE"), solid.getValue("cutout_dissolve").defines.keys)
        assertEquals(listOf("Sampler0", "GlintSampler", "Sampler2"), solid.getValue("armor_cutout_no_cull_glint").samplers)
        assertEquals(listOf("Sampler0"), solid.getValue("energy_swirl").samplers)
        val swirl = PackShaderFamilies.ENTITIES.variants.filter { it.name.endsWith("energy_swirl") }
        assertEquals(listOf(false, true, true, true), swirl.map { "OIT_ADDITIVE" in it.defines })
        assertEquals(listOf(true, false, false, true), swirl.map { "EMISSIVE" in it.defines })
        assertNull(solid["cutout"]!!.defines["OIT"])
    }

    @Test
    fun `strides are the sizes of the vertex formats`() {
        for (family in PackShaderFamilies.ALL) for (variant in family.variants) for (input in variant.inputs) assertTrue(input.offset + 4 <= (variant.stride ?: family.stride), "$variant ${input.name}")
        assertEquals(setOf(36 to false, 44 to true), PackShaderFamilies.ITEMS.variants.map { Pair(it.stride, "GLINT_SPECIAL" in it.defines) }.toSet())
        assertEquals(listOf(28, 36, 44, 28, 24), listOf(PackShaderFamilies.BLOCK, PackShaderFamilies.ENTITY, PackShaderFamilies.SPECIAL, PackShaderFamilies.PARTICLE, PackShaderFamilies.TEXTURE_COLOR).map { it.stride })
    }

    @Test
    fun `an unreadable override fails like a missing one`() {
        val set = PackShaderSet.read(PackShaderFiles(), PackShaderFamilies.ALL, PackShaderOptions(false), emptyMap()) { file ->
            if (file.path == "shaders/core/stars.fsh") PackShaderSource.File(null, true) else shipped(file)?.let { PackShaderSource.File(it, false) }
        }
        assertEquals(listOf("Couldn't find source for FRAGMENT shader (minecraft:core/stars)"), set.errors.map { it.message })
        assertEquals(setOf("stars"), set.failed)
        assertTrue(set.errors.single().missing)
        val debug = PackShaderSet.read(PackShaderFiles(), PackShaderFamilies.ALL, PackShaderOptions(false), emptyMap()) { file ->
            if (file.path == "shaders/core/debug_point.vsh") PackShaderSource.File(null, true) else shipped(file)?.let { PackShaderSource.File(it, false) }
        }
        works(debug)
        assertEquals(4, debug.unreadable.size)
    }

    @Test
    fun `interface and text pipelines are there twice`() {
        fun names(set: PackShaderSet) = set.errors.map { it.pipeline!!.removePrefix("minecraft:pipeline/") }
        assertEquals(listOf("gui", "gui", "gui_invert", "gui_invert", "gui_text_highlight", "gui_text_highlight"), names(reload("core/gui.fsh" to "syntax error")).sorted())
        assertEquals(listOf("text_interface", "text_interface", "text_interface_intensity", "text_interface_intensity", "text_world", "text_world", "text_world_intensity", "text_world_intensity"), names(reload("core/text.fsh" to "syntax error")).sorted())
        assertEquals(listOf("terrain_cutout", "terrain_solid", "terrain_translucent", "terrain_translucent"), names(reload("core/terrain.fsh" to "syntax error")).sorted())
        assertEquals(listOf("stars"), names(reload("core/stars.fsh" to "syntax error")))
        val pass = names(reload("core/text.fsh" to "syntax error", transparency = true)).groupingBy { it }.eachCount()
        assertEquals(10, pass.size)
        assertEquals(setOf(2), pass.values.toSet())
    }

    @Test
    fun `an invalid module names the stage, the shader and the error`() {
        val module = SpirvCompiler.compile(PackShaderSource.of(minecraft("shaders/core/stars.vsh"), "#version 330\nvoid main() { gl_Position = vec4(1.0); }"), vertex = true)
        fun bytes(words: IntArray) = BufferUtils.createByteBuffer(words.size * 4).also { it.asIntBuffer().put(words) }
        SpirvCompiler.module(bytes(module.words), "minecraft:core/stars", vertex = true)
        // the entry point is a function that is not there
        val entry = generateSequence(5) { it + (module.words[it] ushr 16) }.first { module.words[it] and 0xFFFF == 15 }
        val broken = module.words.copyOf().also { it[entry + 2] = it[3] - 1 }
        for ((vertex, stage) in listOf(true to "VERTEX", false to "FRAGMENT")) {
            val error = assertFailsWith<PackShaderException> { SpirvCompiler.module(bytes(broken), "minecraft:core/stars", vertex) }
            assertEquals("$stage shader (minecraft:core/stars) SPIR-V failed validation with error: SPV_ERROR_INVALID_ID", error.message)
        }
        assertEquals("VERTEX shader (minecraft:core/stars) SPIR-V failed validation with error: SPV_ERROR_INVALID_BINARY", assertFailsWith<PackShaderException> { SpirvCompiler.module(bytes(module.words.copyOf(entry + 2)), "minecraft:core/stars", true) }.message)
    }

    @Test
    fun `the version of a file decides what is compiled`() {
        val version = "#if __VERSION__ >= 440\nconst float version = 1.0;\n#else\nconst float version = 0.0;\n#endif\n"
        fun value(number: Int) = PackShaderFamilies.STARS.let { family ->
            val pack = "#version $number\n#extension GL_ARB_separate_shader_objects : enable\n${version}layout(location = 0) out vec4 color;\nvoid main() { color = vec4(version, 0.25, 0.0, 1.0); }"
            PackProgramSource.of(family, family.variants.single()) { if (it == family.fragment) PackShaderSource.File(pack, true) else shipped(it)?.let { text -> PackShaderSource.File(text, false) } }.code.second
        }
        assertTrue("vec4(1.0, 0.25" in value(460), value(460))
        assertTrue("vec4(0.0, 0.25" in value(330), value(330))
        assertTrue(value(460).startsWith("#version 330\n"))
    }

    private companion object {
        val COMMENT = Regex("(?s)/\\*.*?\\*/")
        val RESERVED = Regex("\\b(active|asm|cast|class|common|enum|extern|external|filter|fixed|goto|half|hvec[234]|fvec[234]|inline|input|interface|long|namespace|noinline|output|packed|partition|patch|precise|public|resource|sample|short|sizeof|static|subroutine|superp|template|this|typedef|union|unsigned|using|volatile)\\b(?!\\s*\\))")
        const val EXTENSION = "#extension GL_ARB_separate_shader_objects : require"
    }
}
