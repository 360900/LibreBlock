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

package org.libreblock.gui.rendering.sound

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.libreblock.data.SoundCategories
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.world.audio.MusicManager
import org.libreblock.data.world.audio.SoundAttenuation
import org.libreblock.data.world.audio.SoundInstance
import org.libreblock.data.world.audio.TickableSoundInstance
import org.libreblock.gui.rendering.gui.hud.elements.captions.SoundCaptions
import org.libreblock.gui.rendering.sound.SoundEngine.StartResult
import org.libreblock.gui.rendering.sound.sounds.VorbisDecoder
import com.sun.management.ThreadMXBean
import java.lang.management.ManagementFactory
import java.util.*
import kotlin.math.abs
import kotlin.math.max
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** sound/engine sections 3 to 5, 7, 9 to 12. */
class SoundEngineTest {
    private val sound = minecraft("test.sound")
    private val options = EnumMap<SoundCategories, Float>(SoundCategories::class.java).apply { for (category in SoundCategories.VALUES) put(category, 1.0f) }
    private val captions = SoundCaptions<ChatComponent>()
    private var subtitles = true
    private var time = 0L
    private val backend = FakeSoundBackend()
    private val definitions = SoundManager().apply {
        add(
            "minecraft", mapOf(
                "test.sound" to mapOf("subtitle" to "subtitles.test", "sounds" to listOf("a")),
                "quiet" to mapOf("subtitle" to "subtitles.quiet", "sounds" to listOf(mapOf("name" to "a", "volume" to 0.8))),
                "loud" to mapOf("sounds" to listOf(mapOf("name" to "a", "volume" to 0.75))),
                "half" to mapOf("sounds" to listOf(mapOf("name" to "a", "volume" to 0.5))),
                "fifth" to mapOf("sounds" to listOf(mapOf("name" to "a", "volume" to 0.2))),
                "low" to mapOf("sounds" to listOf(mapOf("name" to "a", "pitch" to 0.3))),
                "zero" to mapOf("sounds" to listOf(mapOf("name" to "a", "attenuation_distance" to 0))),
                "negative" to mapOf("sounds" to listOf(mapOf("name" to "a", "attenuation_distance" to -8))),
                "stream" to mapOf("sounds" to listOf(mapOf("name" to "a", "stream" to true))),
                "other" to mapOf("sounds" to listOf("b")),
            ),
        ) { true }
    }
    private val engine = SoundEngine(definitions, backend, { options[it]!! }, captions, { subtitles }, { time })

    private fun positioned(id: ResourceLocation = sound, category: SoundCategories = SoundCategories.HOSTILE, volume: Float = 1.0f, pitch: Float = 1.0f, position: Vec3d = Vec3d(100.0, 0.0, 0.0)) = SoundInstance.positioned(id, category, volume, pitch, Random(0), position)

    private fun voice() = backend.voices.last()

    /** OpenAL linear distance factor (sound/engine 4.4 and 4.5). */
    private fun output(gain: Float, distance: Double, voice: FakeSoundBackend.Voice): Double {
        if (!voice.linear || voice.distance <= 0.0f) return gain.toDouble()
        return gain * max(0.0, 1.0 - distance / voice.distance)
    }

    private fun assertClose(expected: Double, actual: Double) = assertTrue(abs(expected - actual) < 1.0E-6, "Expected $expected, got $actual")

    private fun hrtf(supported: Boolean, directional: Boolean, specifiers: () -> Int) = OpenALBackend.hrtf(supported, directional, specifiers)

    @Test
    fun `linear attenuation over distance`() {
        engine.play(positioned())
        val voice = voice()
        assertEquals(1.0f, voice.gain)
        assertEquals(16.0f, voice.distance)
        assertEquals(listOf(1.0, 0.75, 0.5, 0.25, 0.0, 0.0), listOf(0, 4, 8, 12, 16, 24).map { output(voice.gain, it.toDouble(), voice) })
    }

