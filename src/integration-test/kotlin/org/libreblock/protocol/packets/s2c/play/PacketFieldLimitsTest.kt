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

import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.registries.FeatureFlags
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.common.FeaturesS2CP
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.read
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.readError
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.session
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.text
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.varInt
import org.libreblock.protocol.packets.s2c.play.bossbar.BossbarS2CF
import org.libreblock.protocol.packets.s2c.play.chat.ChatMessageS2CP
import org.libreblock.protocol.packets.s2c.play.chat.ChatSuggestionsS2CP
import org.libreblock.protocol.packets.s2c.play.debug.DebugSampleS2CP
import org.libreblock.protocol.packets.s2c.play.entity.EntityEquipmentS2CP
import org.libreblock.protocol.packets.s2c.play.entity.move.PlayerFaceS2CP
import org.libreblock.protocol.packets.s2c.play.item.BookS2CP
import org.libreblock.protocol.packets.s2c.play.scoreboard.objective.ObjectiveS2CF
import org.libreblock.protocol.packets.s2c.play.scoreboard.objective.UnknownObjectiveActionS2CP
import org.libreblock.protocol.packets.s2c.play.world.ParticleS2CP
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Ids outside the list of a packet field: some fail the packet, others fall back. */
@Test(groups = ["packet"])
class PacketFieldLimitsTest {
    private val session: PlaySession by lazy { session() }
    private val uuid = "0000000000000000" + "0000000000000001"
    private val vec = "00".repeat(24)

    fun `boss bar`() {
        fun bar(hex: String) = { read(session, uuid + hex) { BossbarS2CF.create(it) } }
        fun style(color: Int, overlay: Int) = "04" + varInt(color) + varInt(overlay)
        bar(style(6, 4))()
        for (bad in listOf("06", varInt(-1), style(7, 0), style(-1, 0), style(0, 5), style(0, -1), "00" + "080000" + "3F800000" + "07" + "00" + "00")) readError(session, uuid + bad) { BossbarS2CF.create(it) }
    }

    fun objective() {
        for (method in listOf("00", "02")) {
            read(session, "01 6F $method ${text("O")} 01 00") { ObjectiveS2CF.create(it) }
            for (type in listOf(2, -1)) readError(session, "01 6F $method ${text("O")} ${varInt(type)} 00") { ObjectiveS2CF.create(it) }
        }
        for (method in listOf("03", "FF")) assertTrue(read(session, "01 6F $method") { ObjectiveS2CF.create(it) } is UnknownObjectiveActionS2CP)
    }

    fun `look at anchors`() {
        read(session, "01 $vec 01 05 01", ::PlayerFaceS2CP)
        for (bad in listOf("02 $vec 00", "${varInt(-1)} $vec 00", "00 $vec 01 05 02")) readError(session, bad, ::PlayerFaceS2CP)
    }

    fun `debug sample`() {
        read(session, "00 00", ::DebugSampleS2CP)
        for (type in listOf(1, -1)) readError(session, "00 ${varInt(type)}", ::DebugSampleS2CP)
    }

    fun `equipment slots`() {
        assertEquals(read(session, "05 87 00 00 00", ::EntityEquipmentS2CP).equipment.map { it.first }, listOf(EquipmentSlots.SADDLE, EquipmentSlots.MAIN_HAND))
        for (slot in listOf("08", "88", "7F")) readError(session, "05 $slot 00", ::EntityEquipmentS2CP)
    }

    fun `book hand falls back to the main hand`() {
        assertEquals(read(session, "01", ::BookS2CP).hand, Hands.OFF)
        for (hand in listOf(0, 2, 5, -1)) assertEquals(read(session, varInt(hand), ::BookS2CP).hand, Hands.MAIN)
    }

    fun `chat completions fall back to add`() {
        assertEquals(read(session, "02 00", ::ChatSuggestionsS2CP).action, ChatSuggestionsS2CP.Actions.SET)
        for (action in listOf(0, 3, -1)) assertEquals(read(session, varInt(action) + "00", ::ChatSuggestionsS2CP).action, ChatSuggestionsS2CP.Actions.ADD)
    }

    fun `particle type and randomization`() {
        val rest = "00 00 $vec ${"00".repeat(24)} 05"
        for ((id, type) in listOf(0 to 0, 1 to 1, 2 to 2, 3 to 0, -1 to 0)) assertEquals(read(session, "1E $rest ${varInt(id)}", ::ParticleS2CP).randomizationType.ordinal, type)
        for (type in listOf(5000, -1)) readError(session, "${varInt(type)} $rest 00", ::ParticleS2CP)
    }

    fun `a system message needs content`() {
        for (bad in listOf("0A 00 00", "00 00")) readError(session, bad, ::ChatMessageS2CP)
    }

    fun `unknown feature flags are skipped`() {
        fun string(value: String) = "%02x".format(value.length) + value.toByteArray().joinToString("") { "%02x".format(it) }
        val packet = read(session, "02" + string("minecraft:nope") + string("minecraft:vanilla"), ::FeaturesS2CP)
        assertEquals(FeatureFlags.enabled(packet.features), setOf(minecraft("vanilla")))
    }
}
