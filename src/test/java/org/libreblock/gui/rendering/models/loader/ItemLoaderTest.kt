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

package org.libreblock.gui.rendering.models.loader

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.models.item.ItemTestUtil
import org.libreblock.gui.rendering.models.item.TestEnvironment

class ItemLoaderTest {

    @Test
    fun `items with a definition skip the legacy item model`() {
        val env = TestEnvironment()
        env.define("compass", """{"model":{"type":"minecraft:range_dispatch","property":"minecraft:compass","target":"spawn","scale":32.0,"entries":[{"threshold":0.0,"model":{"type":"minecraft:model","model":"minecraft:item/compass_16"}}]}}""")
        assertFalse(ItemLoader.needsLegacyModel(ItemTestUtil.item("compass"), env))
        assertTrue(ItemLoader.needsLegacyModel(ItemTestUtil.item("stick"), env))
    }
}
