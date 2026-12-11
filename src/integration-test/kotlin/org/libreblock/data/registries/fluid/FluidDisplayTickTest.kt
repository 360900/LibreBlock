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

package org.libreblock.data.registries.fluid

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.SoundCategories
import org.libreblock.data.registries.blocks.flags.FluidContent
import org.libreblock.data.registries.blocks.flags.FluidKind
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.fluid.FluidStates.fluidContent
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtilTest.Companion.STONE
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtilTest.Companion.WATER
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtilTest.Companion.lookup
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtilTest.Companion.state
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.*

@Test(groups = ["fluid_rendering"], dependsOnGroups = ["block", "fluid"])
class FluidDisplayTickTest {

    private class Scripted(vararg values: Number) : Random() {
        val values = ArrayDeque(values.toList())

        override fun nextInt(bound: Int) = values.removeFirst().toInt().also { assertTrue(it in 0 until bound) }
        override fun nextDouble() = values.removeFirst().toDouble()
        override fun nextFloat() = values.removeFirst().toFloat()
    }

    private sealed interface Effect
    private data class Particle(val type: ResourceLocation, val position: Vec3d, val velocity: Vec3d, val options: Map<String, Any>?, val alwaysVisible: Boolean) : Effect
    private data class Sound(val sound: ResourceLocation, val position: Vec3d, val category: SoundCategories, val volume: Float, val pitch: Float) : Effect

    private class Recorder : FluidDisplayTick.Effects {
        val effects = ArrayList<Effect>()
        override fun particle(type: ResourceLocation, position: Vec3d, velocity: Vec3d, options: Map<String, Any>?, alwaysVisible: Boolean) {
            effects += Particle(type, position, velocity, options, alwaysVisible)
        }

        override fun sound(sound: ResourceLocation, position: Vec3d, category: SoundCategories, volume: Float, pitch: Float) {
            effects += Sound(sound, position, category, volume, pitch)
        }
    }

    private fun assertVec(actual: Vec3d, x: Double, y: Double, z: Double) {
        assertEquals(actual.x, x, 1.0E-9)
        assertEquals(actual.y, y, 1.0E-9)
        assertEquals(actual.z, z, 1.0E-9)
    }

    private fun drip(below: Map<Int, BlockState>, state: BlockState, random: Scripted): List<Effect> {
        val recorder = Recorder()
        val blocks = below.mapKeys { BlockPosition(0, it.key, 0) }.lookup()
        FluidDisplayTick.drip(state, state.fluidContent, blocks, BlockPosition(0, 64, 0), random, { it.block.identifier.path == "glass" }, recorder)
        assertTrue(random.values.isEmpty())
        return recorder.effects
    }

    fun `flowing water ambient sound`() {
        val recorder = Recorder()
        val random = Scripted(0, 0.4f, 0.2f)
        FluidDisplayTick.fluid(FluidContent(FluidKind.WATER, false, 4, false), { _, _, _ -> null }, BlockPosition(10, 64, 20), random, recorder)
        val sound = recorder.effects.single() as Sound
        assertEquals(sound.sound, FluidDisplayTick.WATER_AMBIENT)
        assertVec(sound.position, 10.5, 64.5, 20.5)
        assertEquals(sound.category, SoundCategories.AMBIENT)
        assertEquals(sound.volume, 0.85f, 1.0E-6f)
        assertEquals(sound.pitch, 0.7f, 1.0E-6f)
    }

    fun `water source underwater particle`() {
        val recorder = Recorder()
        FluidDisplayTick.fluid(WATER.fluidContent, { _, _, _ -> null }, BlockPosition(1, 2, 3), Scripted(0, 0.1, 0.2, 0.3), recorder)
        val particle = recorder.effects.single() as Particle
        assertEquals(particle.type, FluidDisplayTick.UNDERWATER)
        assertVec(particle.position, 1.1, 2.2, 3.3)
    }

