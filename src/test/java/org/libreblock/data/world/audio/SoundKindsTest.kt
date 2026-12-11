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

package org.libreblock.data.world.audio

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.junit.jupiter.api.Test
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.environment.AmbientSounds
import org.libreblock.data.world.positions.BlockPosition
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** sound/engine sections 6 and 8. */
class SoundKindsTest {

    private fun assertClose(expected: Float, actual: Float) = assertTrue(abs(expected - actual) < 1.0E-5f, "Expected $expected, got $actual")

    @Test
    fun `minecart rolling volume`() {
        assertClose(0.14f, MinecartRollingSound.volume(0.2f, true))
        assertClose(0.35f, MinecartRollingSound.volume(1.0f, true))
        assertEquals(0.0f, MinecartRollingSound.volume(0.005f, true))
        assertEquals(0.0f, MinecartRollingSound.volume(0.2f, false))
        assertEquals(0.0f, MinecartRollingSound.volume(0.2f, true, experimental = true, onRails = false))
    }

    @Test
    fun `bee volume and pitch`() {
        assertClose(0.06f, BeeSound.volume(0.05f))
        assertClose(0.98f, BeeSound.pitch(0.05f, false))
        assertClose(0.6f, BeeSound.volume(0.9f))
        assertClose(1.06f, BeeSound.pitch(0.9f, false))
        assertClose(0.06f, BeeSound.volume(0.05f))
        assertClose(1.54f, BeeSound.pitch(0.05f, true))
        assertEquals(0.0f, BeeSound.volume(0.005f))
        assertEquals(0.0f, BeeSound.pitch(0.005f, false))
    }

    @Test
    fun `riding volume`() {
        assertClose(0.3f, RidingSound.MINECART.volume(0.4f))
        assertEquals(0.0f, RidingSound.MINECART.minimum)
        assertClose(0.5f, RidingSound.HAPPY_GHAST.volume(0.1f))
        assertClose(1.5f, RidingSound.HAPPY_GHAST.volume(0.3f))
        assertClose(5.0f, RidingSound.NAUTILUS.volume(2.0f))
        assertEquals(0.0f, RidingSound.NAUTILUS.volume(0.005f))
        assertEquals(0.0f, RidingSound.MINECART.volume(0.4f, plays = false))
    }

    @Test
    fun `guardian attack`() {
        for ((time, duration) in listOf(40 to 80, 30 to 60)) {
            assertClose(0.25f, GuardianAttackSound.volume(time.toFloat() / duration))
            assertClose(0.95f, GuardianAttackSound.pitch(time.toFloat() / duration))
        }
        for (duration in listOf(80, 60)) {
            assertClose(1.0f, GuardianAttackSound.volume(1.0f))
            assertClose(1.2f, GuardianAttackSound.pitch(duration.toFloat() / duration))
        }
    }

    @Test
    fun `elytra volume and pitch`() {
        assertEquals(0.0f, ElytraSound.volume(10, 2.0f))
        assertClose(0.25f, ElytraSound.volume(30, 2.0f))
        assertEquals(1.0f, ElytraSound.pitch(0.25f))
        assertClose(0.9f, ElytraSound.volume(50, 3.6f))
        assertClose(1.1f, ElytraSound.pitch(0.9f))
        assertEquals(0.0f, ElytraSound.volume(50, 1.0E-8f))
    }

    @Test
    fun `underwater loop fade`() {
        var fade = 0
        repeat(20) { fade = UnderwaterLoopSound.fade(fade, true) }
        assertEquals(20, fade)
        fade = 40
        fade = UnderwaterLoopSound.fade(fade, false)
        assertEquals(38, fade)
        repeat(19) { fade = UnderwaterLoopSound.fade(fade, false) }
        assertEquals(0, fade)
        assertEquals(-2, UnderwaterLoopSound.fade(fade, false))
        assertEquals(40, UnderwaterLoopSound.fade(40, true))
    }

    @Test
    fun `biome loop fade`() {
        val loop = BiomeLoopSound(minecraft("ambient.basalt_deltas.loop"))
        assertEquals(1.0f, loop.volume)
        loop.fadeIn()
        repeat(100) { loop.tick() }
        assertEquals(100, loop.fade)
        assertEquals(1.0f, loop.volume)
        loop.fadeOut()
        assertEquals(40, loop.fade)
        loop.tick()
        assertEquals(39, loop.fade)
        loop.tick()
        assertEquals(38, loop.fade)
        repeat(39) { loop.tick() }
        assertEquals(-1, loop.fade)
        assertTrue(!loop.stopped)
        loop.tick()
        assertTrue(loop.stopped)
    }

