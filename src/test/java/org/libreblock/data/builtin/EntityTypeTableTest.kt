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

package org.libreblock.data.builtin

import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.libreblock.assets.IntegratedAssets
import org.libreblock.assets.util.InputStreamUtil.readJson
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import kotlin.test.assertEquals

/** Entity type ids of spec `entity/types` (type table, `#` column), and its registry in `data/builtin-registries`. */
class EntityTypeTableTest {
    companion object {
        @JvmStatic
        @BeforeAll
        fun assets() {
            if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
        }

        /** Test vectors (registry indices) and type table rows. */
        private val IDS = mapOf(
            "copper_golem" to 28, "command_block_minecart" to 29, "enderman" to 42, "endermite" to 43, "ender_dragon" to 44, "ender_pearl" to 45, "end_crystal" to 46,
            "ghast" to 59, "happy_ghast" to 60, "giant" to 61, "splash_potion" to 110, "lingering_potion" to 111, "snowball" to 125, "snow_golem" to 126, "player" to 161, "fishing_bobber" to 162,
            "acacia_boat" to 0, "acacia_chest_boat" to 1, "allay" to 2, "area_effect_cloud" to 3, "armadillo" to 4, "axolotl" to 7, "bat" to 10, "pig" to 103,
            "wither" to 151, "wither_skeleton" to 152, "wither_skull" to 153, "wolf" to 154, "zoglin" to 155, "zombie" to 156, "zombie_horse" to 157, "zombie_nautilus" to 158, "zombie_villager" to 159, "zombified_piglin" to 160,
        )
    }

    private val entries get() = EntityTypeTable.entries

    @Test
    fun `163 types in id order`() {
        assertEquals(163, entries.size)
        assertEquals(entries.size, entries.toSet().size)
        for ((name, id) in IDS) assertEquals(minecraft(name), entries[id], name)
    }

    @Test
    fun `default is an entry`() {
        assertEquals(103, entries.indexOf(BuiltinRegistries["entity_type"].default))
    }

    @Test
    fun `every type has its properties`() {
        val properties: Map<String, Any> = IntegratedAssets.DEFAULT[libreblock("entities/types.json")].readJson()
        assertEquals(properties.keys, entries.map { it.toString() }.toSet())
    }
}
