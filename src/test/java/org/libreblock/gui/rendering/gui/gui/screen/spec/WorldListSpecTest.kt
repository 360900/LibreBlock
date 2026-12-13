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

package org.libreblock.gui.rendering.gui.gui.screen.spec

import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec.Point
import org.libreblock.singleplayer.WorldSummary
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The geometry test vectors of spec ui/world-list on a 427 by 240 GUI. */
class WorldListSpecTest {
    private val w = 427
    private val h = 240
    private val path = Path.of("w")

    @Test
    fun `select world header and list`() {
        for (titleWidth in listOf(60, 71)) {
            val layout = WorldListSpec.layout(w, h, titleWidth)
            assertEquals(Point(113 + (200 - titleWidth) / 2, 8), layout.title)
            assertEquals(Point(113, 21), layout.search)
            assertEquals(49, layout.listTop)
            assertEquals(131, layout.listHeight)
            assertEquals(78, layout.rowLeft)
            assertEquals(356, layout.scrollBar)
        }
    }

    @Test
    fun `select world footer`() {
        assertEquals(listOf(Point(59, 188), Point(217, 188), Point(59, 212), Point(138, 212), Point(217, 212), Point(296, 212)), WorldListSpec.layout(w, h, 60).buttons)
    }

    @Test
    fun `entry rows`() {
        val layout = WorldListSpec.layout(w, h, 60)
        val top = layout.listTop + WorldListSpec.rowTop(0, 0.0)
        assertEquals(51, top)
        val content = Point(layout.rowLeft + WorldListSpec.ROW_INSET, top + WorldListSpec.ROW_INSET)
        assertEquals(Point(80, 53), content)
        assertEquals(listOf(Point(115, 54), Point(115, 65), Point(115, 74)), WorldListSpec.LINE_TOPS.map { Point(content.x + WorldListSpec.TEXT_LEFT, content.y + it) })
        val second = layout.listTop + WorldListSpec.rowTop(2, 0.0)
        assertEquals(125, second + WorldListSpec.ROW_INSET)
        assertEquals(159, second + WorldListSpec.ROW_HEIGHT)
        val third = layout.listTop + WorldListSpec.rowTop(3, 0.0)
        assertEquals(159, third)
        assertEquals(195, third + WorldListSpec.ROW_HEIGHT)
        assertEquals(180, layout.listTop + layout.listHeight)
        assertEquals(WorldListSpec.CLAMP, WorldListSpec.ROW_WIDTH - WorldListSpec.TEXT_LEFT - 2 - 2)
    }

    @Test
    fun `scroll max`() {
        assertEquals(53, WorldListSpec.maxScroll(5, 131))
        assertEquals(0, WorldListSpec.maxScroll(1, 131))
    }

    @Test
    fun `loading row`() {
        assertEquals(Pair(64, 73), WorldListSpec.loading(51))
        assertEquals(listOf("O o o", "o O o", "o o O", "o O o", "O o o"), listOf(0L, 300L, 600L, 900L, 1200L).map(WorldListSpec::frame))
    }

    @Test
    fun `edit world column`() {
        val column = WorldListSpec.Edit.layout(w, h)
        assertEquals(234, WorldListSpec.Edit.HEIGHT)
        assertEquals(Point(113, 3), column.origin)
        assertEquals(28, column.label)
        assertEquals(42, column.name)
        assertEquals(listOf(67, 92, 117, 142, 167), column.buttons)
        assertEquals(Point(113, 217), column.save)
        assertEquals(Point(215, 217), column.cancel)
        assertEquals(15, WorldListSpec.Edit.TITLE_Y)
    }

    @Test
    fun `backup confirmation`() {
        assertEquals(listOf(Point(138, 112), Point(58, 136), Point(218, 136), Point(138, 160)), WorldListSpec.backupConfirm(w, 3))
    }

    @Test
    fun `recovery screen`() {
        val column = WorldListSpec.Recovery.layout(w, h, 377, 2, 2)
        assertEquals(117, column.height)
        assertEquals(Point(25, 61), column.origin)
        assertEquals(61, column.title)
        assertEquals(78, column.message)
        assertEquals(104, column.issues)
        assertEquals(Point(91, 130), column.report)
        assertEquals(Point(216, 130), column.restore)
        assertEquals(Point(153, 158), column.back)
    }

    @Test
    fun `alert, error and data pack failure screens`() {
        assertEquals(Point(138, 136), WorldListSpec.alertButton(w, h, 2))
        assertEquals(90, WorldListSpec.Error.TITLE)
        assertEquals(110, WorldListSpec.Error.MESSAGE)
        assertEquals(Point(113, 140), WorldListSpec.Error.cancel(w))
        assertEquals(Pair(Point(58, 136), Point(218, 136)), WorldListSpec.dataPackFailure(w, h))
    }

