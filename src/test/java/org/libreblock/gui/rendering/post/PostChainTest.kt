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

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.junit.jupiter.api.Test
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.post.CpuPostBackend.Image
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Test vectors of rendering/post-effects: pass execution (rules 10 to 13) and the shipped effect definitions (rules 17 to 22, 28). */
class PostChainTest {
    private val backend = CpuPostBackend()
    private val main = minecraft("main")

    private fun globals(blur: Int = 5) = PostGlobals.pack(Vec3d.EMPTY, 0.75f, 0.0f, Vec2i(854, 480), blur, false)

    private fun shipped(name: String) = PostEffectParser.parse(PostChainTest::class.java.getResourceAsStream("/assets/minecraft/post_effect/$name.json")!!.reader().readText())

    private fun chain(definition: PostEffectDefinition, id: ResourceLocation = minecraft("test")) = PostChain(id, definition, backend)

    private fun blit(input: String, output: String) = """{"vertex_shader": "minecraft:core/screentriangle", "fragment_shader": "minecraft:post/blit", "inputs": [{"sampler_name": "In", "target": "$input"}], "output": "$output", "uniforms": {"BlitConfig": [{"type": "vec4", "value": [1, 1, 1, 1]}]}}"""

    private fun image(width: Int, height: Int = 1, color: (Int, Int) -> FloatArray) = Image(Vec2i(width, height)).apply { for (y in 0 until height) for (x in 0 until width) this[x, y] = color(x, y) }

    private fun grey(value: Float) = floatArrayOf(value, value, value, 1.0f)

    private fun blur(radius: Float, input: Image, blurRadius: Int = 5): Image {
        val definition = PostEffectParser.parse("""{"passes": [{"vertex_shader": "minecraft:core/screentriangle", "fragment_shader": "minecraft:post/box_blur", "inputs": [{"sampler_name": "In", "target": "source", "bilinear": true}], "output": "minecraft:main", "uniforms": {"BlurConfig": [{"type": "vec2", "value": [1, 0]}, {"type": "float", "value": $radius}]}}]}""")
        val output = Image(input.size)
        chain(definition).run(mapOf(main to output, minecraft("source") to input), input.size, globals(blurRadius))
        return output
    }

    @Test
    fun `pass into a non persistent target is culled`() {
        val definition = PostEffectParser.parse("""{"targets": {"swap": {}}, "passes": [${blit("minecraft:main", "swap")}]}""")
        assertContentEquals(booleanArrayOf(false), PostChain.live(definition))
        val image = image(4) { _, _ -> grey(0.5f) }
        chain(definition).run(mapOf(main to image), image.size, globals())
        assertEquals(emptyList(), backend.drawn)
        assertEquals(128, image.bytes(0, 0)[0])
    }

    @Test
    fun `an internal target is not the external target of the same id`() {
        val definition = PostEffectParser.parse("""{"targets": {"minecraft:main": {"persistent": true}}, "passes": [${blit("source", "minecraft:main")}]}""")
        val screen = image(2) { _, _ -> grey(0.0f) }
        chain(definition).run(mapOf(main to screen, minecraft("source") to image(2) { _, _ -> grey(1.0f) }), screen.size, globals())
        assertEquals(0, screen.bytes(0, 0)[0])
        assertEquals(255, backend.created.single().bytes(0, 0)[0])
    }

    @Test
    fun `last pass is culled`() {
        val definition = PostEffectParser.parse("""{"targets": {"swap": {}}, "passes": [${blit("minecraft:main", "swap")}, ${blit("swap", "minecraft:main")}, ${blit("minecraft:main", "swap")}]}""")
        assertContentEquals(booleanArrayOf(true, true, false), PostChain.live(definition))
        chain(definition).run(mapOf(main to image(2) { _, _ -> grey(1.0f) }), Vec2i(2, 1), globals())
        assertEquals(2, backend.drawn.size)
    }

