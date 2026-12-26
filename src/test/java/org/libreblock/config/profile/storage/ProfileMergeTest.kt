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

package org.libreblock.config.profile.storage

import com.fasterxml.jackson.databind.node.ObjectNode
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.libreblock.util.json.Jackson

class ProfileMergeTest {

    private fun json(text: String) = Jackson.MAPPER.readTree(text) as ObjectNode

    private fun assertMerged(base: String?, own: String, other: String, expected: String) = assertEquals(json(expected), ProfileMerge.merge(base?.let(::json), json(own), json(other)))

    @Test
    fun `changes of both sides stay`() = assertMerged("""{"a": 1, "b": 1, "c": 1}""", """{"a": 2, "b": 1, "c": 1}""", """{"a": 1, "b": 2, "c": 1}""", """{"a": 2, "b": 2, "c": 1}""")

    @Test
    fun `the own value stays where both changed it`() = assertMerged("""{"a": 1}""", """{"a": 2}""", """{"a": 3}""", """{"a": 2}""")

    @Test
    fun `entries added on both sides stay`() = assertMerged("""{"e": {"x": 1}}""", """{"e": {"x": 1, "y": 1}}""", """{"e": {"x": 1, "z": 1}}""", """{"e": {"x": 1, "y": 1, "z": 1}}""")

    @Test
    fun `entries removed on either side stay removed`() = assertMerged("""{"e": {"x": 1, "y": 1, "z": 1}}""", """{"e": {"y": 1, "z": 1}}""", """{"e": {"x": 1, "z": 1}}""", """{"e": {"z": 1}}""")

    @Test
    fun `a map only the other side has is taken`() = assertMerged("{}", "{}", """{"e": {"x": 1}}""", """{"e": {"x": 1}}""")

    @Test
    fun `first entries of both sides stay`() = assertMerged("{}", """{"e": {"x": 1}}""", """{"e": {"y": 1}}""", """{"e": {"x": 1, "y": 1}}""")

    @Test
    fun `without a common state nothing is dropped`() = assertMerged(null, """{"a": 1, "e": {"x": 1}}""", """{"b": 1, "e": {"y": 1}}""", """{"a": 1, "b": 1, "e": {"x": 1, "y": 1}}""")

    @Test
    fun `lists are not taken apart`() = assertMerged("""{"l": [1]}""", """{"l": [1, 2]}""", """{"l": [1, 3]}""", """{"l": [1, 2]}""")

    @Test
    fun `lists of entries with an id keep what both sides added, changed and removed`() = assertMerged(
        """{"l": [{"id": "a", "n": 1}, {"id": "b", "n": 1}, {"id": "c", "n": 1}, {"id": "d", "n": 1}]}""",
        """{"l": [{"id": "a", "n": 2}, {"id": "b", "n": 1}, {"id": "d", "n": 1}, {"id": "e", "n": 1}]}""",
        """{"l": [{"id": "a", "n": 1}, {"id": "b", "n": 3}, {"id": "c", "n": 1}, {"id": "f", "n": 1}]}""",
        """{"l": [{"id": "a", "n": 2}, {"id": "b", "n": 3}, {"id": "e", "n": 1}, {"id": "f", "n": 1}]}""",
    )
}
