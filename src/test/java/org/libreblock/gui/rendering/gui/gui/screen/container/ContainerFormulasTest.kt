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

package org.libreblock.gui.rendering.gui.gui.screen.container

import org.libreblock.recipes.book.RecipeBookLayout
import kotlin.test.*
import java.util.Random
import kotlin.math.abs

/** Unit tests encoding numeric and layout test vectors of spec inventory/containers. */
class ContainerFormulasTest {

    @Test
    fun `image placement and outside strip test`() {
        // Crafting screen 400x300 with recipe book visible: image left 189, top 67 (vectors 628, 629)
        assertEquals(189, ContainerFormulas.imageLeft(400, 176, true))
        assertEquals(67, ContainerFormulas.imageTop(300, 166))
        assertFalse(ContainerFormulas.outside(187.5, 77.0, 189, 67, 176, 166, book = true))
        assertTrue(ContainerFormulas.outside(187.5, 67.0, 189, 67, 176, 166, book = true))
        assertTrue(ContainerFormulas.outside(42.0, 77.0, 189, 67, 176, 166, book = true))
        // Narrow screen < 379 centres image
        assertEquals(62, ContainerFormulas.imageLeft(300, 176, true))
        assertEquals((300 - 147) / 2, RecipeBookLayout.panelX(300))
        assertEquals((427 - 147) / 2 - 86, RecipeBookLayout.panelX(427))
        // Vector 842: 427x240 book hidden -> left 125, top 37; book visible -> left 202
        assertEquals(125, ContainerFormulas.imageLeft(427, 176, false))
        assertEquals(37, ContainerFormulas.imageTop(240, 166))
        assertEquals(202, ContainerFormulas.imageLeft(427, 176, true))
    }

    @Test
    fun `furnace flame and arrow vectors`() {
        // Vector 712: 80, 160, 100, 200 -> flame 8, arrow 12
        assertEquals(8, ContainerFormulas.flame(80, 160))
        assertEquals(12, ContainerFormulas.arrow(100, 200))
        // Vector 713: duration 0 -> 200, lit 100 -> flame 8
        assertEquals(8, ContainerFormulas.flame(100, 0))
        // Vector 714: 0, 0, 0, 0 -> 0, 0
        assertEquals(0, ContainerFormulas.flame(0, 0))
        assertEquals(0, ContainerFormulas.arrow(0, 0))
        // Vector 715: 1, 100, 200, 200 -> flame 2, arrow 24
        assertEquals(2, ContainerFormulas.flame(1, 100))
        assertEquals(24, ContainerFormulas.arrow(200, 200))
    }

    @Test
    fun `brewing stand fuel progress and bubbles vectors`() {
        // Vector 716: 200, 3, 400, 5 -> fuel 11, progress 14, bubbles 20
        assertEquals(11, ContainerFormulas.brewingFuel(3, 5))
        assertEquals(14, ContainerFormulas.brewingProgress(200, 400))
        assertEquals(20, ContainerFormulas.bubbles(200, 400))
        // Vector 786: 0, 0, 400, 20 -> all 0
        assertEquals(0, ContainerFormulas.brewingFuel(0, 20))
        assertEquals(0, ContainerFormulas.brewingProgress(0, 400))
        assertEquals(0, ContainerFormulas.bubbles(0, 400))
        // Vector 787: 400, 0, 400, 20 -> progress 0, bubbles 11 (y 32)
        assertEquals(0, ContainerFormulas.brewingProgress(400, 400))
        assertEquals(11, ContainerFormulas.bubbles(400, 400))
    }

    @Test
    fun `merchant experience bar and scroll list vectors`() {
        // Vector 810: level 1, xp 5, future 3 -> filled 51, next 30
        assertEquals(Pair(51, 30), ContainerFormulas.merchantBar(1, 5, 3))
        // Vector 811: level 2, xp 0 (< min 10) -> null (background only)
        assertNull(ContainerFormulas.merchantBar(2, 0, 5))
        // Level 5 -> null
        assertNull(ContainerFormulas.merchantBar(5, 250, 10))
        // Vector 813: 10 offers (content 200), wheel down 1 notch -> amount 20, M=61, thumb y = 18 + 36 = 54
        val after = ContainerFormulas.MERCHANT.wheel(0.0, -1.0, 200)!!
        assertEquals(20.0, after)
        assertEquals(61, ContainerFormulas.MERCHANT.max(200))
        assertEquals(54, 18 + ContainerFormulas.MERCHANT.thumbY(after, 200))
        // Vector 814: 6 offers (content 120) -> M=0, wheel returns null
        assertEquals(0, ContainerFormulas.MERCHANT.max(120))
        assertNull(ContainerFormulas.MERCHANT.wheel(0.0, -1.0, 120))
    }

