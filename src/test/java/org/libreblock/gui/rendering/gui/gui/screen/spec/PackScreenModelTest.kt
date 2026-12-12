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
import org.libreblock.assets.pack.FormatRange
import org.libreblock.assets.pack.Pack
import org.libreblock.assets.pack.PackFormat
import org.libreblock.assets.pack.PackMetadata
import org.libreblock.assets.pack.PackPosition
import org.libreblock.assets.pack.PackRepository
import org.libreblock.assets.pack.PackSelectionModel
import org.libreblock.assets.pack.PackSource
import org.libreblock.assets.pack.PackSourceProvider
import org.libreblock.assets.pack.PackSources
import org.libreblock.gui.rendering.gui.gui.screen.spec.PackScreenModel.Keys
import org.libreblock.gui.rendering.gui.gui.screen.spec.PackScreenSpec.Controls
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Row, focus and scroll test vectors of spec ui/pack-selection. */
class PackScreenModelTest {
    private val packs = ArrayList<Pack>()
    private val repository = PackRepository(listOf(PackSourceProvider { consumer -> packs.forEach(consumer) }))
    private val vanilla = PackSources.vanilla { throw UnsupportedOperationException() }
    private val server = Pack("server/00000000/x", "s", PackSource.SERVER, true, PackPosition.TOP, true, null, COMPATIBLE) { throw UnsupportedOperationException() }
    private var keys = false

    /** A model on a [width] by [height] GUI; [selected] lists the selected column top first. */
    private fun model(selected: List<Pack>, available: List<Pack> = emptyList(), width: Int = 427, height: Int = 240): PackScreenModel {
        packs.clear()
        packs += selected
        packs += available
        repository.refresh()
        repository.select(selected.asReversed().map { it.id })
        val model = PackScreenModel(PackSelectionModel(repository)) { Pair(it.id, "") }
        model.keyboard = { keys }
        model.available.left = PackScreenSpec.availableLeft(width)
        model.selected.left = PackScreenSpec.selectedLeft(width)
        model.available.height = PackScreenSpec.listHeight(height)
        model.selected.height = PackScreenSpec.listHeight(height)
        return model
    }

    private fun folders(count: Int, name: (Int) -> String = { "file/p$it" }) = List(count) { folder(name(it)) }

    private fun ids(list: PackList) = list.rows.drop(1).map { it.pack!!.id }

    private fun PackScreenModel.press(list: PackList, row: Int, control: Controls): Boolean {
        val (x, y) = when (control) {
            Controls.SELECT -> Pair(5, 5)
            Controls.UNSELECT -> Pair(5, 20)
            Controls.MOVE_UP -> Pair(20, 5)
            Controls.MOVE_DOWN -> Pair(20, 20)
        }
        return press(list, list.iconLeft + x, list.top(row + 1) + 2 + y)
    }

    private fun PackScreenModel.focusPackRow(list: PackList, row: Int) {
        keys = true
        lost(list)
        list.selected = null
        enter(list, false)
        repeat(row + 1) { assertTrue(arrow(list, Keys.DOWN)) }
        assertSame(list.rows[row + 1], list.focused)
    }

    @Test
    fun `controls per row`() {
        val a = folder("file/a")
        val b = folder("file/b")
        val c = folder("file/c")
        val model = model(listOf(server, b, vanilla), listOf(a, c))
        assertEquals(listOf(server.id, "file/b", "vanilla"), ids(model.selected))
        assertEquals(listOf("file/a", "file/c"), ids(model.available))
        assertFalse(model.showsControls(model.selected, model.selected.rows[1], model.selected.rows[1]))
        assertTrue(model.showsControls(model.selected, model.selected.rows[2], model.selected.rows[2]))
        assertFalse(model.showsControls(model.selected, model.selected.rows[2], null))
        assertFalse(model.showsControls(model.selected, model.selected.rows[0], model.selected.rows[0]))
        assertEquals(listOf(Controls.UNSELECT, Controls.MOVE_DOWN), model.controls(model.selected, b))
        assertEquals(listOf(Controls.MOVE_UP), model.controls(model.selected, vanilla))
        assertEquals(listOf(Controls.SELECT), model.controls(model.available, a))

        model.select(a)
        assertEquals(listOf(server.id, "file/a", "file/b", "vanilla"), ids(model.selected))
        assertEquals(listOf(Controls.UNSELECT, Controls.MOVE_DOWN), model.controls(model.selected, a))
        assertEquals(listOf(Controls.UNSELECT, Controls.MOVE_UP, Controls.MOVE_DOWN), model.controls(model.selected, b))
        assertEquals(listOf("file/c"), ids(model.available))
        assertEquals(listOf("vanilla", "file/b", "file/a", server.id), repository.selectedIds)

        model.unselect(b)
        assertEquals(listOf("file/b", "file/c"), ids(model.available))
        assertEquals(listOf(server.id, "file/a", "vanilla"), ids(model.selected))
        assertEquals(listOf("vanilla", "file/a", server.id), repository.selectedIds)
    }

