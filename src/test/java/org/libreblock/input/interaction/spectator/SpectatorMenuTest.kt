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

package org.libreblock.input.interaction.spectator

import org.junit.jupiter.api.Test
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.scoreboard.team.Team
import org.libreblock.data.scoreboard.team.TeamFormatting
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.input.interaction.spectator.SpectatorMenu.*
import java.util.*
import kotlin.test.*

/** ui/spectator-menu: test vectors on the menu model. */
class SpectatorMenuTest {
    private val local = UUID.fromString("12345678-0000-0000-0000-000000000000")
    private val players = linkedMapOf(
        uuid("80000000-0000-0000-0000-000000000000") to PlayerAdditional("Bo"),
        uuid("ffffffff-ffff-ffff-ffff-ffffffffffff") to PlayerAdditional("Cy"),
        uuid("00000000-0000-0000-8000-000000000000") to PlayerAdditional("Di"),
        uuid("00000000-0000-0000-0000-000000000001") to PlayerAdditional("Ed"),
        uuid("00000000-0000-0000-0000-000000000005") to PlayerAdditional("Ava"),
        uuid("00000000-0000-0000-7fff-ffffffffffff") to PlayerAdditional("Hu"),
        uuid("00000000-0000-0001-0000-000000000000") to PlayerAdditional("Gu"),
        uuid("7fffffff-ffff-ffff-ffff-ffffffffffff") to PlayerAdditional("Fa"),
        uuid("00000000-0000-0000-0000-000000000000") to PlayerAdditional("Sp", gamemode = Gamemodes.SPECTATOR),
        local to PlayerAdditional("Me", gamemode = Gamemodes.SPECTATOR),
    )
    private val sent = ArrayList<UUID>()
    private var now = 1000L
    private val translator = object : Translator {
        override fun translate(key: ResourceLocation?, parent: TextComponent?, restricted: Boolean, vararg data: Any?) = TextComponent(key.toString())
    }

    private fun uuid(text: String) = UUID.fromString(text)
    private fun red() = Team("red", TeamFormatting(TextComponent("red"), color = ChatColors.RED.rgb()), members = linkedSetOf("Ava", "Hu", "Sp", "Zed"))
    private fun team(name: String, vararg members: String) = Team(name, members = linkedSetOf(*members))
    private fun entries(players: Map<UUID, PlayerAdditional> = this.players) = players.map { (uuid, player) -> SpectatorMenu.PlayerEntry(uuid, player) }
    private fun root(vararg teams: Team, random: (Int) -> Int = { 0 }) = SpectatorMenu.root(entries(), teams.toList(), random)
    private fun names(entries: List<Entry>) = entries.map { (it as PlayerEntry).name }
    private fun SpectatorMenu.key(slot: Int, vararg teams: Team) = hotbarKey(slot, now, { root(*teams) }, { sent += it })
    private fun SpectatorMenu.middle() = spectatorKey(now, { root() }, { sent += it })
    private fun SpectatorMenu.wheel(steps: Int) = scroll(steps, now, { sent += it })
    private fun SpectatorMenu.prompt() = prompt(translator)?.message
    private fun SpectatorMenu.slots() = (0 until 9).map { slot(it) }
    private fun teleport(root: Category) = (root.entries[0] as CategoryEntry).category
    private fun teamList(root: Category) = (root.entries[1] as CategoryEntry).category

    @Test
    fun `teleport list is sorted by signed uuid halves without spectators`() {
        assertEquals(listOf("Bo", "Cy", "Di", "Ed", "Ava", "Hu", "Gu", "Fa"), names(teleport(root()).entries))
    }

    @Test
    fun `slots of the first and second page`() {
        val entries = teleport(root()).entries
        val first = (0 until 9).map { SpectatorMenu.slot(entries, 0, it) }
        assertEquals(listOf("Bo", "Cy", "Di", "Ed", "Ava", "Hu", "Gu"), names(first.subList(0, 7).filterNotNull()))
        assertTrue((first[7] as PageEntry).next && first[7]!!.enabled)
        assertSame(CloseEntry, first[8])

        val second = (0 until 9).map { SpectatorMenu.slot(entries, 1, it) }
        assertTrue(second[0] is PageEntry && !(second[0] as PageEntry).next && second[0]!!.enabled)
        assertEquals("Fa", (second[1] as PlayerEntry).name)
        assertTrue(second.subList(2, 7).all { it == null })
        assertTrue((second[7] as PageEntry).next && !second[7]!!.enabled)
        assertSame(CloseEntry, second[8])
    }

