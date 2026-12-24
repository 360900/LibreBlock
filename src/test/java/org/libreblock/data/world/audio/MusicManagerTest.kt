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
import org.libreblock.assets.IntegratedAssets
import org.libreblock.data.SoundCategories
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.builtin.CorePackTable
import org.libreblock.data.entities.entities.player.local.Abilities
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.environment.AttributeMap
import org.libreblock.data.world.environment.BackgroundMusic
import org.libreblock.data.world.environment.DimensionEnvironment
import org.libreblock.data.world.environment.Environment
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.data.world.environment.EnvironmentInput
import org.libreblock.data.world.environment.MusicTrack
import java.util.*
import kotlin.math.pow
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** world/ambient rules 69 to 76 and the test vectors of sound/music-jukebox. */
class MusicManagerTest {

    private class Audio : AbstractAudioPlayer {
        var silent = false
        var fail = false
        val started = mutableListOf<SoundInstance>()
        val active = mutableSetOf<SoundInstance>()
        val stops = mutableListOf<SoundInstance>()
        val gains = mutableListOf<Float>()
        var gain = 1.0f
        override fun play(sound: ResourceLocation, position: Vec3d?, volume: Float, pitch: Float, category: SoundCategories, seed: Long?) = Unit
        override fun start(sound: SoundInstance): SoundStartResult {
            if (fail) return SoundStartResult.NOT_STARTED
            started += sound
            active += sound
            return if (silent) SoundStartResult.STARTED_SILENTLY else SoundStartResult.STARTED
        }

        override fun isActive(sound: SoundInstance) = sound in active

        /** Like the engine, a stopped sound stays active until the engine removes it. */
        override fun stop(sound: SoundInstance) {
            stops += sound
        }

        override fun setCategoryGain(category: SoundCategories, gain: Float) {
            this.gain = gain
            gains += gain
        }

        override fun stopAll() = Unit
        override fun stop(sound: ResourceLocation) = Unit
    }

    private class Setup(var music: MusicTrack?, var volume: Float = 1.0f, random: Random = Random()) {
        val audio = Audio()
        val manager = MusicManager({ audio }, { music }, { volume }, random)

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

    private class NoDraw : Random() {
        override fun next(bits: Int): Int = throw AssertionError("drew from the random source")
    }

    private class Fixed(val value: (Int) -> Int) : Random() {
        override fun nextInt(bound: Int) = value(bound)
    }

    private fun biomeAttributes(name: String): AttributeMap {
        if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
        val data = CorePackTable[minecraft("worldgen/biome"), minecraft(name)] as Map<String, Any>
        return Biome.deserialize(null, minecraft(name), data).attributes
    }

    private fun music(dimension: ResourceLocation, biome: AttributeMap = emptyMap()): BackgroundMusic {
        val environment = DimensionEnvironment.SHIPPED[dimension]!!
        val input = EnvironmentInput(environment, dimension, true, { _, _, _ -> biome }, biome.keys, 6000L)
        return Environment.evaluate(EnvironmentAttributes.BACKGROUND_MUSIC, input, Vec3d(0.5, 64.0, 0.5))
    }

    private fun select(dimension: ResourceLocation = DimensionEnvironment.OVERWORLD, biome: String? = null, underwater: Boolean = false, creative: Boolean = false, dragon: Boolean = false) =
        MusicManager.select(null, true, dimension == DimensionEnvironment.END, dragon, music(dimension, biome?.let(::biomeAttributes) ?: emptyMap()), underwater, creative)?.sound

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
    fun `screen music wins over dragon music at full volume`() {
        assertEquals(MusicTrack(minecraft("music.credits"), 0, 0, true), MusicManager.select(MusicManager.CREDITS, true, true, true, music(DimensionEnvironment.END), false, false))
        assertEquals(1.0f, MusicManager.volume(true, 0.0f))
        assertEquals(0.3f, MusicManager.volume(false, 0.3f))
    }

    @Test
    fun `menu and dragon entries`() {
        assertEquals(MusicTrack(minecraft("music.menu"), 20, 600, true), MusicManager.MENU)
        assertEquals(MusicTrack(minecraft("music.dragon"), 0, 0, true), MusicManager.DRAGON)
        assertEquals(MusicTrack(minecraft("music.end"), 6000, 24000, true), music(DimensionEnvironment.END).default)
    }

    @Test
    fun `dragon music needs the end`() {
        assertEquals(minecraft("music.game"), select(biome = "plains", dragon = true))
    }

