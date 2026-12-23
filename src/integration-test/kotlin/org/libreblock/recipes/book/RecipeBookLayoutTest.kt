/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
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
package org.libreblock.recipes.book

import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.Item
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["recipe_book"])
class RecipeBookLayoutTest {

    fun `wide layout`() {
        val x = RecipeBookLayout.panelX(427)
        val y = RecipeBookLayout.panelY(240)
        assertEquals(Pair(x, y), Pair(54, 37))
        assertEquals(RecipeBookLayout.imageLeft(427, 176, true), 202)
        assertEquals((0 until 5).map { Pair(RecipeBookLayout.tabX(x), RecipeBookLayout.tabY(y, it)) }, (0 until 5).map { Pair(24, 40 + 27 * it) })
        assertEquals(Pair(x + 25, y + 13), Pair(79, 50))
        assertEquals(Pair(x + 110, y + 12), Pair(164, 49))
        assertEquals(Pair(RecipeBookLayout.gridX(x), RecipeBookLayout.gridY(y)), Pair(65, 68))
        assertEquals(listOf(Pair(x + 38, y + 137), Pair(x + 93, y + 137)), listOf(Pair(92, 174), Pair(147, 174)))
    }

    fun `narrow layout`() {
        assertFalse(RecipeBookLayout.wide(320))
        assertTrue(RecipeBookLayout.wide(379))
        assertEquals(Pair(RecipeBookLayout.panelX(320), RecipeBookLayout.panelY(240)), Pair(86, 37))
        assertEquals(RecipeBookLayout.imageLeft(320, 176, false), 72)
    }

    fun `page count and number`() {
        assertEquals(RecipeBookLayout.pages(0), 0)
        assertEquals(RecipeBookLayout.pages(20), 1)
        assertEquals(RecipeBookLayout.pages(21), 2)
        assertEquals(RecipeBookLayout.pageNumberX(65, 24), 65 + 50)
        assertEquals(RecipeBookLayout.pageNumberX(65, 25), 65 + 50)
    }

    fun `overlay of 10 entries`() {
        val placement = RecipeBookLayout.overlay(165, 68, 65, 68, 10)
        assertEquals(placement.toList(), listOf(90, 68, 4, 3))
        val overlay = RecipeBookWidget.Overlay(RecipeCollection(emptyList()), List(10) { RecipeBookTestUtil.entry(it) }, placement[0], placement[1], placement[2], placement[3], 4)
        assertEquals(Pair(overlay.width, overlay.height), Pair(108, 83))
        assertEquals(Pair(overlay.buttonX(5), overlay.buttonY(5)), Pair(119, 98))
    }

    fun `overlay of 17 entries`() {
        val placement = RecipeBookLayout.overlay(65, 68 + 75, 65, 68, 17)
        assertEquals(placement.toList(), listOf(65, 68, 5, 4))
        val overlay = RecipeBookWidget.Overlay(RecipeCollection(emptyList()), List(17) { RecipeBookTestUtil.entry(it) }, placement[0], placement[1], placement[2], placement[3], 15)
        assertEquals(Pair(overlay.width, overlay.height), Pair(133, 108))
    }

    fun squeeze() {
        assertEquals(RecipeBookLayout.squeeze(7.5f), 1.1f, 1.0e-6f)
        assertEquals(RecipeBookLayout.squeeze(15.0f), 1.0f, 1.0e-6f)
    }

    fun `toast pairs`() {
        assertEquals(listOf(0L, 2499L, 2500L, 7600L).map { RecipeBookLayout.toastPair(it, 2, 1.0) }, listOf(0, 0, 1, 1))
        assertEquals(RecipeBookLayout.toastPair(1234, 10000, 1.0), 1234)
        assertEquals(RecipeBookLayout.toastPair(2000, 3, 1.0), 1)
        assertEquals(RecipeBookLayout.toastPair(5500, 3, 1.0), 0)
    }

    fun `three pairs share 5000 ms and the first shows again while sliding out`() {
        val toast = RecipeToast(STACKS[0], null)
        toast.add(STACKS[1], null)
        toast.add(STACKS[2], null)
        for ((time, pair) in listOf(0L to 0, 1666L to 0, 1667L to 1, 3334L to 2, 5000L to 0)) {
            assertEquals(toast.update(time, 1.0), time < 5000L)
            assertSame(toast.pair(time, 1.0).first, STACKS[pair])
        }
    }

    fun `a pair added later moves the end and the pair shown then`() {
        val toast = RecipeToast(STACKS[0], null)
        assertTrue(toast.update(2999, 1.0))
        toast.add(STACKS[1], null)
        assertTrue(toast.update(3000, 1.0))
        assertTrue(toast.update(7999, 1.0))
        assertFalse(toast.update(8000, 1.0))
        assertSame(toast.pair(8000, 1.0).first, STACKS[1])
    }

    fun `toast append extends the timeout`() {
        val toast = RecipeToast(null, null)
        assertTrue(toast.update(3000, 1.0))
        toast.add(null, null)
        assertTrue(toast.update(3000, 1.0))
        assertEquals(RecipeBookLayout.toastPair(3000, toast.pairs.size, 1.0), 1)
        assertTrue(toast.update(7999, 1.0))
        assertFalse(toast.update(8000, 1.0))
    }

    fun `toast without appends hides after 5000 ms`() {
        val toast = RecipeToast(null, null)
        assertTrue(toast.update(4999, 1.0))
        assertFalse(toast.update(5000, 1.0))
        assertFalse(RecipeToast(null, null).update(1000, 0.2))
    }

    private companion object {
        val STACKS = List(3) { ItemStack(object : Item(minecraft("test_$it")) {}) }
    }
}
