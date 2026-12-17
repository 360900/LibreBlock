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

package org.libreblock.gui.rendering.models.fluid.fluids

import de.bixilon.kutil.cast.CastUtil.unsafeNull
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.models.fluid.FluidModel
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.gui.rendering.tint.TintProvider
import org.libreblock.gui.rendering.tint.tints.fluid.WaterTintProvider

class WaterFluidModel : FluidModel {
    override val tint: TintProvider = WaterTintProvider

    override var still: Texture = unsafeNull()
    override var flowing: Texture = unsafeNull()
    override var overlay: Texture? = null

    override fun load(context: RenderContext) {
        val stillId = context.models.block.fixTexturePath(STILL)
        still = context.textures.static.sprite(TextureAtlasType.BLOCKS, stillId, file = stillId.texture())
        val flowingId = context.models.block.fixTexturePath(FLOWING)
        flowing = context.textures.static.sprite(TextureAtlasType.BLOCKS, flowingId, file = flowingId.texture())
        val overlayId = context.models.block.fixTexturePath(OVERLAY)
        overlay = context.textures.static.sprite(TextureAtlasType.BLOCKS, overlayId, file = overlayId.texture())
    }

    companion object {
        private val STILL = minecraft("block/water_still")
        private val FLOWING = minecraft("block/water_flow")
        private val OVERLAY = minecraft("block/water_overlay")
    }
}
