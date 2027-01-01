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

package org.libreblock.protocol.via

import com.viaversion.viaversion.api.data.item.ItemHasher
import com.viaversion.viaversion.api.minecraft.item.DataItem
import org.libreblock.data.container.Container
import org.libreblock.data.container.Container.Companion.PICKUP
import org.libreblock.data.container.Container.Companion.PICKUP_ALL
import org.libreblock.data.container.Container.Companion.QUICK_MOVE
import org.libreblock.data.container.Container.Companion.SWAP
import org.libreblock.data.container.Container.Companion.THROW
import org.libreblock.data.container.ContainerClicks
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.creative.CreativeTestUtil.stack
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.gui.elements.items.RawItemElement
import org.libreblock.gui.rendering.models.item.ItemStackComponents
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.protocol.protocol.buffers.play.writeHashedSlot
import org.libreblock.protocol.via.OldTable.Companion.CURSOR
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.Assert.expectThrows
import org.testng.annotations.Test

/**
 * Clicks of the clients before 1.13 on a crafting result (spec inventory/old-crafting-clicks), and on other slots as far as real servers were measured.
 * Table slots: 0 result, 1 to 9 grid, 10 to 36 main, 37 to 45 hotbar.
 */
@Test(groups = ["container", "network"])
class OldCraftingClicksTest {
    private val book = "387 1 {BOOK}"
    private val copies = "387 2 {BOOK,generation:1}"
    private fun books(count: Int) = "387 $count {BOOK}"

    private fun each(vararg protocols: Int, size: Int = 9, creative: Boolean = true, test: OldTable.() -> Unit) {
        for (protocol in protocols) OldTable(protocol, size, creative).test()
    }

    fun `the result is worked out at once, on 1_12 the server tells it`() {
        each(47, 110, 316) {
            put("17")
            shows(0 to "5 4")
        }
        each(340) {
            put("17")
            shows(0 to null)
            tell(0, "5 4")
            shows(0 to "5 4")
            put()
            shows(0 to "5 4") // the old one stays until the server tells
            tell(0, null)
            shows(0 to null)
        }
    }

    fun `a take makes the next result at once, on 1_12 when the server tells it`() {
        each(47, 110, 316) {
            put("17 3")
            click(0, names = "5 4")
            shows(CURSOR to "5 4", 1 to "17 2", 0 to "5 4")
        }
        each(340) {
            put("17 3")
            tell(0, "5 4")
            click(0, names = "5 4")
            shows(CURSOR to "5 4", 1 to "17 2", 0 to null)
            click(0, names = null)
            shows(CURSOR to "5 4", 1 to "17 2")
            tell(0, "5 4")
            click(0, names = "5 4")
            shows(CURSOR to "5 8", 1 to "17", 0 to null)
        }
    }

    fun `the old result of 1_12 can be clicked until the server tells the next`() = each(340) {
        put("17", "17")
        tell(0, "5 4")
        tell(20, "3")
        ContainerClicks.click(menu, 20, 0, PICKUP)
        ContainerClicks.click(menu, 2, 0, PICKUP)
        named()
        shows(0 to "5 4", CURSOR to "17")
        click(0, names = "5 4")
        shows(CURSOR to "17", 0 to "5 4")
    }

    fun `a full cursor takes nothing`() = each(47, 110, 316, 340) {
        put("17")
        tell(0, "5 4")
        menu.floating = arrive(OldTable.item("5 62"))
        click(0, names = "5 4")
        shows(CURSOR to "5 62", 0 to "5 4", 1 to "17")
    }

