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

package org.libreblock.gui.rendering.models.block.state

import de.bixilon.kutil.cast.CollectionCast.asAnyList
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.json.JsonUtil.toJsonObject
import org.libreblock.data.registries.blocks.properties.BlockProperty
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.gui.rendering.models.block.BlockModelPrototype
import org.libreblock.gui.rendering.models.block.state.apply.BlockStateApply
import org.libreblock.gui.rendering.models.block.state.builder.BuilderBlockModel
import org.libreblock.gui.rendering.models.block.state.variant.VariantBlockModel
import org.libreblock.gui.rendering.models.loader.BlockLoader
import org.libreblock.gui.rendering.system.base.texture.TextureManager

interface DirectBlockModel {

    fun choose(properties: Map<BlockProperty<*>, Any>, unconditional: Boolean = true): BlockStateApply?


    fun load(textures: TextureManager) = BlockModelPrototype(this)

    companion object {

        fun deserialize(loader: BlockLoader, block: Block, data: JsonObject): DirectBlockModel = deserialize(loader, block, listOf(data))

        /** Packs in application order: a later file replaces the model of every state it assigns. */
        fun deserialize(loader: BlockLoader, block: Block, files: List<JsonObject>): DirectBlockModel {
            val models = ArrayList<DirectBlockModel>(files.size)
            for (file in files) {
                val variants = file["variants"]?.toJsonObject()?.let { VariantBlockModel.deserialize(loader, block, it) }
                val multipart = file["multipart"]?.asAnyList()?.let { BuilderBlockModel.deserialize(loader, block, it.unsafeCast()) }
                if (variants == null && multipart == null) throw IllegalArgumentException("Block state of $block has neither variants nor multipart")
                models += when {
                    variants == null -> multipart!!
                    multipart == null -> variants
                    else -> CombinedBlockModel(variants, multipart)
                }
            }
            return if (models.size == 1) models[0] else MergedBlockModel(models)
        }
    }
}

private class MergedBlockModel(private val models: List<DirectBlockModel>) : DirectBlockModel {
    override fun choose(properties: Map<BlockProperty<*>, Any>, unconditional: Boolean): BlockStateApply? {
        for (index in models.indices.reversed()) {
            models[index].choose(properties, unconditional)?.let { return it }
        }
        return null
    }

    override fun load(textures: TextureManager): BlockModelPrototype {
        for (model in models) model.load(textures)
        return super.load(textures)
    }
}
