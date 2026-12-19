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

package org.libreblock.gui.rendering.gui.gui.screen.container

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.config.profile.profiles.rendering.textures.TextureFiltering
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.TextureTestUtil
import org.libreblock.gui.rendering.textures.TextureTestUtil.png
import org.libreblock.gui.rendering.textures.atlas.MissingTexture
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasRegistry
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** A tooltip style draws its own sprites, the GUI atlas's missing sprite where it lacks them. */
@Test(groups = ["textures"])
class TooltipStyleSpritesTest {

    private class Sink : GuiVertexConsumer {
        val textures = mutableListOf<ShaderTexture>()
        override fun ensureSize(primitives: Int) = Unit
        override fun addQuad(startX: Float, startY: Float, endX: Float, endY: Float, texture: ShaderTexture, uvStartX: Float, uvStartY: Float, uvEndX: Float, uvEndY: Float, tint: RGBAColor, options: GUIVertexOptions?) { textures += texture }
        override fun addQuad(positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, tint: RGBAColor, options: GUIVertexOptions?, glintUV: FloatArray?) { textures += texture }
        override fun addQuad(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) { textures += texture }
        override fun addQuad(start: Vec2f, end: Vec2f, tint: RGBAColor, options: GUIVertexOptions?) = Unit
        override fun addChar(start: Vec2f, end: Vec2f, texture: ShaderTexture, uvStart: Vec2f, uvEnd: Vec2f, topShift: Float, bottomShift: Float, tint: RGBAColor, options: GUIVertexOptions?) = Unit
    }

    private fun sprites(style: String?): List<ResourceLocation?> {
        val session = createSession()
        val gui = GuiRenderTestUtil.create(session)
        val context = gui.context
        context::queue.forceSet(Queue(runner = Runnable::run))
        context.profile = session.profiles.rendering
        context.textures.atlases = TextureAtlasRegistry.build(TextureTestUtil.Pack(mapOf(
            minecraft("textures/gui/sprites/tooltip/background.png") to png(8, 8, 0xFFFF0000.toInt()),
            minecraft("textures/gui/sprites/tooltip/frame.png") to png(8, 8, 0xFF0000FF.toInt()),
        )), 0, TextureFiltering.NONE, 2, 16384)
        val components = if (style == null) ItemComponents.EMPTY else ItemComponents(added = mapOf(ContainerTooltips.TOOLTIP_STYLE to style))
        val stack = ItemStack(session.registries.item[minecraft("stone")]!!, components = components)
        fun draw() = Sink().also { ContainerTooltips.drawItemTooltip(ContainerSprites.Canvas(HudCanvas(gui, Vec2f.EMPTY, it, null)), session, stack, 0, 0) { _, _, _ -> } }
        draw()
        context.queue.work()
        return draw().textures.take(2).map { (it as Texture).sprite?.id }
    }

    fun `the default style draws the tooltip sprites`() {
        assertEquals(sprites(null), listOf(minecraft("tooltip/background"), minecraft("tooltip/frame")))
    }

    fun `a style the atlas lacks draws the missing sprite`() {
        assertEquals(sprites("minecraft:absent"), listOf(MissingTexture.ID, MissingTexture.ID))
    }
}
