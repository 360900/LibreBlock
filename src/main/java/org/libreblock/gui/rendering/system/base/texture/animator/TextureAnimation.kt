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

package org.libreblock.gui.rendering.system.base.texture.animator

import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.atlas.AtlasBlitter
import org.libreblock.gui.rendering.textures.atlas.AtlasSprite
import org.libreblock.gui.rendering.textures.atlas.SpriteAnimationState
import org.libreblock.gui.rendering.textures.atlas.SpriteLevels

/** An animated atlas sprite drawn into its texture's frame-sized levels (rules 34 to 38). */
class TextureAnimation(
    val texture: Texture,
    val sprite: AtlasSprite,
    val levels: Array<TextureBuffer>,
) {
    val state: SpriteAnimationState = sprite.animationState ?: SpriteAnimationState(sprite.animation!!)
    private var drawnRevision = -1L

    init {
        draw()
    }

    /** Redraws the texture's frames if the shared sprite state advanced since the last draw. */
    fun sync(): Boolean {
        if (state.revision == drawnRevision) return false
        draw()
        return true
    }

    private fun draw() {
        val spec = state.spec
        val current = state.currentCell
        val next = state.nextCell
        AtlasBlitter.blitInterpolated(levels, sprite.mipChain, 0, 0, sprite.width, sprite.height, 0, current % spec.columns, current / spec.columns, next % spec.columns, next / spec.columns, state.interpolationFactor)
        SpriteLevels.refill(levels, sprite.mipChain.size)
        drawnRevision = state.revision
    }
}