    @Test
    fun `stonecutter and loom scroll list vectors`() {
        // Vector 823: stonecutter 16 recipes (4 rows, content 72, M=18), wheel down 1 -> 18, thumb y = 15 + 39 = 54
        assertEquals(18, ContainerFormulas.STONECUTTER.max(72))
        val amount = ContainerFormulas.STONECUTTER.wheel(0.0, -1.0, 72)!!
        assertEquals(18.0, amount)
        assertEquals(54, 15 + ContainerFormulas.STONECUTTER.thumbY(amount, 72))
        // Vector 821: loom 20 patterns (5 rows, content 70, M=14)
        assertEquals(14, ContainerFormulas.LOOM.max(70))
        assertEquals(14.0, ContainerFormulas.LOOM.wheel(0.0, -1.0, 70))
    }

    @Test
    fun `creative grid scroll vectors`() {
        // Vector 768: 54 items, wheel down 1 -> s=1, start row 1 (index 9)
        val s54 = ContainerFormulas.creativeWheel(0.0f, -1.0, 54)!!
        assertEquals(1.0f, s54)
        assertEquals(1, ContainerFormulas.creativeStartRow(s54, 54))
        // Vector 769: 90 items (R=5), wheel down 1 -> s=0.2, start row 1, thumb y 37
        val s90 = ContainerFormulas.creativeWheel(0.0f, -1.0, 90)!!
        assertEquals(0.2f, s90, 1e-6f)
        assertEquals(1, ContainerFormulas.creativeStartRow(s90, 90))
        assertEquals(37, ContainerFormulas.creativeThumb(s90))
        // Vector 770: smooth scroll -0.5 -> s=0.1, start row 1, thumb 27
        val sHalf = ContainerFormulas.creativeWheel(0.0f, -0.5, 90)!!
        assertEquals(0.1f, sHalf, 1e-6f)
        assertEquals(1, ContainerFormulas.creativeStartRow(sHalf, 90))
        assertEquals(27, ContainerFormulas.creativeThumb(sHalf))
        // Vector 771: smooth scroll -0.4 -> s=0.08, start row 0, thumb 25
        val s04 = ContainerFormulas.creativeWheel(0.0f, -0.4, 90)!!
        assertEquals(0.08f, s04, 1e-6f)
        assertEquals(0, ContainerFormulas.creativeStartRow(s04, 90))
        assertEquals(25, ContainerFormulas.creativeThumb(s04))
        // Vector 772: s=0.2, wheel up 2 -> s=0, start row 0
        val sUp = ContainerFormulas.creativeWheel(0.2f, 2.0, 90)!!
        assertEquals(0.0f, sUp)
        assertEquals(0, ContainerFormulas.creativeStartRow(sUp, 90))
        // Vector 773: drag mouse at top + 74 -> s=0.5, start row 3, thumb 65
        val sDrag = ContainerFormulas.creativeDrag(74.0, 0)
        assertEquals(0.5f, sDrag, 1e-6f)
        assertEquals(3, ContainerFormulas.creativeStartRow(sDrag, 90))
        assertEquals(65, ContainerFormulas.creativeThumb(sDrag))
        // Vector 774: drag mouse at top + 10 -> s=0
        assertEquals(0.0f, ContainerFormulas.creativeDrag(10.0, 0))
        // Vector 777: 45 items -> R=0, wheel returns null
        assertEquals(0, ContainerFormulas.creativeRows(45))
        assertNull(ContainerFormulas.creativeWheel(0.0f, -1.0, 45))
    }

    @Test
    fun `tooltip layout and positioning vectors`() {
        // Vector 737: single title 25px, mouse (100,100) -> w=25, h=8, pos (112,88)
        assertEquals(Pair(25, 8), ContainerFormulas.tooltipSize(listOf(25), listOf(10), 1))
        assertEquals(Pair(112, 88), ContainerFormulas.tooltipAtMouse(100, 100, 25, 8, 400, 300))
        // Vector 738: title + 2 body lines, widest 60 -> h=30, mouse (390,100) -> (318,88)
        assertEquals(Pair(60, 30), ContainerFormulas.tooltipSize(listOf(40, 60, 30), listOf(10, 10, 10), 1))
        assertEquals(Pair(318, 88), ContainerFormulas.tooltipAtMouse(390, 100, 60, 30, 400, 300))
        // Vector 739: same tooltip at (100,290) -> y=267
        assertEquals(Pair(112, 267), ContainerFormulas.tooltipAtMouse(100, 290, 60, 30, 400, 300))
        // Vector 740: focused cell (100,280)..(118,298), tooltip 25x8 -> (103, 268)
        assertEquals(Pair(103, 268), ContainerFormulas.tooltipAtCell(100, 280, 118, 298, 25, 8, 400, 300))
    }

