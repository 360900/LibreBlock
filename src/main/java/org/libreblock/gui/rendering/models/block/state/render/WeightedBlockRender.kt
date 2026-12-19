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

package org.libreblock.gui.rendering.models.block.state.render

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.array.ArrayUtil.cast
import de.bixilon.kutil.exception.Broken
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
import org.libreblock.gui.rendering.models.raw.display.DisplayPositions
import org.libreblock.gui.rendering.models.raw.display.ModelDisplay
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import java.util.*

class WeightedBlockRender(
    val models: Array<WeightedEntry>,
    val totalWeight: Int,
) : BlockRender {
    private val properties = models.getProperties()
    private val unpacked = unpack(totalWeight, models)

    override fun getProperties(direction: Directions): SideProperties? {
        return properties[direction.ordinal]
    }

    override val translucent = models.any { it.model.translucent }
    override val cutout = models.any { it.model.cutout }
    override val ambientOcclusion get() = models.first().model.ambientOcclusion
    override fun ambientOcclusion(random: Random?) = getModel(random).ambientOcclusion

    /** Picks an entry with one bounded draw of [random], which must already be seeded with the position seed */
    fun getModel(random: Random?): BakedModel {
        if (random == null) return models.first().model
        var weight = random.nextInt(totalWeight)

        unpacked?.let { return it[weight] }

        for ((entry, model) in models) {
            weight -= entry
            if (weight < 0) return model
        }

        Broken("Could not find a model: This should never happen!")
    }

    override fun getParticleTexture(random: Random?, position: BlockPosition): Texture? {
        random?.setSeed(position.hash)
        return getModel(random).getParticleTexture(random, position)
    }

    override fun render(props: WorldRenderProps, position: BlockPosition, state: BlockState, entity: BlockEntity?, tints: RGBArray?): Boolean {
        return getModel(props.random).render(props, position, state, entity, tints)
    }

    override fun render(gui: GUIRenderer, offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?, size: Vec2f, stack: ItemStack, tints: RGBArray?) {
        models.first().model.render(gui, offset, consumer, options, size, stack, tints)
    }


    override fun render(consumer: BlockVertexConsumer, state: BlockState, tints: RGBArray?, offset: Vec3f?, light: ByteArray?, random: Random?) {
        getModel(random).render(consumer, state, tints, offset, light)
    }

    override fun render(consumer: BlockVertexConsumer, state: BlockState, tints: RGBArray?, offset: Vec3f?, light: ByteArray?) {
        models.first().model.render(consumer, state, tints, offset, light)
    }

    override fun render(offset: Vec3f, consumer: BlockVertexConsumer, stack: ItemStack, tints: RGBArray?) {
        models.first().model.render(offset, consumer, stack, tints)
    }

    override fun getDisplay(position: DisplayPositions): ModelDisplay? {
        return models.first().model.getDisplay(position)
    }


    override fun matches(state: BlockState, other: BlockState?): Boolean {
        return this === other?.model
    }


    data class WeightedEntry(
        val weight: Int,
        val model: BakedModel,
    )

    private fun Array<WeightedEntry>.getProperties(): Array<SideProperties?> {
        val sizes: Array<SideProperties?> = arrayOfNulls(Directions.SIZE)
        val mismatch = BooleanArray(Directions.SIZE)

        for ((_, model) in this) {
            for (direction in Directions) {
                if (mismatch[direction.ordinal]) continue

                val current = sizes[direction.ordinal]
                val size = model.getProperties(direction)
                if (current == null) {
                    sizes[direction.ordinal] = size
                    continue
                }
                if (current != size) {
                    mismatch[direction.ordinal] = true
                    continue
                }
            }
        }

        for ((index, skip) in mismatch.withIndex()) {
            if (!skip) continue
            sizes[index] = null
        }

        return sizes
    }

    companion object {
        const val UNPACK_LIMIT = 20

        private fun unpack(total: Int, models: Array<WeightedEntry>): Array<BakedModel>? {
            if (total >= UNPACK_LIMIT) return null

            val unpacked = arrayOfNulls<BakedModel>(total)

            var index = 0
            for ((weight, model) in models) {
                for (i in 0 until weight) {
                    unpacked[index] = model
                    index++
                }
            }

            return unpacked.cast()
        }
    }
}
