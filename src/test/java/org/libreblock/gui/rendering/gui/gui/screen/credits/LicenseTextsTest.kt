/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui.screen.credits

import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.gui.gui.screen.CreditsScreen
import org.libreblock.util.json.Jackson
import java.net.URI
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class LicenseTextsTest {
    private fun read(path: String) = LicenseTextsTest::class.java.getResourceAsStream(path)?.use { it.readBytes().decodeToString() }

    @Test
    fun `the client has the license text of every component`() {
        val components = Jackson.MAPPER.readTree(assertNotNull(read("$FOLDER/components.json")))
        assertTrue(components.size() > 0)
        val missing = components.flatMap { component ->
            component["files"].map { URI("$FOLDER/${it.asText()}").normalize().path }.filter { read(it).isNullOrBlank() }.map { "${component["name"].asText()}: $it" }
        }
        assertEquals(emptyList(), missing)
    }

    @Test
    fun `the credits say where the license texts are`() {
        assertTrue(CreditsScreen.GPL_NOTICE.any { FOLDER.removePrefix("/") in it.text })
    }

    private companion object {
        const val FOLDER = "/META-INF/libreblock/licenses"
    }
}
