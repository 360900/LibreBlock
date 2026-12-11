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

package org.libreblock.input.interaction

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.StatusEffectInstance
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.effects.mining.MiningEffect
import org.libreblock.data.registries.effects.other.OtherEffect
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.interaction.InteractionManager.Keys
import org.libreblock.input.interaction.InteractionSpecUtil.action
import org.libreblock.input.interaction.InteractionSpecUtil.bytes
import org.libreblock.input.interaction.InteractionSpecUtil.clientTick
import org.libreblock.input.interaction.InteractionSpecUtil.create
import org.libreblock.input.interaction.InteractionSpecUtil.creative
import org.libreblock.input.interaction.InteractionSpecUtil.encode
import org.libreblock.input.interaction.InteractionSpecUtil.hold
import org.libreblock.input.interaction.InteractionSpecUtil.modify
import org.libreblock.input.interaction.InteractionSpecUtil.press
import org.libreblock.input.interaction.InteractionSpecUtil.state
import org.libreblock.input.interaction.InteractionSpecUtil.stone
import org.libreblock.input.interaction.InteractionSpecUtil.tags
import org.libreblock.protocol.network.session.play.tick.Ticks.Companion.ticks
import org.libreblock.protocol.packets.c2s.play.entity.player.PlayerActionC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.PlayerActionC2SP.Actions
import org.libreblock.protocol.packets.c2s.play.entity.player.PunchC2SP
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** combat/interaction, Breaking blocks: test vectors. */
@Test(groups = ["interaction"])
class BreakingIT {

    private fun player(): LocalPlayerEntity {
        val player = create()
        player.session.tags(
            "mineable/pickaxe" to setOf("stone", "obsidian"),
            "mineable/shovel" to setOf("dirt"),
            "incorrect_for_wooden_tool" to setOf("obsidian"),
            "incorrect_for_gold_tool" to setOf("obsidian"),
            "incorrect_for_stone_tool" to setOf("obsidian"),
            "incorrect_for_iron_tool" to setOf("obsidian"),
            "sword_efficient" to setOf("oak_leaves"),
            "sword_instantly_mines" to setOf("bamboo"),
            "shears_extreme_breaking_speed" to setOf("oak_leaves"),
        )
        return player
    }

    private fun LocalPlayerEntity.progress(block: String) = session.camera.interactions.breaking.progress(state(session, block))

    private fun additions(progress: Float): Int {
        var sum = 0.0f
        var count = 0
        while (sum < 1.0f) {
            sum += progress
            count++
            if (count > 100000) return -1
        }
        return count
    }

    private fun LocalPlayerEntity.additions(block: String, tool: String? = null): Int {
        hold(tool)
        return additions(progress(block))
    }

    private fun LocalPlayerEntity.haste(amplifier: Int) = run { effects += StatusEffectInstance(MiningEffect.Haste, amplifier, 100000.ticks) }
    private fun LocalPlayerEntity.fatigue(amplifier: Int) = run { effects += StatusEffectInstance(MiningEffect.MiningFatigue, amplifier, 100000.ticks) }
    private fun LocalPlayerEntity.conduit(amplifier: Int) = run { effects += StatusEffectInstance(OtherEffect.ConduitPower, amplifier, 100000.ticks) }
    private fun LocalPlayerEntity.water() = physics.submersion::eye.forceSet(session.registries.fluid[WaterFluid])

    fun `stone by hand`() {
        val player = player()
        val progress = player.progress("stone")
        assertEquals(progress, 7158279.0f * Math.scalb(1.0f, -30))
        var sum = 0.0f
        repeat(150) { sum += progress }
        assertEquals(sum.toDouble(), 0.99999922513961792)
        assertEquals(additions(progress), 151)
    }

    fun `stone with wooden pickaxe`() {
        val player = player()
        player.hold("wooden_pickaxe")
        assertEquals(player.progress("stone").toDouble(), 0.04444444552063942)
        assertEquals(player.additions("stone", "wooden_pickaxe"), 23)
    }

    fun `stone with pickaxes`() {
        val player = player()
        assertEquals(player.additions("stone", "stone_pickaxe"), 12)
        assertEquals(player.additions("stone", "iron_pickaxe"), 8)
        assertEquals(player.additions("stone", "golden_pickaxe"), 4)
        assertEquals(player.additions("stone", "diamond_pickaxe"), 6)
        assertEquals(player.additions("stone", "netherite_pickaxe"), 5)
    }

    fun `stone with efficiency`() {
        val player = player()
        player.modify(MinecraftAttributes.MINING_EFFICIENCY, 26.0)
        assertEquals(player.additions("stone", "diamond_pickaxe"), 2)
    }