    @Test
    fun `page counts`() {
        assertEquals(listOf(1, 1, 2, 2, 3, 4), listOf(0, 7, 8, 13, 14, 20).map { SpectatorMenu.pages(it) })
        val entries = List(20) { CloseEntry }
        assertTrue(SpectatorMenu.slot(entries, 3, 0) is PageEntry)
        assertSame(entries[19], SpectatorMenu.slot(entries, 3, 1))
        assertTrue((2..6).all { SpectatorMenu.slot(entries, 3, it) == null })
        assertFalse(SpectatorMenu.slot(entries, 3, 7)!!.enabled)
    }

    @Test
    fun `team list keeps eligible members and draws the icon uniformly`() {
        val red = red()
        val teams = teamList(root(red, random = { assertEquals(2, it); 1 })).entries
        val entry = teams.single() as TeamEntry
        assertSame(red, entry.team)
        assertEquals(listOf("Ava", "Hu"), entry.members.map { it.name })
        assertEquals("Hu", entry.icon.name)

        val faces = (0 until 2000).map { ((teamList(SpectatorMenu.root(entries(), listOf(red))).entries.single() as TeamEntry).icon.name) }.groupingBy { it }.eachCount()
        assertEquals(setOf("Ava", "Hu"), faces.keys)
        assertTrue(faces.values.all { it in 850..1150 }, faces.toString())
    }

    @Test
    fun `teams without eligible members get no entry`() {
        val root = root(red(), team("blue", "Sp", "Zed"))
        assertEquals(listOf("red"), teamList(root).entries.map { (it as TeamEntry).team.name })
        assertTrue(root.entries[1].enabled)
    }

    @Test
    fun `team order stays while the menu is open`() {
        val menu = SpectatorMenu()
        val teams = arrayOf(red(), team("green", "Bo"))
        menu.key(0, *teams)
        menu.key(1)
        menu.key(1)
        val order = menu.slots().subList(0, 2).map { (it as TeamEntry).team.name }
        assertEquals(setOf("red", "green"), order.toSet())
        assertTrue(menu.slots().subList(2, 7).all { it == null })
        assertFalse(menu.slot(7)!!.enabled)
        menu.key(4)
        menu.key(0)
        assertEquals(order, menu.slots().subList(0, 2).map { (it as TeamEntry).team.name })
    }

    @Test
    fun `root with only an ineligible team`() {
        val menu = SpectatorMenu()
        menu.key(0, team("blue", "Sp", "Zed"))
        val slots = menu.slots()
        assertTrue(slots[0] is CategoryEntry && slots[0]!!.enabled)
        assertTrue(slots[1] is CategoryEntry && !slots[1]!!.enabled)
        assertTrue(slots.subList(2, 7).all { it == null })
        assertFalse(slots[7]!!.enabled)
        assertSame(CloseEntry, slots[8])
    }

    @Test
    fun `activating a team lists its members`() {
        val menu = SpectatorMenu()
        menu.key(0, red())
        menu.key(1)
        menu.key(1)
        menu.key(0)
        menu.key(0)
        assertEquals(listOf("Ava", "Hu"), names(menu.slots().subList(0, 2).filterNotNull()))
        assertEquals(-1, menu.selected)
        assertEquals("minecraft:spectatorMenu.teleport.prompt", menu.prompt())
    }

    @Test
    fun `unlisted members only appear through their team`() {
        players[uuid("00000000-0000-0000-0000-000000000002")] = PlayerAdditional("Un", listed = false)
        val red = red().apply { members += "Un" }
        val root = root(red)
        assertFalse("Un" in names(teleport(root).entries))
        val menu = SpectatorMenu()
        menu.key(0, red)
        repeat(2) { menu.key(1) }
        repeat(2) { menu.key(0) }
        assertEquals(listOf("Un", "Ava", "Hu"), names(menu.slots().subList(0, 3).filterNotNull()))
    }

