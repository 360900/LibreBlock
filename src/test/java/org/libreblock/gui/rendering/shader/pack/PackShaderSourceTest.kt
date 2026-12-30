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

import org.junit.jupiter.api.Test
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PackShaderSourceTest {
    private val main = minecraft("shaders/core/test.fsh")

    private fun resolve(vararg files: Pair<ResourceLocation, String>, defines: Map<String, String> = emptyMap()) = files.toMap().let { map -> PackShaderSource.resolve(main, defines) { file: ResourceLocation -> map[file]?.let { PackShaderSource.File(it, true) } } }

    @Test
    fun `an include comes from the include directory of its namespace`() {
        val source = resolve(
            main to "#version 330\n#include <minecraft:fog.glsl>\n#include <pack:deep/glow.glsl>\nvoid main() {}",
            minecraft("shaders/include/fog.glsl") to "float fog;",
            ResourceLocation("pack", "shaders/include/deep/glow.glsl") to "float glow;",
        )
        assertTrue("float fog;" in source.vulkan)
        assertTrue("float glow;" in source.vulkan)
        assertTrue("#include" !in source.vulkan)
        assertEquals(listOf(main, minecraft("shaders/include/fog.glsl"), ResourceLocation("pack", "shaders/include/deep/glow.glsl")), source.files)
    }

    @Test
    fun `the defines follow the version and the lines keep their numbers`() {
        val source = resolve(main to "// comment\n#version 330\nvoid main() {}", defines = mapOf("IS_GRAYSCALE" to "", "COUNT" to "8"))
        val lines = source.vulkan.lines()
        assertEquals("#version 330", lines[1])
        assertTrue(lines.indexOf("#define IS_GRAYSCALE ") in 2 until lines.indexOf("#line 3 0"))
        assertTrue("#define COUNT 8" in lines)
        assertEquals("void main() {}", lines[lines.indexOf("#line 3 0") + 1])
    }

    @Test
    fun `an include is there as often as it is asked for`() {
        val source = resolve(main to "#version 330\n#ifdef A\n#include <fog.glsl>\n#else\n#include <fog.glsl>\n#endif", minecraft("shaders/include/fog.glsl") to "float fog;")
        assertEquals(2, Regex("float fog;").findAll(source.vulkan).count())
    }

    @Test
    fun `lines after a branch that is not compiled keep their numbers`() {
        val lines = resolve(main to "#version 330\n#ifdef A\n#include <fog.glsl>\n#endif\nfloat last;", minecraft("shaders/include/fog.glsl") to "float fog;\nfloat more;").vulkan.lines()
        assertEquals("#line 5 0", lines[lines.indexOf("float last;") - 1])
        assertEquals("#endif", lines[lines.indexOf("float last;") - 2])
    }

    @Test
    fun `files that include each other end`() {
        val source = resolve(main to "#version 330\n#include <a.glsl>", minecraft("shaders/include/a.glsl") to "#include <b.glsl>\nfloat a;", minecraft("shaders/include/b.glsl") to "#include <a.glsl>\nfloat b;")
        assertEquals(1, Regex("float a;").findAll(source.vulkan).count())
    }

    @Test
    fun `includes that multiply are refused`() {
        val files = (0 until 40).map { minecraft("shaders/include/$it.glsl") to "float f$it;\n#include <${it + 1}.glsl>\n#include <${it + 1}.glsl>" } + (minecraft("shaders/include/40.glsl") to "")
        assertTrue("too large" in assertFailsWith<PackShaderException> { resolve(main to "#version 330\n#include <0.glsl>", *files.toTypedArray()) }.message!!)
    }

    @Test
    fun `a missing include names the line that asks for it`() {
        val lines = resolve(main to "#version 330\n\n#include <minecraft:gone.glsl>\nvoid main() {}").vulkan.lines()
        val error = lines.indexOf("#error not found: minecraft:gone.glsl")
        assertEquals(listOf("#line 2 0", "", "void main() {}"), listOf(lines[error - 2], lines[error - 1], lines[error + 1]))
    }

    @Test
    fun `an invalid include is an error of the shader`() {
        assertTrue("#error malformed id: Not A:Path" in resolve(main to "#version 330\n#include <Not A:Path>").vulkan.lines())
    }

    @Test
    fun `an include in quotes is a whole identifier too`() {
        val source = resolve(main to "#version 330\n#include \"pack:deep/glow.glsl\"\n#include \"fog.glsl\"", ResourceLocation("pack", "shaders/include/deep/glow.glsl") to "float glow;", minecraft("shaders/include/fog.glsl") to "float fog;")
        assertTrue("float glow;" in source.vulkan && "float fog;" in source.vulkan)
        assertTrue("shaders/include/fog\"" !in source.vulkan)
        assertTrue("#error not found: minecraft:fog" in resolve(main to "#version 330\n#include <fog>", minecraft("shaders/include/fog.glsl") to "").vulkan)
    }

    @Test
    fun `GLSL for Vulkan becomes that of OpenGL`() {
        assertEquals("int corner = gl_VertexID % 4 + gl_InstanceID;", PackShaderSource.openGl("int corner = gl_VertexIndex % 4 + gl_InstanceIndex;"))
        assertEquals("layout(std140) uniform Globals {", PackShaderSource.openGl("layout(std140, binding = 3) uniform Globals {"))
        assertEquals(" uniform sampler2D Sampler0;", PackShaderSource.openGl("layout(set = 0, binding = 1) uniform sampler2D Sampler0;"))
        assertEquals(" uniform sampler2DArray Bins1;", PackShaderSource.openGl("layout(input_attachment_index = 3) uniform subpassInput Bins1;"))
        assertEquals("texelFetch(Bins0, ivec3(ivec2(gl_FragCoord.xy), 0), 0).r", PackShaderSource.openGl("subpassLoad(Bins0).r"))
        assertEquals("texelFetch(Bins1, ivec3(ivec2(gl_FragCoord.xy), 1), 0).r", PackShaderSource.openGl("subpassLoad( Bins1 ).r"))
        for (line in listOf("layout(location = 2) in vec4 tint;", "layout(std140) uniform Fog {", "float my_gl_VertexIndexed;")) assertEquals(line, PackShaderSource.openGl(line))
    }

    @Test
    fun `a file is named by its id, an include as it is asked for`() {
        assertEquals("minecraft:core/terrain", PackShaderSource.name(minecraft("shaders/core/terrain.fsh")))
        assertEquals("minecraft:core/terrain", PackShaderSource.name(minecraft("shaders/core/terrain.vsh")))
        assertEquals("minecraft:fog.glsl", PackShaderSource.name(minecraft("shaders/include/fog.glsl")))
        assertEquals("pack:a/wave.glsl", PackShaderSource.name(ResourceLocation("pack", "shaders/include/a/wave.glsl")))
    }

    @Test
    fun `messages of the drivers get the name of the file`() {
        val include = minecraft("shaders/include/fog.glsl")
        val source = resolve(main to "#version 330\n#include <fog.glsl>", include to "float fog;")
        assertEquals("minecraft:core/test:12: error: x", source.translate("0:12(5): error: x\n"))
        assertEquals("minecraft:fog.glsl:3: error C1: x", source.translate("1(3) : error C1: x"))
        assertEquals("ERROR: minecraft:fog.glsl:3: 'x' : undeclared", source.translate("ERROR: 1:3: 'x' : undeclared"))
        assertEquals("other text 9:1", source.translate("other text 9:1"))
        assertEquals("7:1(1): x", source.translate("7:1(1): x"))
    }

    @Test
    fun `an unreadable include is not found`() {
        val files = mapOf(main to PackShaderSource.File("#version 330\n#include <fog.glsl>", true), minecraft("shaders/include/fog.glsl") to PackShaderSource.File(null, true))
        assertTrue("#error not found: minecraft:fog.glsl" in PackShaderSource.resolve(main, emptyMap()) { files[it] }.vulkan.lines())
        val error = assertFailsWith<PackShaderException> { PackShaderSource.resolve(main, emptyMap()) { PackShaderSource.File(null, true) } }
        assertEquals("Couldn't find source for FRAGMENT shader (minecraft:core/test)", error.message)
        assertTrue(error.missing)
    }

    @Test
    fun `vertex ids count from the first vertex of the draw`() {
        val code = PackShaderSource.counted(PackShaderSource.openGl("#version 330\n#extension A : enable\nint corner() { return gl_VertexIndex & 3; }"))
        assertEquals(listOf("#version 330", "#extension A : enable", "uniform int libreblockFirstVertex;", "int corner() { return (gl_VertexID - libreblockFirstVertex) & 3; }"), code.lines())
        val none = "#version 330\nvoid main() {}"
        assertEquals(none, PackShaderSource.counted(none))
    }

    @Test
    fun `the first vertex is declared behind all extensions and outside of branches`() {
        fun before(text: String) = PackShaderSource.counted(text).lines().let { it[it.indexOf("uniform int libreblockFirstVertex;") + 1] }
        val id = "int id() { return gl_VertexID; }"
        assertEquals("in vec3 a;", before("#version 330\n#extension A : enable\n#extension B : require\nin vec3 a;\n$id"))
        assertEquals("in vec3 a;", before("#version 330\n#ifdef Z\n#extension B : require\n#endif\nin vec3 a;\n$id"))
        assertEquals("in vec3 a;", before("#version 330\n#if defined(Z)\n#ifdef Y\n#extension B : require\n#endif\n#else\n#error B\n#endif\nin vec3 a;\n$id"))
        assertEquals("#ifndef GUARD", before("#version 330\n#extension B : require\n#ifndef GUARD\n#define GUARD\nin vec3 a;\n#endif\n$id"))
    }

    @Test
    fun `the client's own files need no extension`() {
        for (family in PackShaderFamilies.ALL) for (variant in family.variants) {
            val source = PackProgramSource.of(family, variant, emptyMap(), PackShaders::builtin)
            assertFalse(source.pack)
            val (vertex, fragment) = source.code
            for (code in listOf(vertex, fragment)) assertFalse("#extension" in code, "$variant")
            assertFalse(Regex("(?m)^layout\\(location = \\d+\\) (?:flat )?out ").containsMatchIn(vertex), "$variant")
            assertFalse(Regex("(?m)^layout\\(location = \\d+\\) (?:flat )?in ").containsMatchIn(fragment), "$variant")
        }
    }
}
