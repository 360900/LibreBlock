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

package org.libreblock.gui.rendering.font

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.entities.entities.display.TextDisplayEntity
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.world.map.MapPin
import org.libreblock.data.world.map.MapPinTypes
import org.libreblock.data.world.map.MapRecord
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.feature.mesh.MeshedFeature
import org.libreblock.gui.rendering.entities.feature.text.BillboardTextFeature
import org.libreblock.gui.rendering.entities.feature.text.BillboardTextMeshBuilder
import org.libreblock.gui.rendering.entities.feature.text.WorldTextMesh
import org.libreblock.gui.rendering.entities.renderer.display.DisplayRenderLogic
import org.libreblock.gui.rendering.entities.renderer.display.TextDisplayRenderer
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.code.MissingGlyph
import org.libreblock.gui.rendering.font.types.font.Font
import org.libreblock.gui.rendering.gui.atlas.textures.CodeTexturePart
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.map.MapDecorationsAtlas
import org.libreblock.gui.rendering.map.MapMeshBuilder
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.system.dummy.texture.DummyTexture
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureRenderData
import org.testng.Assert.assertEquals
import org.testng.annotations.Test
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds

/** The parts of a text in the world are offset along its local z axis. */
@Test(groups = ["font", "rendering"])
class WorldTextDepthTest {
    private val styled = ChatComponent.of("""{"text":"A","bold":true,"underlined":true,"shadow_color":-16711936}""")

    private fun font() = FontManager(Font(emptyList(), MissingGlyph.create(null).apply { texture.renderData = DummyTextureRenderData }))

    /** The z of every quad, in thousandths; each quad has to be flat. */
    private fun depths(data: FloatArray, floats: Int) = data.toList().chunked(4 * floats).map { quad -> quad.chunked(floats).map { (it[2] * 1000.0f).roundToInt() }.distinct().single() }

    fun `name tag`() {
        val builder = BillboardTextMeshBuilder(GuiRenderTestUtil.create().context, 1.0f)
        BillboardTextFeature.render(font(), styled, 0xFF, 0x40000000, builder)
        assertEquals(depths(builder.data.toArray(), builder.struct.floats), listOf(-10, 0, 1, 30, 31, 10, 40))
    }

    fun `text display`() {
        val renderer = EntityRendererTestUtil.create().create(TextDisplayEntity).unsafeCast<TextDisplayRenderer>()
        val context = renderer.renderer.context
        context.textures::whiteTexture.forceSet(CodeTexturePart(DummyTexture(), size = Vec2i(16, 16)))
        context.font = font()
        renderer.text.set(TextComponent("A").bold(), 200, DisplayRenderLogic.SHADOW, 0x40000000, 0xFF)
        renderer.text.update(0.0.seconds)
        val mesh = MeshedFeature::class.java.getDeclaredMethod("getMesh").apply { isAccessible = true }(renderer.text) as WorldTextMesh
        val buffer = mesh.buffer as DummyVertexBuffer
        assertEquals(depths(buffer.data, buffer.struct.floats), listOf(-10, 0, 1, 30, 31))
    }

    fun `map label`() {
        val context = GuiRenderTestUtil.create().context
        context.font = font()
        val atlas = MapDecorationsAtlas(context)
        atlas.sprite(MapPinTypes.BANNER_RED).renderData = DummyTextureRenderData
        val record = MapRecord(1, 0, false, decorations = listOf(MapPin(MapPinTypes.BANNER_RED, 0, 0, 0, styled)))
        val builder = MapMeshBuilder(context)
        builder.addMapContent(record, DummyTexture(), atlas, frameOnly = true, handBackground = false)
        assertEquals(depths(builder.data.toArray(), builder.struct.floats), listOf(-10, -20, -115, -125, -126, -155, -156, -135, -165))
    }
}
