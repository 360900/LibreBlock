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

package org.libreblock.gui.rendering.chunk.entities.renderer.sign

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import it.unimi.dsi.fastutil.ints.IntSet
import org.libreblock.data.entities.block.BlockEntityRenderGate
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.entities.block.sign.SignBlockEntity
import org.libreblock.data.entities.block.sign.SignSides
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.EmptyComponent
import org.libreblock.data.text.KeybindContents
import org.libreblock.data.text.ObjectComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.camera.fog.FogCalculator
import org.libreblock.gui.rendering.camera.fog.FogInput
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.component.ChatComponentRenderer
import org.libreblock.gui.rendering.font.renderer.element.TextOffset
import org.libreblock.gui.rendering.font.renderer.code.MissingGlyph
import org.libreblock.gui.rendering.font.renderer.code.ObjectCodePointRenderer
import org.libreblock.gui.rendering.font.renderer.element.TextRenderInfo
import org.libreblock.gui.rendering.font.types.FontType
import org.libreblock.gui.rendering.font.types.dummy.DummyFontType
import org.libreblock.gui.rendering.font.types.empty.EmptyFontType
import org.libreblock.gui.rendering.font.types.font.Font
import org.libreblock.gui.rendering.font.types.font.FontProvider
import org.libreblock.gui.rendering.framebuffer.FramebufferManager
import org.libreblock.gui.rendering.gui.atlas.textures.CodeTexturePart
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.renderer.renderer.RendererManager
import org.libreblock.gui.rendering.shader.pack.*
import org.libreblock.gui.rendering.shader.pack.PackBackendFake.Companion.packFrame
import org.libreblock.gui.rendering.shader.pack.text.PackText
import org.libreblock.gui.rendering.shader.pack.text.PackTextVertices
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.system.dummy.shader.DummyNativeShader
import org.libreblock.gui.rendering.system.dummy.texture.DummyDynamicTexture
import org.libreblock.gui.rendering.system.dummy.texture.DummyTexture
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureState
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.tick.SessionTicker
import org.libreblock.test.ITUtil.allocate
import org.libreblock.util.KUtil.startInit
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.math.abs

@Test(groups = ["block_entity_rendering"])
class SignTextRendererTest {

    /** rendering/shaders-core 33, rendering/sky 39–39a: visible signs can be part way through the render-distance ramp. */
    fun `sign glyphs at thirty blocks in a two chunk view get normal world text fog`() {
        assertTrue(BlockEntityRenderGate.passes("sign", BlockPosition(0, 64, 30), Vec3d(0.5, 64.5, 0.5), 2))
        val fog = FogCalculator.calculate(FogInput(renderChunks = 2))
        assertEquals((30.0f - fog.renderStart) / (fog.renderEnd - fog.renderStart), 0.5f)

        val context = EntityRendererTestUtil.createContext()
        try {
            val system = BlockEntityRenderSystem.of(context)
            system.load()
            val shader = system.text.native as DummyNativeShader
            assertFalse(system.text.terrainFog)
            assertEquals(shader.uints["uFogged"], 1)
            assertFalse("uFogClouds" in shader.uints || "uFogCloudDepth" in shader.uints)
        } finally {
            BlockEntityRenderSystem.unload(context)
        }
    }

    private fun measure(width: Float, height: Float): Float {
        val info = TextRenderInfo(Vec2f(width, height))
        ChatComponentRenderer.render(TextOffset(), FontManager(DummyFontType), SignTextRenderer.PROPERTIES, info, null, null, TextComponent("bb"))
        return info.size.x
    }

    fun `a line fits the sign line height`() {
        assertTrue(measure(90.0f, Float.MAX_VALUE) > 0.0f)
        assertEquals(measure(90.0f, 10.0f), measure(90.0f, Float.MAX_VALUE))
    }

    fun `a line fits the hanging sign line height`() {
        assertEquals(measure(60.0f, 9.0f), measure(60.0f, Float.MAX_VALUE))
    }

