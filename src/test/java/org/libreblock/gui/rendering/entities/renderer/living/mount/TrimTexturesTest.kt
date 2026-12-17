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

import org.junit.jupiter.api.Test
import org.libreblock.assets.multi.PriorityAssetsManager
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.textures.atlas.MissingTexture
import kotlin.test.assertEquals

class TrimTexturesTest {

    @Test
    fun `a missing base image gives the missing texture`() {
        val image = TrimTextures.image(PriorityAssetsManager(), minecraft("textures/trims/entity/humanoid/absent.png"), minecraft("trims/color_palettes/absent"))
        val missing = MissingTexture.createImage()
        assertEquals(missing.size, image.size)
        assertEquals(missing.data, image.data)
    }
}
