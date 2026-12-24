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
import org.libreblock.gui.rendering.font.types.dummy.DummyFontType
import org.libreblock.gui.rendering.font.types.empty.EmptyFontType
import org.libreblock.gui.rendering.font.types.font.Font
import org.libreblock.gui.rendering.font.types.font.FontProvider
import org.libreblock.gui.rendering.framebuffer.FramebufferManager
import org.libreblock.gui.rendering.gui.atlas.textures.CodeTexturePart
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.renderer.renderer.RendererManager
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.system.dummy.shader.DummyNativeShader
import org.libreblock.gui.rendering.system.dummy.texture.DummyTexture
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.test.ITUtil.allocate
import org.libreblock.util.KUtil.startInit
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertNull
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

    fun `only signs with obfuscated text rebuild their mesh every frame`() {
        val plain = listOf(TextComponent("a"), TextComponent("b"))
        val obfuscated = listOf(TextComponent("a"), BaseComponent(TextComponent("b"), TextComponent("c").obfuscate()))
        assertFalse(SignTextRenderer.obfuscated(plain, plain))
        assertTrue(SignTextRenderer.obfuscated(plain, obfuscated))
        assertTrue(SignTextRenderer.obfuscated(obfuscated, plain))

        val key = listOf(plain, 1)
        assertEquals(SignTextRenderer.meshKey(key, false), SignTextRenderer.meshKey(listOf(plain, 1), false))
        assertNotEquals(SignTextRenderer.meshKey(key, true), SignTextRenderer.meshKey(key, true))
    }

    fun `only the lines with obfuscated text are rebuilt every frame`() {
        val dynamic = booleanArrayOf(false, true, false, false)
        val frame = SignTextRenderer.lineKeys(listOf("sign", 1), dynamic)
        val next = SignTextRenderer.lineKeys(listOf("sign", 1), dynamic)
        assertEquals(frame.size, 4)
        for (index in listOf(0, 2, 3)) assertEquals(next[index], frame[index])
        assertNotEquals(next[1], frame[1])
        assertNotEquals(frame[0], frame[2])
        assertNotEquals(SignTextRenderer.lineKeys(listOf("sign", 2), dynamic)[0], frame[0])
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