    /** A line wider than the sign is split at its last space and only the first piece is drawn. */
    fun `a sign line wider than the sign draws only its first word-wrapped piece`() {
        val fonts = FontManager(Font(listOf(FontProvider(EmptyFontType.of('a'.code to 5.0f, ' '.code to 4.0f))), MissingGlyph.create(null)))
        assertEquals(SignTextRenderer.firstPiece(TextComponent("aaaaaaaa aaaaaaaa aaaa"), 90, fonts)?.message, "aaaaaaaa aaaaaaaa")
        assertEquals(SignTextRenderer.firstPiece(TextComponent("aaaa aaaa aaaa"), 60, fonts)?.message, "aaaa aaaa")
        assertEquals(SignTextRenderer.firstPiece(TextComponent("aaaaaaaaaaaaaaaaaaaa"), 90, fonts)?.message, "aaaaaaaaaaaaaaaaaa")
        assertEquals(SignTextRenderer.firstPiece(TextComponent("aa"), 90, fonts)?.message, "aa")
        assertNull(SignTextRenderer.firstPiece(TextComponent(""), 90, fonts))
    }

    /** The distance of every drawn quad's left edge from the middle of the sign, in text units. */
    private fun drawn(line: ChatComponent, font: FontManager, alignment: HorizontalAlignments = HorizontalAlignments.CENTER): List<Float> {
        val (buffer, origin) = buffers(line, font, alignment).let { Pair(it.first.single(), it.second) }
        val data = buffer.data.toList().chunked(4 * buffer.struct.floats)
        val axis = if (data.first()[0] == data.first()[buffer.struct.floats]) 2 else 0
        return data.map { abs(it[axis] - (0.5f - if (axis == 0) origin.x else origin.z)) / 0.010416667f }
    }

    private fun buffers(line: ChatComponent, font: FontManager, alignment: HorizontalAlignments = HorizontalAlignments.CENTER): Pair<List<DummyVertexBuffer>, BlockPosition> {
        val context = EntityRendererTestUtil.createContext()
        context.textures::whiteTexture.forceSet(CodeTexturePart(DummyTexture(), size = Vec2i(16, 16)))
        context::thread.forceSet(Thread.currentThread())
        context::framebuffer.forceSet(FramebufferManager::class.java.allocate())
        context::renderer.forceSet(RendererManager(context))
        context.font = font
        val session = context.requireSession()
        val sign = SignBlockEntity(session, BlockPosition.EMPTY, session.registries.block[minecraft("oak_wall_sign")]!!.states.default)
        sign.front.text[0] = line
        sign.front.filtered[0] = line
        session.player.startInit()
        val profile = context.environment.profiles.block.rendering.entities.sign
        val previous = profile.fontAlignment
        profile.fontAlignment = alignment
        val buffers = mutableListOf<DummyVertexBuffer>()
        (context.system as DummyRenderSystem).onDraw = { buffers += it as DummyVertexBuffer }
        try {
            BlockEntityRenderSystem.of(context).load()
            SignTextRenderer(sign, context).draw()
        } finally {
            profile.fontAlignment = previous
            BlockEntityRenderSystem.unload(context)
        }
        return Pair(buffers, context.camera.offset.offset)
    }

    /** A sprite that still loads has a width but no quads yet. */
    fun `a sign line without any quad draws no mesh`() {
        val font = GuiRenderTestUtil.font().apply { objects = { ObjectCodePointRenderer(emptyList(), true) } }
        val sprite = ObjectComponent.AtlasSprite(ObjectComponent.BLOCKS, minecraft("block/stone"))
        assertEquals(buffers(ObjectComponent(sprite, sprite.fallback), font).first.size, 0)
    }

    /** Bold text after a reset code is measured without bold for wrapping, and an accepted line is drawn whole. */
    fun `an accepted line is drawn whole when it draws wider than it was measured`() {
        val line = ChatComponent.of("""{"text":"\u00A7r${"a".repeat(18)}","bold":true}""")
        assertEquals(drawn(line, GuiRenderTestUtil.font()).size, 18)
    }

    /** The line width is rounded up before it is halved. */
    fun `a sign line is centred by its width rounded up`() {
        assertEquals(drawn(TextComponent("i"), GuiRenderTestUtil.font(1.5f)).single(), 1.0f, 0.01f)
    }

    fun `a sign line follows the alignment of the profile`() {
        assertEquals(drawn(TextComponent("i"), GuiRenderTestUtil.font(1.5f), HorizontalAlignments.LEFT).single(), 45.0f, 0.01f)
        assertEquals(drawn(TextComponent("i"), GuiRenderTestUtil.font(1.5f), HorizontalAlignments.RIGHT).single(), 43.0f, 0.01f)
    }