    @Test
    fun `recipe overlay geometry vectors`() {
        // Vector 699: opener at (px+11, py+31), 5 entries -> 4x2 at (px+11, py+31)
        val g5 = RecipeBookLayout.overlay(11, 31, 11, 31, 5)
        assertEquals(listOf(11, 31, 4, 2), g5.toList())
        // Vector 700: opener at (px+111, py+106), 6 entries -> x=36, y=81, 4x2
        val g6 = RecipeBookLayout.overlay(111, 106, 11, 31, 6)
        assertEquals(listOf(36, 81, 4, 2), g6.toList())
        // Vector 701: 17 entries -> 5 cols, 4 rows (size 133x108)
        val g17 = RecipeBookLayout.overlay(11, 31, 11, 31, 17)
        assertEquals(5, g17[2])
        assertEquals(4, g17[3])
        assertEquals(133, minOf(17, g17[2]) * 25 + 8)
        assertEquals(108, g17[3] * 25 + 8)
    }

    @Test
    fun `bundle shown stacks and scroll accumulator vectors`() {
        // Vector 731: 13 stacks -> 8 shown, +5 hidden
        assertEquals(8, ContainerFormulas.bundleShown(13))
        assertEquals(0, ContainerFormulas.bundleShown(0))
        assertEquals(3, ContainerFormulas.bundleShown(3))
        assertEquals(12, ContainerFormulas.bundleShown(12))

        // Vectors 743-747: 3 shown items
        assertEquals(1, ContainerFormulas.BundleScroll.select(0, 3, -1))
        assertEquals(0, ContainerFormulas.BundleScroll.select(-1, 3, -1))
        assertEquals(2, ContainerFormulas.BundleScroll.select(-1, 3, +1))
        assertEquals(2, ContainerFormulas.BundleScroll.select(0, 3, +1))
        assertEquals(0, ContainerFormulas.BundleScroll.select(2, 3, -1))
        // Vector 752: 1 shown item stays 0
        assertEquals(0, ContainerFormulas.BundleScroll.select(0, 1, -1))

        // Vector 748: vertical -3 moves by exactly one (-1)
        val b1 = ContainerFormulas.BundleScroll()
        assertEquals(-1, b1.scroll(0.0, -3.0))
        // Vector 749: -0.5 then -0.5 -> 0 then -1
        val b2 = ContainerFormulas.BundleScroll()
        assertEquals(0, b2.scroll(0.0, -0.5))
        assertEquals(-1, b2.scroll(0.0, -0.5))
        // Vector 750: -0.5, +0.5, -0.5 -> sign flips reset, never reaches notch
        val b3 = ContainerFormulas.BundleScroll()
        assertEquals(0, b3.scroll(0.0, -0.5))
        assertEquals(0, b3.scroll(0.0, +0.5))
        assertEquals(0, b3.scroll(0.0, -0.5))
        // Vector 751: vertical 0, horizontal +1 -> inverted -1
        val b4 = ContainerFormulas.BundleScroll()
        assertEquals(-1, b4.scroll(+1.0, 0.0))
    }

    @Test
    fun `bundle scroll event vectors 743 to 752`() {
        fun scroll(current: Int, shown: Int, dx: Double, dy: Double, tracker: ContainerFormulas.BundleScroll = ContainerFormulas.BundleScroll()) = ContainerFormulas.bundleScroll(tracker, current, shown, dx, dy)
        assertEquals(Pair(true, 1), scroll(0, 3, 0.0, -1.0)) // 743
        assertEquals(Pair(true, 0), scroll(-1, 3, 0.0, -1.0)) // 744
        assertEquals(Pair(true, 2), scroll(-1, 3, 0.0, 1.0)) // 745
        assertEquals(Pair(true, 2), scroll(0, 3, 0.0, 1.0)) // 746
        assertEquals(Pair(true, 0), scroll(2, 3, 0.0, -1.0)) // 747
        assertEquals(Pair(true, 1), scroll(0, 3, 0.0, -3.0)) // 748
        val t749 = ContainerFormulas.BundleScroll()
        assertEquals(Pair(true, 0), scroll(0, 3, 0.0, -0.5, t749)) // 749: taken, unchanged
        assertEquals(Pair(true, 1), scroll(0, 3, 0.0, -0.5, t749))
        val t750 = ContainerFormulas.BundleScroll()
        for (dy in doubleArrayOf(-0.5, 0.5, -0.5)) assertEquals(Pair(true, 0), scroll(0, 3, 0.0, dy, t750)) // 750
        assertEquals(Pair(true, 1), scroll(0, 3, 1.0, 0.0)) // 751
        assertEquals(Pair(true, 0), scroll(0, 1, 0.0, -1.0)) // 752
        assertEquals(Pair(false, -1), scroll(-1, 0, 0.0, -1.0)) // 753: n = 0 does not take the scroll
    }