    fun `stone with efficiency and haste breaks instantly`() {
        val player = player()
        player.modify(MinecraftAttributes.MINING_EFFICIENCY, 26.0)
        player.haste(1)
        player.hold("netherite_pickaxe")
        assertEquals(player.progress("stone"), 49.0f / 1.5f / 30.0f)
        assertTrue(player.progress("stone") >= 1.0f)
    }

    /** Spec entity/effects 23 and its test vectors. */
    fun `haste, conduit power and mining fatigue factors`() {
        val haste = player().apply { haste(1) }
        assertEquals(haste.progress("stone"), 1.0f * (1.0f + 2 * 0.2f) / 1.5f / 100)
        assertEquals(haste.progress("stone"), 0.0093333f, 1.0E-7f)
        val conduit = player().apply { haste(0); conduit(2) }
        assertEquals(conduit.progress("stone"), 1.0f * (1.0f + 3 * 0.2f) / 1.5f / 100)
        assertEquals(player().apply { conduit(0) }.progress("stone"), 1.0f * (1.0f + 1 * 0.2f) / 1.5f / 100)
        assertEquals(player().apply { haste(255) }.progress("stone"), (1.0f + 256 * 0.2f) / 1.5f / 100)
        for ((amplifier, factor) in listOf(0 to 0.3f, 1 to 0.09f, 2 to 0.027f)) {
            val progress = player().apply { fatigue(amplifier) }.progress("stone")
            assertEquals(progress, Math.pow(0.3, amplifier + 1.0).toFloat() / 1.5f / 100)
            assertEquals(progress * 150, factor, 1.0E-6f)
        }
        assertEquals(player().apply { fatigue(255) }.progress("stone"), 0.0f)
        val both = player().apply { haste(1); fatigue(0) }
        assertEquals(both.progress("stone"), 1.0f * (1.0f + 2 * 0.2f) * 0.3f / 1.5f / 100)
    }

    fun `stone not on ground`() {
        val player = player()
        player.physics.onGround = false
        assertEquals(player.additions("stone", "diamond_pickaxe"), 29)
    }

    fun `stone with eye in water`() {
        val player = player()
        player.water()
        assertEquals(player.additions("stone", "diamond_pickaxe"), 29)
        player.physics.onGround = false
        assertEquals(player.additions("stone", "diamond_pickaxe"), 141)
        player.modify(MinecraftAttributes.SUBMERGED_MINING_SPEED, 0.8)
        assertEquals(player.additions("stone", "diamond_pickaxe"), 29)
    }

    fun `stone with mining fatigue`() {
        val player = player()
        player.fatigue(0)
        assertEquals(player.additions("stone", "diamond_pickaxe"), 19)
        val other = player()
        other.fatigue(2)
        assertEquals(other.additions("stone", "diamond_pickaxe"), 209)
    }

    fun obsidian() {
        val player = player()
        assertEquals(player.additions("obsidian", "diamond_pickaxe"), 188)
        assertEquals(player.additions("obsidian", "netherite_pickaxe"), 167)
        assertEquals(player.additions("obsidian", "iron_pickaxe"), 834)
        player.modify(MinecraftAttributes.MINING_EFFICIENCY, 26.0)
        assertEquals(player.additions("obsidian", "diamond_pickaxe"), 45)
        player.haste(1)
        assertEquals(player.additions("obsidian", "diamond_pickaxe"), 32)
    }

    fun dirt() {
        val player = player()
        assertEquals(player.additions("dirt"), 15)
        assertEquals(player.additions("dirt", "wooden_shovel"), 8)
        player.haste(1)
        assertEquals(player.additions("dirt"), 11)
    }

    fun leaves() {
        val player = player()
        assertEquals(player.additions("oak_leaves"), 6)
        assertEquals(player.additions("oak_leaves", "iron_sword"), 4)
        assertEquals(player.additions("oak_leaves", "shears"), 1)
        assertTrue(player.progress("oak_leaves") >= 1.0f)
    }

    fun cobweb() {
        val player = player()
        player.hold("iron_sword")
        assertEquals(player.progress("cobweb"), 0.125f)
        assertEquals(player.additions("cobweb", "iron_sword"), 8)
        assertEquals(player.additions("cobweb", "shears"), 8)
    }

    fun `bamboo with sword is instant`() {
        val player = player()
        player.hold("iron_sword")
        assertTrue(player.progress("bamboo") >= 1.0f)
    }

    fun `short grass is infinite`() {
        val player = player()
        player.hold("stone")
        assertEquals(player.progress("short_grass"), Float.POSITIVE_INFINITY)
    }

