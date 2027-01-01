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

import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
import org.libreblock.data.container.Container
import org.libreblock.data.container.ContainerClicks
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.via.OldTable.Companion.item
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/**
 * Special crafting recipes of servers before 1.12. All of it was measured: the grids were put into real servers.
 * Items are the server's own, "id:damage count tag"; the grid is filled from the first cell on, "-" is an empty one.
 */
@Test(groups = ["container", "network"])
class OldSpecialRecipesTest {
    private fun check(protocols: List<Int>, vararg grids: Pair<String, String?>) {
        for (protocol in protocols) {
            val table = OldTable(protocol)
            for ((grid, result) in grids) table.check(grid.split(" + ").map { it.takeIf { it != "-" } }, result)
        }
    }

    fun `leather takes the mean colour of its dyes and its own`() = check(
        ALL,
        "298 + 351:1" to "298 1 {display:{color:10040115}}",
        "351:4 + 298 + 351:1 5" to "298 1 {display:{color:9722789}}",
        "298:20 1 {display:{color:255,Name:\"n\",Lore:[\"l\"]},ench:[{id:0s,lvl:2s}],RepairCost:3,Unbreakable:1b} + 351:1" to
            "298:20 1 {display:{color:6627788,Name:\"n\",Lore:[\"l\"]},ench:[{id:0s,lvl:2s}],RepairCost:3,Unbreakable:1b}",
        "301 1 {display:{color:0}} + 351:15" to "301 1 {display:{color:8355711}}",
        "298 + 351:0 + 351:1 + 351:2 + 351:3 + 351:4 + 351:5 + 351:6 + 351:7" to "298 1 {display:{color:8154757}}",
        "298 2 + 351:1" to "298 1 {display:{color:10040115}}",
        "298 + 298 + 351:1" to null,
        "302 + 351:1" to null,
        "298 + 351:1 + 287" to null,
    )

    fun `every dye has its own colour on leather and in fireworks`() {
        val leather = listOf(1644825, 10040115, 6717235, 6704179, 3361970, 8339378, 5013401, 10066329, 5000268, 15892389, 8375321, 15066419, 6724056, 11685080, 14188339, 16777215)
        val fireworks = listOf(
            1973019, 11743532, 3887386, 5320730, 2437522, 8073150, 2651799, 11250603,
            4408131, 14188952, 4312372, 14602026, 6719955, 12801229, 15435844, 15790320,
        )
        check(ALL, *Array(16) { "299 + 351:$it" to "299 1 {display:{color:${leather[it]}}}" })
        check(ALL, *Array(16) { "289 + 351:$it" to "402 1 {Explosion:{Type:0b,Colors:[I;${fireworks[it]}]}}" })
    }

    fun `firework stars have a shape, effects and colours in order`() = check(
        ALL,
        "289 + 351:1 + 385" to "402 1 {Explosion:{Type:1b,Colors:[I;11743532]}}",
        "289 + 351:1 + 371" to "402 1 {Explosion:{Type:2b,Colors:[I;11743532]}}",
        "289 + 351:1 + 397:3" to "402 1 {Explosion:{Type:3b,Colors:[I;11743532]}}",
        "289 + 351:1 + 288" to "402 1 {Explosion:{Type:4b,Colors:[I;11743532]}}",
        "351:4 + 385 + 289 + 351:1 + 264 + 351:2 + 348" to "402 1 {Explosion:{Type:1b,Trail:1b,Colors:[I;2437522,11743532,3887386],Flicker:1b}}",
        "289 + 351:1 + 348 + 348" to "402 1 {Explosion:{Type:0b,Colors:[I;11743532],Flicker:1b}}",
        "289 + 351:1 + 385 + 371" to null,
        "289 + 289 + 351:1" to null,
        "289 + 385" to null,
        "289 + 351:1 + 265" to null,
    )