    @Test
    fun `creative needs instant build and may fly`() {
        assertTrue(MusicManager.creative(Gamemodes.CREATIVE.rewrite(Abilities())))
        assertFalse(MusicManager.creative(Gamemodes.SPECTATOR.rewrite(Abilities())))
        assertFalse(MusicManager.creative(Gamemodes.SURVIVAL.rewrite(Abilities())))
        assertEquals(minecraft("music.game"), select(biome = "plains", creative = MusicManager.creative(Gamemodes.SPECTATOR.rewrite(Abilities()))))
    }

    @Test
    fun `pale garden has volume 0`() {
        val biome = biomeAttributes("pale_garden")
        val input = EnvironmentInput(DimensionEnvironment.SHIPPED[DimensionEnvironment.OVERWORLD]!!, DimensionEnvironment.OVERWORLD, true, { x, _, _ -> if (x == 3) biome else emptyMap() }, biome.keys, 6000L)
        assertEquals(0.0f, Environment.evaluate(EnvironmentAttributes.MUSIC_VOLUME, input, Vec3d(3.0, 64.0, 0.0)))
        assertEquals(1.0f, Environment.evaluate(EnvironmentAttributes.MUSIC_VOLUME, input, Vec3d(2.99, 64.0, 0.0)), "not spatially interpolated")
    }

    @Test
    fun `menu music starts on the 100th tick`() {
        val setup = Setup(MusicManager.MENU)
        assertEquals(100, setup.untilStart())
        assertEquals(minecraft("music.menu"), setup.audio.started.single().sound)
        assertEquals(SoundCategories.MUSIC, setup.audio.started.single().category)
        assertEquals(Int.MAX_VALUE, setup.manager.delay)
        assertTrue(setup.manager.toastShown)
    }

    @Test
    fun `menu music without a level`() {
        assertEquals(MusicManager.MENU, MusicManager.menu(false))
        assertEquals(MusicManager.CREDITS, MusicManager.menu(true))
    }

    @Test
    fun `one manager across joining and leaving`() {
        val setup = Setup(MusicManager.menu(false))
        assertEquals(100, setup.untilStart())
        val menu = setup.audio.started.single()
        assertEquals(minecraft("music.menu"), menu.sound)
        setup.manager.tick()
        assertEquals(600, setup.manager.delay)

        setup.audio.active.clear()
        setup.music = game
        setup.manager.tick()
        assertNull(setup.manager.instance)
        assertEquals(599, setup.manager.delay)
        assertEquals(599, setup.untilStart())
        val level = setup.audio.started.last()
        assertEquals(minecraft("music.game"), level.sound)

        setup.audio.active.clear()
        setup.music = MusicManager.menu(false)
        assertTrue(setup.untilStart() <= 11)
        assertEquals(listOf(level), setup.audio.stops)
        assertEquals(minecraft("music.menu"), setup.audio.started.last().sound)
    }

    @Test
    fun `dragon music starts on the first tick`() {
        val setup = Setup(MusicManager.DRAGON)
        assertEquals(1, setup.untilStart())
    }

    /** The music manager does not start new tracks while the world loading screen is open (ui/title-loading). */
    @Test
    fun `level loading delays new tracks`() {
        val setup = Setup(MusicManager.DRAGON)
        setup.manager.levelLoading = { true }
        repeat(10) { setup.manager.tick() }
        assertTrue(setup.audio.started.isEmpty())
        setup.manager.levelLoading = { false }
        assertEquals(1, setup.untilStart())
    }

    @Test
    fun `failed start clears the track and hides the toast`() {
        val setup = Setup(MusicManager.DRAGON)
        val toasts = mutableListOf<MusicTrack?>()
        setup.manager.toast = { toasts += it }
        setup.audio.fail = true
        setup.manager.tick()
        assertEquals(Int.MAX_VALUE, setup.manager.delay)
        assertNull(setup.manager.instance)
        assertEquals(listOf<MusicTrack?>(null), toasts)
        setup.manager.tick()
        assertEquals(Int.MAX_VALUE, setup.manager.delay, "clamped to 0, decremented to -1 and started again")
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
        setup.manager.volumeChanged(1.0f * 0.0f)
        assertFalse(setup.manager.toastShown)
        setup.manager.volumeChanged(0.5f * 1.0f)
        assertTrue(setup.manager.toastShown)
        assertEquals(1, toasts)
        setup.manager.volumeChanged(0.7f)
        assertEquals(1, toasts)
    }

    @Test
    fun `volume raise without a track sets the toast flag`() {
        val setup = Setup(null)
        setup.manager.volumeChanged(0.5f)
        assertTrue(setup.manager.toastShown)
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
            if (tick == 302) assertEquals(0.00010117f, setup.manager.gain, 2.0E-8f)
            if (setup.manager.instance == null) {
                stopped = tick
                break
            }
        }
        assertEquals(303, stopped)
        assertEquals(0.0f, setup.manager.gain)
        assertEquals(24100, setup.manager.delay)
        assertEquals(0.00010117f, setup.audio.gains.last(), 2.0E-8f, "the stopping step does not set the category gain")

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

