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


package org.libreblock.singleplayer.server

import org.junit.jupiter.api.Test
import org.libreblock.util.json.Jackson
import java.util.UUID
import kotlin.test.assertEquals

/** Spec protocol/server-management 70 item 2: the `ops.json` vectors. */
class OperatorFileTest {
    private val steve = OperatorEntry(UUID.fromString(U), "Steve", 4)

    private fun read(text: String?) = OperatorFile.read(text?.replace("\"U\"", "\"$U\"")?.replace("\"V\"", "\"$V\""))

    @Test
    fun `reads entries with the server's defaults and clamps`() {
        assertEquals(listOf(steve), read("""[{"uuid":"U","name":"Steve","level":4,"bypassesPlayerLimit":false}]"""))
        assertEquals(listOf(steve), read("""[{"uuid":"U","name":"Steve","level":9}]"""))
        assertEquals(listOf(OperatorEntry(UUID.fromString(U), "Steve", 0, true)), read("""[{"uuid":"U","name":"Steve","bypassesPlayerLimit":true}]"""))
        assertEquals(listOf(steve), read("""[{"uuid":"U","name":"Steve","level":2},{"uuid":"U","name":"Steve","level":4}]"""))
    }

    @Test
    fun `drops entries without a valid uuid or name`() {
        assertEquals(emptyList(), read("""[{"name":"Steve","level":4}]"""))
        assertEquals(listOf(OperatorEntry(UUID.fromString(U), "Alex", 2)), read("""[{"uuid":5,"name":"Steve","level":4},{"uuid":"U","name":"Alex","level":2}]"""))
        assertEquals(emptyList(), read("""[{"uuid":"not-a-uuid","name":"Steve"},{"uuid":"U"}]"""))
    }

    @Test
    fun `stops reading at the first decoding failure`() {
        assertEquals(listOf(steve), read("""[{"uuid":"U","name":"Steve","level":4},5,{"uuid":"V","name":"Alex","level":4}]"""))
        assertEquals(listOf(steve), read("""[{"uuid":"U","name":"Steve","level":4},{"uuid":{},"name":"X"},{"uuid":"V","name":"Alex","level":4}]"""))
        assertEquals(listOf(steve), read("""[{"uuid":"U","name":"Steve","level":4},{"uuid":"V","name":null}]"""))
        assertEquals(listOf(steve), read("""[{"uuid":"U","name":"Steve","level":4},{"uuid":"V","name":"Alex","bypassesPlayerLimit":"yes"}]"""))
    }

    @Test
    fun `reads a missing, empty or malformed file as no operators`() {
        assertEquals(emptyList(), read(null))
        assertEquals(emptyList(), read(""))
        assertEquals(emptyList(), read("null"))
        assertEquals(emptyList(), read("""{"uuid":"U","name":"Steve"}"""))
        assertEquals(emptyList(), read("""[{"uuid":"U""""))
    }

    @Test
    fun `writes an indented array with all four keys in order`() {
        val text = OperatorFile.write(listOf(OperatorEntry(UUID.fromString(U.uppercase()), "Steve", 4)))
        val entry = Jackson.MAPPER.readTree(text).single()

        assertEquals(listOf("uuid", "name", "level", "bypassesPlayerLimit"), entry.fieldNames().asSequence().toList())
        assertEquals(U, entry["uuid"].asText())
        assertEquals(false, entry["bypassesPlayerLimit"].asBoolean())
        assertEquals(true, text.contains("\n  "))
        assertEquals("[ ]", OperatorFile.write(emptyList()).trim())
        assertEquals(listOf(steve), OperatorFile.read(text))
    }

    private companion object {
        const val U = "4566e69f-c907-48ee-8d71-d7ba5aa00d20"
        const val V = "00000000-0000-3000-8000-000000000002"
    }
}