    @Test
    fun `model follow rule vectors`() {
        // Vector 830: player inventory (26,8)..(75,78) scale 30 offset 0.0625, h=1.8 e=1.62, mouse (50,23)
        val v830 = ContainerFormulas.follow(26, 8, 75, 78, 30.0f, 0.0625f, 1.8f, 1.62f, 50, 23)
        assertTrue(abs(v830[0] - 180.2500f) < 0.001f)
        assertTrue(abs(v830[1] - 0.2500f) < 0.001f)
        assertTrue(abs(v830[2] - (-0.1375f)) < 0.001f)
        // Vector 831: mouse (10,23)
        val v831 = ContainerFormulas.follow(26, 8, 75, 78, 30.0f, 0.0625f, 1.8f, 1.62f, 10, 23)
        assertTrue(abs(v831[0] - 195.8322f) < 0.001f)
        assertTrue(abs(v831[1] - 15.8322f) < 0.001f)
        // Vector 832: mouse (50,-17)
        val v832 = ContainerFormulas.follow(26, 8, 75, 78, 30.0f, 0.0625f, 1.8f, 1.62f, 50, -17)
        assertTrue(abs(v832[2] - (-15.7765f)) < 0.001f)
        // Vector 833: mouse (50,63)
        val v833 = ContainerFormulas.follow(26, 8, 75, 78, 30.0f, 0.0625f, 1.8f, 1.62f, 50, 63)
        assertTrue(abs(v833[2] - 15.6390f) < 0.001f)
        assertTrue(abs(v832[0] - 180.2500f) < 0.001f)
        // Vector 832: head top (0, 1.8, 0) leans away: screen y ≈ 19.909, z ≈ -14.682; feet at y 71.875, z 0
        val top832 = ContainerFormulas.modelPoint(26, 8, 75, 78, 30.0f, 0.0625f, 1.8f, -v832[2], 0.0f, 1.8f, 0.0f)
        assertEquals(50.5f, top832[0], 1e-4f)
        assertEquals(19.909f, top832[1], 0.002f)
        assertEquals(-14.682f, top832[2], 0.002f)
        val feet832 = ContainerFormulas.modelPoint(26, 8, 75, 78, 30.0f, 0.0625f, 1.8f, -v832[2], 0.0f, 0.0f, 0.0f)
        assertEquals(71.875f, feet832[1], 1e-4f)
        assertEquals(0.0f, feet832[2], 1e-4f)
        // Vector 833: head top leans toward the viewer: z ≈ +14.557
        val top833 = ContainerFormulas.modelPoint(26, 8, 75, 78, 30.0f, 0.0625f, 1.8f, -v833[2], 0.0f, 1.8f, 0.0f)
        assertEquals(14.557f, top833[2], 0.002f)
        assertTrue(top833[2] > 0.0f)
        // Vector 834: creative inventory (73,6)..(105,49) scale 20 offset 0.0625, mouse (89,14)
        val v834 = ContainerFormulas.follow(73, 6, 105, 49, 20.0f, 0.0625f, 1.8f, 1.62f, 89, 14)
        assertEquals(180.0f, v834[0], 1e-5f)
        assertEquals(0.0f, v834[1], 1e-5f)
        assertTrue(abs(v834[2] - (-0.1750f)) < 0.001f)
    }

    @Test
    fun `active effects layout and amplifier vectors`() {
        // Vector 868: screen 427, left 125, imageWidth 176 -> x0=303, A=124, max=117, step=33; w=99
        val e1 = ContainerFormulas.effects(125, 176, 427, 1)!!
        assertEquals(Triple(303, 117, 33), e1)
        assertEquals(99, ContainerFormulas.effectRowWidth(117, 60, 24))
        // Vector 870: screen 380, left 102 -> x0=280, A=100 -> max 32
        assertEquals(Triple(280, 32, 33), ContainerFormulas.effects(102, 176, 380, 1))
        // Vector 872: screen 220, left 22 -> x0=200, A=20 < 32 -> null
        assertNull(ContainerFormulas.effects(22, 176, 220, 1))
        // Vector 873: 7 effects -> step = 132 / 6 = 22
        assertEquals(22, ContainerFormulas.effects(125, 176, 427, 7)!!.third)
        // Vector 874: amplifier 0, 9, 10
        assertNull(ContainerFormulas.effectLevelSuffix(0))
        assertEquals("enchantment.level.2", ContainerFormulas.effectLevelSuffix(1))
        assertEquals("enchantment.level.10", ContainerFormulas.effectLevelSuffix(9))
        assertNull(ContainerFormulas.effectLevelSuffix(10))
    }

