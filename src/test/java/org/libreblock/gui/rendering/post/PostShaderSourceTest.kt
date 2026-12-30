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

import org.junit.jupiter.api.Test
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.shader.pack.PackProgramSource
import org.libreblock.gui.rendering.shader.pack.PackShaderException
import org.libreblock.gui.rendering.shader.pack.PackShaderSource
import org.libreblock.gui.rendering.shader.pack.PackShaders
import org.libreblock.gui.rendering.shader.pack.check.PackShaderCheck
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class PostShaderSourceTest {
    private val files = mapOf(
        minecraft("shaders/post/test.fsh") to "#version 330 core\n#moj_import <minecraft:globals.glsl>\n#moj_import \"common.glsl\"\n#moj_import <globals.glsl>\nvoid main() {}",
        minecraft("shaders/include/globals.glsl") to "uniform Globals {};",
        minecraft("shaders/post/common.glsl") to "float common() { return 1.0; }",
    )

    private fun resolve(file: ResourceLocation) = PostShaderSource.resolve(file, HashSet()) { files[it] }

    @Test
    fun imports() {
        val source = resolve(minecraft("shaders/post/test.fsh"))
        assertEquals(1, Regex("uniform Globals").findAll(source).count())
        assertTrue("float common()" in source)
        assertTrue(source.startsWith("#version 330 core\n"))
    }

    @Test
    fun `an include names the whole file`() {
        val include = files + (minecraft("shaders/post/include.fsh") to "#include <minecraft:globals.glsl>\n#include \"globals.glsl\"\nvoid main() {}")
        assertEquals("uniform Globals {};\nvoid main() {}\n", PostShaderSource.resolve(minecraft("shaders/post/include.fsh"), HashSet()) { include[it] })
    }

    @Test
    fun `missing shader`() {
        assertFailsWith<PostShaderException> { resolve(minecraft("shaders/post/missing.fsh")) }
    }

    @Test
    fun `shipped shaders exist`() {
        for (name in listOf("core/screentriangle.vsh", "post/rotscale.vsh", "post/box_blur.fsh", "post/entity_outline_box_blur.fsh", "post/entity_sobel.fsh", "post/blit.fsh", "post/color_convolve.fsh", "post/bits.fsh", "post/invert.fsh", "post/spiderclip.fsh", "core/integrate_depth.fsh")) {
            val source = PostShaderSource.resolve(minecraft("shaders/$name"), HashSet()) { PostShaderSourceTest::class.java.getResourceAsStream("/assets/${it.namespace}/${it.path}")?.reader()?.readText() }
            assertTrue("#version 330 core" in source, name)
            assertTrue("#moj_import" !in source, name)
        }
    }

    private fun pass(uniforms: Map<String, List<UniformValue>> = emptyMap(), fragment: String = "post/test") = PostPass(minecraft("core/screentriangle"), minecraft(fragment), listOf(PostInput.Target("In", PostEffectDefinition.MAIN)), PostEffectDefinition.MAIN, uniforms)

    private fun load(pass: PostPass, fragment: String?): PackProgramSource = PostShaderSource.load(pass, emptyMap()) {
        if (fragment != null && it.path == "shaders/post/test.fsh") PackShaderSource.File(fragment, true) else PackShaders.builtin(it)
    }

    private fun fragment(declarations: String) = "#version 330 core\n#extension GL_ARB_separate_shader_objects : require\nlayout(location = 0) in vec2 texCoord;\nuniform sampler2D InSampler;\n$declarations\nlayout(location = 0) out vec4 fragColor;\nvoid main() { fragColor = texture(InSampler, texCoord); }"

    @Test
    fun `the files of a pack are checked against the interface of the pass`() {
        val block = "layout(std140) uniform TintConfig { vec4 Tint; };"
        val tint = mapOf("TintConfig" to listOf(UniformValue(UniformType.VEC4, DoubleArray(4))))
        load(pass(tint), fragment("$block\nlayout(std140) uniform SamplerInfo { vec2 OutSize; vec2 InSize; };")).code
        for ((declaration, name) in listOf(block to "TintConfig", "uniform sampler2D OtherSampler;" to "OtherSampler", "layout(std140) uniform Projection { mat4 ProjMat; };" to "Projection")) {
            val error = assertFailsWith<PackShaderException> { load(pass(), fragment(declaration)).code }
            assertTrue("Unable to find shader defined uniform ($name)" in error.message!!, error.message)
        }
    }

    @Test
    fun `the vertex id of the shared full screen file is translated`() {
        val source = load(pass(), fragment(""))
        val vertex = source.code.first
        assertTrue("gl_VertexID" in vertex && "gl_VertexIndex" !in vertex, vertex)
    }

    @Test
    fun `files with the older imports are matched by name and checked too`() {
        fun older(body: String, declarations: String = "") = "#version 330 core\n#moj_import <minecraft:globals.glsl>\nin vec2 texCoord;\nuniform sampler2D InSampler;\n${declarations}out vec4 fragColor;\nvoid main() { $body }"
        val source = load(pass(), older("fragColor = texture(InSampler, texCoord) * GameTime;"))
        val (vertex, fragment) = source.code
        assertTrue("uniform Globals" in fragment, fragment)
        val value = Regex("(?m)^out vec2 (\\w+);").find(vertex)!!.groupValues[1]
        assertTrue("in vec2 $value;" in fragment, fragment)

        val name = assertFailsWith<PackShaderException> { load(pass(), older("fragColor = vec4(other, 0.0, 1.0);", "in vec2 other;\n")).code }.message!!
        assertTrue("missing output other" in name, name)
        val block = assertFailsWith<PackShaderException> { load(pass(), older("fragColor = Tint;", "layout(std140) uniform TintConfig { vec4 Tint; };\n")).code }.message!!
        assertTrue("Unable to find shader defined uniform (TintConfig)" in block, block)
    }

    @Test
    fun `the client's own files fit their passes`() {
        fun size(name: String) = mapOf(name to listOf(UniformValue(UniformType.VEC4, DoubleArray(4))))
        for ((name, block) in listOf("box_blur" to "BlurConfig", "entity_outline_box_blur" to "BlurConfig", "entity_sobel" to null, "blit" to "BlitConfig", "color_convolve" to "ColorConfig", "bits" to "BitsConfig", "invert" to "InvertConfig")) {
            PackShaderCheck.check(PostShaderSource.load(pass(block?.let { size(it) } ?: emptyMap(), "post/$name"), emptyMap(), PackShaders::builtin))
        }
        val spider = PostPass(minecraft("post/rotscale"), minecraft("post/spiderclip"), listOf("In", "Blur").map { PostInput.Target(it, PostEffectDefinition.MAIN) }, PostEffectDefinition.MAIN, size("SpiderConfig") + size("RotScaleConfig"))
        PackShaderCheck.check(PostShaderSource.load(spider, emptyMap(), PackShaders::builtin))
    }
}
