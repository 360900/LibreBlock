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
import kotlin.test.assertTrue

class PackShaderSourceTest {
    private val main = minecraft("shaders/core/test.fsh")

    private fun resolve(vararg files: Pair<ResourceLocation, String>, defines: Map<String, String> = emptyMap()) = files.toMap().let { map -> PackShaderSource.resolve(main, defines) { file -> map[file]?.let { PackShaderSource.File(it, true) } } }

    @Test
    fun `an include comes from the include directory of its namespace`() {
        val source = resolve(
            main to "#version 330\n#include <minecraft:fog.glsl>\n#include <pack:deep/glow.glsl>\nvoid main() {}",
            minecraft("shaders/include/fog.glsl") to "float fog;",
            ResourceLocation("pack", "shaders/include/deep/glow.glsl") to "float glow;",
        )
        assertTrue("float fog;" in source.code)
        assertTrue("float glow;" in source.code)
        assertTrue("#include" !in source.code)
        assertEquals(listOf(main, minecraft("shaders/include/fog.glsl"), ResourceLocation("pack", "shaders/include/deep/glow.glsl")), source.files)
    }

    @Test
    fun `the defines follow the version and the lines keep their numbers`() {
        val source = resolve(main to "// comment\n#version 330\nvoid main() {}", defines = mapOf("IS_GRAYSCALE" to "", "COUNT" to "8"))
        val lines = source.code.lines()
        assertEquals("#version 330", lines[1])
        assertTrue(lines.indexOf("#define IS_GRAYSCALE ") in 2 until lines.indexOf("#line 3 0"))
        assertTrue("#define COUNT 8" in lines)
        assertEquals("void main() {}", lines[lines.indexOf("#line 3 0") + 1])
    }

    @Test
    fun `an include is there as often as it is asked for`() {
        val source = resolve(main to "#version 330\n#ifdef A\n#include <fog.glsl>\n#else\n#include <fog.glsl>\n#endif", minecraft("shaders/include/fog.glsl") to "float fog;")
        assertEquals(2, Regex("float fog;").findAll(source.code).count())
    }

    @Test
    fun `lines after a branch that is not compiled keep their numbers`() {
        val lines = resolve(main to "#version 330\n#ifdef A\n#include <fog.glsl>\n#endif\nfloat last;", minecraft("shaders/include/fog.glsl") to "float fog;\nfloat more;").code.lines()
        assertEquals("#line 5 0", lines[lines.indexOf("float last;") - 1])
        assertEquals("#endif", lines[lines.indexOf("float last;") - 2])
    }

    @Test
    fun `files that include each other end`() {
        val source = resolve(main to "#version 330\n#include <a.glsl>", minecraft("shaders/include/a.glsl") to "#include <b.glsl>\nfloat a;", minecraft("shaders/include/b.glsl") to "#include <a.glsl>\nfloat b;")
        assertEquals(1, Regex("float a;").findAll(source.code).count())
    }

    @Test
    fun `includes that multiply are refused`() {
        val files = (0 until 40).map { minecraft("shaders/include/$it.glsl") to "float f$it;\n#include <${it + 1}.glsl>\n#include <${it + 1}.glsl>" } + (minecraft("shaders/include/40.glsl") to "")
        assertTrue("too large" in assertFailsWith<PackShaderException> { resolve(main to "#version 330\n#include <0.glsl>", *files.toTypedArray()) }.message!!)
    }

    @Test
    fun `a missing include names the line that asks for it`() {
        val lines = resolve(main to "#version 330\n\n#include <minecraft:gone.glsl>\nvoid main() {}").code.lines()
        val error = lines.indexOf("#error missing include minecraft:shaders/include/gone.glsl")
        assertEquals(listOf("#line 2 0", "", "void main() {}"), listOf(lines[error - 2], lines[error - 1], lines[error + 1]))
    }

    @Test
    fun `an invalid include is an error of the shader`() {
        assertTrue("#error invalid include Not A:Path" in resolve(main to "#version 330\n#include <Not A:Path>").code.lines())
    }

    @Test
    fun `an include in quotes is a whole identifier too`() {
        val source = resolve(main to "#version 330\n#include \"pack:deep/glow.glsl\"\n#include \"fog.glsl\"", ResourceLocation("pack", "shaders/include/deep/glow.glsl") to "float glow;", minecraft("shaders/include/fog.glsl") to "float fog;")
        assertTrue("float glow;" in source.code && "float fog;" in source.code)
        assertTrue("shaders/include/fog\"" !in source.code)
        assertTrue("#error missing include minecraft:shaders/include/fog" in resolve(main to "#version 330\n#include <fog>", minecraft("shaders/include/fog.glsl") to "").code)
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
    fun `a name is found in the file and line that has it`() {
        val include = minecraft("shaders/include/fog.glsl")
        val source = resolve(main to "#version 330\nfloat fogs;\n#include <fog.glsl>\n\nuniform float Strength;", include to "\nfloat fog;")
        assertEquals("$include:2", source.find("fog"))
        assertEquals("$main:5", source.find("Strength"))
        assertEquals(null, source.find("Stren"))
    }

    @Test
    fun `messages of the drivers get the name of the file`() {
        val include = minecraft("shaders/include/fog.glsl")
        val source = resolve(main to "#version 330\n#include <fog.glsl>", include to "float fog;")
        assertEquals("$main:12: error: x", source.translate("0:12(5): error: x\n"))
        assertEquals("$include:3: error C1: x", source.translate("1(3) : error C1: x"))
        assertEquals("ERROR: $include:3: 'x' : undeclared", source.translate("ERROR: 1:3: 'x' : undeclared"))
        assertEquals("other text 9:1", source.translate("other text 9:1"))
        assertEquals("7:1(1): x", source.translate("7:1(1): x"))
    }
}