    @Test
    fun `the keys move a fixed and required row`() {
        val model = model(listOf(server, folder("file/a"), vanilla))
        model.focusPackRow(model.selected, 0)
        assertFalse(model.showsControls(model.selected, model.selected.rows[1], null))
        assertTrue(model.key(model.selected, Keys.DOWN, true))
        assertEquals(listOf("file/a", server.id, "vanilla"), ids(model.selected))
        assertSame(server, model.selected.focused?.pack)
        assertSame(model.selected.focused, model.selected.selected)
        assertSame(model.selected.rows[2], model.selected.focused)
        assertTrue(model.key(model.selected, Keys.ENTER, false))
        assertEquals(listOf("file/a", server.id, "vanilla"), ids(model.selected))
    }

    @Test
    fun `the keys reorder the available column`() {
        val model = model(listOf(vanilla), folders(3))
        model.focusPackRow(model.available, 0)
        assertTrue(model.key(model.available, Keys.DOWN, true))
        assertEquals(listOf("file/p1", "file/p0", "file/p2"), ids(model.available))
        assertTrue(model.key(model.available, Keys.UP, true))
        assertTrue(model.key(model.available, Keys.UP, true))
        assertEquals(listOf("file/p0", "file/p1", "file/p2"), ids(model.available))
        assertFalse(model.key(model.available, Keys.UP, false))
    }

    @Test
    fun `a move uses the unfiltered column`() {
        val model = model(listOf(folder("file/xa"), folder("file/b"), folder("file/xc"), vanilla))
        model.search = "x"
        assertEquals(listOf("file/xa", "file/xc"), ids(model.selected))
        assertTrue(model.press(model.selected, 1, Controls.MOVE_UP))
        assertEquals(listOf("file/xa", "file/xc", "file/b", "vanilla"), model.columns.selected.map { it.id })
        assertEquals(listOf("file/xa", "file/xc"), ids(model.selected))
        assertTrue(model.press(model.selected, 1, Controls.MOVE_UP))
        assertEquals(listOf("file/xc", "file/xa", "file/b", "vanilla"), model.columns.selected.map { it.id })
        assertEquals(listOf("file/xc", "file/xa"), ids(model.selected))
    }

    @Test
    fun `a mouse select leaves the focus on the pressed list and the next pack under the pointer`() {
        val model = model(listOf(vanilla), folders(3))
        val focused = ArrayList<PackList>()
        model.onFocus = { focused += it }
        assertTrue(model.press(model.available, 0, Controls.SELECT))
        assertEquals("file/p0", model.selected.selected?.pack?.id)
        assertEquals(PackScreenModel.GREY, model.outline(model.selected, model.selected.selected!!, null, true))
        assertFalse(model.showsControls(model.selected, model.selected.selected!!, null))
        assertSame(model.available, model.focus)
        assertSame(model.available, focused.last())
        assertNull(model.available.selected)
        assertNull(model.available.focused)
        assertNull(model.selected.focused)
        assertEquals("file/p1", model.available.rows[1].pack?.id)
        assertTrue(model.press(model.available, 0, Controls.SELECT))
        assertEquals(listOf("file/p1", "file/p0", "vanilla"), ids(model.selected))

        assertFalse(model.key(model.available, Keys.ENTER, false))
        assertEquals(listOf("file/p2"), ids(model.available))
    }

    @Test
    fun `a keyboard select moves the focus with the pack`() {
        val model = model(listOf(vanilla), folders(3))
        model.focusPackRow(model.available, 0)
        assertEquals(PackScreenModel.WHITE, model.outline(model.available, model.available.focused!!, null, false))
        assertTrue(model.key(model.available, Keys.ENTER, false))
        assertEquals(listOf("file/p0", "vanilla"), ids(model.selected))
        assertSame(model.selected, model.focus)
        assertSame(model.selected.rows[1], model.selected.focused)
        assertEquals(PackScreenModel.WHITE, model.outline(model.selected, model.selected.rows[1], null, false))
        assertTrue(model.showsControls(model.selected, model.selected.rows[1], null))
        assertNull(model.available.focused)
    }