    @Test
    fun `record widens the range`() {
        engine.play(SoundInstance.record(sound, org.libreblock.data.world.positions.BlockPosition(0, 0, 0)))
        val voice = voice()
        assertEquals(64.0f, voice.distance)
        assertEquals(1.0f, voice.gain)
        assertEquals(listOf(0.5, 0.25, 0.0), listOf(32, 48, 64).map { output(voice.gain, it.toDouble(), voice) })
    }

    /** A quieter disc variant narrows the range. */
    @Test
    fun `record variant volume`() {
        for ((id, gain, range) in listOf(Triple("half", 1.0f, 32.0f), Triple("fifth", 0.8f, 16.0f))) {
            engine.play(SoundInstance.record(minecraft(id), org.libreblock.data.world.positions.BlockPosition(10, 64, 20)))
            val voice = voice()
            assertEquals(gain, voice.gain)
            assertEquals(range, voice.distance)
            assertEquals(Vec3d(10.5, 64.5, 20.5), voice.position)
        }
    }

    @Test
    fun `volume options multiply`() {
        options[SoundCategories.MASTER] = 0.5f
        options[SoundCategories.HOSTILE] = 0.5f
        engine.play(positioned(minecraft("quiet"), volume = 0.5f))
        val voice = voice()
        assertClose(0.1, voice.gain.toDouble())
        assertClose(0.1, output(voice.gain, 0.0, voice))
        assertClose(0.05, output(voice.gain, 8.0, voice))
    }

    @Test
    fun `volume above 1 widens the range but not the gain`() {
        engine.play(positioned(minecraft("loud"), volume = 2.0f))
        val voice = voice()
        assertEquals(1.0f, voice.gain)
        assertEquals(24.0f, voice.distance)
        assertClose(0.5, output(voice.gain, 12.0, voice))
    }

    @Test
    fun `no attenuation and relative sounds`() {
        options[SoundCategories.AMBIENT] = 0.6f
        engine.play(SoundInstance.ambient(sound))
        val voice = voice()
        assertFalse(voice.linear)
        assertTrue(voice.relative)
        assertEquals(Vec3d.EMPTY, voice.position)
        assertClose(0.6, output(voice.gain, 100.0, voice))
    }

    @Test
    fun `zero and negative attenuation distance are passed through`() {
        options[SoundCategories.HOSTILE] = 0.8f
        engine.play(positioned(minecraft("zero")))
        assertEquals(0.0f, voice().distance)
        assertClose(0.8, output(voice().gain, 100.0, voice()))
        engine.play(positioned(minecraft("negative")))
        assertEquals(-8.0f, voice().distance)
        assertClose(0.8, output(voice().gain, 100.0, voice()))
    }

    @Test
    fun `pitch is clamped`() {
        engine.play(positioned(minecraft("low")))
        assertEquals(0.5f, voice().pitch)
        engine.play(positioned(pitch = 2.5f))
        assertEquals(2.0f, voice().pitch)
    }

    @Test
    fun `master 0 keeps the caption but does not start`() {
        options[SoundCategories.MASTER] = 0.0f
        assertEquals(StartResult.NOT_STARTED, engine.play(positioned()))
        assertTrue(backend.voices.isEmpty())
        assertEquals("subtitles.test", captions.captions.single().text.message)
    }

    @Test
    fun `music starts silently`() {
        options[SoundCategories.MASTER] = 0.0f
        assertEquals(StartResult.STARTED_SILENTLY, engine.play(SoundInstance.music(sound)))
    }

    @Test
    fun `raising the music option updates gain and notifies the music player`() {
        options[SoundCategories.MUSIC] = 0.0f
        var toasts = 0
        engine.musicToast = { toasts++ }
        assertEquals(StartResult.STARTED_SILENTLY, engine.play(SoundInstance.music(sound)))
        options[SoundCategories.MUSIC] = 0.5f
        engine.updateVolume(SoundCategories.MUSIC)
        assertEquals(0.5f, voice().gain)
        assertEquals(1, toasts)
    }

