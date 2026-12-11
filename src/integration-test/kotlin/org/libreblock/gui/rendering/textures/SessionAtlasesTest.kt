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

package org.libreblock.gui.rendering.textures

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.RenderTestUtil
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** The atlases of a play session are built from the session's resource packs (rendering/textures rules 3, 7 and 42). */
@Test(groups = ["atlases"], dependsOnGroups = ["rendering"])
class SessionAtlasesTest {
    private val textures get() = RenderTestUtil.context.textures

    fun `blocks atlas holds the default block textures`() {
        val blocks = textures.atlases!![TextureAtlasType.BLOCKS]!!
        assertTrue(minecraft("block/stone") in blocks)
        assertTrue(minecraft("block/oak_planks") in blocks)
        assertTrue(blocks.sprites.size > 100, "blocks atlas has ${blocks.sprites.size} sprites")
    }

    fun `common item resolves to a real sprite`() {
        val diamond = textures.atlases!!.model(minecraft("item/diamond"))
        assertNotNull(diamond)
        assertEquals(diamond!!.file, minecraft("textures/item/diamond.png"))
        assertNotSame(textures.model(minecraft("textures/item/diamond.png")), textures.debugTexture)
        assertNotSame(textures.model(minecraft("textures/block/stone.png")), textures.debugTexture)
    }
}
