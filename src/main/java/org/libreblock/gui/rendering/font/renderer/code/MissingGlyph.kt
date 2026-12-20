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
import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.gui.rendering.font.manager.FontBuild
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.loader.MemoryLoader
import org.libreblock.gui.rendering.system.base.texture.texture.Texture

/**
 * The glyph of code points that no provider has: a white 5 x 8 box outline
 */
object MissingGlyph {
    const val WIDTH = 5
    const val HEIGHT = 8
    const val ADVANCE = 6.0f

    fun buffer(): RGBA8Buffer {
        val buffer = RGBA8Buffer(Vec2i(WIDTH, HEIGHT))
        for (x in 0 until WIDTH) {
            for (y in 0 until HEIGHT) {
                if (x == 0 || y == 0 || x == WIDTH - 1 || y == HEIGHT - 1) buffer.setRGBA(x, y, 0xFF, 0xFF, 0xFF, 0xFF)
            }
        }
        return buffer
    }

    fun create(build: FontBuild?): TextureGlyph = glyph(build) { buffer() }

    /** The opaque white 5 x 8 glyph of underline and strikethrough rectangles */
    fun white(build: FontBuild?): TextureGlyph = glyph(build) { RGBA8Buffer(Vec2i(WIDTH, HEIGHT)).apply { for (x in 0 until WIDTH) for (y in 0 until HEIGHT) setRGBA(x, y, 0xFF, 0xFF, 0xFF, 0xFF) } }

    private fun glyph(build: FontBuild?, buffer: () -> RGBA8Buffer): TextureGlyph {
        val texture = Texture(MemoryLoader(buffer), 0)
        build?.let { it += texture }
        return TextureGlyph(texture, Vec2f(0.0f, 0.0f), Vec2f(1.0f, 1.0f), ADVANCE, WIDTH, HEIGHT)
    }
}