    @Test
    fun `category gain is clamped and reset by stop everything`() {
        engine.play(SoundInstance.music(sound))
        engine.setCategoryGain(SoundCategories.MUSIC, 0.25f)
        assertEquals(0.25f, voice().gain)
        engine.setCategoryGain(SoundCategories.MUSIC, 4.0f)
        assertEquals(1.0f, engine.categoryGain(SoundCategories.MUSIC))
        engine.setCategoryGain(SoundCategories.MUSIC, 0.25f)
        engine.stopAll()
        engine.play(SoundInstance.music(sound))
        assertEquals(1.0f, voice().gain)
    }

    @Test
    fun `volume slider preview without a level`() {
        options[SoundCategories.MASTER] = 0.8f
        options[SoundCategories.HOSTILE] = 0.5f
        definitions.add("minecraft", mapOf("entity.zombie.ambient" to mapOf("sounds" to listOf("z")))) { true }
        engine.updateVolume(SoundCategories.HOSTILE, level = false)
        val voice = voice()
        assertClose(0.2, voice.gain.toDouble())
        assertEquals(minecraft("entity.zombie.ambient"), voice.sound!!.event)
        engine.updateVolume(SoundCategories.HOSTILE, level = false)
        assertEquals(1, backend.voices.size)
        options[SoundCategories.MASTER] = 0.0f
        engine.updateVolume(SoundCategories.MASTER, level = false)
        assertTrue(voice.stopped)
    }

    @Test
    fun `a stopped preview delays the next category's until it is no longer active`() {
        definitions.add("minecraft", mapOf("entity.zombie.ambient" to mapOf("sounds" to listOf("z")), "entity.cow.ambient" to mapOf("sounds" to listOf("c")))) { true }
        engine.updateVolume(SoundCategories.HOSTILE, level = false)
        val voice = voice()
        engine.updateVolume(SoundCategories.NEUTRAL, level = false)
        assertTrue(voice.stopped)
        assertEquals(1, backend.voices.size)
        repeat(19) { engine.tick(false) }
        engine.updateVolume(SoundCategories.NEUTRAL, level = false)
        assertEquals(1, backend.voices.size)
        engine.tick(false)
        engine.updateVolume(SoundCategories.NEUTRAL, level = false)
        assertEquals(minecraft("entity.cow.ambient"), voice().sound!!.event)
    }

    @Test
    fun `unknown sound makes no caption`() {
        assertEquals(StartResult.NOT_STARTED, engine.play(positioned(minecraft("unknown"))))
        assertTrue(captions.captions.isEmpty())
    }

    @Test
    fun `missing device keeps the caption`() {
        backend.running = false
        assertEquals(StartResult.NOT_STARTED, engine.play(positioned()))
        assertEquals(1, captions.captions.size)
    }

    @Test
    fun `voice configuration`() {
        val looping = object : TickableSoundInstance(sound, SoundCategories.NEUTRAL, looping = true) {
            override fun tick() = Unit
        }
        engine.play(looping)
        assertTrue(voice().looping)
        engine.play(object : TickableSoundInstance(minecraft("stream"), SoundCategories.NEUTRAL, looping = true) {
            override fun tick() = Unit
        })
        assertFalse(voice().looping)
        assertTrue(voice().stream)
    }

    @Test
    fun `pool sizes`() {
        assertEquals(listOf(8, 5, 4, 2, 8), listOf(255, 30, 16, 4, 1024).map { VoicePools.streaming(it) })
        assertEquals(listOf(247, 25, 12, 8, 255), listOf(255, 30, 16, 4, 1024).map { VoicePools.static(it) })
    }

    @Test
    fun `full static pool`() {
        repeat(25) { assertEquals(StartResult.STARTED, engine.play(positioned())) }
        captions.captions.clear()
        assertEquals(StartResult.NOT_STARTED, engine.play(positioned()))
        assertEquals(1, captions.captions.size)
        assertEquals(StartResult.STARTED, engine.play(positioned(minecraft("stream"))))
        assertTrue(backend.voices.take(25).none { it.stopped })
    }