    @Test
    fun `lectern layout and enchantment name vectors`() {
        // Vectors 846, 847, 849
        assertEquals(117, LecternState.bookLeft(427))
        val buildBtns = LecternState.controlButtons(427, mayBuild = true)
        assertEquals(2, buildBtns.size)
        assertEquals(LecternState.ControlButton("done", "gui.done", 113, 196, 98, 20), buildBtns[0])
        assertEquals(LecternState.ControlButton("take_book", "lectern.take_book", 215, 196, 98, 20), buildBtns[1])
        val noBuildBtns = LecternState.controlButtons(427, mayBuild = false)
        assertEquals(1, noBuildBtns.size)
        assertEquals(LecternState.ControlButton("done", "gui.done", 113, 196, 200, 20), noBuildBtns[0])
        // Enchantment words: 3 or 4 words from LibreBlock's own list, as long as the specified one
        assertEquals(ContainerFormulas.ENCHANT_WORDS.toList(), listOf(
            "amber", "brook", "cinder", "dusk", "ember", "fern", "glimmer", "harrow", "iris", "juniper",
            "kestrel", "lumen", "marrow", "nettle", "orchard", "pebble", "quill", "rune", "sable", "thistle",
            "umber", "vale", "willow", "yarrow", "zephyr", "moss", "tide", "frost", "loam", "slate",
            "bramble", "hollow", "lantern", "cobalt", "drift", "ferrous", "gale", "hearth", "kiln", "meadow",
            "north", "opal", "prism", "quarry", "ripple", "shard", "tallow", "vesper", "wick", "alder",
            "birch", "copper", "dew", "flint", "grove", "heron", "ivy", "marsh", "oaken", "spindle",
            "vorlan", "quessa",
        ))
        assertEquals(ContainerFormulas.ENCHANT_WORDS.distinct().size, 62)
        val words = ContainerFormulas.enchantmentWords(Random(0L)).split(' ')
        assertTrue(words.size in 3..4)
        assertTrue(words.all { it in ContainerFormulas.ENCHANT_WORDS })
    }

    private fun bundleCells(size: Int): List<Pair<Int, Int>> {
        val shown = ContainerFormulas.bundleShown(size)
        val rows = (minOf(size, 12) + 3) / 4
        return (0 until shown).map { ContainerFormulas.bundleCell(ContainerFormulas.bundleCellNumber(it, shown, size > shown), rows) }
    }

    @Test
    fun `bundle cells fill from the bottom right`() {
        assertEquals(listOf(Pair(72, 0)), bundleCells(1))
        assertEquals(listOf(Pair(24, 0), Pair(48, 0), Pair(72, 0)), bundleCells(3))
        assertEquals(listOf(Pair(72, 0), Pair(0, 24), Pair(24, 24), Pair(48, 24), Pair(72, 24)), bundleCells(5))
        assertEquals(Pair(0, 0), bundleCells(12)[0])
        assertEquals(Pair(72, 48), bundleCells(12)[11])
        val thirteen = listOf(Pair(72, 0), Pair(0, 24), Pair(24, 24), Pair(48, 24), Pair(72, 24), Pair(0, 48), Pair(24, 48), Pair(48, 48))
        assertEquals(thirteen, bundleCells(13))
        assertEquals(thirteen, bundleCells(17))
        assertEquals(listOf(Pair(48, 0), Pair(72, 0)), bundleCells(14).take(2))
        assertEquals(9, bundleCells(14).size)
        assertEquals(10, bundleCells(15).size)
        assertEquals(Pair(0, 0), bundleCells(16)[0])
        assertEquals(Pair(48, 48), bundleCells(16)[10])
    }

    @Test
    fun `bundle preview is centred and the selected name sits above it`() {
        assertEquals(22, ContainerFormulas.bundleLeft(10, 121))
        assertEquals(10, ContainerFormulas.bundleLeft(10, 96))
        val (x, y) = ContainerFormulas.bundleNameMouse(100, 96, 200, 30)
        assertEquals(Pair(133, 173), ContainerFormulas.tooltipAtMouse(x, y, 30, 8, 1000, 1000))
    }

}