    fun `a firework star fades to the dyes added last`() = check(
        ALL,
        "402 3 {STAR} + 351:1 + 351:4" to "402 1 {Explosion:{Type:1b,Colors:[I;255,1],Flicker:1b,Trail:1b,FadeColors:[I;11743532,2437522]}}",
        "402 1 {Explosion:{Type:1b,Colors:[I;255]},display:{Name:\"n\"}} + 351:9" to "402 1 {Explosion:{Type:1b,Colors:[I;255],FadeColors:[I;14188952]},display:{Name:\"n\"}}",
        "402 1 {STAR} + 402 1 {STAR} + 351:1" to null,
        "402 1 {STAR} + 351:1 + 348" to null,
        "402 + 351:1" to null,
    )

    fun `rockets are one, later three, and told their flight without stars since 1_11_1`() {
        val stars = "[{Type:1b,Colors:[I;255,1],Flicker:1b,Trail:1b,FadeColors:[I;5]},{Type:1b,Colors:[I;255]}]"
        for (protocol in ALL) {
            val count = if (protocol < 210) 1 else 3
            check(
                listOf(protocol),
                *Array(3) { "339" + " + 289".repeat(it + 1) to "401 $count" + if (protocol < 316) "" else " {Fireworks:{Flight:${it + 1}b}}" },
                "339 + 289 + 289 + 402 1 {STAR} + 402 1 {Explosion:{Type:1b,Colors:[I;255]}}" to "401 $count {Fireworks:{Flight:2b,Explosions:$stars}}",
                "339 + 289 + 289 + 289 + 289" to null,
                "339 + 402 1 {STAR}" to null,
                "339 + 339 + 289" to null,
                "339 + 289 + 351:1" to null,
            )
        }
    }

    fun `two worn items become one with a bonus and without tags`() = check(
        ALL,
        "268:50 + 268:55" to "268:44",
        "268:59 + - + 268:59" to "268:57",
        "268:0 + 268:10" to "268",
        "268 + 268" to "268",
        "298:50 1 {display:{color:5}} + 298:20" to "298:13",
        "268:50 1 {Unbreakable:1b} + 268:50 1 {ench:[{id:16s,lvl:2s}],display:{Name:\"n\"},RepairCost:4}" to "268:39",
        "398:20 + 398:20" to "398:14",
        "268:10 2 + 268:10" to null,
        "268:50 + 268:50 + 268:50" to null,
        "268:50 + 272:50" to null,
        "280 + 280" to null,
    )

    fun `books are copied twice at most`() = check(
        ALL,
        "387 1 {BOOK} + 386 + 386 3" to "387 2 {BOOK,generation:1}",
        "387 1 {BOOK,generation:1,display:{Name:\"n\"},RepairCost:3} + 386" to "387 1 {BOOK,generation:2,display:{Name:\"n\"},RepairCost:3}",
        "387 1 {BOOK,generation:2} + 386" to null,
        "387 1 {BOOK} + 387 1 {BOOK} + 386" to null,
        "387 1 {BOOK} + 340" to null,
        "387 + 386" to null,
    )

    fun `a copied map keeps its name, later everything`() {
        val map = "358:7 1 {display:{Name:\"n\",Lore:[\"l\"]}} + 395 4 + 395"
        check(ALL, "358:7 + 395" to "358:7 2", "358:7 + 358:7 + 395" to null, "358:7 + 395 + 339" to null)
        check(ALL.filter { it < 315 }, map to "358:7 3 {display:{Name:\"n\"}}")
        check(ALL.filter { it >= 315 }, map to "358:7 3 {display:{Name:\"n\",Lore:[\"l\"]}}")
    }

    fun `a map is enlarged four times`() {
        for (protocol in ALL) {
            val table = OldTable(protocol)
            for (scale in 0..4) table.session.world.maps.getOrCreate(scale, scale.toByte(), false)
            val tag = if (protocol == 47) "map_is_scaling:1b" else "map_scale_direction:1"
            fun around(map: String) = List(9) { if (it == 4) map else "339" }
            for (scale in 0..3) table.check(around("358:$scale 1 {display:{Name:\"n\"}}"), "358:$scale 1 {display:{Name:\"n\"},$tag}")
            table.check(around("358:4"), null)
            table.check(around("358:9"), null)
            table.check(List(9) { if (it == 0) "358:0" else "339" }, null)
            table.check(around("358:0").dropLast(1), null)
        }
    }

