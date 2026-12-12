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

package org.libreblock.assets.minecraft

import org.junit.jupiter.api.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class JarAssetsManagerTest {

    @Test
    fun `item definitions are extracted`() {
        for (item in listOf("chest", "shield", "white_banner", "player_head", "decorated_pot", "conduit", "bell", "shulker_box", "stick")) {
            assertTrue(JarAssetsManager.isRequired("items/$item.json"), item)
        }
    }

    @Test
    fun `equipment assets are extracted`() {
        for (asset in listOf("elytra", "leather", "saddle", "white_carpet", "armadillo_scute", "trader_llama")) {
            assertTrue(JarAssetsManager.isRequired("equipment/$asset.json"), asset)
        }
    }

    @Test
    fun `unused folders are skipped`() {
        assertFalse(JarAssetsManager.isRequired("shaders/core/position.vsh"))
        assertFalse(JarAssetsManager.isRequired("item/chest.json"))
    }
}