    private class TextScene(font: FontManager = GuiRenderTestUtil.font()) : AutoCloseable {
        val context = EntityRendererTestUtil.createContext().apply {
            textures::whiteTexture.forceSet(CodeTexturePart(DummyTexture(), size = Vec2i(16, 16)))
            this::framebuffer.forceSet(FramebufferManager::class.java.allocate())
            this::renderer.forceSet(RendererManager(this))
            this.font = font
        }
        val render = context.system as DummyRenderSystem
        private val session = context.requireSession().apply { player.startInit() }
        val sign = SignBlockEntity(session, BlockPosition.EMPTY, session.registries.block[minecraft("oak_sign")]!!.states.default)
        val renderer = SignTextRenderer(sign, context)
        val uploads = ArrayList<DummyVertexBuffer>()

        init {
            render.onUpload = { uploads += it }
        }

        fun line(index: Int, text: ChatComponent) {
            sign.front.text[index] = text
            sign.front.filtered[index] = text
            sign.front.changed()
        }

        override fun close() {
            render.onUpload = null
            render.onDraw = null
            renderer.unload()
            BlockEntityRenderSystem.unload(context)
        }
    }

    private fun DummyVertexBuffer.quads() = data.asList().chunked(4 * struct.floats)

    private fun obfuscatingFont(): FontManager {
        val glyphs = GuiRenderTestUtil.font().default
        return FontManager(object : FontType by glyphs {
            override val codePoints = IntSet.of('a'.code, 'b'.code, 'c'.code)
        })
    }

    fun `only the obfuscated line of a glowing side is uploaded again`() = TextScene(obfuscatingFont()).use { scene ->
        scene.sign.front.glowing = true
        repeat(4) { scene.line(it, TextComponent("a")) }
        scene.line(1, BaseComponent(TextComponent("b").obfuscate()))
        val draws = ArrayList<DummyVertexBuffer>()
        scene.render.onDraw = { draws += it as DummyVertexBuffer }
        scene.renderer.draw()
        assertEquals(scene.uploads.map { it.quads().size }, listOf(24, 3, 8, 1))
        val (outline, fill, animatedOutline, animatedFill) = scene.uploads
        assertEquals(draws, listOf(outline, animatedOutline, outline, fill, animatedFill, fill), "the changing line stays between the still lines")

        scene.uploads.clear()
        draws.clear()
        scene.renderer.draw()
        assertEquals(scene.uploads.map { it.quads().size }, listOf(8, 1))
        assertEquals(draws, listOf(outline, scene.uploads[0], outline, fill, scene.uploads[1], fill))

        scene.line(1, TextComponent("c").obfuscate())
        scene.uploads.clear()
        scene.renderer.draw()
        assertEquals(scene.uploads.map { it.quads().size }, listOf(8, 1), "changing the obfuscated text preserves the still mesh")
    }

    fun `a pending object refreshes only its line and joins the side mesh once ready`() {
        val texture = DummyDynamicTexture("sign glyph")
        val sprite = ObjectComponent.AtlasSprite(ObjectComponent.BLOCKS, minecraft("block/stone"))
        val glyph = ObjectCodePointRenderer(listOf(ObjectCodePointRenderer.Layer(texture, Vec2f.EMPTY, Vec2f.ONE)))
        val font = GuiRenderTestUtil.font().apply { objects = { glyph } }
        TextScene(font).use { scene ->
            repeat(4) { scene.line(it, TextComponent("a")) }
            scene.line(2, BaseComponent(TextComponent("b"), ObjectComponent(sprite, sprite.fallback)))
            scene.renderer.draw()
            assertEquals(scene.uploads.map { it.quads().size }, listOf(3, 1))
            scene.uploads.clear()
            scene.renderer.draw()
            assertEquals(scene.uploads.map { it.quads().size }, listOf(1))

            scene.uploads.clear()
            texture.state = DynamicTextureState.LOADED
            scene.renderer.draw()
            scene.renderer.draw()
            assertEquals(scene.uploads.map { it.quads().size }, listOf(5), "the ready glyph is included in the new shared mesh")
        }
    }

