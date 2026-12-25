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

package org.libreblock.gui.rendering.models.block.state.builder

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.text.formatting.color.RGBArray
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.models.block.state.baked.BakedModel
import org.libreblock.gui.rendering.models.block.state.baked.cull.side.SideProperties
import org.libreblock.gui.rendering.models.block.state.render.BlockRender
import org.libreblock.gui.rendering.models.block.state.render.WorldRenderProps
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import java.util.*

class BuiltModel(
    val parts: Array<BlockRender>,
) : BlockRender {
    override val translucent by lazy(LazyThreadSafetyMode.PUBLICATION) { parts.any { it.translucent } }
    override val cutout by lazy(LazyThreadSafetyMode.PUBLICATION) { parts.any { it.cutout } }
    override val ambientOcclusion get() = parts.first().ambientOcclusion

    override fun ambientOcclusion(random: Random?): Boolean {
        random?.setSeed(random.nextLong())
        return parts.first().ambientOcclusion(random)
    }

    override fun render(props: WorldRenderProps, position: BlockPosition, state: BlockState, entity: BlockEntity?, tints: RGBArray?): Boolean {
        val random = props.random
        val seed = random?.nextLong() ?: 0L
        var rendered = false

        for (part in this.parts) {
            random?.setSeed(seed)
            if (part.render(props, position, state, entity, tints)) {
                rendered = true
            }
        }

        return rendered
    }

    override fun render(gui: GUIRenderer, offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?, size: Vec2f, stack: ItemStack, tints: RGBArray?) {
        for (part in this.parts) {
            part.render(gui, offset, consumer, options, size, stack, tints)
        }
    }

    override fun render(consumer: BlockVertexConsumer, state: BlockState, tints: RGBArray?, offset: Vec3f?, light: ByteArray?, random: Random?) {
        val seed = random?.nextLong() ?: 0L
        for (part in this.parts) {
            random?.setSeed(seed)
            part.render(consumer, state, tints, offset, light, random)
        }
    }

    override fun render(consumer: BlockVertexConsumer, state: BlockState, tints: RGBArray?, offset: Vec3f?, light: ByteArray?) {
        for (part in this.parts) {
            part.render(consumer, state, tints, offset, light)
        }
    }

    override fun render(offset: Vec3f, consumer: BlockVertexConsumer, stack: ItemStack, tints: RGBArray?) {
        for (part in this.parts) {
            part.render(offset, consumer, stack, tints)
        }
    }

    override fun getProperties(direction: Directions): SideProperties? {
        return parts.first().getProperties(direction)
    }

    override fun getParticleTexture(random: Random?, position: BlockPosition): Texture? {
        return parts.first().getParticleTexture(random, position)
    }

    override fun matches(state: BlockState, other: BlockState?): Boolean {
        return this === other?.model
    }
}
