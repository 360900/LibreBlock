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

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.direction.Directions
import org.libreblock.gui.rendering.models.block.state.apply.BlockStateApply
import org.libreblock.gui.rendering.models.block.state.baked.BakedFace
import org.libreblock.gui.rendering.models.block.state.baked.BakedModel
import org.libreblock.gui.rendering.models.block.state.baked.BakingUtil.compact
import org.libreblock.gui.rendering.models.block.state.baked.BakingUtil.compactProperties
import org.libreblock.gui.rendering.models.block.state.baked.cull.side.FaceProperties
import org.libreblock.gui.rendering.models.block.state.render.BlockRender
import org.libreblock.gui.rendering.system.base.texture.TextureManager

class BuilderApply(
    val applies: List<BlockStateApply>
) : BlockStateApply {
    private var cache: BlockRender? = null

    override fun load(textures: TextureManager) {
        for (apply in applies) {
            apply.load(textures)
        }
    }

    override fun bake(): BlockRender? {
        this.cache?.let { return it }
        val parts: MutableList<BlockRender> = mutableListOf()

        for (apply in this.applies) {
            parts += apply.bake() ?: continue
        }

        if (parts.isEmpty()) return null
        if (parts.all { it is BakedModel }) return parts.unsafeCast<List<BakedModel>>().combine()

        val built = BuiltModel(parts.toTypedArray())
        this.cache = built
        return built
    }


    private fun List<BakedModel>.combine(): BakedModel {
        val display = firstNotNullOfOrNull { it.display }
        val particle = firstNotNullOfOrNull { it.particle }
        if (any { it.deferred }) return BakedModel(display, particle, first().ambientOcclusion) { geometry() }
        return geometry().let { BakedModel(it.faces, it.sides.properties, display, particle, first().ambientOcclusion, culled = it.culled) }
    }

    private fun List<BakedModel>.geometry(): BakedModel.Geometry {
        val faces: Array<MutableList<BakedFace>> = Array(Directions.SIZE) { mutableListOf() }
        val properties: Array<MutableList<FaceProperties>> = Array(Directions.SIZE) { mutableListOf() }
        val culled: MutableList<Array<BakedFace>> = mutableListOf()

        for (model in this) {
            val geometry = model.geometry
            culled += geometry.culled

            for (direction in Directions) {
                faces[direction.ordinal] += geometry.faces[direction.ordinal]
                properties[direction.ordinal] += geometry.sides.properties[direction.ordinal]?.faces ?: continue
            }
        }

        return BakedModel.Geometry(faces.compact(), properties.compactProperties(), culled.toTypedArray())
    }
}
