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
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.Colors
import org.libreblock.data.text.formatting.color.RGBArray
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.rendering.chunk.entities.model.CodeModelEmitter
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.primitive.ImageElement
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.light.ao.AmbientOcclusionUtil
import org.libreblock.gui.rendering.models.block.element.ModelElement.Companion.BLOCK_SIZE
import org.libreblock.gui.rendering.models.raw.display.DisplayPositions
import org.libreblock.gui.rendering.models.raw.display.ModelDisplay
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray

class FlatItemRender(
    val layers: Array<Texture>,
    override val particle: Texture?,
    private val display: Map<DisplayPositions, ModelDisplay>? = null,
) : ItemRender {
    private val faces by lazy { layers.mapIndexed { index, layer -> GeneratedItemModel.faces(index, layer) } }

    override fun render(gui: GUIRenderer, offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?, size: Vec2f, stack: ItemStack, tints: RGBArray?) {
        for ((index, layer) in layers.withIndex()) {
            val tint = tints?.getOrNull(index)?.rgba() ?: ChatColors.WHITE
            ImageElement(gui, layer, size = size, tint = tint).render(offset, consumer, options)
        }
    }

    override fun render(offset: Vec3f, consumer: BlockVertexConsumer, stack: ItemStack, tints: RGBArray?) {
        for ((index, layer) in layers.withIndex()) {
            val tint = tints?.getOrNull(index) ?: Colors.WHITE_RGB
            for (face in faces[index]) {
                val positions = FloatArray(face.positions.size) { face.positions[it] / BLOCK_SIZE }
                val uv = PackedUVArray()
                for (vertex in 0 until 4) uv[vertex] = layer.transformUV(face.uvs[vertex * 2], face.uvs[vertex * 2 + 1])
                consumer.addQuad(offset, positions, uv, layer, 0xFF, shade(tint, face.direction.vectorf), AmbientOcclusionUtil.EMPTY)
            }
        }
    }

    /** A missing left-handed entry takes the right-handed one (rendering/items rule 25). */
    override fun getDisplay(position: DisplayPositions): ModelDisplay? {
        val display = display ?: return null
        return display[position] ?: when (position) {
            DisplayPositions.FIRST_PERSON_LEFT_HAND -> display[DisplayPositions.FIRST_PERSON_RIGHT_HAND]
            DisplayPositions.THIRD_PERSON_LEFT_HAND -> display[DisplayPositions.THIRD_PERSON_RIGHT_HAND]
            else -> null
        }
    }

    private fun shade(tint: RGBColor, normal: Vec3f): RGBColor {
        val shade = CodeModelEmitter.shade(normal)
        return RGBColor((tint.red * shade).toInt(), (tint.green * shade).toInt(), (tint.blue * shade).toInt())
    }
}