    @Test
    fun `underwater additions`() {
        assertEquals(minecraft("ambient.underwater.loop.additions.ultra_rare"), PlayerSounds.addition(0.00005f))
        assertEquals(minecraft("ambient.underwater.loop.additions.rare"), PlayerSounds.addition(0.0005f))
        assertEquals(minecraft("ambient.underwater.loop.additions"), PlayerSounds.addition(0.005f))
        assertNull(PlayerSounds.addition(0.01f))
    }

    @Test
    fun `mood steps`() {
        assertEquals(1.0f / 6000.0f, PlayerSounds.mood(0.0f, 0, 0, 6000))
        assertEquals(0.0f, maxOf(PlayerSounds.mood(0.0005f, 15, 0, 6000), 0.0f))
        assertTrue(PlayerSounds.mood(0.0f, 0, 0, 0).isInfinite())
    }

    @Test
    fun `mood position`() {
        val position = PlayerSounds.moodPosition(Vec3d(0.5, 1.5, 0.5), BlockPosition(3, 1, 0), 2.0)
        assertEquals(Vec3d(5.5, 1.5, 0.5), position)
        val nan = PlayerSounds.moodPosition(Vec3d(0.5, 1.5, 0.5), BlockPosition(0, 1, 0), 2.0)
        assertTrue(nan.x.isNaN() && nan.y.isNaN() && nan.z.isNaN())
    }

    @Test
    fun `swimming box finds the column at its feet`() {
        val columns = setOf(BlockPosition(0, 64, 0))
        val found = PlayerSounds.findBubbleColumn(AABB(Vec3d(0.2, 64.0, 0.2), Vec3d(0.8, 64.6, 0.8)), -64, 319) { x, y, z -> BlockPosition(x, y, z).takeIf { it in columns } }
        assertEquals(BlockPosition(0, 64, 0), found)
    }

    @Test
    fun `scan order is x fastest`() {
        val columns = setOf(BlockPosition(0, 64, 0), BlockPosition(1, 64, 0))
        val found = PlayerSounds.findBubbleColumn(AABB(Vec3d(0.7, 63.6, 0.2), Vec3d(1.3, 65.4, 0.8)), -64, 319) { x, y, z -> BlockPosition(x, y, z).takeIf { it in columns } }
        assertEquals(BlockPosition(0, 64, 0), found)
    }

    @Test
    fun `unloaded positions read as air`() {
        val found = PlayerSounds.findBubbleColumn(AABB(Vec3d(15.7, 63.6, 0.2), Vec3d(16.3, 65.4, 0.8)), -64, 319) { x, y, z -> if (x == 15 && y == 64) "whirlpool" else null }
        assertEquals("whirlpool", found)
    }

    @Test
    fun `box outside build height`() {
        assertNull(PlayerSounds.findBubbleColumn(AABB(Vec3d(0.2, 400.0, 0.2), Vec3d(0.8, 401.8, 0.8)), -64, 319) { _, _, _ -> "column" })
    }

    @Test
    fun `ambient sounds attribute`() {
        val parsed = AmbientSounds.parse(
            mapOf(
                "loop" to "minecraft:ambient.basalt_deltas.loop",
                "mood" to mapOf("sound" to mapOf("sound_id" to "minecraft:ambient.cave"), "tick_delay" to 6000, "block_search_extent" to 8, "offset" to 2.0),
                "additions" to mapOf("sound" to "minecraft:ambient.basalt_deltas.additions", "tick_chance" to 0.0111),
            ),
        )!!
        assertEquals(minecraft("ambient.basalt_deltas.loop"), parsed.loop)
        assertEquals(AmbientSounds.Mood(minecraft("ambient.cave"), 6000, 8, 2.0), parsed.mood)
        assertEquals(listOf(AmbientSounds.Addition(minecraft("ambient.basalt_deltas.additions"), 0.0111)), parsed.additions)
    }

    @Test
    fun `positioned block sound is at the centre`() {
        val sound = SoundInstance.positioned(minecraft("x"), org.libreblock.data.SoundCategories.BLOCK, 1.0f, 1.0f, java.util.Random(), BlockPosition(1, 2, 3))
        assertEquals(Vec3d(1.5, 2.5, 3.5), sound.position)
    }
}