    fun `one dye in the right cells makes a banner pattern, the banner lies anywhere else`() {
        for (protocol in ALL) {
            val table = OldTable(protocol)
            for ((layout, pattern) in LAYOUTS) for (banner in layout.indices) {
                if (layout[banner] == '#') continue
                val cells = layout.mapIndexed { index, cell -> if (cell == '#') "351:4" else if (index == banner) "425:1" else null }
                table.check(cells, "425:1 1 {BlockEntityTag:{Patterns:[{Pattern:\"$pattern\",Color:4}]}}")
            }
            table.check(listOf("425:1", null, null, null, null, null, "351:4", "351:4", "351:5"), null)
            table.check(listOf("425:1", "351:4", null, null, null, null, null, null, "351:4"), null)
        }
    }

    fun `items make banner patterns, before 1_11 also without dye`() {
        for ((emblem, pattern) in mapOf("397:4" to "cre", "397:1" to "sku", "38:8" to "flo", "322:1" to "moj", "45" to "bri", "106" to "cbo")) {
            check(ALL, "425:1 5 {BANNER} + $emblem + 351:4" to "425:1 1 {BlockEntityTag:{Base:1,Patterns:[{Pattern:\"bs\",Color:4},{Pattern:\"$pattern\",Color:4}]}}")
            check(ALL.filter { it < 315 }, "425:1 + $emblem" to "425:1 1 {BlockEntityTag:{Patterns:[{Pattern:\"$pattern\",Color:0}]}}")
            check(ALL.filter { it >= 315 }, "425:1 + $emblem" to null)
        }
        fun patterns(count: Int) = List(count) { "{Pattern:\"bs\",Color:4}" }.joinToString(",")
        check(
            ALL,
            "425:1 1 {BlockEntityTag:{Base:1,Patterns:[${patterns(5)}]}} + 45 + 351:4" to "425:1 1 {BlockEntityTag:{Base:1,Patterns:[${patterns(5)},{Pattern:\"bri\",Color:4}]}}",
            "425:1 1 {BlockEntityTag:{Base:1,Patterns:[${patterns(6)}]}} + 45 + 351:4" to null,
            "425:1 + 397 + 351:4" to null,
            "425:1 + 45 + 351:4 + 351:4" to null,
            "425:1 + 45 + 106" to null,
        )
    }

    fun `a banner is copied to a blank one of its colour`() {
        check(
            ALL,
            "425:1 + 425:1 3 {BANNER}" to "425:1 1 {BANNER}",
            "425:1 1 {display:{Name:\"m\"}} + 425:1 1 {BlockEntityTag:{Base:1,Patterns:[{Pattern:\"bs\",Color:4}]},display:{Name:\"n\"},RepairCost:2}" to
                "425:1 1 {BlockEntityTag:{Base:1,Patterns:[{Pattern:\"bs\",Color:4}]},display:{Name:\"n\"},RepairCost:2}",
            "425:1 1 {BANNER} + 425:2" to null,
            "425:1 1 {BANNER} + 425:1 1 {BANNER}" to null,
            "425:1 1 {BANNER} + 425:1 + 425:1" to null,
            "425:1 + 425:1" to null,
        )
    }

    fun `a shield takes a banner, since 1_11 with its own name and wear`() {
        val shield = "442:50 1 {display:{Name:\"s\"},RepairCost:2}"
        check(listOf(47), "442 + 425:1" to null)
        check(
            ALL.filter { it >= 107 },
            "442 + 425:2 3" to "442 1 {BlockEntityTag:{Base:2}}",
            "425:1 1 {BANNER} + 442" to "442 1 {BANNER}",
            "442 1 {BlockEntityTag:{Base:1}} + 425:2" to null,
            "442 + 425:1 + 425:1" to null,
        )
        check(
            ALL.filter { it in 107 until 315 },
            "$shield + 425:1 1 {BANNER}" to "442 1 {BANNER}",
            "442 + 425:2 1 {display:{Name:\"b\"}}" to "442 1 {BlockEntityTag:{Base:2},display:{Name:\"b\"}}",
        )
        check(
            ALL.filter { it >= 315 },
            "$shield + 425:1 1 {BANNER}" to "442:50 1 {display:{Name:\"s\"},RepairCost:2,BlockEntityTag:{Base:1,Patterns:[{Pattern:\"bs\",Color:4}]}}",
            "442 + 425:2 1 {display:{Name:\"b\"}}" to "442 1 {BlockEntityTag:{Base:2}}",
        )
    }