    /** Measured on 1.8.9, 1.9.4, 1.11.2 and 1.12.2: sticks have one kind, planks have six. */
    fun `a damage its kind does not have keeps no stack apart`() {
        each(47, 110, 316, 340) {
            put("5", null, null, "5")
            tell(0, "280 4")
            menu.floating = arrive(OldTable.item("280:5"))
            click(0, names = "280 4")
            shows(CURSOR to "280:5 5", 1 to null, 4 to null)
        }
        each(47, 110, 316, 340) {
            put("17")
            tell(0, "5 4")
            menu.floating = arrive(OldTable.item("5:1"))
            click(0, names = "5 4")
            shows(CURSOR to "5:1", 0 to "5 4", 1 to "17")
        }
        each(47, 110, 316, 340) {
            for ((slot, item) in listOf(37 to "280:5 3", 38 to "5:1 3", 39 to "358:1", 10 to "280", 11 to "5", 12 to "358:2")) tell(slot, item)
            for (slot in 10..12) ContainerClicks.click(menu, slot, 0, QUICK_MOVE)
            named()
            shows(37 to "280:5 4", 38 to "5:1 3", 39 to "358:1", 40 to "5", 41 to "358:2", 10 to null)
            click(37, names = "280:5 4")
            tell(38, "280")
            click(38, names = "280") // the cursor has to be the same
            shows(38 to "280:5 4", CURSOR to "280")
        }
    }

    fun `a shift click crafts on, on 1_12 once`() {
        each(47, 110, 316) {
            put("17 3")
            click(0, mode = QUICK_MOVE, names = "5 4")
            shows(45 to "5 12", 0 to null, 1 to null)
        }
        for (logs in listOf(1, 3)) each(340) {
            put("17 $logs")
            tell(0, "5 4")
            click(0, mode = QUICK_MOVE, names = null)
            shows(45 to "5 4", 0 to null, 1 to if (logs == 1) null else "17 2")
        }
    }

    fun `a shift click without room does nothing`() = each(47, 110, 316, 340) {
        put("17")
        tell(0, "5 4")
        full()
        click(0, mode = QUICK_MOVE, names = null)
        shows(0 to "5 4", 1 to "17")
    }

    /** The rest is made again before 1.12, and stays there until the server tells the next. */
    fun `a result that fits in part`() {
        each(47, 110, 316) {
            put("17 2")
            tell(20, "5 62")
            full()
            click(0, mode = QUICK_MOVE, names = "5 4")
            shows(20 to "5 64", 1 to "17", 0 to "5 4")
        }
        each(340) {
            put("17 2")
            tell(0, "5 4")
            tell(20, "5 62")
            full()
            click(0, mode = QUICK_MOVE, names = "5 4")
            shows(20 to "5 64", 1 to "17", 0 to "5 2")
            tell(0, "5 4")
            shows(0 to "5 4")
        }
    }

    /** Measured on 1.8.9, 1.9, 1.9.4, 1.10.2, 1.11.2 and 1.12.2. */
    fun `the key of a taken hotbar slot takes a result on 1_8 only`() {
        each(47) {
            put("17 2")
            tell(38, "3")
            full(20)
            click(0, 1, SWAP, names = null)
            shows(38 to "5 4", 20 to "3", 1 to "17", 0 to "5 4")
            click(0, 1, SWAP, names = null) // no room any more
            shows(38 to "5 4", 1 to "17", 0 to "5 4")
        }
        each(47) { // what was there goes onto the same first, but a free slot has to be there
            put("17 2")
            tell(21, "3 62")
            tell(38, "3 5")
            full(20)
            click(0, 1, SWAP, names = null)
            shows(38 to "5 4", 21 to "3 64", 20 to "3 3", 1 to "17")
        }
        each(107, 110, 210, 316, 340) {
            put("17 2")
            tell(0, "5 4")
            tell(38, "3")
            click(0, 1, SWAP, names = null)
            shows(38 to "3", 20 to null, 1 to "17 2", 0 to "5 4")
        }
    }

    fun `a key or the drop key takes one result`() {
        each(47, 110, 316, 340) {
            put("17 2")
            tell(0, "5 4")
            click(0, 1, SWAP, names = null)
            shows(38 to "5 4", 1 to "17", 0 to if (protocol < 335) "5 4" else null)
        }
        for (button in 0..1) each(47, 110, 316, 340) {
            put("17 2")
            tell(0, "5 4")
            click(0, button, THROW, names = null)
            shows(1 to "17", 0 to if (protocol < 335) "5 4" else null)
        }
    }