    @Test
    fun `optimize screen`() {
        val layout = WorldListSpec.Optimize.layout(w, h)
        assertEquals(149, layout.status)
        assertEquals(ScreenSpec.Rect(62, 159, 364 - 62, 171 - 159), layout.black)
        assertEquals(63, layout.x0)
        assertEquals(listOf(40, 52, 64), WorldListSpec.Optimize.INFO.toList())
        assertEquals(180, layout.counter)
        assertEquals(161, layout.percentage)
        assertEquals(Point(113, 210), layout.cancel)
    }

    @Test
    fun `upgrade progress screen`() {
        val layout = WorldListSpec.Upgrade.layout(w, h)
        assertEquals(70, layout.title)
        assertEquals(Point(113, 82), layout.bar)
        assertEquals(89, layout.converted)
        assertEquals(101, layout.total)
        assertEquals(113, layout.stage)
        assertEquals(147, layout.type)
        assertEquals(159, layout.typeBar)
        assertEquals(166, layout.percentage)
        assertEquals(Point(113, 220), layout.cancel)
    }

    @Test
    fun `upgrade progress bar and percentage`() {
        assertEquals(50, WorldListSpec.Upgrade.filled(0.25f))
        assertEquals(1, WorldListSpec.Upgrade.filled(0.0025f))
        assertEquals(200, WorldListSpec.Upgrade.filled(1.0f))
        assertEquals(25, WorldListSpec.Upgrade.percentage(0.25f))
        assertEquals(99, WorldListSpec.Upgrade.percentage(0.999f))
        assertEquals(100, WorldListSpec.Upgrade.percentage(1.2f))
    }

    @Test
    fun `waiting screen`() {
        assertEquals(listOf(80, 120, 132), listOf(WorldListSpec.Waiting.TITLE, WorldListSpec.Waiting.DOTS, WorldListSpec.Waiting.MESSAGE))
    }

    private fun world(id: Int = 5136, data: Int = 5136, locked: Boolean = false) = WorldSummary(null, "w", path, path, versionName = "26.4", versionId = id, dataVersion = data, locked = locked)

    @Test
    fun `a downgrade shows marked join, then error and the red tooltip over the icon`() {
        val over = WorldListSpec.decoration(world(5137, 5137), true)
        assertEquals(listOf("world_list/marked_join_highlighted", "world_list/error_highlighted"), over.sprites)
        assertEquals(listOf("selectWorld.tooltip.fromNewerVersion1", "selectWorld.tooltip.fromNewerVersion2"), over.tooltip)
        assertEquals(WorldSummary.RED, over.tooltipColor)
        assertFalse(over.wrapped)
        assertTrue(over.hand)
        assertEquals(listOf("world_list/marked_join", "world_list/error"), WorldListSpec.decoration(world(5137, 5137), false).sprites)
    }

    @Test
    fun `file fixing shows marked join`() {
        assertEquals(listOf("world_list/marked_join"), WorldListSpec.decoration(world(4800, 4800), false).sprites)
    }

    @Test
    fun `a current world over the icon shows the highlighted join and the hand`() {
        val decoration = WorldListSpec.decoration(world(), true)
        assertEquals(listOf("world_list/join_highlighted"), decoration.sprites)
        assertTrue(decoration.hand)
        assertTrue(decoration.tooltip.isEmpty())
        assertEquals(WorldListSpec.HOVER_FILL, 0xA0909090.toInt())
    }

    @Test
    fun `a locked world shows error, with its tooltip only over the icon`() {
        val row = WorldListSpec.decoration(world(locked = true), false)
        assertEquals(listOf("world_list/error"), row.sprites)
        assertTrue(row.tooltip.isEmpty())
        assertFalse(row.hand)
        val icon = WorldListSpec.decoration(world(locked = true), true)
        assertEquals(listOf("selectWorld.locked"), icon.tooltip)
        assertTrue(icon.wrapped)
    }

    @Test
    fun `broken entries show error and marked join without a tooltip`() {
        val decoration = WorldListSpec.decoration(world().copy(kind = WorldSummary.Kind.BROKEN), true)
        assertEquals(listOf("world_list/error_highlighted", "world_list/marked_join_highlighted"), decoration.sprites)
        assertTrue(decoration.tooltip.isEmpty())
        assertFalse(decoration.hand)
    }

    @Test
    fun `entry narration adds the locked and experimental notes`() {
        assertEquals("Selected a", WorldListSpec.narration("Selected a", false, false, "Locked", "Experimental"))
        assertEquals("Selected a. Locked. Experimental", WorldListSpec.narration("Selected a", true, true, "Locked", "Experimental"))
    }
}
