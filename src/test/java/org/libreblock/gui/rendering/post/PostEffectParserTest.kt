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

import com.fasterxml.jackson.databind.ObjectMapper
import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.junit.jupiter.api.Test
import org.libreblock.data.registries.identified.Namespaces.minecraft
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

/** Test vectors of rendering/post-effects, definition format and target resolution (rules 1 to 9). */
class PostEffectParserTest {

    private fun clear(json: String) = PostEffectParser.clearColor(ObjectMapper().readTree(json))

    private fun pass(extra: String = "", inputs: String = """[{"sampler_name": "In", "target": "minecraft:main"}]""") =
        """{"vertex_shader": "minecraft:core/screentriangle", "fragment_shader": "minecraft:post/blit", "inputs": $inputs, "output": "swap"$extra}"""

    private fun invalid(json: String) = assertFailsWith<PostEffectException> { PostEffectParser.parse(json) }

    @Test
    fun `integer clear colour`() {
        val target = PostTarget(clearColor = clear("-16777216"))
        assertEquals(0xFF000000.toInt(), target.clearColor)
        assertContentEquals(floatArrayOf(0.0f, 0.0f, 0.0f, 1.0f), target.clear)
    }

    @Test
    fun `float clear colour`() {
        val target = PostTarget(clearColor = clear("[0.5, 0.5, 0.5, 1.0]"))
        assertEquals(0xFF7F7F7F.toInt(), target.clearColor)
        assertEquals(0.49804f, target.clear[0], 0.00001f)
        assertEquals(1.0f, target.clear[3])
    }

    @Test
    fun `float clear colour is not clamped`() {
        val color = clear("[1.5, -0.1, 0.0, 1.0]")
        assertEquals(0xFF, color ushr 24)
        assertEquals(126, color shr 16 and 0xFF)
        assertEquals(230, color shr 8 and 0xFF)
        assertEquals(0, color and 0xFF)
    }

    @Test
    fun `target sizes default to main`() {
        val main = Vec2i(1920, 1080)
        assertEquals(Vec2i(1920, 1080), PostTarget().size(main))
        assertEquals(Vec2i(64, 1080), PostTarget(width = 64).size(main))
    }

    @Test
    fun `full definition`() {
        val definition = PostEffectParser.parse("""{"unknown": 1, "targets": {"swap": {"width": 64, "persistent": true, "clear_color": [1.0, 0.0, 0.0, 1.0]}}, "passes": [${pass(""", "uniforms": {"BlitConfig": [{"name": "ColorModulate", "type": "vec4", "value": [1, 0.8, 0.8, 1]}], "Empty": []}""", """[{"sampler_name": "In", "target": "minecraft:main", "use_depth_buffer": true, "bilinear": true}, {"sampler_name": "Dither", "location": "dither", "width": 4, "height": 4}]""")}]}""")
        val swap = definition.targets[minecraft("swap")]!!
        assertEquals(64, swap.width)
        assertEquals(null, swap.height)
        assertEquals(true, swap.persistent)
        assertEquals(0xFFFF0000.toInt(), swap.clearColor)
        val pass = definition.passes.single()
        assertEquals(minecraft("swap"), pass.output)
        assertEquals(PostInput.Target("In", minecraft("main"), depth = true, bilinear = true), pass.inputs[0])
        val texture = assertIs<PostInput.Texture>(pass.inputs[1])
        assertEquals(minecraft("textures/effect/dither.png"), texture.texture)
        assertEquals(UniformType.VEC4, pass.uniforms["BlitConfig"]!!.single().type)
        assertEquals(emptyList(), pass.uniforms["Empty"])
        assertEquals(setOf(minecraft("main")), definition.externals)
    }

    @Test
    fun `empty definition`() {
        val definition = PostEffectParser.parse("{}")
        assertEquals(emptyMap(), definition.targets)
        assertEquals(emptyList(), definition.passes)
    }

    @Test
    fun `invalid definitions`() {
        invalid("""{"targets": {"swap": {"width": 0}}}""")
        invalid("""{"targets": {"swap": {"height": -4}}}""")
        invalid("""{"targets": {"swap": {"clear_color": [1.0, 1.0, 1.0]}}}""")
        invalid("""{"passes": [${pass(""", "uniforms": {"A": [{"type": "vec3", "value": [1, 2]}]}""")}]}""")
        invalid("""{"passes": [${pass(""", "uniforms": {"A": [{"type": "mat3", "value": 1}]}""")}]}""")
        invalid("""{"passes": [${pass(inputs = """[{"sampler_name": "In", "target": "minecraft:main"}, {"sampler_name": "In", "target": "swap"}]""")}]}""")
        invalid("""{"passes": [${pass(inputs = """[{"sampler_name": "In", "target": "minecraft:main", "location": "dither", "width": 1, "height": 1}]""")}]}""")
        invalid("""{"passes": [${pass(inputs = """[{"sampler_name": "In"}]""")}]}""")
        invalid("""{"passes": [${pass(inputs = """[{"sampler_name": "In", "location": "dither", "width": 1}]""")}]}""")
        invalid("""{"passes": [{"vertex_shader": "minecraft:core/screentriangle", "output": "swap"}]}""")
        invalid("""{"passes": [], } """)
        invalid("""{} {}""")
        invalid("""{"targets": {} /* comment */}""")
    }

    @Test
    fun `uniform values`() {
        val matrix = PostEffectParser.uniform(ObjectMapper().readTree("""{"type": "matrix4x4", "value": [0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15]}"""))
        val buffer = UniformValue.pack(listOf(matrix))
        assertEquals(64, buffer.limit())
        assertEquals(4.0f, buffer.getFloat(4)) // column 0, row 1
        assertEquals(1.0f, buffer.getFloat(16)) // column 1, row 0
        val ivec3 = PostEffectParser.uniform(ObjectMapper().readTree("""{"name": "ignored", "type": "ivec3", "value": [1, -2, 3]}"""))
        assertEquals(-2, UniformValue.pack(listOf(ivec3)).getInt(4))
    }
}