    @Test
    fun `persistent target is recreated on resize`() {
        val definition = PostEffectParser.parse("""{"targets": {"history": {"persistent": true, "clear_color": -16777216}}, "passes": [${blit("minecraft:main", "history")}]}""")
        assertContentEquals(booleanArrayOf(true), PostChain.live(definition))
        val chain = chain(definition)
        chain.prepare(Vec2i(800, 600))
        val first = backend.created.single()
        assertEquals(Vec2i(800, 600), first.size)
        chain.prepare(Vec2i(800, 600))
        assertEquals(1, backend.created.size)
        assertEquals(1, backend.clears)
        chain.prepare(Vec2i(1024, 768))
        assertTrue(first.deleted)
        val second = backend.created.last()
        assertEquals(Vec2i(1024, 768), second.size)
        assertEquals(2, backend.clears)
        assertContentEquals(listOf(0, 0, 0, 255), second.bytes(0, 0))
        chain.destroyPersistent()
        assertTrue(second.deleted)
    }

    @Test
    fun `reading an unwritten target gives its clear colour`() {
        val definition = PostEffectParser.parse("""{"targets": {"swap": {"clear_color": [0.0, 1.0, 0.0, 1.0]}}, "passes": [${blit("swap", "minecraft:main")}]}""")
        val image = image(2) { _, _ -> grey(0.0f) }
        chain(definition).run(mapOf(main to image), image.size, globals())
        assertContentEquals(listOf(0, 255, 0, 255), image.bytes(1, 0))
    }

    @Test
    fun `sampling the own output fails`() {
        val definition = PostEffectParser.parse("""{"passes": [${blit("minecraft:main", "minecraft:main")}]}""")
        assertFailsWith<IllegalStateException> { chain(definition).run(mapOf(main to image(2) { _, _ -> grey(0.0f) }), Vec2i(2, 1), globals()) }
        val depth = PostEffectParser.parse("""{"passes": [{"vertex_shader": "minecraft:core/screentriangle", "fragment_shader": "minecraft:post/blit", "inputs": [{"sampler_name": "In", "target": "minecraft:main", "use_depth_buffer": true}], "output": "minecraft:main", "uniforms": {"BlitConfig": [{"type": "vec4", "value": [1, 1, 1, 1]}]}}]}""")
        chain(depth).run(mapOf(main to image(2) { _, _ -> grey(0.0f) }), Vec2i(2, 1), globals())
    }

    @Test
    fun `main depth buffer is sampled through use_depth_buffer`() {
        val definition = PostEffectParser.parse("""{"passes": [{"vertex_shader": "minecraft:core/screentriangle", "fragment_shader": "minecraft:post/blit", "inputs": [{"sampler_name": "In", "target": "minecraft:main", "use_depth_buffer": true}], "output": "minecraft:main", "uniforms": {"BlitConfig": [{"type": "vec4", "value": [1, 1, 1, 1]}]}}]}""")
        val target = image(2) { _, _ -> grey(0.0f) }
        target.depthData[0] = 1.0f
        target.depthData[1] = 0.5f
        chain(definition).run(mapOf(main to target), target.size, globals())
        assertEquals(255, target.bytes(0, 0)[0])
        assertEquals(128, target.bytes(1, 0)[0])
        assertEquals(0, target.bytes(0, 0)[1])
    }

    @Test
    fun `box blur radius 2`() {
        val output = blur(2.0f, image(16) { x, _ -> grey(if (x == 8) 1.0f else 0.0f) })
        for (x in 0 until 16) assertEquals(if (x in 6..10) 51 else 0, output.bytes(x, 0)[0], "x=$x")
    }

    @Test
    fun `box blur radius 0 with globals radius 0`() {
        val input = image(8) { x, _ -> grey(x / 7.0f) }
        val output = blur(0.0f, input, blurRadius = 0)
        for (x in 0 until 8) assertEquals(input.bytes(x, 0), output.bytes(x, 0))
    }