    @Test
    fun `key sequence through the teleport list`() {
        val menu = SpectatorMenu()
        menu.key(0)
        assertTrue(menu.open)
        assertEquals(-1, menu.selected)
        assertEquals("minecraft:spectatorMenu.root.prompt", menu.prompt())
        assertTrue(sent.isEmpty())

        menu.key(0)
        assertEquals(0, menu.selected)
        assertEquals("minecraft:spectatorMenu.teleport", menu.prompt())

        menu.key(0)
        assertEquals(0, menu.page)
        assertEquals(-1, menu.selected)
        assertEquals("minecraft:spectatorMenu.teleport.prompt", menu.prompt())

        menu.key(7)
        assertEquals("minecraft:spectatorMenu.next_page", menu.prompt())
        menu.key(7)
        assertEquals(1, menu.page)
        assertEquals(7, menu.selected)
        assertFalse(menu.slot(7)!!.enabled)
        assertEquals("minecraft:spectatorMenu.next_page", menu.prompt())

        menu.key(1)
        assertEquals("Fa", menu.prompt())
        menu.key(1)
        assertEquals(listOf(uuid("7fffffff-ffff-ffff-ffff-ffffffffffff")), sent)

        menu.middle()
        assertEquals(2, sent.size)
        assertEquals(sent[0], sent[1])
        assertEquals(Triple(1, 1, "Fa"), Triple(menu.page, menu.selected, menu.prompt()))

        menu.key(0)
        assertEquals("minecraft:spectatorMenu.previous_page", menu.prompt())
        menu.key(0)
        assertEquals(Pair(0, 0), Pair(menu.page, menu.selected))
        assertEquals("Bo", menu.prompt())
        menu.key(0)
        assertEquals(uuid("80000000-0000-0000-0000-000000000000"), sent.last())

        menu.key(8)
        assertEquals("minecraft:spectatorMenu.close", menu.prompt())
        menu.key(8)
        assertFalse(menu.open)
        assertEquals(0L, menu.lastSelection)
        assertNull(menu.prompt())
    }

    @Test
    fun `a player turned spectator stays listed but disabled`() {
        val menu = SpectatorMenu()
        menu.key(0)
        menu.key(0)
        menu.key(0)
        players.values.first { it.name == "Ava" }.gamemode = Gamemodes.SPECTATOR
        menu.key(4)
        assertEquals(4, menu.selected)
        assertEquals("Ava", menu.prompt())
        menu.key(4)
        assertEquals(4, menu.selected)
        assertTrue(sent.isEmpty())
        assertFalse(menu.slot(4)!!.enabled)

        menu.key(3)
        menu.wheel(-1)
        assertEquals(5, menu.selected)
        menu.wheel(1)
        assertEquals(3, menu.selected)
    }

    @Test
    fun `wheel skips empty and disabled slots`() {
        val menu = SpectatorMenu()
        menu.key(0)
        now = 2000
        assertTrue(menu.wheel(-1))
        assertEquals(0, menu.selected)
        assertEquals(2000L, menu.lastSelection)

        now = 2100
        menu.wheel(-1)
        assertEquals(8, menu.selected)

        now = 2200
        menu.wheel(-1)
        assertEquals(8, menu.selected)
        assertEquals(2100L, menu.lastSelection)

        menu.wheel(3)
        assertEquals(8, menu.selected)
        assertEquals(2100L, menu.lastSelection)

        menu.wheel(1)
        assertEquals(0, menu.selected)
        assertEquals(2200L, menu.lastSelection)
    }

    @Test
    fun `wheel up from no selection does nothing`() {
        val menu = SpectatorMenu()
        menu.key(0)
        now = 3000
        assertTrue(menu.wheel(1))
        assertEquals(-1, menu.selected)
        assertEquals(1000L, menu.lastSelection)
    }

    @Test
    fun `wheel without a menu is not taken`() {
        val menu = SpectatorMenu()
        assertFalse(menu.wheel(1))
        assertFalse(menu.open)
    }

    @Test
    fun `spectator key confirms a number key selection`() {
        val menu = SpectatorMenu()
        menu.key(0)
        menu.key(0)
        menu.middle()
        assertEquals("minecraft:spectatorMenu.teleport.prompt", menu.prompt())
        assertEquals(-1, menu.selected)
        menu.middle()
        assertEquals(-1, menu.selected)
        assertEquals("minecraft:spectatorMenu.teleport.prompt", menu.prompt())
    }

    @Test
    fun `menu ends on the first drawn frame at 5000 ms`() {
        val menu = SpectatorMenu()
        now = 10_000
        menu.key(0)
        val fade = menu.frame(14_999)
        assertEquals(0.0005f, fade, 1.0e-6f)
        assertEquals(0, (fade * 255).toInt())
        assertTrue(menu.open)
        assertEquals(0.5f, SpectatorMenu.fade(4000))
        assertEquals(1.0f, SpectatorMenu.fade(0))
        assertTrue(menu.frame(15_000) <= 0.0f)
        assertFalse(menu.open)
        assertEquals(0L, menu.lastSelection)
    }

    @Test
    fun `without drawn frames the menu survives`() {
        val menu = SpectatorMenu()
        now = 10_000
        menu.key(0)
        now = 40_000
        menu.key(2)
        assertTrue(menu.open)
        assertEquals(-1, menu.selected)
        assertEquals(40_000L, menu.lastSelection)
        assertTrue(menu.frame(70_000) <= 0.0f)
        assertFalse(menu.open)
    }

