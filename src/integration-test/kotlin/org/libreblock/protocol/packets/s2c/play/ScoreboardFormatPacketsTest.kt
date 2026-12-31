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

package org.libreblock.protocol.packets.s2c.play

import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.events.hover.ItemHoverEvent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.read
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.readError
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.session
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.text
import org.libreblock.protocol.packets.s2c.play.scoreboard.objective.CreateObjectiveS2CP
import org.libreblock.protocol.packets.s2c.play.scoreboard.objective.ObjectiveS2CF
import org.libreblock.protocol.packets.s2c.play.scoreboard.score.PutScoreboardScoreS2CP
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.annotations.Test

/** Number formats and score display names reach the sidebar (spec ui/hud statement 49). */
@Test(groups = ["protocol"])
class ScoreboardFormatPacketsTest {
    private val session = session()
    private val gold = "0A 08 00 05 63 6F 6C 6F 72 00 04 67 6F 6C 64 00"

    fun `an unknown id in the hover event of a format fails the packet`() {
        fun style(entity: String): String {
            val event = mapOf("action" to "show_entity", "id" to entity, "uuid" to "00000000-0000-0000-0000-000000000001")
            return OutByteBuffer().apply { writeNBTTag(mapOf("text" to "", "hover_event" to event), true) }.toArray().joinToString("") { "%02x".format(it) }
        }
        for (format in listOf("01", "02")) {
            read(session, "01 71 00 ${text("Obj")} 00 01 $format ${style("minecraft:pig")}", { ObjectiveS2CF.create(it) })
            readError(session, "01 71 00 ${text("Obj")} 00 01 $format ${style("minecraft:nope")}", { ObjectiveS2CF.create(it) })
        }
    }

    fun `formats of an older server keep the connection`() {
        val style = mapOf("color" to "gold", "hover_event" to mapOf("action" to "show_item", "id" to "minecraft:chain"))
        fun bytes(style: Map<String, Any>) = OutByteBuffer().apply { writeNBTTag(style, true) }.toArray().joinToString("") { "%02x".format(it) }
        val session = session()
        (session.connection as TestNetwork).serverProtocol = 772
        fun format(format: String) = (read(session, "01 71 00 ${text("Obj")} 00 01 $format", { ObjectiveS2CF.create(it) }) as CreateObjectiveS2CP).format!!.format(5) as TextComponent

        val styled = format("01 ${bytes(style)}")
        assertEquals(styled.message, "5")
        assertEquals(styled.color, ChatColors.GOLD)
        val fixed = format("02 ${bytes(style + ("text" to "F"))}")
        assertEquals(fixed.message, "F")
        assertEquals(fixed.color, ChatColors.GOLD)
    }

    fun `renamed ids from a translating proxy keep the connection`() {
        fun format(event: Map<String, String>): TextComponent {
            val style = OutByteBuffer().apply { writeNBTTag(mapOf("color" to "gold", "hover_event" to event), true) }.toArray().joinToString("") { "%02x".format(it) }
            return (read(session, "01 71 00 ${text("Obj")} 00 01 01 $style", { ObjectiveS2CF.create(it) }) as CreateObjectiveS2CP).format!!.format(5) as TextComponent
        }
        fun item(id: String) = format(mapOf("action" to "show_item", "id" to id))
        fun entity(id: String) = format(mapOf("action" to "show_entity", "id" to id, "uuid" to "00000000-0000-0000-0000-000000000001"))
        for ((old, new) in mapOf(
            "chain" to "iron_chain",
            "ocean_explorer_map" to "ocean_monument_map",
            "swamp_explorer_map" to "swamp_hut_map",
            "trial_explorer_map" to "buried_trial_chambers_map",
            "woodland_explorer_map" to "woodland_mansion_map",
            "jungle_explorer_map" to "jungle_pyramid_map",
        )) {
            assertEquals((item(old).hoverEvent as ItemHoverEvent).template["id"], "minecraft:$new")
        }
        for ((old, new) in mapOf("boat" to "oak_boat", "chest_boat" to "oak_chest_boat", "potion" to "splash_potion", "zombie_pigman" to "zombified_piglin")) {
            assertNotNull(entity(old).hoverEvent)
            assertEquals(entity(old).hoverEvent, entity(new).hoverEvent)
        }
    }

    fun `an unknown id of an older server only loses the hover event`() {
        val session = session()
        (session.connection as TestNetwork).serverProtocol = 772
        for (event in listOf(mapOf("id" to "minecraft:nope"), mapOf("id" to "minecraft:stone", "components" to mapOf("minecraft:nope" to 1)))) {
            val style = OutByteBuffer().apply { writeNBTTag(mapOf("color" to "gold", "hover_event" to event + ("action" to "show_item")), true) }.toArray().joinToString("") { "%02x".format(it) }
            val text = (read(session, "01 71 00 ${text("Obj")} 00 01 01 $style", { ObjectiveS2CF.create(it) }) as CreateObjectiveS2CP).format!!.format(5) as TextComponent
            assertEquals(text.color, ChatColors.GOLD)
            assertEquals(text.hoverEvent, null)
        }
    }

    fun `a style is decoded once and only its style counts`() {
        val event = mapOf("action" to "show_entity", "id" to "minecraft:pig", "uuid" to "00000000-0000-0000-0000-000000000001")
        val style = mapOf("color" to "gold", "bold" to 1.toByte(), "extra" to listOf("no"), "type" to "keybind", "hover_event" to event)
        val hex = OutByteBuffer().apply { writeNBTTag(style, true) }.toArray().joinToString("") { "%02x".format(it) }
        val format = (read(session, "01 71 00 ${text("Obj")} 00 01 01 $hex", { ObjectiveS2CF.create(it) }) as CreateObjectiveS2CP).format!!
        val first = format.format(5) as TextComponent
        val second = format.format(-12) as TextComponent
        assertEquals(listOf(first.message, second.message), listOf("5", "-12"))
        assertNotNull(first.hoverEvent)
        assertSame(first.hoverEvent, second.hoverEvent)
        first.italic()
        assertEquals((format.format(5) as TextComponent).formatting, second.formatting)
        assertEquals(second, TextComponent("-12", ChatColors.GOLD, hoverEvent = second.hoverEvent).bold())
    }

    fun `objective and score formats`() {
        read(session, "01 6F 00 ${text("Obj")} 00 01 01 $gold", { ObjectiveS2CF.create(it) }).handle(session)
        val objective = session.scoreboard.objectives["o"]!!

        read(session, "01 70 01 6F 05 01 ${text("Pat")} 01 02 ${text("x")}", ::PutScoreboardScoreS2CP).handle(session)
        val named = objective.scores["p"]!!
        assertEquals(named.display?.message, "Pat")
        assertEquals(HudSpec.scoreText(named.value, named.format, objective.format, HudSpec.SIDEBAR_FORMAT).message, "x")

        read(session, "01 70 01 6F 07 00 00", ::PutScoreboardScoreS2CP).handle(session)
        val plain = objective.scores["p"]!!
        assertNull(plain.display)
        val text = HudSpec.scoreText(plain.value, plain.format, objective.format, HudSpec.SIDEBAR_FORMAT) as TextComponent
        assertEquals(text.message, "7")
        assertEquals(text.color, ChatColors.GOLD)

        read(session, "01 6F 02 ${text("Obj")} 00 00", { ObjectiveS2CF.create(it) }).handle(session)
        assertNull(objective.format)
        assertEquals((HudSpec.scoreText(plain.value, plain.format, objective.format, HudSpec.SIDEBAR_FORMAT) as TextComponent).color, ChatColors.RED)
    }
}