    @Test
    fun `distance delay`() {
        assertEquals(10, SoundEngine.distanceDelay(400.0))
        assertEquals(0, SoundEngine.distanceDelay(100.0))
    }

    @Test
    fun `delayed sound starts at its tick and selects then`() {
        val instance = positioned()
        engine.playDelayed(instance, 3)
        engine.tick(false)
        engine.tick(false)
        assertTrue(backend.voices.isEmpty())
        engine.tick(true)
        assertTrue(backend.voices.isEmpty())
        engine.tick(false)
        assertEquals(1, backend.voices.size)
    }

    @Test
    fun `sound stays active for 20 ticks`() {
        val instance = positioned()
        engine.play(instance)
        engine.stop(instance)
        repeat(19) { engine.tick(false) }
        assertTrue(engine.isActive(instance))
        engine.tick(false)
        assertFalse(engine.isActive(instance))
    }

    @Test
    fun `paused tick removes stopped music at once`() {
        val music = SoundInstance.music(sound)
        val other = positioned()
        engine.play(music)
        engine.play(other)
        engine.stop(music)
        engine.stop(other)
        engine.tick(true)
        engine.tick(true)
        assertFalse(engine.isActive(music))
        assertTrue(engine.isActive(other))
        assertEquals(0, engine.tick)
    }

    @Test
    fun `credits tick counts`() {
        val music = MusicManager({ null }, { null }, { 1.0f })
        music.credits = true
        music.clientTick(false, engine::tick)
        assertEquals(2, engine.tick)
        music.clientTick(true, engine::tick)
        assertEquals(3, engine.tick)
        music.credits = false
        music.clientTick(false, engine::tick)
        assertEquals(4, engine.tick)
    }

    @Test
    fun `ticking sound updates the voice and can stop itself`() {
        val instance = object : TickableSoundInstance(sound, SoundCategories.NEUTRAL) {
            var ticks = 0
            override fun tick() {
                ticks++
                volume = 0.5f
                setPosition(1.0, 2.0, 3.0)
                if (ticks == 2) stop()
            }
        }
        engine.play(instance)
        engine.tick(false)
        assertEquals(0.5f, voice().gain)
        assertEquals(Vec3d(1.0, 2.0, 3.0), voice().position)
        engine.tick(false)
        assertTrue(voice().stopped)
    }

    @Test
    fun `queued ticking sounds start on the next tick if they can play`() {
        var audible = false
        val instance = object : TickableSoundInstance(sound, SoundCategories.NEUTRAL) {
            override fun canPlay() = audible
            override fun tick() = Unit
        }
        engine.queueTicking(instance)
        engine.tick(false)
        assertTrue(backend.voices.isEmpty())
        audible = true
        engine.tick(false)
        assertTrue(backend.voices.isEmpty())
        engine.queueTicking(instance)
        engine.tick(false)
        assertEquals(1, backend.voices.size)
    }

    @Test
    fun `caption range`() {
        engine.play(positioned(volume = 3.0f))
        assertEquals(48.0, captions.captions.single().range)
        captions.captions.clear()
        engine.play(SoundInstance.ui(sound))
        assertEquals(Double.POSITIVE_INFINITY, captions.captions.single().range)
        captions.captions.clear()
        engine.play(SoundInstance(sound, SoundCategories.WEATHER, attenuation = SoundAttenuation.NONE))
        assertEquals(Double.POSITIVE_INFINITY, captions.captions.single().range)
    }

    @Test
    fun `captions off makes no caption`() {
        subtitles = false
        engine.play(positioned())
        assertTrue(captions.captions.isEmpty())
    }

    private fun looping() = object : TickableSoundInstance(sound, SoundCategories.NEUTRAL, looping = true) {
        override fun tick() = Unit
    }

    @Test
    fun `looping captions refresh every 10 ticks while audible`() {
        engine.play(looping())
        val refreshes = mutableListOf<Int>()
        for (tick in 1..30) {
            time = tick.toLong()
            if (tick == 30) options[SoundCategories.NEUTRAL] = 0.0f
            engine.tick(false)
            if (captions.captions.single().locations.single().time == tick.toLong()) refreshes += tick
        }
        assertEquals(listOf(10, 20), refreshes)
    }