    @Test
    fun `a no action press focuses and selects the row`() {
        val model = model(listOf(vanilla), folders(3))
        assertTrue(model.press(model.available, 36, 66))
        assertSame(model.available.rows[1], model.available.selected)
        assertSame(model.available.rows[1], model.available.focused)
        assertEquals(listOf("file/p0", "file/p1", "file/p2"), ids(model.available))
        assertTrue(model.press(model.available, 10, 53))
        assertSame(model.available.rows[0], model.available.selected)
        assertFalse(model.press(model.available, 197, 66))
        assertFalse(model.press(model.available, 10, 180))
        assertTrue(model.press(model.selected, model.selected.iconLeft + 5, 66 + 20))
        assertEquals(listOf("vanilla"), ids(model.selected))
        assertSame(model.selected.rows[1], model.selected.focused)
        assertNull(model.available.focused)
        assertSame(model.available.rows[0], model.available.selected)
        assertEquals(PackScreenModel.GREY, model.outline(model.available, model.available.rows[0], null, true))
        assertEquals(PackScreenModel.GREY, model.outline(model.available, model.available.rows[1], model.available.rows[1], true))
        assertNull(model.outline(model.available, model.available.rows[1], model.available.rows[1], false))
    }

    @Test
    fun `a move up above the visible area scrolls to the partial maximum`() {
        val model = model(folders(10))
        model.selected.scrollTo(100.0)
        assertEquals(72, model.selected.top(4))
        assertTrue(model.press(model.selected, 3, Controls.MOVE_UP))
        assertEquals("file/p3", model.selected.rows[3].pack?.id)
        assertEquals(0.0, model.selected.scroll)
        assertEquals(136, model.selected.top(3))
        assertSame(model.selected.rows[3], model.selected.focused)
    }

    @Test
    fun `an unselect into a scrolled available list`() {
        val extra = folder("file/a")
        val model = model(listOf(extra, vanilla), folders(10))
        model.available.scrollTo(219.0)
        assertEquals(219.0, model.available.scroll)
        assertTrue(model.press(model.selected, 0, Controls.UNSELECT))
        assertEquals(11, model.available.packs)
        assertSame(extra, model.available.rows[1].pack)
        assertEquals(0.0, model.available.scroll)
        assertEquals(64, model.available.top(1))
    }

    @Test
    fun `a keyboard move down scrolls the row to the bottom margin`() {
        val model = model(folders(10))
        model.focusPackRow(model.selected, 2)
        assertEquals(0.0, model.selected.scroll)
        assertTrue(model.key(model.selected, Keys.DOWN, true))
        assertEquals("file/p2", model.selected.rows[4].pack?.id)
        assertEquals(3.0, model.selected.scroll)
        assertEquals(169, model.selected.top(4))
        assertEquals(205, model.selected.top(4) + 36)
    }

    @Test
    fun `a mouse move down inside the content box keeps the scroll`() {
        val model = model(folders(10))
        assertTrue(model.press(model.selected, 2, Controls.MOVE_DOWN))
        assertEquals("file/p2", model.selected.rows[4].pack?.id)
        assertEquals(172, model.selected.top(4))
        assertEquals(0.0, model.selected.scroll)
    }

    @Test
    fun `a move up at the maximum scroll of a tall list`() {
        val model = model(folders(12), width = 854, height = 480)
        model.selected.scrollTo(51.0)
        assertEquals(51.0, model.selected.scroll)
        assertEquals(49, model.selected.top(2))
        assertTrue(model.press(model.selected, 1, Controls.MOVE_UP))
        assertEquals("file/p1", model.selected.rows[1].pack?.id)
        assertEquals(0.0, model.selected.scroll)
        assertEquals(64, model.selected.top(1))
    }

    @Test
    fun `a filtered move runs both passes`() {
        val shown = setOf(0, 2, 4, 8, 9)
        val model = model(folders(10) { if (it in shown) "file/p${it}x" else "file/p$it" })
        model.search = "x"
        assertEquals(5, model.selected.packs)
        model.selected.scrollTo(20.0)
        assertEquals(152, model.selected.top(4))
        assertTrue(model.press(model.selected, 3, Controls.MOVE_UP))
        assertEquals(listOf(0, 1, 2, 3, 4, 5, 6, 8, 7, 9), model.columns.selected.map { it.id.removePrefix("file/p").removeSuffix("x").toInt() })
        assertEquals(listOf("file/p0x", "file/p2x", "file/p4x", "file/p8x", "file/p9x"), ids(model.selected))
        assertEquals(3.0, model.selected.scroll)
        assertEquals(169, model.selected.top(4))
    }

