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


package org.libreblock.gui.rendering.font.renderer.code

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.gui.rendering.system.base.texture.texture.Texture

class TextureGlyph(
    override val texture: Texture,
    override val uvStart: Vec2f,
    override val uvEnd: Vec2f,
    override val advance: Float,
    override val pixelWidth: Int,
    override val pixelHeight: Int,
    override val oversample: Float = 1.0f,
    override val bearingLeft: Float = 0.0f,
    override val bearingTop: Float = GlyphRenderer.BASELINE,
    override val boldOffset: Float = 1.0f,
    override val shadowOffset: Float = 1.0f,
) : GlyphRenderer {

    private var transformed = false

    @Synchronized
    fun updateArray() {
        if (transformed) return
        transformed = true
        uvStart.unsafe.put(texture.transformUV(uvStart))
        uvEnd.unsafe.put(texture.transformUV(uvEnd))
    }
}
