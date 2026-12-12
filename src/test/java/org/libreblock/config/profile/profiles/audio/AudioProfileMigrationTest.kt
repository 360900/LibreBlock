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

package org.libreblock.config.profile.profiles.audio

import com.fasterxml.jackson.databind.node.ObjectNode
import org.junit.jupiter.api.Test
import org.libreblock.util.json.Jackson
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Sound plays by default (spec sound/engine 3.1: the start fails only for the reasons listed there). */
class AudioProfileMigrationTest {

    private fun migrate(data: Map<String, Any>): ObjectNode = Jackson.MAPPER.valueToTree<ObjectNode>(data).also { AudioProfileManager.migrate(it) }

    @Test
    fun `audio is enabled by default`() {
        assertTrue(AudioProfile().enabled)
    }

    @Test
    fun `version 1 drops the stored default that turned audio off`() {
        val data = migrate(mapOf("version" to 1, "enabled" to false, "volume" to mapOf("master" to 0.5)))
        assertEquals(null, data.get("enabled"))
        assertEquals(0.5, data.get("volume").get("master").asDouble())
    }

    @Test
    fun `version 2 keeps audio off when stored`() {
        val data = migrate(mapOf("version" to 2, "enabled" to false))
        assertEquals(false, data.get("enabled").asBoolean())
    }
}