    fun `the eight ordered outline offsets are drawn before the polygon offset fill`() = TextScene().use { scene ->
        scene.sign.front.glowing = true
        scene.line(0, TextComponent("a", color = ChatColors.RED).underline().strikethrough())
        val draws = ArrayList<DummyVertexBuffer>()
        val offsets = ArrayList<Boolean>()
        scene.render.onDraw = {
            val settings = scene.render.settings
            assertTrue(settings.blending && settings.depthMask && settings.faceCulling)
            if (settings.polygonOffset) {
                assertEquals(settings.polygonOffsetFactor, 1.0f)
                assertEquals(settings.polygonOffsetUnit, 10.0f)
            }
            offsets += settings.polygonOffset
            draws += it as DummyVertexBuffer
        }
        scene.renderer.draw()
        assertEquals(offsets, listOf(false, true))
        val outline = draws[0].quads()
        val fill = draws[1].quads()
        assertEquals(fill.size, 3, "only the fill has underline and strike rectangles")
        assertEquals(outline.size, 8)
        val vertex = fill.first()
        val stride = draws[1].struct.floats
        val xAxis = if (vertex[0] != vertex[stride]) 0 else 2
        val xUnit = (vertex[stride + xAxis] - vertex[xAxis]) / 5.0f
        val yUnit = (vertex[2 * stride + 1] - vertex[1]) / 8.0f
        val expected = listOf(-1 to -1, -1 to 0, -1 to 1, 0 to -1, 0 to 1, 1 to -1, 1 to 0, 1 to 1)
        for ((quad, offset) in outline.zip(expected)) {
            assertEquals((quad[xAxis] - vertex[xAxis]) / xUnit, offset.first.toFloat(), 0.0001f)
            assertEquals((quad[1] - vertex[1]) / yUnit, offset.second.toFloat(), 0.0001f)
            assertEquals(quad[stride - 1].toRawBits() and 0xFFFFFF, 0xF0EBCC)
        }
        assertEquals(vertex[stride - 1].toRawBits() and 0xFFFFFF, ChatColors.RED.rgb().rgb)
        assertEquals(vertex[stride - 1].toRawBits() ushr 28, 15, "a glowing fill has full sky light")
    }

    /** Plain sign text keeps its cached mesh across frames; a changed light or replaced text builds a new mesh. */
    fun `plain sign lines keep their mesh across frames and change it with the light`() {
        val context = EntityRendererTestUtil.createContext()
        context.textures::whiteTexture.forceSet(CodeTexturePart(DummyTexture(), size = Vec2i(16, 16)))
        context::thread.forceSet(Thread.currentThread())
        context::framebuffer.forceSet(FramebufferManager::class.java.allocate())
        context::renderer.forceSet(RendererManager(context))
        context.font = GuiRenderTestUtil.font()
        val session = context.requireSession()
        val sign = SignBlockEntity(session, BlockPosition.EMPTY, session.registries.block[minecraft("oak_wall_sign")]!!.states.default)
        sign.front.text[0] = TextComponent("Plain")
        sign.front.filtered[0] = sign.front.text[0]
        session.player.startInit()
        val renderer = SignTextRenderer(sign, context)
        val system = context.system as DummyRenderSystem
        var uploads = 0
        system.onUpload = { uploads++ }
        try {
            BlockEntityRenderSystem.of(context).load()
            renderer.draw()
            assertEquals(uploads, 1)
            renderer.draw()
            assertEquals(uploads, 1, "unchanged sign text is not rebuilt")

            renderer.update(org.libreblock.data.world.chunk.light.types.LightLevel(5, 5))
            renderer.draw()
            assertEquals(uploads, 2, "light change builds a new mesh")
            renderer.draw()
            assertEquals(uploads, 2)
        } finally {
            system.onUpload = null
            renderer.unload()
            BlockEntityRenderSystem.unload(context)
        }
    }