    /** Keys as well: the server may know a result this client does not, and the other way round. */
    fun `a click on no result is sent and names nothing`() = each(47, 110, 316, 340) {
        for ((button, mode) in listOf(0 to PICKUP, 1 to PICKUP, 0 to QUICK_MOVE, 1 to SWAP)) click(0, button, mode, names = null)
        ContainerClicks.click(menu, 0, 0, THROW)
        assertEquals(named().size, 0)
    }

    fun `gathering leaves the result but takes from the grid`() = each(47, 110, 316, 340) {
        put("17 3")
        tell(0, "5 4")
        tell(20, "5")
        tell(2, "5 3")
        tell(0, "5 4")
        ContainerClicks.click(menu, 20, 0, PICKUP)
        named()
        click(20, mode = PICKUP_ALL, names = null)
        shows(CURSOR to "5 4", 2 to null, 1 to "17 3")
    }

    fun `the creative copy of a result leaves the grid`() = each(47, 110, 316, 340) {
        put("17 3")
        tell(0, "5 4")
        click(0, 2, Container.CLONE, names = null)
        shows(CURSOR to "5 64", 0 to "5 4", 1 to "17 3")
    }

    /** The cells come behind the result in the contents. */
    fun `the client's own result overrides the one in full contents, a single one stays until the next cell`() {
        each(47, 110, 316) {
            contents(0 to "3", 1 to "17 2")
            shows(0 to "5 4", 1 to "17 2")
            tell(0, "3")
            tell(20, "4")
            shows(0 to "3")
            click(0, names = "3")
            shows(CURSOR to "3", 0 to "5 4", 1 to "17")
        }
        each(340) {
            contents(0 to "3", 1 to "17 2")
            shows(0 to "3")
            contents(1 to "17 2")
            shows(0 to null)
        }
    }

    /** No grid fits two recipes that exist, so the order does not show in what is made. */
    fun `recipes are tried in the order of the version`() {
        fun Any.value(name: String) = javaClass.getDeclaredField(name).apply { isAccessible = true }.get(this)
        for (protocol in listOf(47, 110, 316, 340)) {
            ViaTranslation.prepare(protocol)
            val rules = ((OldRecipes.value("releases") as Map<*, *>)[protocol]!!.value("rules") as List<*>).map { it!! }
            val special = rules.withIndex().filter { it.value.javaClass.simpleName == "Special" }.map { (index, rule) -> index to rule.value("recipe") as OldSpecialRecipes.Recipe }
            assertEquals(special.size, 11)
            if (protocol == 340) {
                assertEquals(special, OldSpecialRecipes.ALL.withIndex().map { it.index to it.value })
                continue
            }
            val ordinary = rules.withIndex().filter { it.value.javaClass.simpleName == "Recipe" }.map { (index, rule) ->
                val width = rule.value("width") as Int
                Triple(index, width != 0, if (width != 0) width * rule.value("height") as Int else (rule.value("inputs") as List<*>).size)
            }
            assertEquals(ordinary, ordinary.sortedWith(compareBy({ !it.second }, { -it.third })), "$protocol")
            for ((index, recipe) in special) for ((other, shaped, size) in ordinary) {
                if (shaped && size != recipe.size) assertEquals(index < other, size < recipe.size, "$protocol ${recipe.size} $size")
                if (!shaped && size < recipe.size) assertTrue(index < other)
            }
        }
    }

    // maps

    private fun around(map: String, paper: Int = 1) = Array<String?>(9) { if (it == 4) map else "339 $paper" }

    private fun mark(protocol: Int) = if (protocol == 47) "map_is_scaling:1b" else "map_scale_direction:1"

    /** A table with map 5 of the scale 0 and as many papers in each cell; on 1.12 the server tells the result. */
    private fun OldTable.map(maps: Int = 1, papers: Int = 1): String {
        session.world.maps.getOrCreate(5, 0, false)
        put(*around("358:5 $maps", papers))
        val enlarged = "358:5 1 {${mark(protocol)}}"
        if (protocol >= 335) tell(0, enlarged)
        shows(0 to enlarged)
        return enlarged
    }