    fun `bedrock never breaks`() {
        val player = player()
        player.hold("diamond_pickaxe")
        assertEquals(player.progress("bedrock"), 0.0f)
    }

    fun `press attack on stone below`() {
        val player = create(pitch = 90.0f)
        val session = player.session
        session.world[BlockPosition(0, 63, 0)] = stone(session)
        player.press(Keys.ATTACK)
        val packets = player.clientTick()
        assertEquals(packets.size, 3)
        assertEquals(session.encode(packets[0] as PlayerActionC2SP), bytes(0x29, 0x00, 0, 0, 0, 0, 0, 0, 0, 0x3F, 0x01, 0x01))
        assertEquals(session.encode(packets[1] as PunchC2SP), bytes(0x2E))
        assertTrue(packets[2] is PunchC2SP)
        assertEquals(session.camera.interactions.breaking.progress, 7158279.0f * Math.scalb(1.0f, -30))
    }

    fun `survival timeline with diamond pickaxe`() {
        val player = create(floor = true)
        val session = player.session
        session.tags("mineable/pickaxe" to setOf("stone"))
        player.hold("diamond_pickaxe")
        session.world[BlockPosition(0, 65, 2)] = stone(session)
        session.world[BlockPosition(0, 65, 3)] = stone(session)
        player.press(Keys.ATTACK)

        val t0 = player.clientTick()
        assertEquals(action(t0[0]), action(Actions.START_DIGGING, BlockPosition(0, 65, 2), Directions.NORTH, 1))
        assertTrue(t0[1] is PunchC2SP && t0[2] is PunchC2SP && t0.size == 3)
        assertEquals(session.camera.interactions.breaking.progress, 0.17777778f)
        for (tick in 1..4) {
            val packets = player.clientTick()
            assertEquals(packets.size, 1, "tick $tick")
            assertTrue(packets[0] is PunchC2SP)
        }
        val t5 = player.clientTick()
        assertEquals(action(t5[0]), action(Actions.FINISHED_DIGGING, BlockPosition(0, 65, 2), Directions.NORTH, 2))
        assertTrue(t5[1] is PunchC2SP && t5.size == 2)
        assertNull(session.world[BlockPosition(0, 65, 2)])
        assertEquals(session.camera.interactions.breaking.delay, 5)
        for (tick in 6..10) {
            val packets = player.clientTick()
            assertEquals(packets.size, 1, "tick $tick")
            assertTrue(packets[0] is PunchC2SP)
        }
        val t11 = player.clientTick()
        assertEquals(action(t11[0]), action(Actions.START_DIGGING, BlockPosition(0, 65, 3), Directions.NORTH, 3))
        assertTrue(t11[1] is PunchC2SP && t11.size == 2)
        assertEquals(session.camera.interactions.breaking.progress, 0.0f)
        player.clientTick()
        assertEquals(session.camera.interactions.breaking.progress, 0.17777778f)
    }

    fun `creative timeline`() {
        val player = create(floor = true)
        val session = player.session
        player.creative()
        for (z in 2..4) session.world[BlockPosition(0, 65, z)] = stone(session)
        player.press(Keys.ATTACK)
        var sequence = 0
        for (tick in 0..12) {
            val packets = player.clientTick().filterIsInstance<PlayerActionC2SP>()
            if (tick % 6 == 0) {
                assertEquals(packets.size, 1, "tick $tick")
                assertEquals(packets[0].action, Actions.START_DIGGING)
                assertEquals(packets[0].sequence, ++sequence)
                assertNull(session.world[BlockPosition(0, 65, 2 + tick / 6)])
            } else {
                assertEquals(packets.size, 0, "tick $tick")
            }
        }
    }

    fun `releasing attack cancels the break`() {
        val player = create(floor = true)
        val session = player.session
        session.world[BlockPosition(0, 65, 2)] = stone(session)
        player.press(Keys.ATTACK)
        player.clientTick()
        session.camera.interactions.attackDown = false
        val packets = player.clientTick()
        assertEquals(packets.size, 1)
        assertEquals(action(packets[0]), action(Actions.CANCELLED_DIGGING, BlockPosition(0, 65, 2), Directions.DOWN, 0))
    }

    fun `waterlogged slab becomes water`() {
        val player = create()
        val session = player.session
        val slab = state(session, "oak_slab").withProperties(BlockProperties.WATERLOGGED to true)
        session.world[BlockPosition(0, 65, 2)] = slab
        assertTrue(session.camera.interactions.breaking.destroy(BlockPosition(0, 65, 2)))
        assertEquals(session.world[BlockPosition(0, 65, 2)], state(session, "water"))
    }
}
