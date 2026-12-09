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

package org.libreblock.config.profile.profiles.resources

import org.junit.jupiter.api.Test
import org.libreblock.assets.minecraft.index.IndexAssetsType
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ResourcesProfileTest {

    @Test
    fun `vanilla sounds are off by default`() {
        val assets = ResourcesProfile().assets
        assertFalse(assets.vanillaSounds)
        assertFalse(IndexAssetsType.SOUNDS in assets.indexAssetsTypes)
    }

    @Test
    fun `vanilla sounds option can be toggled`() {
        val assets = ResourcesProfile().assets
        assets.vanillaSounds = true
        assertTrue(assets.vanillaSounds)
        assertTrue(IndexAssetsType.SOUNDS in assets.indexAssetsTypes)

        assets.vanillaSounds = false
        assertFalse(assets.vanillaSounds)
        assertFalse(IndexAssetsType.SOUNDS in assets.indexAssetsTypes)
    }
}
