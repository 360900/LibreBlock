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

package org.libreblock.data.bossbar

import org.junit.jupiter.api.Test
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Spec ui/hud statement 45: bars are kept in arrival order by UUID. */
class BossbarManagerTest {
    private val flags = BossbarFlags(darkSky = false, dragonBar = false, fog = false)

    @Test
    fun `bars keep arrival order`() {
        val manager = BossbarManager()
        val uuids = (0 until 32).map { UUID(0L, (31 - it) * 7919L) }
        val bars = uuids.map { Bossbar(flags = flags) }
        for ((uuid, bar) in uuids.zip(bars)) manager.bossbars[uuid] = bar
        assertEquals(bars, manager.ordered())
    }

    @Test
    fun `replaced and removed bars`() {
        val manager = BossbarManager()
        val (a, b, c) = List(3) { UUID.randomUUID() }
        val first = Bossbar(flags = flags)
        val second = Bossbar(flags = flags)
        val third = Bossbar(flags = flags)
        val replacement = Bossbar(flags = flags)
        manager.bossbars[a] = first
        manager.bossbars[b] = second
        manager.bossbars[c] = third
        manager.bossbars[a] = replacement
        assertEquals(listOf(replacement, second, third), manager.ordered())
        manager.bossbars.remove(b)
        assertEquals(listOf(replacement, third), manager.ordered())
    }

    /** Each flag is OR-combined over all active bars (ui/hud, rendering/sky). */
    @Test
    fun `flags are combined over all active bars and recalculated on removal and replacement`() {
        val manager = BossbarManager()
        val (a, b, c) = List(3) { UUID.randomUUID() }
        fun bar(dark: Boolean = false, fog: Boolean = false) = Bossbar(flags = BossbarFlags(darkSky = dark, dragonBar = false, fog = fog))

        val first = bar(dark = true)
        manager.bossbars[a] = first
        assertTrue(manager.darkSky)
        assertFalse(manager.fog)

        val second = bar(fog = true)
        manager.bossbars[b] = second
        assertTrue(manager.darkSky)
        assertTrue(manager.fog)

        first.flags = flags
        assertFalse(manager.darkSky)
        assertTrue(manager.fog)

        second.flags = BossbarFlags(darkSky = true, dragonBar = false, fog = false)
        assertTrue(manager.darkSky)
        assertFalse(manager.fog)

        manager.bossbars.remove(b)
        assertFalse(manager.darkSky)
        assertFalse(manager.fog)

        manager.bossbars[c] = bar(dark = true, fog = true)
        assertTrue(manager.darkSky)
        assertTrue(manager.fog)
        manager.bossbars[c] = bar()
        assertFalse(manager.darkSky)
        assertFalse(manager.fog)

        manager.bossbars.remove(c)
        val removed = manager.bossbars[a]
        manager.bossbars.remove(a)
        assertFalse(manager.darkSky)
        assertFalse(manager.fog)
        removed!!.flags = BossbarFlags(darkSky = true, dragonBar = false, fog = true)
        assertFalse(manager.darkSky)
        assertFalse(manager.fog)
    }

    /** rendering/sky rule 57: 0x01 darkens, 0x02 marks the dragon bar, only 0x04 requests the world fog that skips the sky (rule 7). */
    @Test
    fun `flag bits`() {
        assertEquals(BossbarFlags(darkSky = true, dragonBar = false, fog = false), BossbarFlags(0x01))
        assertEquals(BossbarFlags(darkSky = false, dragonBar = true, fog = false), BossbarFlags(0x02))
        assertEquals(BossbarFlags(darkSky = false, dragonBar = true, fog = true), BossbarFlags(0x06))
    }
}