    fun `a clicked map gets the number 0 and is named with its old one`() = each(47, 107, 110, 210, 316, 340) {
        val enlarged = map()
        click(0, names = enlarged)
        shows(CURSOR to if (protocol == 47) "358 1 {map_is_scaling:1b}" else "358 1 {}", 0 to null, *Array(9) { it + 1 to null })
        assertEquals(session.world.maps[0]!!.scale, 1.toByte())
        assertTrue(session.world.maps[0]!!.decorations.isEmpty())
        val held = if (protocol == 47) "358 1 {map_is_scaling:1b}" else "358 1 {}"
        click(20, names = null)
        click(20, names = held) // the server has another number and refuses; the contents correct it
    }

    /** Measured on 1.8.9, 1.9.4, 1.11.2 and 1.12.2. */
    fun `a map that joins others on the cursor gives all of them its number`() = each(47, 107, 110, 210, 316, 340) {
        val enlarged = map(2, 2)
        menu.floating = arrive(OldTable.item(enlarged))
        click(0, names = enlarged)
        shows(CURSOR to if (protocol == 47) "358 2 {map_is_scaling:1b}" else "358 2 {}", 5 to "358:5", 1 to "339")
    }

    /** Measured on 1.8.9, 1.9, 1.9.4, 1.10.2 and 1.11.2. */
    fun `a map moved by a shift click or a key`() {
        for ((button, mode) in listOf(0 to QUICK_MOVE, 8 to SWAP)) {
            each(47, 107, 110, 210) {
                val enlarged = map()
                click(0, button, mode, names = enlarged.takeIf { mode == QUICK_MOVE })
                shows(45 to enlarged, 0 to null, 5 to null)
            }
            each(316, 340) {
                map()
                click(0, button, mode, names = "358 1 {}".takeIf { mode == QUICK_MOVE && protocol == 316 })
                shows(45 to "358 1 {}", 0 to null, 5 to null)
            }
        }
    }

    fun `a dropped map names nothing`() = each(47, 110, 316, 340) {
        map()
        click(0, 0, THROW, names = null)
        shows(0 to null, 5 to null)
    }

    fun `several maps are enlarged on, on 1_12 once`() {
        each(47, 110) {
            val enlarged = map(2, 2)
            click(0, mode = QUICK_MOVE, names = enlarged)
            shows(45 to enlarged.replace("5 1", "5 2"), 5 to null)
        }
        each(316) {
            map(2, 2)
            click(0, mode = QUICK_MOVE, names = "358 1 {}")
            shows(45 to "358 2 {}", 5 to null)
        }
        each(340) {
            map(2, 2)
            click(0, mode = QUICK_MOVE, names = null)
            shows(45 to "358 1 {}", 5 to "358:5", 1 to "339")
        }
    }

    fun `a map without room gets its number all the same since 1_11`() {
        each(47, 110) {
            val enlarged = map()
            full()
            click(0, mode = QUICK_MOVE, names = null)
            shows(0 to enlarged, 5 to "358:5")
        }
        fun stuck(protocol: Int, test: OldTable.() -> Unit) = each(protocol) {
            map()
            full()
            click(0, mode = QUICK_MOVE, names = null)
            shows(0 to "358 1 {}", 5 to "358:5", 1 to "339")
            test()
        }
        for (protocol in listOf(316, 340)) {
            stuck(protocol) {
                click(0, names = "358 1 {}")
                shows(CURSOR to "358 1 {}", 5 to null)
            }
            stuck(protocol) {
                click(0, mode = QUICK_MOVE, names = null)
                shows(0 to "358 1 {}")
            }
            stuck(protocol) {
                click(20, 1, THROW, names = null)
                click(0, mode = QUICK_MOVE, names = "358 1 {}".takeIf { protocol == 316 })
                shows(20 to "358 1 {}", 5 to null)
            }
            stuck(protocol) {
                click(45, 1, THROW, names = null)
                click(0, 8, SWAP, names = null)
                shows(45 to "358 1 {}", 5 to null)
            }
            stuck(protocol) {
                click(0, 0, THROW, names = null)
                shows(0 to null, 5 to null)
            }
        }
        stuck(316) { // the next write to the grid makes the result again
            tell(1, "339 2")
            shows(0 to "358:5 1 {map_scale_direction:1}")
        }
    }

