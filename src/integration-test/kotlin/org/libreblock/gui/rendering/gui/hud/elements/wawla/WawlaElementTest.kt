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

package org.libreblock.gui.rendering.gui.hud.elements.wawla

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.camera.target.targets.GenericTarget
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.hud.elements.wawla.block.WawlaBreakProgress
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.annotations.Test
import kotlin.math.floor

@Test(groups = ["gui"])
class WawlaElementTest {

    /** Where the glyphs and the plain quads start */
    private class Recorder : GuiVertexConsumer {
        val chars = mutableListOf<Vec2f>()
        val quads = mutableListOf<Vec2f>()

        override fun ensureSize(primitives: Int) = Unit
        override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?, glintUV: FloatArray?) = Unit

        override fun addQuad(startX: Float, startY: Float, endX: Float, endY: Float, texture: ShaderTexture, uvStartX: Float, uvStartY: Float, uvEndX: Float, uvEndY: Float, tint: RGBAColor, options: GUIVertexOptions?) {
            quads += Vec2f(startX, startY)
        }

        override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) {
            quads += start
        }

        override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) {
            chars += start
        }
    }

    private fun renderer(session: PlaySession): GUIRenderer = GuiRenderTestUtil.create(session).apply { context.font = GuiRenderTestUtil.font() }

    private fun PlaySession.look(block: String?) {
        val state = block?.let { registries.block[minecraft(it)]!!.states.default }
        val target = state?.let { BlockTarget(Vec3d(0.0, 0.0, 0.0), 1.0, Directions.UP, it, null, BlockPosition(0, 0, 0)) }
        camera.target::target.forceSet(DataObserver<GenericTarget?>(target))
    }

    fun `rows below scaled texts start on whole pixels`() {
        val hud = WawlaHUDElement(renderer(createSession()))
        val name = WawlaRow.NAME_SCALE
        val identifier = WawlaRow.IDENTIFIER_SCALE
        for (scales in listOf(listOf(1.0f, 1.0f), listOf(name, 1.0f), listOf(identifier, 1.0f), listOf(name, 1.0f, identifier, 1.0f))) {
            val element = WawlaElement(hud, scales.map { WawlaRow(TextComponent("a"), it) })
            element.progress = WawlaBreakProgress(0.5f, ChatColors.GREEN)
            val recorder = Recorder()
            element.forceRender(Vec2f(10.0f, 10.0f), recorder, null)

            val last = recorder.chars.maxOf { it.y } // of the unscaled last row
            assertEquals(last, floor(last), "The last row of $scales")
            val bar = recorder.quads.maxOf { it.y }
            assertEquals(bar, floor(bar), "The bar below $scales")
            assertEquals(element.size, Vec2f(floor(element.size.x), floor(element.size.y)), "The box around $scales")
        }
    }

    fun `the texts are laid out only when something changed`() {
        val session = createSession()
        val renderer = renderer(session)
        val hud = WawlaHUDElement(renderer)
        session.look("stone")
        hud.drawAsync()
        val stone = hud.element!!

        session.look("stone")
        hud.drawAsync()
        assertSame(hud.element, stone)

        session.look("dirt")
        hud.drawAsync()
        val dirt = hud.element!!
        assertNotSame(dirt, stone)

        renderer.context.fontRevision++
        hud.drawAsync()
        assertNotSame(hud.element, dirt)

        session.look(null)
        hud.drawAsync()
        assertNull(hud.element)
    }
}