    /** Equal sign sides share one cached mesh, and it is released when the last sign using it is unloaded. */
    fun `signs with equal text share one mesh until they are unloaded`() {
        val context = EntityRendererTestUtil.createContext()
        context.textures::whiteTexture.forceSet(CodeTexturePart(DummyTexture(), size = Vec2i(16, 16)))
        context::thread.forceSet(Thread.currentThread())
        context::framebuffer.forceSet(FramebufferManager::class.java.allocate())
        context::renderer.forceSet(RendererManager(context))
        context.font = GuiRenderTestUtil.font()
        val session = context.requireSession()
        val block = session.registries.block[minecraft("oak_wall_sign")]!!.states.default
        val first = SignBlockEntity(session, BlockPosition(1, 0, 0), block)
        val second = SignBlockEntity(session, BlockPosition(2, 0, 0), block)
        for (sign in listOf(first, second)) {
            sign.front.text[0] = TextComponent("Shared")
            sign.front.filtered[0] = sign.front.text[0]
        }
        session.player.startInit()
        val renderer = SignTextRenderer(first, context)
        val other = SignTextRenderer(second, context)
        val system = BlockEntityRenderSystem.of(context)
        val dummy = context.system as DummyRenderSystem
        var uploads = 0
        var draws = 0
        dummy.onUpload = { uploads++ }
        dummy.onDraw = { draws++ }
        try {
            system.load()
            renderer.draw()
            other.draw()
            assertEquals(uploads, 1, "equal sides upload one mesh")
            assertEquals(draws, 2, "each sign still draws its own side")
            assertEquals(system.signText.size, 1)

            renderer.unload()
            assertEquals(system.signText.size, 1, "the other sign still uses the mesh")
            other.draw()
            assertEquals(uploads, 1)
            other.unload()
            assertEquals(system.signText.size, 0, "the mesh is released with its last sign")
        } finally {
            dummy.onUpload = null
            dummy.onDraw = null
            renderer.unload()
            other.unload()
            BlockEntityRenderSystem.unload(context)
        }
    }

    /** A side's lines share one cached mesh, so a four-line sign only issues one draw. */
    fun `a sign draws all lines of a side together`() {
        val context = EntityRendererTestUtil.createContext()
        context.textures::whiteTexture.forceSet(CodeTexturePart(DummyTexture(), size = Vec2i(16, 16)))
        context::thread.forceSet(Thread.currentThread())
        context::framebuffer.forceSet(FramebufferManager::class.java.allocate())
        context::renderer.forceSet(RendererManager(context))
        context.font = GuiRenderTestUtil.font()
        val session = context.requireSession()
        val sign = SignBlockEntity(session, BlockPosition.EMPTY, session.registries.block[minecraft("oak_wall_sign")]!!.states.default)
        for (line in 0 until SignBlockEntity.LINES) {
            sign.front.text[line] = TextComponent("Line ${line + 1}")
            sign.front.filtered[line] = sign.front.text[line]
        }
        session.player.startInit()
        val renderer = SignTextRenderer(sign, context)
        val system = context.system as DummyRenderSystem
        var draws = 0
        system.onDraw = { draws++ }
        try {
            BlockEntityRenderSystem.of(context).load()
            renderer.draw()
            assertEquals(draws, 1, "four lines of one side draw as one mesh")
        } finally {
            system.onDraw = null
            renderer.unload()
            BlockEntityRenderSystem.unload(context)
        }
    }

    fun `with the text shader of a pack a side is one draw of it, or one of the client's own`() {
        val context = EntityRendererTestUtil.createContext()
        context.textures::whiteTexture.forceSet(CodeTexturePart(DummyTexture(), size = Vec2i(16, 16)))
        context::thread.forceSet(Thread.currentThread())
        val session = context.requireSession()
        session::ticker.forceSet(SessionTicker(session))
        val drawn = ArrayList<Pair<String, IntArray>>()
        val backend = object : PackBackendFake() {
            override fun draw(program: PackProgram, texture: PackSampled?, vertices: IntArray, first: Int, quads: Int, scissor: PackScissor?, others: Map<String, PackSampled>) =
                true.also { drawn += (program as Program).name to vertices.copyOfRange(first * 4 * PackTextVertices.INTS, (first + quads) * 4 * PackTextVertices.INTS) }
        }
        var works = true
        val frame = context.packFrame(backend)
        context::renderer.forceSet(RendererManager(context))
        context.font = GuiRenderTestUtil.font()
        val text = PackText(context, backend, frame) { if (works) PackBackendFake.Program(it) else null }
        context.packText = text
        val signs = List(2) { index ->
            SignBlockEntity(session, BlockPosition(3 * index, 0, 0), session.registries.block[minecraft("oak_wall_sign")]!!.states.default).apply {
                for (line in 0 until SignBlockEntity.LINES) front.text[line] = TextComponent("Line ${line + 1}").also { front.filtered[line] = it }
            }
        }
        session.player.startInit()
        val renderers = signs.map { SignTextRenderer(it, context) }
        var draws = 0
        val system = context.system as DummyRenderSystem
        system.onDraw = { draws++ }
        try {
            for (renderer in renderers) renderer.draw()
            assertEquals(draws, 0)
            assertEquals(drawn.map { it.first }.distinct().size, 1)
            assertEquals(drawn.size, 2, "one draw for each sign")
            val (first, second) = drawn.map { it.second }
            assertEquals(first.size, second.size)
            for (vertex in first.indices step PackTextVertices.INTS) assertEquals(Float.fromBits(second[vertex]) - Float.fromBits(first[vertex]), 3.0f, 0.0001f) // one mesh at two places
            works = false
            drawn.clear()
            for (renderer in renderers) renderer.draw()
            assertTrue(drawn.isEmpty())
            assertEquals(draws, 2)
        } finally {
            system.onDraw = null
            for (renderer in renderers) renderer.unload()
            BlockEntityRenderSystem.unload(context)
        }
    }

