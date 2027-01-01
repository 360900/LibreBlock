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

package org.libreblock.input.controls

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The key binds list order and conflict marks of ui/controls statements 12, 75 and 77. */
class KeyBindTableTest {

    @Test
    fun `every saved binding is listed once`() {
        assertEquals(63 + 1, KeyBindTable.ENTRIES.size) // the game's without the friends list, and zoom
        assertTrue(KeyBindTable.ENTRIES.none { it.id == "key.friends" })
        assertEquals(KeyBindTable.ENTRIES.size, KeyBindTable.ENTRIES.map { it.id }.toSet().size)
    }

    @Test
    fun `rows sort by category, then sort order, then name`() {
        val sorted = KeyBindTable.sorted { it }
        assertEquals(KeyBindTable.Category.entries.toList(), sorted.map { it.category }.distinct())
        assertEquals(listOf("key.back", "key.forward", "key.jump", "key.left", "key.right", "key.sneak", "key.sprint"), sorted.filter { it.category == KeyBindTable.Category.MOVEMENT }.map { it.id })
        val debug = sorted.filter { it.category == KeyBindTable.Category.DEBUG }.map { it.id }
        assertEquals(listOf("key.debug.overlay", "key.debug.modifier"), debug.take(2))
        val tail = listOf("key.debug.profilingChart", "key.debug.fpsCharts", "key.debug.networkCharts", "key.debug.lightmapTexture", "key.debug.environmentAttributeOptions")
        assertEquals(tail, debug.takeLast(tail.size))
        assertEquals(listOf("key.saveToolbarActivator", "key.loadToolbarActivator").sorted(), sorted.filter { it.category == KeyBindTable.Category.CREATIVE }.map { it.id })
    }

    @Test
    fun `zoom is listed with the other camera keys and defaults to c`() {
        val zoom = KeyBindTable.ENTRIES.single { it.id == "key.zoom" }
        assertEquals(KeyBindTable.Category.MISC, zoom.category)
        assertEquals("key.keyboard.c", zoom.default)
        assertEquals(listOf("key.zoom"), KeyBindTable.conflicts(mapOf("key.zoom" to "key.keyboard.q"))["key.drop"])
    }

    @Test
    fun `defaults mark no row`() {
        assertTrue(KeyBindTable.conflicts(emptyMap()).isEmpty())
    }

    @Test
    fun `forward rebound to q marks forward and drop`() {
        val conflicts = KeyBindTable.conflicts(mapOf("key.forward" to "key.keyboard.q"))
        assertEquals(listOf("key.drop"), conflicts["key.forward"])
        assertEquals(listOf("key.forward"), conflicts["key.drop"])
        assertEquals(setOf("key.forward", "key.drop"), conflicts.keys)
    }

    @Test
    fun `a binding rebound onto a debug key conflicts with it, unbound keys never do`() {
        val conflicts = KeyBindTable.conflicts(mapOf("key.drop" to "key.keyboard.b", "key.jump" to "key.keyboard.unknown", "key.smoothCamera" to "key.keyboard.unknown"))
        assertEquals(listOf("key.debug.showHitboxes"), conflicts["key.drop"])
        assertEquals(listOf("key.drop"), conflicts["key.debug.showHitboxes"])
        assertEquals(setOf("key.drop", "key.debug.showHitboxes"), conflicts.keys)
    }
}
