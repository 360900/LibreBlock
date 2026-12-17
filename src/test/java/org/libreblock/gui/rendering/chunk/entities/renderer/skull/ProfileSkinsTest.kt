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

package org.libreblock.gui.rendering.chunk.entities.renderer.skull

import org.junit.jupiter.api.Test
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.player.tab.TabList
import org.libreblock.gui.rendering.system.base.texture.skin.ProfileResolver
import java.util.*
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** rendering/skins-capes statement 13 for player heads. */
class ProfileSkinsTest {
    private val id = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5")
    private val ints = intArrayOf(0x069a79f4, 0x44e94726, 0xa5befca9.toInt(), 0x0e38aaf5)

    @Test
    fun `a head named only by a string or a name field is looked up and resolves through the player list`() {
        val players = TabList().apply { uuid[id] = PlayerAdditional("Alex_1") }
        for (raw in listOf<Any>("alex_1", mapOf("name" to "alex_1"))) {
            val profile = ProfileSkins.profile(raw)!!
            assertTrue(profile.dynamic)
            assertEquals(id, ProfileResolver(null).resolve(profile, players).join()!!.id)
        }
    }

    @Test
    fun `a head with only an id is looked up by its id`() {
        val profile = ProfileSkins.profile(mapOf("id" to ints))!!
        assertTrue(profile.dynamic)
        assertEquals(id, profile.uuid)
    }

    @Test
    fun `a head with properties, both name and id, or a complete profile is used as given`() {
        val textures = listOf(mapOf("name" to "textures", "value" to "e30="))
        assertFalse(ProfileSkins.profile(mapOf("name" to "Alex_1", "properties" to textures))!!.dynamic)
        assertFalse(ProfileSkins.profile(mapOf("name" to "Alex_1", "id" to ints))!!.dynamic)
        assertFalse(ProfileSkins.profile(mapOf("complete" to true, "name" to "Alex_1", "uuid" to id, "properties" to emptyList<Any>()))!!.dynamic)
        assertEquals("e30=", ProfileSkins.profile(mapOf("name" to "Alex_1", "properties" to textures))!!.properties.single()["value"])
    }

    @Test
    fun `a head with properties in map form expands them in bucket order`() {
        val profile = ProfileSkins.profile(mapOf("name" to "Alex_1", "properties" to linkedMapOf("b" to listOf("1"), "textures" to listOf("e30="), "a" to listOf("2", "3"))))!!
        assertFalse(profile.dynamic)
        assertEquals(listOf("a" to "2", "a" to "3", "b" to "1", "textures" to "e30="), profile.properties.map { it["name"] to it["value"] })
    }
}