    fun `erasing the back text releases its fill and outline meshes`() {
        val context = EntityRendererTestUtil.createContext()
        context.textures::whiteTexture.forceSet(CodeTexturePart(DummyTexture(), size = Vec2i(16, 16)))
        context::framebuffer.forceSet(FramebufferManager::class.java.allocate())
        context::renderer.forceSet(RendererManager(context))
        context.font = GuiRenderTestUtil.font()
        val session = context.requireSession()
        val sign = SignBlockEntity(session, BlockPosition.EMPTY, session.registries.block[minecraft("oak_sign")]!!.states.default)
        sign.front.text[0] = TextComponent("Front")
        sign.back.text[0] = TextComponent("Back")
        sign.back.glowing = true
        session.player.startInit()

        val renderer = SignTextRenderer(sign, context)
        val system = BlockEntityRenderSystem.of(context)
        try {
            renderer.draw()
            assertEquals(system.signText.size, 3, "front and back fills plus the glowing black outline")
            sign.back.glowing = false
            renderer.draw()
            assertEquals(system.signText.size, 2, "turning off glow releases the outline")
            sign.back.text[0] = EmptyComponent
            sign.back.changed()
            renderer.draw()
            assertEquals(system.signText.size, 1, "the erased back mesh is released while the front is still in use")
        } finally {
            renderer.unload()
            BlockEntityRenderSystem.unload(context)
        }
    }

    /** Blank sides reuse one empty line list instead of mapping every line of every sign. */
    fun `empty sign lines are reused without running the line mapper`() {
        val session = createSession()
        val sign = SignBlockEntity(session, BlockPosition.EMPTY, session.registries.block[minecraft("oak_wall_sign")]!!.states.default)
        var calls = 0
        val front = sign.front.drawn(false) { calls++; it }
        val back = sign.back.drawn(false) { calls++; it }
        assertEquals(calls, 0, "blank lines do not run the line mapper")
        assertSame(front, back, "both empty sides share the empty line list")
        assertEquals(front.size, SignBlockEntity.LINES)
        assertTrue(front.all { it === EmptyComponent })
    }

    /** The lines of a side are made when it is first drawn; only a new text or the filtering makes them again. */
    fun `a sign keeps the key it was first drawn with until it gets a new text`() {
        val session = createSession()
        val sign = SignBlockEntity(session, BlockPosition.EMPTY, session.registries.block[minecraft("oak_wall_sign")]!!.states.default)
        val fonts = GuiRenderTestUtil.font()
        val data = mapOf("front_text" to mapOf("messages" to listOf(mapOf("keybind" to "key.jump"), "", "", "")))
        fun drawn(filtering: Boolean = false) = sign.front.drawn(filtering) { SignTextRenderer.firstPiece(it, 90, fonts) ?: EmptyComponent }.first().message
        val resolver = KeybindContents.resolver
        var bound = "a"
        try {
            KeybindContents.resolver = { if (it == "key.jump") bound else null }
            sign.load(data)
            assertEquals(drawn(), "a")
            bound = "b"
            assertEquals(drawn(), "a")
            sign.load(data)
            assertEquals(drawn(), "b")
            bound = "c"
            assertEquals(drawn(), "b")
            assertEquals(drawn(filtering = true), "c")
            bound = "d"
            sign.replace(SignSides.FRONT, sign.front.text.copyOf(), null, DyeColors.RED, true)
            assertEquals(drawn(filtering = true), "d")
        } finally {
            KeybindContents.resolver = resolver
        }
    }
}