    fun `a lingering potion tips eight arrows`() {
        fun around(potion: String, arrow: String = "262 5") = List(9) { if (it == 4) potion else arrow }.joinToString(" + ")
        val since = ALL.filter { it >= 107 }
        check(
            since,
            around("441 1 {Potion:\"minecraft:poison\"}") to "440 8 {Potion:\"minecraft:poison\"}",
            around("441 1 {Potion:\"minecraft:poison\",display:{Name:\"n\"}}") to "440 8 {Potion:\"minecraft:poison\"}",
            around("373 1 {Potion:\"minecraft:poison\"}") to null,
            around("441 1 {Potion:\"minecraft:poison\"}", "440") to null,
        )
        val effect = "{Id:1b,Amplifier:2b,Duration:5,Ambient:1b,ShowParticles:0b}"
        for (protocol in since) OldTable(protocol).check(
            List(9) { if (it == 4) "441 1 {CustomPotionEffects:[$effect,{Id:5b,Duration:7}],Potion:\"minecraft:poison\"}" else "262" },
            "440 8 {Potion:\"minecraft:poison\",CustomPotionEffects:[$effect,{Id:5b,Amplifier:0b,Duration:7,Ambient:0b,ShowParticles:1b}]}",
        )
        for (unknown in listOf("strong_slowness", "turtle_master", "a b")) {
            check(since.filter { it < 315 }, around("441 1 {Potion:\"minecraft:$unknown\"}") to "440 8 {Potion:\"minecraft:water\"}")
            check(since.filter { it >= 315 }, around("441 1 {Potion:\"minecraft:$unknown\"}") to "440 8")
        }
        check(since.filter { it < 315 }, around("441") to "440 8 {Potion:\"minecraft:water\"}")
        check(since.filter { it >= 315 }, around("441") to "440 8")
    }

    fun `shulker boxes are dyed with all they hold`() {
        val items = "{BlockEntityTag:{Items:[{Slot:0b,id:\"minecraft:stone\",Count:3b,Damage:0s}]},display:{Name:\"n\"}}"
        check(ALL.filter { it >= 315 }, *Array(16) { "${219 + it} + 351:$it" to "${234 - it}" },
            "229 1 $items + 351:1 3" to "233 1 $items", "229 + 351:1 + 351:1" to null, "229 + 229 + 351:1" to null)
    }

    fun `the own grid makes them as well`() {
        for (protocol in ALL) {
            val table = OldTable(protocol, 4)
            table.check(listOf("351:4", null, "298", "351:1"), "298 1 {display:{color:9722789}}")
            table.check(listOf(null, "268:50", "268:55", null), "268:44")
            table.check(listOf("425:1", null, "351:4", null), null)
        }
    }

    /** What the grid holds after one take, and what else came into the inventory. */
    private fun taken(protocol: Int, vararg grid: String?): Pair<List<Int?>, List<Int>> {
        val table = OldTable(protocol)
        table.put(*grid)
        assertTrue(table.menu[0] != null, "$protocol ${grid.toList()}")
        ContainerClicks.click(table.menu, 0, 0, Container.PICKUP)
        return grid.indices.map { table.menu[it + 1]?.count } to (10..45).mapNotNull { table.menu[it]?.count }
    }