    @Test
    fun `the keys reach a selected row without focus after a scroll bar press`() {
        val a = folder("file/a")
        val model = model(folders(4), listOf(a))
        assertTrue(model.press(model.available, 0, Controls.SELECT))
        assertSame(a, model.selected.rows[1].pack)
        assertEquals(5, model.selected.packs)
        assertTrue(model.selected.canScroll)
        assertEquals(PackScreenModel.GREY, model.outline(model.selected, model.selected.rows[1], null, true))
        assertTrue(model.press(model.selected, model.selected.barLeft + 2, 100))
        assertTrue(model.selected.dragging)
        assertSame(model.selected, model.focus)
        assertNull(model.selected.focused)
        assertEquals(PackScreenModel.GREY, model.outline(model.selected, model.selected.rows[1], null, true))

        assertTrue(model.key(model.selected, Keys.DOWN, true))
        assertSame(a, model.selected.rows[2].pack)
        assertSame(model.selected.rows[2], model.selected.focused)
        assertEquals(PackScreenModel.WHITE, model.outline(model.selected, model.selected.rows[2], null, true))

        model.lost(model.selected)
        model.gained(model.selected)
        assertNull(model.selected.focused)
        assertTrue(model.key(model.selected, Keys.ENTER, false))
        assertEquals(listOf("file/a"), ids(model.available))
        assertSame(model.available, model.focus)
        assertSame(model.available.rows[1], model.available.focused)
        assertSame(model.available.rows[1], model.available.selected)
    }

    @Test
    fun `a scroll bar press needs a scrolling list`() {
        val model = model(folders(3))
        assertFalse(model.press(model.selected, model.selected.barLeft + 2, 180))
        assertNull(model.focus)
    }

    @Test
    fun `required rows and the title row`() {
        val model = model(listOf(folder("file/a"), vanilla))
        model.focusPackRow(model.selected, 1)
        assertTrue(model.key(model.selected, Keys.ENTER, false))
        assertEquals(listOf("file/a", "vanilla"), ids(model.selected))
        assertFalse(model.key(model.selected, Keys.LEFT, false))

        model.lost(model.selected)
        model.selected.selected = null
        model.enter(model.selected, false)
        assertSame(model.selected.rows[0], model.selected.focused)
        assertFalse(model.key(model.selected, Keys.ENTER, false))
        assertFalse(model.key(model.selected, Keys.DOWN, true))
        assertTrue(model.arrow(model.selected, Keys.DOWN))
        assertSame(model.selected.rows[1], model.selected.focused)
    }

    @Test
    fun `focus traversal inside a list`() {
        val model = model(listOf(vanilla), folders(3))
        keys = true
        model.enter(model.available, false)
        assertSame(model.available.rows[0], model.available.focused)
        model.lost(model.available)
        assertNull(model.available.focused)
        assertSame(model.available.rows[0], model.available.selected)
        model.available.selected = null
        model.enter(model.available, true)
        assertSame(model.available.rows[3], model.available.focused)
        assertTrue(model.arrow(model.available, Keys.UP))
        assertSame(model.available.rows[2], model.available.selected)
        model.lost(model.available)
        model.enter(model.available, false)
        assertSame(model.available.rows[2], model.available.focused)
        assertTrue(model.arrow(model.available, Keys.DOWN))
        assertFalse(model.arrow(model.available, Keys.DOWN))
        assertNull(model.available.focused)
        assertNull(model.available.selected)
        model.enter(model.available, false)
        assertFalse(model.arrow(model.available, Keys.UP))
        model.enter(model.available, false)
        assertFalse(model.arrow(model.available, Keys.RIGHT))
        assertNull(model.available.selected)
    }

    @Test
    fun `search`() {
        fun shown(search: String) = PackSelectionModel.matches(search, "file/Stone Age.zip", "Stone Age.zip", "Rough textures")
        assertTrue(shown("STONE"))
        assertTrue(shown("file/"))
        assertTrue(shown("rough"))
        assertTrue(shown("   "))
        assertTrue(shown(""))
        assertFalse(shown(" zip"))
        assertFalse(PackSelectionModel.matches("built-in", "programmer_art", "Programmer Art", "The old look"))
    }

