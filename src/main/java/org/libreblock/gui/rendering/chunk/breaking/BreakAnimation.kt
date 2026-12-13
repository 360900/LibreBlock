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

package org.libreblock.gui.rendering.chunk.breaking

import org.libreblock.data.world.breaking.BlockBreakingProgress
import org.libreblock.gui.rendering.system.base.texture.TextureManager
import org.libreblock.gui.rendering.system.base.texture.texture.Texture

/** The ten standard breaking stage textures and the ten drawn on translucent blocks through the improved transparency pass (rendering/terrain rule 107). */
class BreakAnimation(
    val frames: Array<Texture>,
    val transparency: Array<Texture> = frames,
) {

    operator fun get(stage: Int): Texture? = frames.getOrNull(stage)

    /** The texture of [stage] on a [translucent] block, with improved transparency [oit] or not */
    operator fun get(stage: Int, oit: Boolean, translucent: Boolean): Texture? = (if (oit && translucent) transparency else frames).getOrNull(stage)

    companion object {

        fun load(texture: TextureManager): BreakAnimation {
            return BreakAnimation(Array(BlockBreakingProgress.STAGES) { texture.static.create(BreakingOverlayLogic.texture(it, false, false)) }, Array(BlockBreakingProgress.STAGES) { texture.static.create(BreakingOverlayLogic.texture(it, true, true)) })
        }
    }
}
