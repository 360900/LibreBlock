/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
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
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.models.fluid.FluidModel
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.atlas.MissingTexture
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType

class MissingFluidModel : FluidModel {
    override var still: Texture = unsafeNull()
    override var flowing: Texture = unsafeNull()

    override fun load(context: RenderContext) {
        still = context.textures.static.sprite(TextureAtlasType.BLOCKS, MissingTexture.ID)
        flowing = still
    }
}