    @Test
    fun `looping caption range follows the current volume`() {
        val instance = looping()
        engine.play(instance)
        assertEquals(16.0, captions.captions.single().range)
        instance.volume = 2.0f
        repeat(10) { engine.tick(false) }
        assertEquals(16.0, captions.captions.single().range)
        captions.captions.clear()
        repeat(10) { engine.tick(false) }
        assertEquals(32.0, captions.captions.single().range)
    }

    @Test
    fun `stop packet by category does not match master`() {
        val hostile = positioned()
        engine.play(hostile)
        engine.stop(null, SoundCategories.MASTER)
        assertFalse(voice().stopped)
        engine.stop(minecraft("other"), SoundCategories.HOSTILE)
        assertFalse(voice().stopped)
        engine.stop(sound, SoundCategories.HOSTILE)
        assertTrue(voice().stopped)
    }

    @Test
    fun `stop packet by id leaves delayed sounds`() {
        engine.playDelayed(positioned(), 1)
        engine.stop(sound, null)
        engine.tick(false)
        assertEquals(1, backend.voices.size)
    }

    @Test
    fun `stop packet without fields stops everything`() {
        val active = positioned()
        engine.play(active)
        engine.playDelayed(positioned(), 1)
        engine.stop(null, null)
        assertTrue(voice().released)
        assertFalse(engine.isActive(active))
        engine.tick(false)
        assertEquals(1, backend.voices.size)
    }

    @Test
    fun `stop while loading releases at voice service`() {
        val instance = positioned()
        engine.play(instance)
        engine.stop(instance)
        assertFalse(voice().released)
        engine.tick(false)
        assertTrue(voice().released)
        assertTrue(engine.isActive(instance))
    }

    @Test
    fun `pause skips music and ui`() {
        engine.play(positioned())
        val hostile = voice()
        engine.play(SoundInstance.music(sound))
        val music = voice()
        engine.play(SoundInstance.ui(sound))
        val ui = voice()
        engine.pause()
        assertTrue(hostile.paused)
        assertFalse(music.paused)
        assertFalse(ui.paused)
        engine.resume()
        assertFalse(hostile.paused)
    }

    @Test
    fun `device option change restarts and clicks`() {
        definitions.add("minecraft", mapOf("ui.button.click" to mapOf("sounds" to listOf("click")))) { true }
        val instance = positioned()
        engine.play(instance)
        backend.async = true
        engine.restart(true)
        assertEquals(1, backend.restarts)
        assertFalse(engine.isActive(instance))
        assertEquals(instance.sound, voice().sound!!.event)
        backend.reopen()
        assertEquals(SoundInstance.CLICK, voice().sound!!.event)
        assertEquals(0.25f, voice().gain)
    }

    @Test
    fun `hrtf is set explicitly whenever the device reports specifiers`() {
        assertEquals(1, hrtf(supported = true, directional = true) { 2 })
        assertEquals(0, hrtf(supported = true, directional = false) { 2 })
        assertEquals(null, hrtf(supported = true, directional = true) { 0 })
    }

    @Test
    fun `hrtf specifiers are not queried without the hrtf extension`() {
        assertEquals(null, hrtf(supported = false, directional = true) { throw AssertionError("queried ALC_NUM_HRTF_SPECIFIERS_SOFT") })
    }

    @Test
    fun `click waits for an asynchronous restart`() {
        definitions.add("minecraft", mapOf("ui.button.click" to mapOf("sounds" to listOf("click")))) { true }
        var running = true
        var finish: (() -> Unit)? = null
        val slow = object : SoundBackend by backend {
            override val running get() = running
            override fun restart(onRestarted: () -> Unit) {
                running = false
                finish = onRestarted
            }
        }
        val engine = SoundEngine(definitions, slow, { 1.0f })
        engine.restart(true)
        assertTrue(backend.voices.isEmpty())
        running = true
        finish!!.invoke()
        assertEquals(SoundInstance.CLICK, backend.voices.single().sound!!.event)
    }