    @Test
    fun `team name and colour are read live`() {
        val red = red()
        val menu = SpectatorMenu()
        menu.key(0, red)
        menu.key(1)
        menu.key(1)
        menu.key(0)
        red.update(TextComponent("Rouge"), TextComponent(""), TextComponent(""), ChatColors.BLUE.rgb(), red.friendlyFire, red.visibility.invisibleTeam, red.visibility.name, red.collisions)
        assertEquals("Rouge", menu.prompt())
        val entry = menu.slot(0) as TeamEntry
        assertEquals(ChatColors.BLUE.rgb().rgb, entry.team.formatting.color?.rgb)
        assertEquals(listOf("Ava", "Hu"), entry.members.map { it.name })
    }

    @Test
    fun `the root takes listed and game mode from one snapshot and checks enabled live`() {
        val firstUuid = uuid("00000000-0000-0000-0000-000000000010")
        val secondUuid = uuid("00000000-0000-0000-0000-000000000011")
        val first = PlayerAdditional("Al")
        val second = PlayerAdditional("Bo")
        val backing = linkedMapOf(firstUuid to first, secondUuid to second)
        var yielded = 0
        val players = object : Map<UUID, PlayerAdditional> by backing {
            override val entries: Set<Map.Entry<UUID, PlayerAdditional>> get() = object : Set<Map.Entry<UUID, PlayerAdditional>> {
                override val size get() = backing.size
                override fun isEmpty() = backing.isEmpty()
                override fun contains(element: Map.Entry<UUID, PlayerAdditional>) = element in backing.entries
                override fun containsAll(elements: Collection<Map.Entry<UUID, PlayerAdditional>>) = backing.entries.containsAll(elements)
                override fun iterator(): Iterator<Map.Entry<UUID, PlayerAdditional>> {
                    val iterator = backing.entries.iterator()
                    return object : Iterator<Map.Entry<UUID, PlayerAdditional>> {
                        override fun hasNext() = iterator.hasNext()
                        override fun next(): Map.Entry<UUID, PlayerAdditional> {
                            val entry = iterator.next()
                            if (++yielded == 2) {
                                first.listed = false
                                first.gamemode = Gamemodes.SPECTATOR
                            }
                            return entry
                        }
                    }
                }
            }
        }

        val root = SpectatorMenu.root(entries(players), listOf(team("red", "Al")))
        val teleport = (root.entries[0] as CategoryEntry).category.entries
        assertEquals(listOf("Al", "Bo"), teleport.map { (it as PlayerEntry).name })
        assertFalse((teleport[0] as PlayerEntry).enabled)
        val teams = (root.entries[1] as CategoryEntry).category.entries
        val red = teams.single() as TeamEntry
        assertEquals(listOf("Al"), red.members.map { it.name })
    }

    @Test
    fun `a removed team keeps its entry`() {
        val red = red()
        val menu = SpectatorMenu()
        menu.key(0, red)
        menu.key(1)
        menu.key(1)
        red.members.clear()
        assertTrue(menu.slot(0)!!.enabled)
        menu.key(0)
        assertEquals("red", menu.prompt())
        menu.key(0)
        assertEquals(listOf("Ava", "Hu"), names(menu.slots().subList(0, 2).filterNotNull()))
    }

    @Test
    fun `a team whose members all turned spectator gives an empty list`() {
        val menu = SpectatorMenu()
        menu.key(0, red())
        menu.key(1)
        menu.key(1)
        menu.key(0)
        for (player in players.values) if (player.name == "Ava" || player.name == "Hu") player.gamemode = Gamemodes.SPECTATOR
        assertTrue(menu.slot(0)!!.enabled)
        menu.key(0)
        assertTrue(menu.slots().subList(0, 7).all { it == null })
        assertFalse(menu.slot(7)!!.enabled)
        assertEquals("minecraft:spectatorMenu.teleport.prompt", menu.prompt())
    }

    @Test
    fun `pressing an empty slot only resets the timer`() {
        val menu = SpectatorMenu()
        menu.key(0)
        now = 2500
        menu.key(4)
        assertEquals(-1, menu.selected)
        assertEquals(2500L, menu.lastSelection)
    }

    @Test
    fun `player names are literal`() {
        val entry = teleport(root()).entries[0]
        assertEquals("Bo", SpectatorMenu.name(entry, translator).message)
        assertTrue(SpectatorMenu.name(entry, translator) is TextComponent)
        assertIs<ChatComponent>(SpectatorMenu.name(CloseEntry, translator))
    }
}