    fun `a copied book or banner stays`() {
        val book = "{pages:[\"\\\"a\\\"\"],title:\"t\",author:\"x\"}"
        val banner = "{BlockEntityTag:{Base:1,Patterns:[{Pattern:\"bs\",Color:4}]}}"
        for (protocol in ALL) {
            assertEquals(taken(protocol, "387 1 $book", "386 4"), listOf(1, 3) to emptyList<Int>())
            assertEquals(taken(protocol, "425:1", "425:1 1 $banner"), listOf(null, 1) to emptyList<Int>())
            assertEquals(taken(protocol, "425:1 1 $banner", "45", "351:1"), listOf(null, null, null) to emptyList<Int>())
            assertEquals(taken(protocol, "358:7 5", "395 4"), listOf(4, 3) to emptyList<Int>())
            assertEquals(taken(protocol, "387 3 $book", "386"), if (protocol == 47) listOf(0, null) to listOf(2) else listOf(3, null) to emptyList())
            assertEquals(taken(protocol, "425:1 3 $banner", "425:1"), if (protocol == 47) listOf(2, null) to listOf(1) else listOf(3, null) to emptyList())
        }
    }

    /** Measured: only blocks may have a damage their kind does not know. */
    fun `an item with an odd damage makes nothing`() = check(
        ALL,
        "5 + - + - + 280 + - + - + 280" to "269",
        "5 + - + - + 280:5 + - + - + 280" to null,
        "4 + 4 + 4 + 4 + 261:5 1 {Unbreakable:1b} + 4 + 4 + 331 + 4" to null,
        "4 + 4 + 4 + 4 + 261 1 {Unbreakable:1b} + 4 + 4 + 331 + 4" to "23",
        "383" to null,
    )

    /** Measured: a shaped recipe takes such a block where it takes all kinds of it, except for coloured glass and terracotta. */
    fun `a block with an odd damage counts where any kind does`() {
        check(
            ALL,
            "4:10 + - + - + 4 + 4 + - + 4 + 4 + 4" to "67 4",
            "5:9 + 5 + - + 5:2 + 5" to "58",
            "41:3" to "266 9",
            "5:9" to "143",
            "5:9 + 5:9 + - + 5:9 + 5:9 + - + 5:9 + 5:9 + -" to null,
            "1:9 + 1" to null,
            "4:3 + 106" to null,
            "20:3 + 20 + 20 + 20 + 351:1 + 20 + 20 + 20 + 20" to null,
            "172:3 + 172 + 172 + 172 + 351:1 + 172 + 172 + 172 + 172" to null,
        )
        check(listOf(47), "54:3 + 131" to "146", "5:9 + - + 5 + 5 + 5 + 5" to "333")
        check(ALL - 47, "54:3 + 131" to null, "5:9 + - + 5 + 5 + 5 + 5" to null)
    }

    fun `white wool is dyed white and 1_8 makes the enchanted golden apple`() {
        val apple = "41 + 41 + 41 + 41 + 260 + 41 + 41 + 41 + 41"
        check(ALL, "35 + 351:15" to "35", "35:3 + 351:15" to null)
        check(listOf(47), apple to "322:1")
        check(ALL - 47, apple to null)
    }

    fun `1_8 makes a trapped chest only side by side`() {
        check(ALL, "54 + 131" to "146", "131 + 54" to "146")
        check(listOf(47), "54 + - + 131 + -" to null, "54 + - + - + 131" to null)
        check(ALL - 47, "54 + - + 131 + -" to "146", "54 + - + - + 131" to "146")
    }

