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


package org.libreblock.gui.rendering.map

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.text.TextComponent
import org.libreblock.data.world.map.MapPin
import org.libreblock.data.world.map.MapPinTypes
import org.libreblock.data.world.map.MapRecord
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.font.renderer.code.TextureGlyph
import org.libreblock.gui.rendering.font.types.dummy.DummyFontType
import org.libreblock.gui.rendering.gui.atlas.textures.CodeTexturePart
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTextureState
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.texture.DummyDynamicTexture
import org.libreblock.gui.rendering.system.dummy.texture.DummyTexture
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureRenderData
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["map", "rendering"])
class WorldMapDrawerTest {
    private var uploads = 0
    private var draws = 0

    private fun setup(): Pair<RenderContext, WorldMapDrawer> {
        val context = EntityRendererTestUtil.createContext()
        context.font = FontManager(DummyFontType)
        context.font.missingGlyph.unsafeCast<TextureGlyph>().texture.renderData = DummyTextureRenderData
        context.textures::whiteTexture.forceSet(CodeTexturePart(DummyTexture(), size = Vec2i(16, 16)))
        val atlas = MapDecorationsAtlas(context)
        for (type in MapPinTypes.VALUES) atlas.sprite(type).renderData = DummyTextureRenderData
        val drawer = WorldMapDrawer(context, atlas)
        drawer.postInit()
        uploads = 0
        draws = 0
        (context.system as DummyRenderSystem).let { it.onUpload = { uploads++ }; it.onDraw = { draws++ } }
        return context to drawer
    }

    private fun RenderContext.texture(id: Int) {
        session!!.world.maps.textures.getOrCreate(id).handle = DummyDynamicTexture("map $id").apply { state = DynamicTextureState.LOADED }
    }

    private fun WorldMapDrawer.frame(record: MapRecord) = draw(Mat4f(), null, 0, record.id, record, frameOnly = true, handBackground = false)

    fun `a wall of the same maps uploads each map once`() {
        val (context, drawer) = setup()
        val records = List(4) { MapRecord(it, 0, false, decorations = listOf(MapPin(MapPinTypes.FRAME, 0, 0, 0))) }
        for (record in records) context.texture(record.id)
        repeat(3) { repeat(100) { for (record in records) drawer.frame(record) } }
        assertEquals(draws, 1200)
        assertEquals(uploads, 4)
    }

    fun `new decorations, fonts and the hand show at once`() {
        val (context, drawer) = setup()
        val record = MapRecord(1, 0, false)
        context.texture(1)
        drawer.frame(record)
        record.decorations = listOf(MapPin(MapPinTypes.FRAME, 0, 0, 0))
        drawer.frame(record)
        assertEquals(uploads, 2)
        record.decorations = listOf(MapPin(MapPinTypes.FRAME, 0, 0, 0)) // the server repeats them
        drawer.frame(record)
        assertEquals(uploads, 2)
        context.fontRevision++
        drawer.frame(record)
        assertEquals(uploads, 3)
        drawer.draw(Mat4f(), null, 0, 1, record, frameOnly = false, handBackground = false)
        assertEquals(uploads, 4)
        drawer.frame(record)
        assertEquals(uploads, 4)
    }

    fun `an obfuscated label changes every time`() {
        val (context, drawer) = setup()
        val record = MapRecord(1, 0, false, decorations = listOf(MapPin(MapPinTypes.BANNER_RED, 0, 0, 0, TextComponent("Base").obfuscate())))
        context.texture(1)
        repeat(3) { drawer.frame(record) }
        assertEquals(uploads, 3)
        record.decorations = listOf(MapPin(MapPinTypes.BANNER_RED, 0, 0, 0, TextComponent("Base")))
        repeat(3) { drawer.frame(record) }
        assertEquals(uploads, 4)
    }
}
