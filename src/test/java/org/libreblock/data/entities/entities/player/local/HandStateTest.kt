/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */


package org.libreblock.data.entities.entities.player.local

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.Item
import kotlin.math.pow

/** Spec rendering/camera rules 41 and 53. */
class HandStateTest {
    private val sword = object : Item(minecraft("iron_sword")) {}
    private val pickaxe = object : Item(minecraft("iron_pickaxe")) {}

    @Test
    fun `sword to pickaxe`() {
        val state = HandState()
        val swordStack = ItemStack(sword)
        repeat(40) { state.tick(swordStack, null, false, 1.6f) }
        assertEquals(1.0f, state.height[0])

        val pickaxeStack = ItemStack(pickaxe)
        val heights = mutableListOf<Float>()
        repeat(17) {
            state.tick(pickaxeStack, null, false, 1.2f)
            heights += state.height[0]
            if (it == 1) assertSame(swordStack, state.shown[0])
            if (it == 2) assertSame(pickaxeStack, state.shown[0])
        }
        assertEquals(0.6f, heights[0], 1.0E-6f)
        assertEquals(0.2f, heights[1], 1.0E-6f)
        assertEquals(0.0f, heights[2], 1.0E-6f)
        for (k in 4..16) assertEquals((k / (20.0f / 1.2f)).pow(3), heights[k - 1], 1.0E-6f, "k=$k")
        assertEquals(0.013824f, heights[3], 1.0E-6f)
        assertEquals(0.884736f, heights[15], 1.0E-6f)
        assertEquals(1.0f, heights[16])
    }

    @Test
    fun `same item ignoring damage swaps at once`() {
        val state = HandState()
        val first = ItemStack(sword)
        repeat(40) { state.tick(first, null, false, 1.6f) }
        val second = ItemStack(sword)
        state.tick(second, null, false, 1.6f)
        assertSame(second, state.shown[0])
        assertEquals(1.0f, state.height[0])
    }

    @Test
    fun `hand animation on swap false replaces the shown item at once`() {
        val state = HandState()
        val first = ItemStack(sword)
        repeat(40) { state.tick(first, null, false, 1.6f) }
        val second = ItemStack(pickaxe)
        state.tick(second, null, false, 1.6f) { false }
        assertSame(second, state.shown[0])
        assertEquals(0.6f, state.height[0])
    }

    @Test
    fun `off hand`() {
        val state = HandState()
        val stack = ItemStack(sword)
        val heights = (0 until 4).map { state.tick(null, stack, false, 4.0f); state.height[1] }
        assertEquals(listOf(0.0f, 0.4f, 0.8f, 1.0f), heights)
    }

    @Test
    fun busy() {
        val state = HandState()
        repeat(10) { state.tick(null, null, false, 4.0f) }
        assertEquals(1.0f, state.height[0])
        state.tick(null, null, true, 4.0f)
        assertEquals(0.6f, state.height[0], 1.0E-6f)
        assertEquals(0.6f, state.height[1], 1.0E-6f)
    }

    @Test
    fun `reset height`() {
        val state = HandState()
        repeat(10) { state.tick(null, null, false, 4.0f) }
        state.resetHeight(Hands.MAIN)
        assertEquals(0.0f, state.height(Hands.MAIN, 1.0f))
        assertEquals(0.5f, state.height(Hands.MAIN, 0.5f))
    }

    @Test
    fun sway() {
        val state = HandState()
        state.tickSway(40.0f, 100.0f)
        assertEquals(20.0f, state.armPitch)
        assertEquals(50.0f, state.armYaw)
        state.tickSway(40.0f, 100.0f)
        assertEquals(30.0f, state.armPitch)
        assertEquals(20.0f, state.armPitch0)
    }
}
