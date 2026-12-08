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

package org.libreblock.gui.rendering.chunk.entities.renderer.storage.shulker

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.assets.minecraft.MinecraftPackFormat.FLATTENING
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.colors.DyeColors.Companion.name
import org.libreblock.data.entities.block.container.storage.ShulkerBoxBlockEntity
import org.libreblock.data.registries.blocks.properties.BlockProperties.getFacing
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.EntityRendererRegister
import org.libreblock.gui.rendering.chunk.entities.renderer.storage.StorageBlockEntityRenderer
import org.libreblock.gui.rendering.models.loader.ModelLoader
import org.libreblock.gui.rendering.models.loader.SkeletalLoader.Companion.sModel
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalModel
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.util.vec.vec3.Vec3fUtil.rad

class ShulkerBoxRenderer(
    override val entity: ShulkerBoxBlockEntity,
    context: RenderContext,
    state: BlockState,
    val position: BlockPosition,
    model: BakedSkeletalModel,
) : StorageBlockEntityRenderer<ShulkerBoxBlockEntity>(state, model.createInstance(context)) {
    val animation = skeletal?.let { ShulkerAnimation(it) }


    override fun update(light: LightLevel) {
        super.update(light)
        val facing = state.getFacing()
        val rotation = ROTATIONS[facing.ordinal]
        skeletal?.update(position, rotation)
    }

    override fun open() {
        animation?.open()
    }

    override fun close() {
        animation?.close()
    }

    companion object : EntityRendererRegister {
        val TEMPLATE = minecraft("block/entities/shulker_box").sModel()
        val NAME = minecraft("block/entities/shulker_box")
        val NAME_COLOR = Array(DyeColors.VALUES.size) { minecraft("entity/shulker/shulker_box/${DyeColors[it].name.lowercase()}") }

        private val named = minecraft("shulker")
        private val texture = minecraft("entity/shulker/shulker").texture()

        private val ROTATIONS = arrayOf(
            Vec3f(180, 0, 0).rad,
            Vec3f(0, 0, 0).rad,
            Vec3f(270, 180, 0).rad,
            Vec3f(90, 0, 0).rad,
            Vec3f(90, 0, 90).rad,
            Vec3f(90, 0, 270).rad,
        )

        override fun register(loader: ModelLoader) {
            if (loader.packFormat > FLATTENING) {
                load(NAME, texture, loader) // was purple color instead
            }

            for (color in DyeColors) {
                val texture = color.texture(loader.packFormat)
                load(NAME_COLOR[color.ordinal], texture, loader)
            }
        }

        private fun DyeColors.texture(packFormat: Int): ResourceLocation {
            return minecraft("entity/shulker/shulker_${name(packFormat)}").texture()
        }

        private fun load(name: ResourceLocation, texture: ResourceLocation, loader: ModelLoader) {
            val texture = loader.context.textures.static.create(texture)
            loader.skeletal.register(name, TEMPLATE, override = mapOf(this.named to texture))
        }
    }
}