    @Test
    fun `box blur small radius uses globals radius`() {
        val output = blur(0.4f, image(32) { x, _ -> grey(if (x == 16) 1.0f else 0.0f) }, blurRadius = 5)
        for (x in 0 until 32) assertEquals(if (x in 11..21) 23 else 0, output.bytes(x, 0)[0], "x=$x")
    }

    @Test
    fun `box blur radius 15`() {
        val output = blur(15.0f, image(40) { x, _ -> grey(if (x == 20) 1.0f else 0.0f) })
        for (x in 0 until 40) assertEquals(if (x in 5..35) 8 else 0, output.bytes(x, 0)[0], "x=$x")
    }

    @Test
    fun `menu blur definition`() {
        val definition = shipped("blur")
        assertEquals(6, definition.passes.size)
        assertEquals(setOf(main), definition.externals)
        assertTrue(definition.passes.all { pass -> pass.inputs.all { it.bilinear } })
        val off = image(16, 16) { x, y -> grey(if (x == 8 && y == 8) 1.0f else 0.0f) }
        chain(definition, PostEffects.BLUR).run(mapOf(main to off), off.size, globals(0))
        assertEquals(255, off.bytes(8, 8)[0])
        assertEquals(0, off.bytes(9, 8)[0])
        val on = image(64, 4) { x, _ -> grey(if (x >= 32) 1.0f else 0.0f) }
        chain(definition, PostEffects.BLUR).run(mapOf(main to on), on.size, globals(5))
        assertEquals(12, backend.drawn.size)
        assertTrue(on.bytes(32, 1)[0] in 120..140)
        assertTrue(on.bytes(22, 1)[0] in 1..60)
        assertEquals(0, on.bytes(10, 1)[0])
        assertEquals(255, on.bytes(60, 1)[0])
    }

    @Test
    fun `invert pass one`() {
        val image = image(3) { x, _ -> grey(floatArrayOf(0.0f, 1.0f, 128 / 255.0f)[x]) }
        chain(shipped("invert")).run(mapOf(main to image), image.size, globals())
        assertEquals(listOf(204, 51, 127), List(3) { image.bytes(it, 0)[0] })
        assertEquals(255, image.bytes(2, 0)[3])
    }

    @Test
    fun `creeper white`() {
        val image = image(8, 8) { _, _ -> grey(1.0f) }
        chain(shipped("creeper")).run(mapOf(main to image), image.size, globals())
        assertContentEquals(listOf(0, 255, 0, 255), image.bytes(3, 3))
    }

    @Test
    fun `creeper grey`() {
        val image = image(8, 8) { _, _ -> grey(128 / 255.0f) }
        chain(shipped("creeper")).run(mapOf(main to image), image.size, globals())
        assertContentEquals(listOf(0, 170, 0, 255), backend.created.single().bytes(5, 5))
        assertContentEquals(listOf(0, 192, 0, 255), image.bytes(5, 5))
    }

    @Test
    fun `spider definition`() {
        val definition = shipped("spider")
        assertEquals(10, definition.passes.size)
        assertContentEquals(BooleanArray(10) { true }, PostChain.live(definition))
        val image = image(32, 32) { x, y -> grey((x + y) / 62.0f) }
        chain(definition).run(mapOf(main to image), image.size, globals())
        assertEquals(10, backend.drawn.size)
        assertTrue(image.bytes(16, 16).let { it[1] <= it[0] })
    }

