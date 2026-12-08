/*
 * OpenBlock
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

package org.openblock.gui.rendering.models.block.state.render

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.openblock.data.container.stack.ItemStack
import org.openblock.data.direction.Directions
import org.openblock.data.entities.block.BlockEntity
import org.openblock.data.registries.blocks.state.BlockState
import org.openblock.data.text.formatting.color.RGBArray
import org.openblock.data.world.positions.BlockPosition
import org.openblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.openblock.gui.rendering.gui.GUIRenderer
import org.openblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.openblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.openblock.gui.rendering.models.block.state.baked.cull.side.SideProperties
import org.openblock.gui.rendering.models.item.ItemRender
import org.openblock.gui.rendering.models.raw.display.DisplayPositions
import org.openblock.gui.rendering.models.raw.display.ModelDisplay
import org.openblock.gui.rendering.system.base.texture.texture.Texture
import java.util.*

interface BlockRender : ItemRender {
    fun getParticleTexture(random: Random?, position: BlockPosition): Texture? = null

    fun render(props: WorldRenderProps, position: BlockPosition, state: BlockState, entity: BlockEntity?, tints: RGBArray?): Boolean
    fun render(consumer: BlockVertexConsumer, state: BlockState, tints: RGBArray?, offset: Vec3f?, light: ByteArray?)


    override fun render(gui: GUIRenderer, offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?, size: Vec2f, stack: ItemStack, tints: RGBArray?) {
        val consumer = BlockGUIConsumer(gui, offset, consumer, options, getDisplay(DisplayPositions.GUI) ?: ModelDisplay.DEFAULT, size)

        render(Vec3f.EMPTY, consumer, stack, tints)
    }

    fun getProperties(direction: Directions): SideProperties? = null


    fun matches(state: BlockState, other: BlockState?): Boolean = false
}
