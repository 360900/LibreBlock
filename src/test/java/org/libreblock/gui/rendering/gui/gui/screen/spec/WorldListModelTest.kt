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
import org.libreblock.singleplayer.WorldSummary
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Spec ui/world-list statements 18 to 22, 26 and 27. */
class WorldListModelTest {
    private fun world(folder: String, name: String = "", data: Int = 5136, locked: Boolean = false, kind: WorldSummary.Kind = WorldSummary.Kind.NORMAL): WorldSummary {
        val path = Path.of(folder)
        return WorldSummary(null, folder, path, path, kind, locked, name, versionName = "26.4", versionId = data, dataVersion = data)
    }

    private fun model(vararg worlds: WorldSummary) = WorldListModel().apply {
        height = 131
        fill(worlds.toList())
    }

    @Test
    fun `the loading row is selectable and acts like no selection`() {
        val model = WorldListModel().apply { height = 131 }
        assertTrue(model.loading)
        assertEquals(1, model.rows)
        model.selectRow(0)
        assertTrue(model.loadingSelected)
        assertNull(model.selected)
        assertEquals("selectWorld.select", model.buttons.play)
        assertFalse(model.buttons.playActive)
        assertFalse(model.buttons.delete)
    }

    @Test
    fun `keyboard entry picks an end and leaving past an end or sideways drops the selection`() {
        val model = model(world("a"), world("b"), world("c"))
        model.enter(true)
        assertEquals("c", model.selected?.folder)
        model.enter(false)
        assertEquals("c", model.selected?.folder)
        assertFalse(model.arrow(1))
        assertNull(model.selected)
        model.enter(false)
        assertEquals("a", model.selected?.folder)
        assertTrue(model.arrow(1))
        assertEquals("b", model.selected?.folder)
        assertFalse(model.arrow(0))
        assertNull(model.selected)
        model.selectRow(0)
        assertFalse(model.arrow(-1))
        assertNull(model.selected)
    }

    @Test
    fun `filtering by name or folder`() {
        val model = model(world("world", "Base"), world("other", "My BASE"), world("x", "y"))
        assertTrue(model.search("WOR"))
        assertEquals(listOf("world"), model.entries.map { it.folder })
        model.search("base")
        assertEquals(listOf("world", "other"), model.entries.map { it.folder })
        model.search("x")
        assertEquals(listOf("x"), model.entries.map { it.folder })
        model.search("nothing")
        assertTrue(model.entries.isEmpty())
        assertFalse(model.loading)
        assertFalse(model.search("nothing"))
    }

    @Test
    fun `search before the first set only keeps the text`() {
        val model = WorldListModel()
        assertFalse(model.search("b"))
        model.fill(listOf(world("a"), world("b")))
        assertEquals(listOf("b"), model.entries.map { it.folder })
    }

    @Test
    fun `refilling selects the same folder again`() {
        val model = model(world("a"), world("b"))
        model.selectRow(1)
        model.fill(listOf(world("c"), world("b"), world("a")))
        assertEquals("b", model.selected?.folder)
        model.fill(listOf(world("c")))
        assertNull(model.selected)
    }

    @Test
    fun `the nested save stays selected when its folder label no longer needs a suffix`() {
        val direct = world("Castle")
        val nested = world("Castle/world").copy(directory = direct.directory)
        val model = model(direct, nested)
        model.selectRow(1)
        val remaining = nested.copy(folder = "Castle")
        model.fill(listOf(remaining))
        assertSame(remaining, model.selected)
    }

    @Test
    fun `a hidden world needing upgrading keeps the file fixing tooltips`() {
        val old = world("old", data = 4800)
        val model = model(old, world("new"))
        model.selectRow(0)
        assertTrue(model.tooltips)
        assertEquals("selectWorld.upgrade_and_play", model.buttons.play)
        assertFalse(model.buttons.edit)
        assertFalse(model.buttons.recreate)
        assertTrue(model.buttons.playActive)
        model.search("new")
        assertNull(model.selected)
        assertTrue(model.tooltips)
        assertEquals("selectWorld.select", model.buttons.play)
        assertFalse(model.buttons.playActive)
        assertFalse(model.buttons.edit)
        model.selectRow(0)
        assertFalse(model.tooltips)
        assertTrue(model.buttons.edit)
        assertTrue(model.buttons.recreate)
    }

    @Test
    fun `button states per entry`() {
        val model = model(world("broken", kind = WorldSummary.Kind.BROKEN), world("link", kind = WorldSummary.Kind.LINK), world("locked", locked = true))
        model.selectRow(0)
        assertEquals("recover_world.button", model.buttons.play)
        assertTrue(model.buttons.playActive)
        assertFalse(model.buttons.edit)
        assertTrue(model.buttons.delete)
        model.selectRow(1)
        assertEquals("symlink_warning.more_info", model.buttons.play)
        model.selectRow(2)
        assertFalse(model.buttons.playActive)
        assertTrue(model.buttons.delete)
    }

    @Test
    fun `a click on the icon opens, a double click on a locked world only selects`() {
        val current = world("a")
        val locked = world("b", locked = true)
        val model = model(current, locked)
        assertSame(current, model.click(0, onIcon = true, double = false))
        assertSame(current, model.selected)
        assertNull(model.click(0, onIcon = false, double = false))
        assertSame(current, model.click(0, onIcon = false, double = true))
        assertNull(model.click(1, onIcon = false, double = true))
        assertSame(locked, model.selected)
    }

    @Test
    fun `rows under the pointer`() {
        val model = model(world("a"), world("b"))
        assertEquals(0, model.rowAt(78, 2, 78))
        assertEquals(1, model.rowAt(347, 38, 78))
        assertNull(model.rowAt(348, 38, 78))
        assertNull(model.rowAt(100, 74, 78))
    }

    @Test
    fun `resize keeps the selection and clamps the scroll`() {
        val model = model(*Array(5) { world("w$it") })
        model.scroll = 53.0
        model.selectRow(4)
        model.height = 200
        model.resize()
        assertEquals(0.0, model.scroll)
        assertEquals("w4", model.selected?.folder)
    }

    @Test
    fun `selecting a row cut off at the bottom scrolls it into view`() {
        val model = model(*Array(5) { world("w$it") })
        model.selectRow(3)
        assertEquals(36.0 * 4 + 2 + 2 - 131, model.scroll)
    }
}