    @Test
    fun `eye pass coordinates`() {
        val scale = floatArrayOf(1.25f, 2.0f)
        val offset = floatArrayOf(-0.125f, -0.1f)
        val scissor = floatArrayOf(0.0f, 0.0f, 1.0f, 1.0f)
        val vignette = floatArrayOf(0.1f, 0.1f, 0.9f, 0.9f)
        val input = floatArrayOf(1.0f, 1.0f, 1.0f, 1.0f)
        val blur = floatArrayOf(0.0f, 0.0f, 0.0f, 1.0f)

        val center = CpuPostBackend.scaled(0.5f, 0.4f, scale, offset, 0.0f)
        assertEquals(0.5f, center[0], 0.0001f)
        assertEquals(0.7f, center[1], 0.0001f)
        assertEquals(1.0f, CpuPostBackend.spiderclip(center, input, blur, scissor, vignette)[0])

        val outside = CpuPostBackend.scaled(0.04f, 0.4f, scale, offset, 0.0f)
        assertEquals(-0.075f, outside[0], 0.0001f)
        assertEquals(0.0f, CpuPostBackend.spiderclip(outside, input, blur, scissor, vignette)[0], 0.0001f)

        val edge = CpuPostBackend.scaled(0.12f, 0.4f, scale, offset, 0.0f)
        assertEquals(0.025f, edge[0], 0.0001f)
        assertEquals(0.25f, CpuPostBackend.spiderclip(edge, input, blur, scissor, vignette)[0], 0.0001f)

        val rotated = CpuPostBackend.scaled(0.0f, 0.0f, floatArrayOf(2.35f, 4.2f), floatArrayOf(-1.1f, -1.5f), -45.0f)
        assertEquals(-1.1f, rotated[0], 0.0001f)
        assertEquals(-1.5f, rotated[1], 0.0001f)
        assertEquals(0.0f, CpuPostBackend.spiderclip(rotated, input, blur, floatArrayOf(0.21f, 0.0f, 0.79f, 1.0f), floatArrayOf(0.31f, 0.1f, 0.69f, 0.9f))[0])
    }

    @Test
    fun `entity outline`() {
        val definition = shipped("entity_outline")
        assertEquals(setOf(PostEffectDefinition.ENTITY_OUTLINE), definition.externals)
        val outline = Image(Vec2i(16, 4), false).apply { for (y in 0 until 4) for (x in 0 until 16) this[x, y] = if (x >= 8) grey(1.0f) else FloatArray(4) }
        chain(definition, PostEffects.ENTITY_OUTLINE).run(mapOf(main to Image(Vec2i(16, 4)), PostEffectDefinition.ENTITY_OUTLINE to outline), outline.size, globals())
        val expected = mapOf(5 to 10, 6 to 51, 7 to 102, 8 to 153, 9 to 204, 10 to 245)
        for (x in 0 until 16) {
            val color = outline.bytes(x, 2)
            val grey = expected[x]
            if (grey == null) {
                assertEquals(0, color[3], "x=$x")
                continue
            }
            assertContentEquals(listOf(grey, grey, grey, 255), color, "x=$x")
        }

        val red = image(16, 4) { _, _ -> floatArrayOf(1.0f, 0.0f, 0.0f, 1.0f) }
        backend.draw(backend.compile(PostEffects.COMPOSITE), red, listOf(PostSampler("In", outline, false, false)), mapOf("BlitConfig" to UniformValue.pack(listOf(UniformValue(UniformType.VEC4, doubleArrayOf(1.0, 1.0, 1.0, 1.0))))), PostBlend.OUTLINE)
        for (x in 0 until 16) {
            val grey = expected[x]
            assertContentEquals(if (grey == null) listOf(255, 0, 0, 255) else listOf(grey, grey, grey, 255), red.bytes(x, 1), "x=$x")
        }
    }

    @Test
    fun `transient targets are cleared per run`() {
        val definition = PostEffectParser.parse("""{"targets": {"swap": {}}, "passes": [${blit("minecraft:main", "swap")}, ${blit("swap", "minecraft:main")}]}""")
        val chain = chain(definition)
        val image = image(2) { _, _ -> grey(1.0f) }
        chain.run(mapOf(main to image), image.size, globals())
        chain.run(mapOf(main to image), image.size, globals())
        assertEquals(2, backend.clears)
        assertEquals(1, backend.created.size)
        chain.close()
        assertTrue(backend.created.single().deleted)
        assertFalse(image.deleted)
    }
}