    /** What the translation would write in another way: a click on them or on what they make would be refused. */
    fun `books, banners and potions are named as the server has them`() {
        val signed = "pages:[\"{\\\"text\\\":\\\"hello\\\"}\",\"a\"],title:\"t\",author:\"x\""
        val patterns = "Patterns:[{Pattern:\"bs\",Color:4}]"
        check(
            ALL,
            "387 1 {$signed} + 386" to "387 1 {$signed,generation:1}",
            "425:2 1 {BlockEntityTag:{Base:5,$patterns}} + 45 + 351:1" to "425:2 1 {BlockEntityTag:{Base:5,Patterns:[{Pattern:\"bs\",Color:4},{Pattern:\"bri\",Color:1}]}}",
        )
        val items = listOf(
            "387 3 {$signed}", "386 1 {pages:[\"a\",\"\"]}", "425:2 1 {BlockEntityTag:{Base:5,$patterns}}", "425:2 4 {BlockEntityTag:{$patterns}}", "425:7 1 {BlockEntityTag:{Base:7}}",
            "373:8193 1 {CustomPotionEffects:[{Id:1b,Amplifier:1b,Duration:100}]}", "1 1 {display:{Name:\"n\"}}",
        )
        val box = "219 1 {BlockEntityTag:{Items:[{Slot:0b,id:\"minecraft:written_book\",Count:1b,Damage:0s,tag:{$signed}}]}}"
        for (protocol in ALL) for (item in items + if (protocol < 315) emptyList() else listOf(box)) {
            val table = OldTable(protocol)
            table.menu.setItem(20, table.arrive(item(item)))
            ContainerClicks.click(table.menu, 20, 0, Container.PICKUP)
            ContainerClicks.click(table.menu, 20, 0, Container.PICKUP)
            ContainerClicks.click(table.menu, 20, 0, Container.QUICK_MOVE)
            assertEquals(table.named(), listOf(item(item), null, item(item)), "$protocol $item")
        }
    }

    fun `every kind of first click takes a special result`() {
        val ways = listOf(
            0 to Container.PICKUP, 1 to Container.PICKUP, 0 to Container.QUICK_MOVE, 4 to Container.SWAP, 0 to Container.THROW, 1 to Container.THROW,
        )
        for (protocol in ALL) for ((button, mode) in ways) {
            val table = OldTable(protocol)
            table.put("298", "351:1 2")
            ContainerClicks.click(table.menu, 0, button, mode)
            val about = "$protocol $button $mode"
            assertEquals(table.named().size, 1, about)
            assertNull(table.menu[0], about)
            assertNull(table.menu[1], about)
            assertEquals(table.menu[2]!!.count, 1, about)
        }
    }

    fun `the result is worked out once per grid`() {
        val table = OldTable(47)
        var known = 0
        (table.session.connection as TestNetwork).known = { known++ }
        table.put("298", "351:1 9")
        val before = known
        table.menu.setItem(20, table.arrive(item("1")))
        ContainerClicks.click(table.menu, 20, 0, Container.PICKUP)
        assertEquals(known, before)
        table.menu.setItem(1, null)
        assertNull(table.menu[0])
    }

    fun `a repair starts when one of two swords is left in the cell`() {
        val table = OldTable(47)
        table.put("268:50 2", "268:55")
        assertNull(table.menu[0])
        table.menu.setItem(1, table.menu[1]!!.with(count = 1))
        assertTrue(ItemRules.same(table.menu[0], table.arrive(item("268:44"))))
    }

    companion object {
        private val ALL = listOf(
            ProtocolVersion.v1_8, ProtocolVersion.v1_9, ProtocolVersion.v1_9_3, ProtocolVersion.v1_10, ProtocolVersion.v1_11, ProtocolVersion.v1_11_1,
        ).map { it.version }

        private val LAYOUTS = mapOf(
            "..#......" to "tr", "....#...." to "mc", ".##..#..." to "rud", ".#.#.#..." to "tts",
            "...###..." to "ms", "......#.." to "bl", "..#.#.#.." to "dls", ".#..#..#." to "cs",
            "...#.#.#." to "bts", ".#.#.#.#." to "mr", ".#.###.#." to "sc", "...#..##." to "lud",
            "........#" to "br", "..#..#..#" to "rs", "....#.#.#" to "bt", ".#..#.#.#" to "gru",
            ".....#.##" to "rd", ".##.##.##" to "vhr", "......###" to "bs", "...######" to "hhb",
            "#........" to "tl", "#.#.#...." to "tt", "#.##.#..." to "ss", "#..#..#.." to "ls",
            "#.#.#..#." to "gra", "#...#...#" to "drs", "#.#.#.#.#" to "cr", "##.#....." to "ld",
            "##.##.##." to "vh", "###......" to "ts", "####.####" to "bo", "######..." to "hh",
        )
    }
}
