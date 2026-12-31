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

package org.libreblock.config.profile.profiles.other

import com.fasterxml.jackson.databind.JsonNode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.util.json.Jackson
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

/** Profiles saved by a newer client must stay readable by an older one. */
class OtherProfileTest {

    @Test
    fun `saved profile keeps the old JAVAFX log level name`() {
        val saved = Jackson.MAPPER.valueToTree<JsonNode>(OtherProfile())
        val levels = saved.get("log").get("levels")
        assertTrue(levels.has("JAVAFX"), "saved log levels: $levels")
        assertFalse(levels.has("WINDOWS"), "saved log levels: $levels")
    }

    @Test
    fun `both old and new names load as WINDOWS`() {
        val old = Jackson.MAPPER.readValue("""{"log": {"levels": {"JAVAFX": "WARN"}}}""", OtherProfile::class.java)
        val new = Jackson.MAPPER.readValue("""{"log": {"levels": {"WINDOWS": "ERROR"}}}""", OtherProfile::class.java)
        assertEquals(LogLevels.WARN, old.log.levels[LogMessageType.WINDOWS])
        assertEquals(LogLevels.ERROR, new.log.levels[LogMessageType.WINDOWS])
    }
}
