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

package org.libreblock.gui.rendering.models.block.state.baked

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.text.formatting.color.RGBArray
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.models.block.state.baked.cull.side.SideProperties
import org.libreblock.gui.rendering.models.block.state.render.BlockRender
import org.libreblock.gui.rendering.models.block.state.render.WorldRenderProps
import org.libreblock.gui.rendering.models.raw.display.DisplayPositions
import org.libreblock.gui.rendering.models.raw.display.ModelDisplay
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import java.util.*

class BakedModel(
    val faces: Array<Array<BakedFace>>,
    val properties: Array<SideProperties?>,
    val display: Map<DisplayPositions, ModelDisplay>?,
    override val particle: Texture?,
    override val ambientOcclusion: Boolean = true,
    quads: Array<BakedFace> = faces.flatten().toTypedArray(),
    /** Quads grouped by cull face (direction order, the last group has no cull face), repeated for each part */
    val culled: Array<Array<BakedFace>> = group(quads),
) : BlockRender {
    override val translucent = faces.any { group -> group.any { it.transparency == TextureTransparencies.TRANSLUCENT } } ||
        culled.any { group -> group.any { it.transparency == TextureTransparencies.TRANSLUCENT } }
    override val cutout = faces.any { group -> group.any { it.transparency == TextureTransparencies.TRANSPARENT } } ||
        culled.any { group -> group.any { it.transparency == TextureTransparencies.TRANSPARENT } }

    init {
        if (faces.size != Directions.SIZE) throw IllegalArgumentException()
        if (properties.size != Directions.SIZE) throw IllegalArgumentException()
    }

    override fun getProperties(direction: Directions) = properties[direction.ordinal]

    override fun getParticleTexture(random: Random?, position: BlockPosition) = particle

    override fun render(props: WorldRenderProps, position: BlockPosition, state: BlockState, entity: BlockEntity?, tints: RGBArray?): Boolean {
        var rendered = false

        for ((index, quads) in culled.withIndex()) {
            if (quads.isEmpty()) continue
            val cull = index % GROUPS
            if (cull < Directions.SIZE && !props.isVisible(state, cull)) continue

            for (face in quads) {
                face.render(props.offset, props.mesh, tints, props.lighting, props.transparency(face.transparency), props.lightBuffer, props.brightnessBuffer)
                rendered = true
            }
        }

        return rendered
    }

    private fun render(offset: Vec3f, mesh: BlockVertexConsumer, tints: RGBArray?, light: ByteArray?) {
        for (side in this.faces) {
            for (face in side) {
                face.render(offset, mesh, tints, light, null)
            }
        }
    }

    override fun render(consumer: BlockVertexConsumer, state: BlockState, tints: RGBArray?, offset: Vec3f?, light: ByteArray?) {
        render(offset ?: Vec3f.EMPTY, consumer, tints, light)
    }

    override fun render(offset: Vec3f, consumer: BlockVertexConsumer, stack: ItemStack, tints: RGBArray?) = render(offset, consumer, tints, null)

    override fun getDisplay(position: DisplayPositions): ModelDisplay? {
        return this.display?.get(position)
    }

    override fun matches(state: BlockState, other: BlockState?): Boolean {
        val model = other?.model ?: return false
        return this === model
    }

    companion object {
        const val GROUPS = Directions.SIZE + 1

        fun group(quads: Array<BakedFace>): Array<Array<BakedFace>> = Array(GROUPS) { index -> quads.filter { (it.cull?.ordinal ?: Directions.SIZE) == index }.toTypedArray() }
    }
}
