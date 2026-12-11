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
package org.libreblock.gui.rendering.textures.atlas

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer

class SpriteTransparencyTest {

    private fun alphas(vararg alpha: Int) = RGBA8Buffer(Vec2i(alpha.size, 1)).apply { alpha.forEachIndexed { x, a -> setRGBA(x, 0, 255, 255, 255, a) } }

    @Test
    fun `whole sheet flags`() {
        assertEquals(SpriteTransparency(transparent = true, translucent = false), SpriteTransparency.classifyWholeSheet(alphas(255, 0)))
        assertEquals(SpriteTransparency(transparent = false, translucent = true), SpriteTransparency.classifyWholeSheet(alphas(255, 128)))
        assertEquals(SpriteTransparency(transparent = true, translucent = true), SpriteTransparency.classifyWholeSheet(alphas(0, 128)))
        assertEquals(SpriteTransparency.OPAQUE, SpriteTransparency.classifyWholeSheet(alphas(255, 255)))
    }

    @Test
    fun `sub rectangle checks columns 4 to 7 of a 16 wide sprite`() {
        val sheet = RGBA8Buffer(Vec2i(16, 1)).apply { for (x in 0 until 16) setRGBA(x, 0, 255, 255, 255, if (x in 4..7) 255 else 0) }
        val whole = SpriteTransparency.classifyWholeSheet(sheet)
        assertEquals(SpriteTransparency.OPAQUE, SpriteTransparency.classifySubRect(sheet, 16, 1, whole, null, 0.25f, 0.0f, 0.5f, 1.0f))
        assertEquals(whole, SpriteTransparency.classifySubRect(sheet, 16, 1, whole, null, 0.0f, 0.0f, 1.0f, 1.0f))
        assertEquals(SpriteTransparency(transparent = true, translucent = false), SpriteTransparency.classifySubRect(sheet, 16, 1, whole, null, 0.25f, 0.0f, 0.5625f, 1.0f))
    }
}