    /** The result is made from what is known at a write to a cell. What arrives of the map later makes none, an unknown one neither. */
    fun `an unknown map makes nothing until the next cell is written`() = each(47, 110, 316) {
        put(*around("358:5"))
        shows(0 to null)
        session.world.maps.getOrCreate(5, 0, false)
        tell(20, "3")
        shows(0 to null)
        tell(1, "339")
        shows(0 to "358:5 1 {${mark(protocol)}}")
        session.world.maps.blank(5, 4)
        shows(0 to "358:5 1 {${mark(protocol)}}")
        tell(1, "339")
        shows(0 to null)
    }

    fun `an unknown map on 1_12 is used by the rule for no recipe`() = each(340) {
        put(*around("358:5", 3))
        tell(0, "358:5 1 {map_scale_direction:1}")
        click(0, names = "358:5 1 {map_scale_direction:1}")
        shows(CURSOR to "358 1 {}", 5 to null, *(listOf(1, 2, 3, 4, 6, 7, 8, 9).map { it to "339 4" }).toTypedArray())
    }

    // grids without a recipe

    fun `a result of a grid without a recipe uses it in its own way`() {
        for (creative in listOf(false, true)) {
            each(47, creative = creative) {
                put("3", "3 5")
                tell(0, "264")
                click(0, names = "264")
                shows(CURSOR to "264", 1 to "3", 2 to "3 0", 37 to "3 4")
            }
            each(47, creative = creative) {
                put("2", "2 5")
                tell(0, "264")
                tell(20, "2 62")
                full()
                click(0, names = "264")
                shows(1 to "2", 2 to if (creative) "2 0" else "2 2", 20 to "2 64")
            }
            each(316, 340, creative = creative) {
                put("3", "3 2", "3 64")
                tell(0, "264")
                click(0, names = "264")
                shows(1 to null, 2 to "3 2", 3 to "3 126", 37 to null)
            }
        }
    }

    /** Measured on 1.12.2: nothing is made of a block with a damage its kind does not have, before 1.12 it counts where any kind does. */
    fun `a block with an odd damage has no recipe on 1_12`() {
        each(316) {
            put("42:5 3")
            click(0, names = "265 9")
            shows(1 to "42:5 2")
        }
        each(340) {
            put("42:5 3")
            tell(0, "264") // a server's own recipe
            click(0, names = "264")
            shows(1 to "42:5 4")
        }
    }

    // written books

    private fun OldTable.copying(books: Int, quills: Int = 3) {
        put(books(books), "386 $quills", "386 $quills")
        if (protocol >= 335) tell(0, copies)
        shows(0 to copies)
    }

    /** The left-over stack without items goes on making copies. */
    fun `copied books leave a stack of none on 1_8`() {
        for (creative in listOf(false, true)) each(47, creative = creative) {
            copying(5)
            click(0, names = copies)
            shows(CURSOR to copies, 37 to books(4), 1 to books(0), 2 to "386 2", 3 to "386 2", 0 to copies)
            repeat(2) { click(0, names = copies) }
            shows(CURSOR to "387 6 {BOOK,generation:1}", 1 to books(0), 2 to null, 3 to null, 0 to null)
        }
        each(47) {
            copying(1)
            click(0, names = copies)
            shows(1 to book, 2 to "386 2", 0 to copies)
        }
    }

    fun `copied books stay since 1_9, as measured`() = each(107, 110, 316, 340) {
        copying(5)
        click(0, names = copies)
        shows(CURSOR to copies, 1 to books(5), 2 to "386 2", 3 to "386 2", 37 to null, 0 to if (protocol < 335) copies else null)
    }

