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

package org.libreblock.data.world.gamerule

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketHandleException

/** Test vectors of spec ui/world-options-remote part B. */
class GameRulesTest {
    private fun rule(path: String) = GameRules[minecraft(path)]!!
    private fun edits() = GameRules.Edits(GameRules.enabled(setOf(minecraft("vanilla"))))
    private fun all() = GameRules.enabled(setOf(minecraft("vanilla"))).associate { it.identifier to GameRules.format(it.default) }

    private fun names(entries: List<GameRules.Entry>) = entries.map {
        when (it) {
            is GameRules.Entry.Header -> it.category.name.lowercase()
            is GameRules.Entry.Rule -> it.rule.id
        }
    }

    /** Matching on the rule id only: no localized text contains the filter in these vectors. */
    private fun search(edits: GameRules.Edits, text: String) = names(edits.entries { GameRules.matches(GameRules.filter(text), it.id) })

    @Test
    fun `rule table`() {
        assertEquals(59, GameRules.RULES.size)
        assertEquals(58, GameRules.enabled(setOf(minecraft("vanilla"))).size)
        assertEquals(59, GameRules.enabled(setOf(minecraft("vanilla"), minecraft("minecart_improvements"))).size)
        assertEquals("gamerule.category.minecraft.spawning", GameRules.Category.SPAWNING.key)
        assertEquals("gamerule.minecraft.keep_inventory", rule("keep_inventory").key)
    }

    @Test
    fun `integer boxes`() {
        val speed = rule("random_tick_speed")
        assertEquals(12, speed.parse("12"))
        for (text in listOf("12a", "", "2147483648", "-1")) assertNull(speed.parse(text), text)
        assertEquals(-1, rule("fire_spread_radius_around_player").parse("-1"))
        assertNull(rule("fire_spread_radius_around_player").parse("-2"))
        assertEquals(8, rule("max_snow_accumulation_height").parse("8"))
        assertNull(rule("max_snow_accumulation_height").parse("9"))
    }

    @Test
    fun `boolean values from the server`() {
        for ((text, expected) in listOf("true" to true, "false" to false)) {
            val edits = edits()
            edits.receive(mapOf(minecraft("pvp") to text))
            assertTrue(edits.tracked(rule("pvp")))
            assertEquals(expected, edits.working[rule("pvp")])
        }
        val edits = edits()
        edits.receive(mapOf(minecraft("pvp") to "yes"))
        assertFalse(edits.tracked(rule("pvp")))
        assertEquals(true, edits.working[rule("pvp")])
        assertEquals(listOf("player", "pvp"), names(edits.entries()))
    }

    @Test
    fun `list order`() {
        val edits = edits()
        edits.receive(mapOf(minecraft("pvp") to "true", minecraft("keep_inventory") to "false", minecraft("spawn_mobs") to "true", minecraft("random_tick_speed") to "3"))
        assertEquals(listOf("player", "keep_inventory", "pvp", "spawning", "spawn_mobs", "updates", "random_tick_speed"), names(edits.entries()))
    }

    @Test
    fun `all 58 rules`() {
        val edits = edits()
        edits.receive(all())
        val entries = edits.entries()
        assertEquals(65, entries.size)
        assertEquals(listOf("chat", "command_block_output"), names(entries).take(2))
        assertEquals(1564, 24 * entries.size + 4)
        assertEquals(1393, 1564 - (240 - 69))
    }

    @Test
    fun `unparsable value is shown with the default and never sent`() {
        val edits = edits()
        edits.receive(mapOf(minecraft("random_tick_speed") to "-5"))
        val speed = rule("random_tick_speed")
        assertEquals(3, edits.working[speed])
        assertFalse(edits.tracked(speed))
        edits.working[speed] = 7
        assertTrue(edits.changes().isEmpty())
    }

    @Test
    fun `unknown ids are skipped`() {
        val edits = edits()
        edits.receive(mapOf(ResourceLocation.of("example:thing") to "1"))
        assertTrue(edits.entries().isEmpty())
        assertTrue(edits.received)
    }

    @Test
    fun `a known rule outside the working set fails`() {
        assertThrows(PacketHandleException::class.java) { edits().check(mapOf(minecraft("max_minecart_speed") to "8")) }
        GameRules.Edits(GameRules.enabled(setOf(minecraft("minecart_improvements")))).check(mapOf(minecraft("max_minecart_speed") to "8"))
    }

    @Test
    fun search() {
        val edits = edits()
        edits.receive(all())
        assertEquals(listOf("misc", "max_block_modifications", "max_command_forks", "max_command_sequence_length", "mobs", "max_entity_cramming", "updates", "max_snow_accumulation_height"), search(edits, "MAX_"))
        assertEquals(listOf("spawning", "spawn_mobs", "spawn_monsters"), search(edits, "spawn_m"))
        assertEquals(65, search(edits, "").size)
        assertTrue(GameRules.matches("max", null, "Max Value"))
    }

    @Test
    fun `done collects the changed tracked rules`() {
        val edits = edits()
        edits.receive(mapOf(minecraft("keep_inventory") to "false", minecraft("random_tick_speed") to "3"))
        edits.working[rule("keep_inventory")] = true
        edits.working[rule("random_tick_speed")] = 10
        assertEquals(mapOf(minecraft("keep_inventory") to "true", minecraft("random_tick_speed") to "10"), edits.changes())
        assertTrue(edits.pending)
    }

    @Test
    fun `changed back counts as unchanged`() {
        val edits = edits()
        edits.receive(mapOf(minecraft("keep_inventory") to "false"))
        edits.working[rule("keep_inventory")] = true
        edits.working[rule("keep_inventory")] = false
        assertFalse(edits.pending)
        assertTrue(edits.changes().isEmpty())
    }

    @Test
    fun `done is active before the reply`() {
        val edits = edits()
        assertTrue(edits.done)
        assertTrue(edits.changes().isEmpty())
        assertEquals("-1", GameRules.format(-1))
    }

    /** Spec ui/world-create statement 73. */
    @Test
    fun `creation integer rules`() {
        val speed = rule("random_tick_speed")
        assertEquals(listOf<Any?>(5, null, 7, null, null, null, null, null), listOf("5", "-1", "007", "+5", " 5", "5 ", "1.0", "").map { speed.parse(it) })
        assertEquals(2147483647, speed.parse("2147483647"))
        assertNull(speed.parse("2147483648"))
        val minecart = GameRules.enabled(setOf(minecraft("vanilla"), minecraft("minecart_improvements"))).single { it.id == "max_minecart_speed" }
        assertEquals(listOf<Any?>(1000, null, null), listOf("1000", "1001", "0").map { minecart.parse(it) })
    }

    /** Spec ui/world-create statements 68 and 84: the rows of the creation rules screen and stored values of a recreated world. */
    @Test
    fun `creation rule rows and stored values`() {
        val edits = edits()
        edits.receive(all())
        assertEquals(listOf("chat", "command_block_output", "log_admin_commands", "send_command_feedback", "show_advancement_messages", "show_death_messages", "drops", "block_drops"), names(edits.entries()).take(8))
        assertEquals(7, edits.entries().count { it is GameRules.Entry.Header })
        assertEquals(true, rule("keep_inventory").value(1.toByte()))
        assertEquals(false, rule("keep_inventory").value("false"))
        assertEquals(5, rule("random_tick_speed").value(5))
        assertNull(rule("random_tick_speed").value(-5))
    }
}
