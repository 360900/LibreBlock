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

package org.libreblock.gui.rendering.models.block

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.assets.util.InputStreamUtil.readJsonObject

class BlockModelTranslucencyTest {
    private fun model(json: String) = BlockModel.deserialize(null, json.byteInputStream().readJsonObject())

    @Test
    fun `force translucent follows texture slot references`() {
        val model = model(
            """{"textures":{"base":{"sprite":"block/stone","force_translucent":true},"all":"#base"},"elements":[{"from":[0,0,0],"to":[16,16,16],"faces":{"up":{"texture":"#all"}}}]}""",
        )

        assertTrue(model.isForcedTranslucent("#base"))
        assertTrue(model.isForcedTranslucent("#all"))
    }

    @Test
    fun `force translucent follows an object sprite reference`() {
        val model = model("""{"textures":{"base":{"sprite":"block/stone","force_translucent":true},"all":{"sprite":"#base"}}}""")

        assertTrue(model.isForcedTranslucent("#base"))
        assertTrue(model.isForcedTranslucent("#all"))
    }

    @Test
    fun `force translucent follows inherited parent slots`() {
        val parent = model("""{"textures":{"base":{"sprite":"block/stone","force_translucent":true}}}""")
        val child = BlockModel.deserialize(parent, """{"textures":{"all":"#base"}}""".byteInputStream().readJsonObject())

        assertTrue(child.isForcedTranslucent("#base"))
        assertTrue(child.isForcedTranslucent("#all"))
    }

    @Test
    fun `overriding a forced slot clears its translucent flag`() {
        val parent = model("""{"textures":{"base":{"sprite":"block/stone","force_translucent":true},"all":"#base"}}""")
        val child = BlockModel.deserialize(parent, """{"textures":{"base":"block/stone"}}""".byteInputStream().readJsonObject())

        assertFalse(child.isForcedTranslucent("#base"))
        assertFalse(child.isForcedTranslucent("#all"))
    }
}