    @Test
    fun `fade out to half volume`() {
        val setup = Setup(MusicManager.MENU)
        setup.untilStart()
        setup.volume = 0.5f
        setup.manager.tick()
        assertEquals(0.985f, setup.manager.gain)
        setup.manager.tick()
        assertEquals(0.97045f, setup.manager.gain, 1.0E-6f)
    }

    @Test
    fun `fade out snaps within 0_0001`() {
        val setup = Setup(MusicManager.MENU)
        setup.untilStart()
        setup.volume = 0.5f
        setup.manager.gain = 0.500102f
        setup.manager.tick()
        assertEquals(0.5f, setup.manager.gain)
        assertNotNull(setup.manager.instance)
    }

    @Test
    fun `fade in toward 0_0001 stops`() {
        val setup = Setup(MusicManager.MENU)
        setup.untilStart()
        setup.manager.gain = 0.0f
        setup.volume = 0.0001f
        setup.manager.tick()
        assertEquals(0.0001f, setup.manager.gain)
        assertNull(setup.manager.instance)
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

    private fun delays(frequency: MusicFrequencies, random: Random): MusicManager {
        val manager = MusicManager({ null }, { null }, { 1.0f }, random)
        manager.changeFrequency(frequency)
        return manager
    }

    @Test
    fun `next delay`() {
        val end = MusicTrack(minecraft("music.end"), 6000, 24000, true)
        assertEquals(12000, delays(MusicFrequencies.DEFAULT, Fixed { 0 }).nextDelay(game))
        assertEquals(24000, delays(MusicFrequencies.DEFAULT, Fixed { it - 1 }).nextDelay(game))
        assertEquals(12000, delays(MusicFrequencies.FREQUENT, NoDraw()).nextDelay(game))
        assertEquals(100, delays(MusicFrequencies.CONSTANT, NoDraw()).nextDelay(game))
        assertEquals(6000, delays(MusicFrequencies.FREQUENT, Fixed { 0 }).nextDelay(end))
        assertEquals(12000, delays(MusicFrequencies.FREQUENT, Fixed { it - 1 }).nextDelay(end))
        assertEquals(24000, MusicManager({ null }, { null }, { 1.0f }, NoDraw()).nextDelay(null))
        assertEquals(12000, delays(MusicFrequencies.FREQUENT, NoDraw()).nextDelay(null))
        assertEquals(0, delays(MusicFrequencies.CONSTANT, NoDraw()).nextDelay(null))
    }

    @Test
    fun `stored frequency keeps the first wait of 100 ticks`() {
        val manager = MusicManager({ null }, { game }, { 1.0f }, NoDraw(), MusicFrequencies.FREQUENT)
        assertEquals(MusicFrequencies.FREQUENT, manager.frequency)
        assertEquals(100, manager.delay)
    }

    @Test
    fun `constant frequency on option change and on stop`() {
        val setup = Setup(game)
        setup.manager.changeFrequency(MusicFrequencies.CONSTANT)
        assertEquals(100, setup.manager.delay)
        setup.manager.stopTrack()
        assertEquals(200, setup.manager.delay)
    }

    @Test
    fun `closing the credits stops credits music`() {
        for ((frequency, expected) in listOf(MusicFrequencies.DEFAULT to 100, MusicFrequencies.FREQUENT to 100, MusicFrequencies.CONSTANT to 200)) {
            lateinit var manager: MusicManager
            val audio = Audio()
            manager = MusicManager({ audio }, { if (manager.credits) MusicManager.CREDITS else game }, { 1.0f })
            manager.changeFrequency(frequency)
            manager.credits = true
            repeat(50) { manager.tick() }
            val credits = audio.started.single()
            assertEquals(minecraft("music.credits"), credits.sound)
            manager.credits = false
            assertNull(manager.instance)
            assertEquals(listOf(credits), audio.stops)
            assertEquals(expected, manager.delay)
        }
    }

    @Test
    fun `closing the credits keeps other music`() {
        val setup = Setup(MusicManager.MENU)
        setup.untilStart()
        setup.manager.credits = true
        setup.manager.credits = false
        assertSame(setup.audio.started.single(), setup.manager.instance)
    }

    @Test
    fun `credits screen ticks the manager twice`() {
        val setup = Setup(MusicManager.MENU)
        setup.manager.credits = true
        setup.manager.clientTick(false) {}
        assertEquals(98, setup.manager.delay)
    }

    /** The extra manager and engine ticks run before the regular ones. */
    @Test
    fun `credits ticks interleave with the engine`() {
        val setup = Setup(MusicManager.MENU)
        val order = mutableListOf<String>()
        setup.manager.credits = true
        setup.manager.clientTick(true) { order += "engine $it ${setup.manager.delay}" }
        assertEquals(listOf("engine false 99", "engine true 98"), order)
    }

    @Test
    fun `replace check stops the current track`() {
        val setup = Setup(game)
        setup.manager.changeFrequency(MusicFrequencies.CONSTANT)
        setup.untilStart()
        val playing = setup.audio.started.single()
        var hidden = 0
        setup.manager.toast = { if (it == null) hidden++ }
        setup.music = MusicManager.MENU
        setup.manager.tick()
        assertEquals(listOf(playing), setup.audio.stops)
        assertTrue(setup.manager.delay in 0..10)
        assertEquals(0, hidden)
        assertSame(playing, setup.manager.instance)
        setup.audio.active.clear()
        setup.manager.tick()
        assertTrue(setup.manager.instance !== playing)
    }

    @Test
    fun `replace delay draws up to half the minimum delay`() {
        val draws = HashSet<Int>()
        for (seed in 0L until 200L) {
            val setup = Setup(game, random = Random(seed))
            setup.manager.changeFrequency(MusicFrequencies.CONSTANT)
            setup.untilStart()
            setup.music = MusicManager.MENU
            setup.manager.tick()
            draws += setup.manager.delay
        }
        assertEquals((0..10).toSet(), draws)
    }

    @Test
    fun `replace delay with minimum delay 0 makes no draw`() {
        val setup = Setup(game, random = NoDraw())
        setup.manager.changeFrequency(MusicFrequencies.CONSTANT)
        setup.untilStart()
        val playing = setup.audio.started.single()
        setup.music = MusicManager.DRAGON
        setup.manager.tick()
        assertEquals(listOf(playing), setup.audio.stops)
        assertEquals(0, setup.manager.delay)
    }

    @Test
    fun `no music keeps the delay at least 100`() {
        val setup = Setup(null)
        setup.manager.delay = 5
        setup.manager.tick()
        assertEquals(100, setup.manager.delay)
    }

    @Test
    fun `menu music only without a level`() {
        assertEquals(MusicManager.MENU, MusicManager.client(null, false) { _: Unit -> game })
        assertEquals(MusicManager.CREDITS, MusicManager.client(null, true) { _: Unit -> game })
        assertSame(game, MusicManager.client(Unit, false) { game })
        assertNull(MusicManager.client(Unit, false) { null })
    }

    @Test
    fun `menu music follows the game music of a dropped level`() {
        for ((draw, tick) in listOf(4 to 4, 0 to 1, 10 to 10)) {
            var drawn = 0
            val setup = Setup(game, random = Fixed { bound -> if (bound == 11) draw.also { drawn++ } else 0 })
            setup.untilStart()
            setup.audio.active.clear() // stopped with all sounds
            setup.music = MusicManager.client(null, false) { _: Unit -> game }
            assertEquals(tick, setup.untilStart())
            assertEquals(1, drawn)
            assertEquals(MusicManager.MENU, setup.manager.track)
            assertEquals(Int.MAX_VALUE, setup.manager.delay)
        }
    }

    @Test
    fun `menu music without a track waits at most 600 ticks, then game music what is left`() {
        val setup = Setup(game)
        setup.manager.delay = 9000
        setup.music = MusicManager.MENU
        repeat(100) { setup.manager.tick() }
        assertEquals(500, setup.manager.delay)
        setup.music = game
        var loading = true
        setup.manager.levelLoading = { loading }
        repeat(50) { setup.manager.tick() }
        assertEquals(500, setup.manager.delay)
        loading = false
        assertEquals(500, setup.untilStart())
    }

    @Test
    fun `a level without music for a tick keeps the playing track and the wait`() {
        val nether = MusicTrack(minecraft("music.nether.basalt_deltas"), 12000, 24000)
        val setup = Setup(nether)
        setup.untilStart()
        val playing = setup.audio.started.single()
        setup.music = MusicManager.client(Unit, false) { null }
        setup.manager.tick()
        setup.music = MusicTrack(minecraft("music.nether.warped_forest"), 12000, 24000)
        repeat(1000) { setup.manager.tick() }
        assertEquals(listOf(playing), setup.audio.started)
        assertTrue(setup.audio.stops.isEmpty())
        setup.audio.active.clear()
        setup.manager.tick()
        assertTrue(setup.manager.delay >= 11000)
    }

    @Test
    fun `toast translation key`() {
        assertEquals("music.game.calm1", MusicManager.toastKey(minecraft("music/game/calm1")))
        assertEquals("custom.music.theme", MusicManager.toastKey(ResourceLocation("custom", "music/theme")))
    }
}