    @Test
    fun `a search change clears the selected rows and clamps the scroll`() {
        val model = model(listOf(vanilla), folders(10) { if (it < 2) "file/x$it" else "file/p$it" })
        model.focusPackRow(model.available, 9)
        assertEquals(219.0, model.available.scroll)
        model.search = "X"
        assertEquals(listOf("file/x0", "file/x1"), ids(model.available))
        assertEquals(listOf(), ids(model.selected))
        assertEquals(1, model.selected.rows.size)
        assertNull(model.available.selected)
        assertEquals(0.0, model.available.scroll)
        model.search = " "
        assertEquals(10, model.available.packs)
    }

    @Test
    fun `an incompatible pack asks first`() {
        val old = folder("file/old", OLD)
        val model = model(listOf(vanilla), listOf(old))
        val asked = ArrayList<Pack>()
        model.onIncompatible = { asked += it }
        assertTrue(model.press(model.available, 0, Controls.SELECT))
        assertEquals(listOf(old), asked)
        assertEquals(listOf("file/old"), ids(model.available))
        assertSame(model.available.rows[1], model.available.focused)
        assertSame(model.available.rows[1], model.available.selected)

        model.select(old)
        assertEquals(listOf("file/old", "vanilla"), ids(model.selected))
        assertSame(model.selected, model.focus)
        assertSame(model.selected.rows[1], model.selected.focused)

        model.unselect(old)
        assertEquals(1, asked.size)
        model.focusPackRow(model.available, 0)
        assertTrue(model.key(model.available, Keys.ENTER, false))
        assertEquals(2, asked.size)
        assertEquals(listOf("file/old"), ids(model.available))
    }

    @Test
    fun `selecting high contrast reports the toggle`() {
        val contrast = folder(PackSources.HIGH_CONTRAST)
        val model = model(listOf(vanilla), listOf(contrast))
        val toggles = ArrayList<Pair<String, Boolean>>()
        model.onToggle = { pack, selected -> toggles += Pair(pack.id, selected) }
        model.select(contrast)
        model.unselect(contrast)
        model.unselect(vanilla)
        assertEquals(listOf(Pair(PackSources.HIGH_CONTRAST, true), Pair(PackSources.HIGH_CONTRAST, false)), toggles)
    }

    @Test
    fun `a refresh keeps the selected rows and leaves a stale focused row`() {
        val a = folder("file/a")
        val b = folder("file/b")
        val model = model(listOf(b, vanilla), listOf(a, folder("file/c")))
        model.focusPackRow(model.available, 0)
        packs.clear()
        packs += listOf(folder("file/b"), vanilla, folder("file/c"), folder("file/d"))
        model.refresh()
        assertEquals(listOf("file/c", "file/d"), ids(model.available))
        assertSame(b, model.selected.rows[1].pack)
        assertNull(model.available.selected)
        assertSame(a, model.available.focused?.pack)
        assertNull(model.outline(model.available, model.available.rows[1], null, true))

        assertTrue(model.key(model.available, Keys.ENTER, false))
        assertEquals(listOf("file/a", "file/b", "vanilla"), ids(model.selected))
        assertSame(model.selected.rows[1], model.selected.focused)
        model.refresh()
        assertEquals(listOf("file/b", "vanilla"), ids(model.selected))
    }

    @Test
    fun `arrows from a stale row`() {
        val model = model(listOf(vanilla), folders(3))
        model.focusPackRow(model.available, 1)
        model.refresh()
        assertTrue(model.arrow(model.available, Keys.DOWN))
        assertSame(model.available.rows[0], model.available.focused)
        model.refresh()
        assertTrue(model.arrow(model.available, Keys.UP))
        assertSame(model.available.rows[3], model.available.focused)
    }

    @Test
    fun `a refresh drops selected packs that left the folder`() {
        val a = folder("file/a")
        val model = model(listOf(a, folder("file/b"), vanilla))
        packs.remove(a)
        model.refresh()
        assertEquals(listOf("file/b", "vanilla"), ids(model.selected))
        assertEquals(listOf(), ids(model.available))
    }

    companion object {
        private val COMPATIBLE = PackMetadata("d", FormatRange(PackFormat.GAME, PackFormat.GAME))
        private val OLD = PackMetadata("d", FormatRange.ofMajors(46, 46))

        fun folder(id: String, metadata: PackMetadata = COMPATIBLE) = Pack(id, id.removePrefix("file/"), PackSource.FOLDER, false, PackPosition.TOP, false, null, metadata) { throw UnsupportedOperationException() }
    }
}
