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

package org.libreblock.data.world.audio

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.junit.jupiter.api.Test
import org.libreblock.data.SoundCategories
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.environment.AttributeMap
import org.libreblock.data.world.environment.BackgroundMusic
import org.libreblock.data.world.environment.DimensionEnvironment
import org.libreblock.data.world.environment.Environment
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.data.world.environment.EnvironmentInput
import org.libreblock.data.world.environment.MusicTrack
import org.libreblock.data.world.environment.ShippedBiomes
import kotlin.math.pow
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MusicManagerTest {

    private class Audio : AbstractAudioPlayer {
        var silent = false
        val started = mutableListOf<SoundInstance>()
        val active = mutableSetOf<SoundInstance>()
        var gain = 1.0f
        override fun play(sound: ResourceLocation, position: Vec3d?, volume: Float, pitch: Float, category: SoundCategories, seed: Long?) = Unit
        override fun start(sound: SoundInstance): SoundStartResult {
            started += sound
            active += sound
            return if (silent) SoundStartResult.STARTED_SILENTLY else SoundStartResult.STARTED
        }

        override fun isActive(sound: SoundInstance) = sound in active

        override fun stop(sound: SoundInstance) {
            active -= sound
        }

        override fun setCategoryGain(category: SoundCategories, gain: Float) {
            this.gain = gain
        }

        override fun stopAll() = Unit
        override fun stop(sound: ResourceLocation) = Unit
    }

    private class Setup(var music: MusicTrack?, var volume: Float = 1.0f) {
        val audio = Audio()
        val manager = MusicManager({ audio }, { music }, { volume })

        /** Ticks until a new track starts, returns the number of ticks. */
        fun untilStart(limit: Int = 100000): Int {
            val count = audio.started.size
            for (tick in 1..limit) {
                manager.tick()
                if (audio.started.size > count) return tick
            }
            error("no track started")
        }
    }

    private fun music(dimension: ResourceLocation, biome: AttributeMap = emptyMap()): BackgroundMusic {
        val environment = DimensionEnvironment.SHIPPED[dimension]!!
        val input = EnvironmentInput(environment, dimension, true, { _, _, _ -> biome }, biome.keys, 6000L)
        return Environment.evaluate(EnvironmentAttributes.BACKGROUND_MUSIC, input, Vec3d(0.5, 64.0, 0.5))
    }

    private fun select(dimension: ResourceLocation = DimensionEnvironment.OVERWORLD, biome: String? = null, underwater: Boolean = false, creative: Boolean = false, dragon: Boolean = false) =
        MusicManager.select(null, true, dimension == DimensionEnvironment.END, dragon, music(dimension, biome?.let { ShippedBiomes[minecraft(it)] } ?: emptyMap()), underwater, creative)?.sound

    @Test
    fun `situational music`() {
        assertEquals(MusicManager.MENU, MusicManager.select(null, false, false, false, BackgroundMusic.EMPTY, false, false))
        assertEquals(MusicManager.CREDITS, MusicManager.select(MusicManager.CREDITS, true, false, false, BackgroundMusic.EMPTY, false, false))
        assertEquals(minecraft("music.dragon"), select(DimensionEnvironment.END, dragon = true))
        assertEquals(minecraft("music.end"), select(DimensionEnvironment.END))
        assertEquals(minecraft("music.game"), select(biome = "plains"))
        assertEquals(minecraft("music.creative"), select(biome = "plains", creative = true))
        assertEquals(minecraft("music.under_water"), select(biome = "ocean", underwater = true))
        assertEquals(minecraft("music.game"), select(biome = "frozen_ocean", underwater = true))
        assertEquals(minecraft("music.overworld.desert"), select(biome = "desert", creative = true))
        assertEquals(minecraft("music.nether.nether_wastes"), select(DimensionEnvironment.NETHER, "nether_wastes"))
        assertNull(select(biome = "pale_garden"))
    }

    @Test
    fun `menu music starts on the 100th tick`() {
        val setup = Setup(MusicManager.MENU)
        assertEquals(100, setup.untilStart())
        assertEquals(minecraft("music.menu"), setup.audio.started.single().sound)
        assertEquals(SoundCategories.MUSIC, setup.audio.started.single().category)
    }

    @Test
    fun `silent start shows the toast on a volume change`() {
        val setup = Setup(MusicManager.MENU)
        var toasts = 0
        setup.manager.toast = { if (it != null) toasts++ }
        setup.audio.silent = true
        setup.untilStart()
        assertFalse(setup.manager.toastShown)
        assertEquals(0, toasts)
        setup.manager.volumeChanged(0.5f * 1.0f)
        assertTrue(setup.manager.toastShown)
        assertEquals(1, toasts)
        setup.manager.volumeChanged(0.7f)
        assertEquals(1, toasts)
    }

    private val game = MusicTrack(minecraft("music.game"), 12000, 24000)

    @Test
    fun `pale garden fades out, then plains music fades in`() {
        val setup = Setup(game)
        setup.untilStart()
        setup.music = null
        setup.volume = 0.0f
        var stopped = 0
        for (tick in 1..1000) {
            setup.manager.tick()
            if (tick <= 3) assertEquals(0.97f.pow(tick), setup.manager.gain, 1.0E-6f)
            if (setup.manager.instance == null) {
                stopped = tick
                break
            }
        }
        assertEquals(303, stopped)
        assertEquals(0.0f, setup.manager.gain)
        assertEquals(24100, setup.manager.delay)

        setup.music = game
        setup.volume = 1.0f
        assertEquals(24000, setup.untilStart())
        val gains = mutableListOf<Float>()
        var full = 0
        for (tick in 1..1000) {
            setup.manager.tick()
            gains += setup.manager.gain
            if (setup.manager.gain == 1.0f) {
                full = tick
                break
            }
        }
        assertEquals(listOf(0.0005f, 0.001f, 0.002f, 0.004f, 0.008f), gains.subList(0, 5))
        assertEquals(0.013f, gains[5], 1.0E-6f)
        assertEquals(204, full)
    }

    private fun nextAfterEnd(frequency: MusicFrequencies, track: MusicTrack): Int {
        val setup = Setup(track)
        setup.manager.changeFrequency(frequency)
        setup.untilStart()
        val instance = assertNotNull(setup.manager.instance)
        setup.audio.active.remove(instance)
        return setup.untilStart()
    }

    @Test
    fun `waits between tracks`() {
        repeat(5) { assertTrue(nextAfterEnd(MusicFrequencies.DEFAULT, game) in 12000..24000) }
        assertEquals(12000, nextAfterEnd(MusicFrequencies.FREQUENT, game))
        assertEquals(100, nextAfterEnd(MusicFrequencies.CONSTANT, game))
        val end = MusicTrack(minecraft("music.end"), 6000, 24000, true)
        repeat(5) { assertTrue(nextAfterEnd(MusicFrequencies.FREQUENT, end) in 6000..12000) }
    }
}
