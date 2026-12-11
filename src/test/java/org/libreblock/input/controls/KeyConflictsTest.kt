/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.input.controls

import org.junit.jupiter.api.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class KeyConflictsTest {

    @Test
    fun `defaults are never marked`() {
        val entries = listOf(
            KeyConflicts.Entry("debug.overlay", "F3", true, true),
            KeyConflicts.Entry("debug.modifier", "F3", true, true),
            KeyConflicts.Entry("sneak", "LEFT_SHIFT", true, true),
            KeyConflicts.Entry("stop_spectating", "LEFT_SHIFT", true, true),
        )
        assertTrue(KeyConflicts.find(entries).isEmpty())
    }

    @Test
    fun `rebinding onto another key marks both rows`() {
        val entries = listOf(
            KeyConflicts.Entry("forward", "Q", true, false),
            KeyConflicts.Entry("back", "S", true, true),
            KeyConflicts.Entry("drop", "Q", true, true),
        )
        assertEquals(mapOf("forward" to listOf("drop"), "drop" to listOf("forward")), KeyConflicts.find(entries))
    }

    @Test
    fun `unbound bindings do not conflict`() {
        val entries = listOf(
            KeyConflicts.Entry("smooth", "", false, true),
            KeyConflicts.Entry("other", "", false, false),
        )
        assertTrue(KeyConflicts.find(entries).isEmpty())
    }
}
