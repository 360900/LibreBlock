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

package org.libreblock.gui.rendering.chunk.entities.renderer.storage.chest

import de.bixilon.kutil.time.DateUtil
import org.libreblock.data.entities.block.container.storage.StorageBlockEntity
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.EntityRendererRegister
import org.libreblock.gui.rendering.models.loader.ModelLoader
import org.libreblock.gui.rendering.models.loader.SkeletalLoader.Companion.sModel
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalModel
import org.libreblock.gui.rendering.textures.TextureUtil.texture

class SingleChestRenderer(
    override val entity: StorageBlockEntity,
    context: RenderContext,
    state: BlockState,
    position: BlockPosition,
    model: BakedSkeletalModel,
) : ChestRenderer(state, model.createInstance(context), position) {

    companion object {
        val MODEL = minecraft("block/entities/chest/single").sModel()
        val MODEL_5 = minecraft("block/entities/chest/single_5").sModel()
        private val named = minecraft("chest")

        fun register(loader: ModelLoader, name: ResourceLocation, texture: ResourceLocation) {
            val texture = loader.context.textures.static.create(texture)
            val model = if (loader.packFormat < 5) MODEL else MODEL_5
            loader.skeletal.register(name, model, mapOf(named to texture))
        }
    }

    object NormalChest : EntityRendererRegister {
        val NAME = minecraft("block/entities/chest/single")
        val TEXTURE = minecraft("entity/chest/normal").texture()
        val TEXTURE_CHRISTMAS = minecraft("entity/chest/christmas").texture()

        override fun register(loader: ModelLoader) {
            register(loader, NAME, if (DateUtil.christmas) TEXTURE_CHRISTMAS else TEXTURE)
        }
    }

    object TrappedChest : EntityRendererRegister {
        val NAME = minecraft("block/entities/chest/trapped")
        val TEXTURE = minecraft("entity/chest/trapped").texture()

        override fun register(loader: ModelLoader) {
            register(loader, NAME, TEXTURE)
        }
    }

    object EnderChest : EntityRendererRegister {
        val NAME = minecraft("block/entities/chest/ender")
        val TEXTURE = minecraft("entity/chest/ender").texture()

        override fun register(loader: ModelLoader) {
            register(loader, NAME, TEXTURE)
        }
    }
}