    fun `books left over on 1_8 without room`() {
        for (creative in listOf(false, true)) {
            each(47, creative = creative) {
                copying(5)
                tell(20, books(14))
                full()
                click(0, names = copies)
                shows(CURSOR to copies, 20 to books(16), 1 to if (creative) books(0) else books(2), 0 to copies)
            }
            each(47, creative = creative) {
                copying(5)
                full()
                click(0, names = copies)
                shows(CURSOR to copies, 1 to if (creative) books(0) else books(4), 0 to copies)
            }
        }
    }

    fun `a shift click copies all books on 1_8`() = each(47, creative = false) {
        copying(5)
        click(0, mode = QUICK_MOVE, names = copies)
        shows(45 to "387 6 {BOOK,generation:1}", 37 to books(4), 1 to books(0), 2 to null, 3 to null, 0 to null)
    }

    fun `a copy of a copy is not copied`() = each(47, 110, 316) {
        put("387 1 {BOOK,generation:2}", "386")
        shows(0 to null)
    }

    /** The copying recipe does not take it, so a server's own recipe uses it like anything else. */
    fun `a copy of a copy in another recipe is not kept`() = each(47, 110, 316, 340) {
        put("387 1 {BOOK,generation:2}", "386 2")
        tell(0, "3")
        click(0, names = "3")
        when (protocol) {
            47 -> shows(1 to "387 1 {BOOK,generation:2}", 2 to "386 0", 37 to "386")
            110 -> shows(1 to null, 2 to "386")
            else -> shows(1 to null, 2 to "386 2")
        }
    }

    /** A server's own recipe uses up what the copying recipes keep. */
    fun `a book or banner in another recipe is used up`() {
        each(110, 210) {
            put("387 2 {BOOK}", "264")
            tell(0, "3")
            click(0, names = "3")
            shows(1 to book, 2 to null)
            put("425:1 2 {BANNER}", "264")
            tell(0, "3")
            menu.floating = null
            click(0, names = "3")
            shows(1 to "425:1 1 {BANNER}", 2 to null)
        }
    }

    // leftovers

    /** Measured on 1.8.9, 1.9.4, 1.11.2 and 1.12.2, with the slot 39 selected. */
    fun `leftovers go to the selected slot and the off hand first since 1_9`() {
        fun leftovers(protocol: Int, selected: Boolean, hand: Boolean): List<Int> {
            val table = OldTable(protocol)
            val items = table.session.player.items
            items.hotbar = 3
            table.put("335", "335", "335", "353", "344", "353", "296", "296", "296")
            table.tell(0, "354")
            for (slot in listOfNotNull(13, 37, 40.takeIf { selected })) table.tell(slot, "325 3")
            if (hand) items.inventory.setInventoryItem(40, table.arrive(OldTable.item("325 3")))
            for (cell in 1..3) table.tell(cell, "335 2")
            table.tell(0, "354")
            table.click(0, names = "354")
            return listOf(13, 37, 40).map { table.menu[it]?.count ?: 0 } + (items.inventory.getInventoryItem(40)?.count ?: 0)
        }
        assertEquals(leftovers(47, selected = true, hand = false), listOf(3, 6, 3, 0))
        for (protocol in listOf(110, 316, 340)) {
            assertEquals(leftovers(protocol, selected = true, hand = true), listOf(3, 3, 6, 3), "$protocol")
            assertEquals(leftovers(protocol, selected = false, hand = true), listOf(3, 3, 0, 6), "$protocol")
            assertEquals(leftovers(protocol, selected = false, hand = false), listOf(3, 6, 0, 0), "$protocol")
        }
    }

    // other slots

