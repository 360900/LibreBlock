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

package org.libreblock.gui.rendering.entities.renderer.living.mount

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.junit.jupiter.api.Test
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.loader.MemoryLoader
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.atlas.PalettedSheets
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TrimTexturesTest {

    @Test
    fun `a missing base image cannot be read`() {
        assertNull(TrimTextures.image(PriorityAssetsManager(), minecraft("textures/trims/entity/humanoid/absent.png"), minecraft("trims/color_palettes/absent")))
    }

    @Test
    fun `trim uv maps into the sheet slot`() {
        val texture = Texture(MemoryLoader { RGBA8Buffer(Vec2i(1, 1)) }, 0)
        val sheets = PalettedSheets()
        sheets.place(64, 32)
        val slot = sheets.place(64, 32)
        val override = TrimTextures.override(texture, slot, Vec2f(1.0f, 1.0f), Vec2f(0.5f, 0.25f))
        assertEquals(Vec2f(0.25f, 0.25f), override.scale)
        assertEquals(Vec2f(0.125f, 0.0f), override.offset)
        val missing = TrimTextures.override(texture, null, Vec2f(1.0f, 1.0f), Vec2f(0.5f, 0.25f))
        assertEquals(Vec2f(2.0f, 4.0f), missing.scale)
        assertEquals(Vec2f(0.0f, 0.0f), missing.offset)
    }
}