    @Test
    fun `the option change click plays once the device reopened`() {
        definitions.add("minecraft", mapOf("ui.button.click" to mapOf("sounds" to listOf("click")))) { true }
        backend.async = true
        engine.restart(true)
        assertTrue(backend.voices.isEmpty())
        backend.reopen()
        assertEquals(SoundInstance.CLICK, voice().sound!!.event)
    }

    /** sound/engine 1.1, 1.2, 10.1 and 12.5: a pack applied by a resource reload brings its subtitle. */
    @Test
    fun `resource reload rebuilds the definitions and restarts`() {
        val loud = positioned(minecraft("loud"))
        engine.play(loud)
        assertTrue(captions.captions.isEmpty())
        engine.restart {
            definitions.add("minecraft", mapOf("loud" to mapOf("replace" to true, "subtitle" to "subtitles.loud", "sounds" to listOf("b")), "half" to mapOf("subtitle" to "subtitles.half"))) { true }
        }
        assertEquals(1, backend.restarts)
        assertFalse(engine.isActive(loud))
        val voices = backend.voices.size
        engine.play(positioned(minecraft("loud")))
        engine.play(positioned(minecraft("half")))
        assertEquals(voices + 2, backend.voices.size)
        assertEquals(listOf("subtitles.loud"), captions.captions.map { it.text.message })
    }

    @Test
    fun `a reload that can not rebuild the definitions stops nothing`() {
        val loud = positioned(minecraft("loud"))
        engine.play(loud)
        val releases = backend.releases
        assertThrows<IllegalStateException> { engine.restart { error("broken assets") } }
        assertEquals(0, backend.restarts)
        assertEquals(releases, backend.releases)
        assertTrue(engine.isActive(loud))
    }

    @Test
    fun `listener orientation`() {
        fun check(yaw: Float, pitch: Float, forward: List<Double>, up: List<Double>) {
            val (f, u) = SoundEngine.orientation(yaw, pitch)
            for ((expected, actual) in forward.zip(listOf(f.x, f.y, f.z)) + up.zip(listOf(u.x, u.y, u.z))) assertTrue(abs(expected - actual) < 1.0E-3, "$yaw $pitch: $f $u")
        }
        check(0.0f, 90.0f, listOf(0.0, -1.0, 0.0), listOf(0.0, 0.0, 1.0))
        check(90.0f, 0.0f, listOf(-1.0, 0.0, 0.0), listOf(0.0, 1.0, 0.0))
        check(0.0f, -30.0f, listOf(0.0, 0.5, 0.866), listOf(0.0, 0.866, -0.5))
    }

    @Test
    fun `sample conversion`() {
        assertEquals(listOf<Short>(32767, -32768, 0, 16383, -16384, 32767), listOf(1.0f, -1.0f, 0.0f, 0.5f, -0.5f, 1.5f).map { VorbisDecoder.convert(it) })
    }

    @Test
    fun `stream buffer size`() {
        assertEquals(176400, VorbisDecoder.bufferSize(2, 44100))
        assertEquals(96000, VorbisDecoder.bufferSize(1, 48000))
    }

    @Test
    fun `a stream decodes every second into the same memory`() {
        VorbisDecoder(SoundEngineTest::class.java.getResourceAsStream("/sound/tone.ogg")!!.readAllBytes()).use { decoder ->
            val threads = ManagementFactory.getThreadMXBean() as ThreadMXBean
            val first = decoder.second(true).run { data.copyOf(size) }
            assertTrue(first.size * 2 >= decoder.bufferSize)
            val before = threads.currentThreadAllocatedBytes
            repeat(4) { assertTrue(decoder.second(true).bytes >= decoder.bufferSize) }
            val bytes = (threads.currentThreadAllocatedBytes - before) / 4
            assertTrue(bytes < decoder.bufferSize, "$bytes bytes per second of ${decoder.bufferSize}")
        }
    }
}