    /** Measured on 1.8.9, 1.11.2 and 1.12.2: the whole stack as it was, on 1.12 only if some of it stays. */
    fun `a shift click names the stack before the first step`() {
        for (protocol in listOf(47, 316, 340)) {
            val all = protocol < 335
            fun moved(slot: Int, item: String, names: String?, rest: String?, vararg others: Pair<Int, String>, full: Boolean = false) = each(protocol) {
                for ((other, stack) in others) tell(other, stack)
                tell(slot, item)
                if (full) full()
                click(slot, mode = QUICK_MOVE, names = names)
                shows(slot to rest)
            }
            moved(10, "1 40", "1 40".takeIf { all }, null)
            moved(10, "1 40", "1 40".takeIf { all }, null, 37 to "1 10")
            moved(10, "1 40", "1 40".takeIf { all }, null, 37 to "1 50")
            moved(10, "1 40", "1 40", "1 26", 37 to "1 50", full = true)
            moved(10, "1 40", "1 40", "1 22", 37 to "1 50", 41 to "1 60", full = true)
            moved(10, "1 40", null, "1 40", full = true)
            moved(10, "268:5", "268:5".takeIf { all }, null)
            moved(10, "268:5 2", "268:5 2".takeIf { all }, null)
            moved(37, "1 40", "1 40".takeIf { all }, null)
        }
    }

    /** More than an item stacks to moves whole, measured on 1.8.9, 1.11.2 and 1.12.2. */
    fun `two swords in one slot move together`() = each(47, 316, 340) {
        tell(10, "268:5 2")
        ContainerClicks.click(menu, 10, 0, QUICK_MOVE)
        shows(10 to null, 37 to "268:5 2")
    }

    /** Measured on 1.8.9, 1.11.2 and 1.12.2: the second helmet moves in a second step. */
    fun `of two helmets one is put on since 1_9`() {
        each(47, size = 4) {
            tell(36, "306 2")
            click(36, mode = QUICK_MOVE, names = "306 2")
            shows(5 to "306 2", 36 to null)
        }
        each(316, 340, size = 4) {
            tell(36, "306 2")
            click(36, mode = QUICK_MOVE, names = "306 2")
            shows(5 to "306", 9 to "306", 36 to null)
        }
        each(47, 316, 340, size = 4) {
            tell(36, "306")
            click(36, mode = QUICK_MOVE, names = "306".takeIf { protocol < 335 })
            shows(5 to "306", 36 to null)
            click(5, mode = QUICK_MOVE, names = "306".takeIf { protocol < 335 })
            shows(5 to null, 9 to "306")
        }
    }

    // stacks without items

    /** What a slot and the cursor hold after a click, measured on 1.8.9. */
    fun `clicks with stacks of none or less`() {
        fun clicked(slot: String?, cursor: String?, button: Int, slotAfter: String?, cursorAfter: String?) = each(47) {
            tell(20, slot)
            menu.floating = arrive(OldTable.item(cursor))
            click(20, button, names = slot)
            shows(20 to slotAfter, CURSOR to cursorAfter)
        }
        for (count in listOf(0, -3)) {
            val none = "1 $count"
            for (button in 0..1) {
                clicked(none, null, button, null, none)
                clicked("3 7", none, button, none, "3 7")
            }
            clicked(null, none, 0, none, null)
            clicked(null, none, 1, null, none.takeIf { count < 0 })
            clicked("1 5", none, 0, "1 ${5 + count}", null)
            clicked("1 5", none, 1, "1 6", "1 ${count - 1}")
            clicked("1 64", none, 0, "1 ${64 + count}", null)
            clicked("1 64", none, 1, "1 64", none.takeIf { count < 0 })
            clicked("1 0", none, 1, "1 1", "1 ${count - 1}")
            each(47) {
                tell(20, none)
                click(20, mode = QUICK_MOVE, names = null)
                shows(20 to none)
                click(20, 3, SWAP, names = null)
                shows(20 to null, 40 to none)
                click(40, 0, THROW, names = null)
                shows(40 to null)
            }
            each(47) {
                menu.floating = arrive(OldTable.item(none))
                click(Container.OUTSIDE, 1, names = null)
                shows(CURSOR to "1 ${count - 1}")
                click(Container.OUTSIDE, 0, names = null)
                shows(CURSOR to null)
            }
            each(47) {
                tell(10, none)
                tell(20, "1 5")
                click(20, names = "1 5")
                click(20, mode = PICKUP_ALL, names = null)
                shows(CURSOR to "1 ${5 + count}", 10 to null)
            }
        }
    }

