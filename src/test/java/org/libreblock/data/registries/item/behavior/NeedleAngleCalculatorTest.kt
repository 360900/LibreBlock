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

package org.libreblock.data.registries.item.behavior

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.junit.jupiter.api.Test
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.GlobalPosition
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.world.positions.BlockPosition
import java.util.Random
import kotlin.test.assertEquals

class NeedleAngleCalculatorTest {

    private class TestItem(id: String) : Item(minecraft(id))

    private class FixedFloatRandom(private val value: Float) : Random(0L) {
        var draws = 0
        override fun nextFloat(): Float {
            draws++
            return value
        }
    }

    @Test
    fun `compass valid target test vectors south and east`() {
        val compass = ItemStack(TestItem("compass"))
        val overworld = minecraft("overworld")
        val target = NeedleAngleCalculator.TargetPosition(overworld, BlockPosition(10, 64, 0))
        val node = NeedleAngleCalculator.CompassNode(wobble = false, targetMode = NeedleAngleCalculator.CompassTarget.SPAWN)

        // Visual yaw 0 deg (south) -> 0.75 (scaled 32 -> 24.0, sprite 08)
        val south = node.evaluate(
            stack = compass,
            hasOwner = true,
            hasClientLevel = true,
            levelDimension = overworld,
            gameTime = 1L,
            runsNormally = true,
            ownerPosition = Vec3d(0.5, 64.0, 0.5),
            ownerVisualYaw = 0.0f,
            isLocalPlayer = false,
            seed = 0,
            spawnPosition = target,
        )
        assertEquals(0.75f, south, 1e-6f)
        assertEquals(8, NeedleAngleCalculator.compassSpriteIndex(south))

        // Visual yaw -90 deg (east) -> 0.0 (sprite 16, straight ahead)
        val east = node.evaluate(
            stack = compass,
            hasOwner = true,
            hasClientLevel = true,
            levelDimension = overworld,
            gameTime = 1L,
            runsNormally = true,
            ownerPosition = Vec3d(0.5, 64.0, 0.5),
            ownerVisualYaw = -90.0f,
            isLocalPlayer = false,
            seed = 0,
            spawnPosition = target,
        )
        assertEquals(0.0f, east, 1e-6f)
        assertEquals(16, NeedleAngleCalculator.compassSpriteIndex(east))
    }

    @Test
    fun `compass invalid target wobbler and seed hash test vector`() {
        val compass = ItemStack(TestItem("compass"))
        val overworld = minecraft("overworld")
        val rng = FixedFloatRandom(0.25f)
        val node = NeedleAngleCalculator.CompassNode(wobble = true, targetMode = NeedleAngleCalculator.CompassTarget.NONE, random = rng)

        // Game time 0 -> no wobble update runs (edge case)
        val atZero = node.evaluate(compass, true, true, overworld, gameTime = 0L, true, Vec3d.EMPTY, 0.0f, true, seed = 1)
        assertEquals(0.0f, node.noTargetWobbler.rotation)
        assertEquals(0.618034f, atZero, 1e-5f)

        // Game time 1 -> u = 0.25, v' = 0.02, r' = 0.02, result = 0.638034
        val atOne = node.evaluate(compass, true, true, overworld, gameTime = 1L, true, Vec3d.EMPTY, 0.0f, true, seed = 1)
        assertEquals(0.02f, node.noTargetWobbler.velocity, 1e-6f)
        assertEquals(0.02f, node.noTargetWobbler.rotation, 1e-6f)
        assertEquals(0.638034f, atOne, 1e-5f)
    }

    @Test
    fun `clock daytime wobbler moon phase and random edge case test vectors`() {
        val daytime = NeedleAngleCalculator.ClockNode(wobble = true, source = NeedleAngleCalculator.ClockSource.DAYTIME)
        // game_time = 0 -> no wobble update
        assertEquals(0.0f, daytime.evaluate(true, true, gameTime = 0L, sunAngleDegrees = 90.0f))
        // game_time = 1 -> target 0.25, v' = 0.0225, r' = 0.0225
        val res = daytime.evaluate(true, true, gameTime = 1L, sunAngleDegrees = 90.0f)
        assertEquals(0.0225f, daytime.wobbler.velocity, 1e-6f)
        assertEquals(0.0225f, res, 1e-6f)

        val moon = NeedleAngleCalculator.ClockNode(wobble = false, source = NeedleAngleCalculator.ClockSource.MOON_PHASE)
        assertEquals(0.5f, moon.evaluate(true, true, gameTime = 1L, moonPhaseIndex = 4), 1e-6f)

        // Random draws on EVERY evaluation even when wobbler does not update
        val rng = FixedFloatRandom(0.5f)
        val randomClock = NeedleAngleCalculator.ClockNode(wobble = true, source = NeedleAngleCalculator.ClockSource.RANDOM, random = rng)
        randomClock.evaluate(true, true, gameTime = 1L)
        randomClock.evaluate(true, true, gameTime = 1L)
        assertEquals(2, rng.draws)

        // Sprite boundaries
        assertEquals(0, NeedleAngleCalculator.clockSpriteIndex(0.0f))
        assertEquals(0, NeedleAngleCalculator.clockSpriteIndex(63.6f / 64.0f))
        assertEquals(32, NeedleAngleCalculator.clockSpriteIndex(0.5f))
    }
}