    fun `lava source`() {
        val recorder = Recorder()
        val random = Scripted(0, 0.25, 0.75, 0.5f, 0.0f, 0, 0.0f, 1.0f)
        FluidDisplayTick.fluid(state("lava", "level" to 0).fluidContent, { _, _, _ -> null }, BlockPosition(0, 64, 0), random, recorder)
        assertTrue(random.values.isEmpty())
        val (lava, pop, ambient) = recorder.effects
        lava as Particle; pop as Sound; ambient as Sound
        assertEquals(lava.type, FluidDisplayTick.LAVA)
        assertVec(lava.position, 0.25, 65.0, 0.75)
        assertEquals(pop.sound, FluidDisplayTick.LAVA_POP)
        assertVec(pop.position, 0.25, 65.0, 0.75)
        assertEquals(pop.volume, 0.3f, 1.0E-6f)
        assertEquals(pop.pitch, 0.9f, 1.0E-6f)
        assertEquals(ambient.sound, FluidDisplayTick.LAVA_AMBIENT)
        assertVec(ambient.position, 0.0, 64.0, 0.0)
        assertEquals(ambient.volume, 0.2f, 1.0E-6f)
        assertEquals(ambient.pitch, 1.05f, 1.0E-6f)
    }

    fun `lava below a block`() {
        val recorder = Recorder()
        val random = Scripted()
        FluidDisplayTick.fluid(state("lava", "level" to 0).fluidContent, { _, y, _ -> if (y == 1) STONE else null }, BlockPosition(0, 64, 0), random, recorder)
        assertTrue(recorder.effects.isEmpty())
    }

    fun `drip below stone`() {
        val particle = drip(mapOf(-1 to STONE), WATER, Scripted(0, 0.3, 0.7)).single() as Particle
        assertEquals(particle.type, FluidDisplayTick.DRIPPING_WATER)
        assertVec(particle.position, 0.3, 62.95, 0.7)
    }

    fun `no drip below glass`() {
        assertTrue(drip(mapOf(-1 to state("glass")), WATER, Scripted(0)).isEmpty())
    }

    fun `drip from a waterlogged bottom slab`() {
        val particle = drip(emptyMap(), state("oak_slab", "type" to "bottom", "waterlogged" to true), Scripted(0, 0.2, 0.8)).single() as Particle
        assertEquals(particle.type, FluidDisplayTick.DRIPPING_WATER)
        assertVec(particle.position, 0.2, 63.95, 0.8)
    }

    fun `plain water above air does not drip`() {
        assertTrue(drip(emptyMap(), WATER, Scripted(0)).isEmpty())
    }

    fun `lava drips lava`() {
        val particle = drip(mapOf(-1 to STONE), state("lava", "level" to 0), Scripted(0, 0.5, 0.5)).single() as Particle
        assertEquals(particle.type, FluidDisplayTick.DRIPPING_LAVA)
    }

    fun `bubble column with drag`() {
        val recorder = Recorder()
        val local = Scripted(1, 1)
        val shared = Scripted(1)
        val column = state("bubble_column", "drag" to true)
        val position = BlockPosition(5, 60, 5)
        FluidDisplayTick.bubbleColumn(true, position, local, recorder)
        FluidDisplayTick.fluid(column.fluidContent, { _, _, _ -> null }, position, local, recorder)
        FluidDisplayTick.drip(column, column.fluidContent, { _, _, _ -> null }, position, shared, { false }, recorder)
        assertTrue(local.values.isEmpty())
        assertTrue(shared.values.isEmpty())
        val particle = recorder.effects.single() as Particle
        assertEquals(particle.type, FluidDisplayTick.CURRENT_DOWN)
        assertVec(particle.position, 5.5, 60.8, 5.0)
        assertEquals(particle.options, mapOf("radius" to 0.5f))
        assertTrue(particle.alwaysVisible)
    }

    fun `upward bubble column`() {
        val recorder = Recorder()
        FluidDisplayTick.bubbleColumn(false, BlockPosition(0, 10, 0), Scripted(0.25f, 0.5f, 0.75f, 0, 0.0f, 0.0f), recorder)
        val (first, second, sound) = recorder.effects
        first as Particle; second as Particle; sound as Sound
        assertVec(first.position, 0.5, 10.0, 0.5)
        assertVec(second.position, 0.25, 10.5, 0.75)
        assertVec(first.velocity, 0.0, 0.04, 0.0)
        assertEquals(second.options, mapOf("pop_chance" to 0.5f))
        assertEquals(sound.sound, FluidDisplayTick.UPWARDS_AMBIENT)
        assertEquals(sound.category, SoundCategories.BLOCK)
    }
}