    /** Measured on 1.8.9. */
    fun `gathering and results with a cursor of none or less`() {
        fun gathered(cursor: Int, slots: List<Int>, cursorAfter: Int, vararg slotsAfter: String?) = each(47) {
            for ((index, count) in slots.withIndex()) tell(20 + index, "1 $count")
            menu.floating = arrive(OldTable.item("1 $cursor"))
            click(30, mode = PICKUP_ALL, names = null)
            shows(CURSOR to "1 $cursorAfter", 20 to slotsAfter.getOrNull(0), 21 to slotsAfter.getOrNull(1))
        }
        gathered(-3, listOf(5), 2)
        gathered(-3, listOf(3), 0)
        gathered(-3, listOf(2), -1)
        gathered(-3, listOf(1, 1), -1)
        gathered(-3, listOf(3, 4), 4)
        gathered(-3, listOf(64, 64), 64, null, "1 61")
        gathered(0, listOf(64, 64), 64, null, "1 64")
        gathered(-3, listOf(0, 5), 2)
        gathered(5, listOf(-3, 4), 6)
        gathered(5, listOf(-5), 0)
        for ((before, after) in listOf(-4 to 0, -6 to -2, -1 to 3, 0 to 4)) each(47) {
            put("17 2")
            menu.floating = arrive(OldTable.item("5 $before"))
            click(0, names = "5 4")
            shows(CURSOR to "5 $after", 0 to "5 4", 1 to "17")
        }
    }

    /** Only servers before 1.9 know such stacks, and only there the translation has a form for them. */
    fun `a stack without items travels to 1_8 only`() {
        for (protocol in listOf(47, 110, 340, null)) {
            val session = protocol?.let { OldTable(it).session } ?: CreativeTestUtil.session()
            val none = session.registries.stack("stone").counted(0)
            val slot = PlayOutByteBuffer(session).apply { writeItemStack(none) }.toArray()
            val hashed = PlayOutByteBuffer(session).apply { writeHashedSlot(none) }.toArray()
            assertEquals(slot.contentEquals(byteArrayOf(0)), protocol != 47, "$protocol")
            assertEquals(hashed.contentEquals(byteArrayOf(0)), protocol != 47, "$protocol")
        }
    }

    fun `a stack of none counts in a recipe on 1_8 and is none since 1_9`() {
        each(47) {
            put("17 0")
            shows(1 to "17 0", 0 to "5 4")
            contents(1 to "387 0 {BOOK}", 2 to "386", 20 to "1 -3")
            shows(1 to books(0), 20 to "1 -3", 0 to "387 1 {BOOK,generation:1}")
            click(1, names = books(0))
            shows(1 to null, CURSOR to books(0), 0 to null)
        }
        each(110, 316, 340) {
            tell(20, "1 0")
            contents(20 to "1 -3", 21 to "1")
            shows(20 to null, 21 to "1")
            tell(21, "1 0")
            shows(21 to null)
            put("17 0")
            shows(1 to null, 0 to null)
        }
    }

    fun `the count of a stack without items is red`() {
        for (count in listOf(0, -3)) assertEquals(RawItemElement.countText(count).let { it.message to it.color }, "$count" to ChatColors.RED.rgba())
        assertNull(RawItemElement.countText(2).color)
        each(47) { assertFalse(ItemStackComponents.isEmpty(arrive(OldTable.item("1 0")))) } // it is drawn
    }

    // what stays hidden from the click

    /** A failing step must not leave the translation in the middle of a packet. */
    fun `the translation ends its work on an item that fails`() = each(47) {
        val user = session.connection.translation!!
        val path = ItemTranslation.of(protocol).path
        val hashers = path.mapNotNull {
            val hasher: ItemHasher? = user.getItemHasher(it.javaClass)
            hasher
        }
        assertFalse(hashers.isEmpty())
        val broken = object : DataItem(1, 1, null) {
            override fun copy(): DataItem = this
            override fun identifier(): Int = throw IllegalStateException("broken")
        }
        expectThrows(IllegalStateException::class.java) { ItemTranslation.know(user, broken) }
        for (hasher in hashers) assertFalse(hasher.isProcessingClientboundInventoryPacket)
    }
}
