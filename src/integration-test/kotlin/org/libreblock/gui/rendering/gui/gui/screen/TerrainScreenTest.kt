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

package org.libreblock.gui.rendering.gui.gui.screen

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenBackground
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["gui"])
class TerrainScreenTest {

    private class TintRecorder : GuiVertexConsumer {
        val tints: MutableList<RGBAColor> = mutableListOf()
        override fun ensureSize(primitives: Int) = Unit
        override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?) {
            tints += tint
        }
        override fun addQuad(startX: Float, startY: Float, endX: Float, endY: Float, texture: ShaderTexture, uvStartX: Float, uvStartY: Float, uvEndX: Float, uvEndY: Float, tint: RGBAColor, options: GUIVertexOptions?) {
            tints += tint
        }
        override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) {
            tints += tint
        }
        override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) = Unit
    }

    /** The Other loading screen draws the panorama and menu background, not a black fill (ui/title-loading, ui/screens). */
    fun `other terrain loading background draws the panorama and menu background`() {
        val session = createSession()
        val renderer = GuiRenderTestUtil.create()
        renderer.context.session = session
        val screen = TerrainScreen(renderer, session)
        assertTrue(screen.menuBlur)
        assertTrue(screen.panorama)
        val consumer = TintRecorder()
        screen.forceRender(Vec2f.EMPTY, consumer, null)
        assertTrue(HudCanvas.argb(ScreenBackground.PANORAMA_FALLBACK) in consumer.tints)
        assertFalse(HudCanvas.argb(0xFF000000.toInt()) in consumer.tints)
    }
}
