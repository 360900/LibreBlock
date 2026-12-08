/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.models.item

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.Colors
import org.libreblock.data.text.formatting.color.RGBArray
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.primitive.ImageElement
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.light.ao.AmbientOcclusionUtil
import org.libreblock.gui.rendering.models.block.element.face.FaceUV
import org.libreblock.gui.rendering.models.util.CuboidUtil
import org.libreblock.gui.rendering.system.base.texture.texture.Texture

class FlatItemRender(
    val layers: Array<Texture>,
    override val particle: Texture?,
) : ItemRender {

    override fun render(gui: GUIRenderer, offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?, size: Vec2f, stack: ItemStack, tints: RGBArray?) {
        for ((index, layer) in layers.withIndex()) {
            val tint = tints?.get(index)?.rgba() ?: ChatColors.WHITE
            ImageElement(gui, layer, size = size, tint = tint).render(offset, consumer, options)
        }
    }

    override fun render(offset: Vec3f, consumer: BlockVertexConsumer, stack: ItemStack, tints: RGBArray?) {
        for ((index, layer) in layers.withIndex()) {
            val tint = tints?.get(index) ?: Colors.WHITE_RGB
            consumer.addQuad(offset, POSITIONS, UV, layer, 0xFF, tint, AmbientOcclusionUtil.EMPTY)
        }
        // TODO: items have depth
    }


    private companion object {
        val POSITIONS = CuboidUtil.positions(Directions.NORTH, Vec3f(0.3f, 0.0f, 0.5f), Vec3f(0.6f, 0.3f, 0.5f))
        val UV = FaceUV(Vec2f(0.0f), Vec2f(1.0f)).toArray(Directions.NORTH, 2).pack()
    }
}
