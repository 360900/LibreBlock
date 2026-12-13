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

package org.libreblock.assets.pack

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class OwnPacksTest {

    @Test
    fun `the built-in high contrast pack is LibreBlock's own, available and compatible`() {
        val root = PackSources.ownRoot()!!
        val vanilla = PackSources.vanilla { throw UnsupportedOperationException() }
        val repository = PackRepository(listOf(PackSources.builtIn(vanilla, listOf(root), PackDetector(SymlinkAllowList.NONE)))).apply { refresh() }
        val pack = repository[PackSources.HIGH_CONTRAST]!!
        assertEquals(PackText("resourcePack.high_contrast.name"), pack.title)
        assertEquals(PackSource.BUILT_IN, pack.source)
        assertEquals(PackPosition.TOP, pack.position)
        assertEquals(KnownPack("minecraft", PackSources.HIGH_CONTRAST, PackSources.GAME_VERSION), pack.known)
        assertEquals(PackCompatibility.COMPATIBLE, pack.compatibility)
        pack.open().use {
            assertTrue(it.has("minecraft", "textures/gui/sprites/widget/button.png"))
            assertTrue(it.has("minecraft", "textures/gui/sprites/widget/button.png.mcmeta"))
        }
    }
}
