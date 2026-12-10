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

package org.libreblock.gui.rendering.sound

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.collections.CollectionUtil.synchronizedListOf
import de.bixilon.kutil.collections.CollectionUtil.toSynchronizedList
import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.ObserverOwner
import de.bixilon.kutil.time.TimeUtil.sleep
import org.libreblock.data.SoundCategories
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.audio.AbstractAudioPlayer
import org.libreblock.data.world.audio.SoundAttenuation
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.camera.CameraDefinition.CAMERA_UP_VEC3
import org.libreblock.gui.rendering.events.CameraPositionChangeEvent
import org.libreblock.gui.rendering.gui.hud.elements.captions.SoundCaptions
import org.libreblock.gui.rendering.sound.sounds.Sound
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.lwjgl.openal.AL
import org.lwjgl.openal.ALC
import org.lwjgl.openal.ALC10.*
import org.lwjgl.openal.EXTThreadLocalContext.alcSetThreadContext
import org.lwjgl.system.MemoryUtil
import java.nio.ByteBuffer
import java.nio.IntBuffer
import kotlin.time.Duration.Companion.milliseconds


class AudioPlayer(
    val session: PlaySession,
    val rendering: Rendering,
) : AbstractAudioPlayer, ObserverOwner {
    override val heldObservers = ObserverOwner.holder()
    private val environment get() = rendering.context.environment
    private val profile = environment.profiles.audio
    private val soundManager = SoundManager(environment)
    val captions = SoundCaptions<ResourceLocation>()
    var initialized = false
        private set

    private var device = MemoryUtil.NULL
    private var context = MemoryUtil.NULL

    private val queue = Queue()
    private lateinit var listener: SoundListener
    private val sources: MutableList<SoundSource> = synchronizedListOf()

    var availableSources: Int = 0
        private set

    val sourcesCount: Int
        get() = sources.size

    private var enabled = profile.enabled
    @Volatile private var running = true

    val isRunning get() = running

    fun stop() {
        running = false
    }


    fun init(latch: AbstractLatch) {
        Log.log(LogMessageType.AUDIO, LogLevels.INFO) { "Loading OpenAL..." }

        soundManager.load()
        Log.log(LogMessageType.AUDIO, LogLevels.VERBOSE) { "Preloading sounds..." }
        soundManager.preload()



        Log.log(LogMessageType.AUDIO, LogLevels.VERBOSE) { "Initializing OpenAL..." }
        device = alcOpenDevice(null as ByteBuffer?)
        check(device != MemoryUtil.NULL) { "Failed to open the default device." }

        context = alcCreateContext(device, null as IntBuffer?)
        check(context != MemoryUtil.NULL) { "Failed to create an OpenAL context." }

        alcSetThreadContext(context)

        val deviceCaps = ALC.createCapabilities(device)
        AL.createCapabilities(deviceCaps)

        listener = SoundListener()

        val volumeConfig = profile.volume
        val volumes = listOf(
            volumeConfig::master,
            volumeConfig::music,
            volumeConfig::record,
            volumeConfig::weather,
            volumeConfig::block,
            volumeConfig::hostile,
            volumeConfig::neutral,
            volumeConfig::player,
            volumeConfig::ambient,
            volumeConfig::voice,
            volumeConfig::ui,
        )
        for (volume in volumes) {
            volume.observe(this) { queue += { updateGains() } }
        }

        rendering.context.events.listen<CameraPositionChangeEvent> {
            queue += {
                listener.position = Vec3f(it.position)
                listener.setOrientation(it.context.camera.view.view.front, CAMERA_UP_VEC3)
            }
        }

        DefaultAudioBehavior.register(session, rendering.context.events)

        Log.log(LogMessageType.AUDIO, LogLevels.INFO) { "OpenAL loaded!" }

        profile::enabled.observe(this, false) {
            if (it) {
                enabled = true
                return@observe
            }
            queue += {
                for (source in sources) {
                    source.stop()
                }
                enabled = false
            }
        }
        initialized = true
        session.world.audio = this
        latch.dec()
    }

    override fun play(sound: ResourceLocation, position: Vec3d?, volume: Float, pitch: Float, category: SoundCategories, seed: Long?) {
        if (!initialized) {
            return
        }
        queue += add@{
            val resolved = soundManager[sound, seed] ?: return@add
            caption(sound, resolved, position)
            playSound(resolved, position, volume, pitch, category)
        }
    }

    private fun caption(sound: ResourceLocation, resolved: Sound, position: Vec3d?) {
        if (!environment.profiles.gui.hud.subtitles) return
        val subtitle = soundManager.subtitle(sound) ?: return
        val range = if (position == null) Double.POSITIVE_INFINITY else resolved.attenuationDistance.toDouble()
        captions.play(subtitle, position ?: Vec3d(listener.position), range, false, System.currentTimeMillis())
    }

    override fun playLevel(
        sound: ResourceLocation,
        position: Vec3d?,
        category: SoundCategories,
        volume: Float,
        pitch: Float,
        attenuation: SoundAttenuation,
        delay: Int,
        seed: Long?,
    ) {
        val target = if (attenuation == SoundAttenuation.NONE) null else position
        if (delay <= 0) {
            play(sound, target, volume, pitch, category, seed)
            return
        }
        var remaining = delay
        session.ticker += {
            if (remaining-- == 0) play(sound, target, volume, pitch, category, seed)
        }
    }

    override fun play2D(sound: ResourceLocation, volume: Float, pitch: Float) {
        if (!environment.profiles.audio.gui.enabled) {
            return
        }
        super.play2D(sound, volume, pitch)
    }

    override fun stop(sound: ResourceLocation) {
        if (!profile.enabled) {
            return
        }
        queue += {
            for (source in sources) {
                if (!source.isPlaying) {
                    continue
                }
                if (source.sound?.soundEvent != sound) {
                    continue
                }
                source.stop()
            }
        }
    }

    override fun stopAll() {
        queue += {
            for (source in sources) {
                if (!source.isPlaying) {
                    continue
                }
                source.stop()
            }
        }
    }

    @Synchronized
    private fun getAvailableSource(): SoundSource? {
        for (source in sources.toSynchronizedList()) {
            if (source.available) {
                return source
            }
        }
        // no source available
        if (sources.size >= SoundConstants.MAX_SOURCES_AMOUNT) {
            return null
        }
        val source = SoundSource()
        sources += source

        return source
    }

    private fun shouldPlay(sound: Sound, position: Vec3d?): Boolean {
        if (position == null) return true
        val distance = Vec3dUtil.distance2(position, this.listener.position)
        if (distance >= sound.attenuationDistance * sound.attenuationDistance) {
            return false
        }

        return true
    }

    private fun playSound(sound: Sound, position: Vec3d? = null, volume: Float = 1.0f, pitch: Float = 1.0f, category: SoundCategories = SoundCategories.BLOCK) {
        val gain = profile.volume.gain(category)
        if (!profile.enabled || gain <= 0.0f) {
            return
        }
        position?.let { if (!shouldPlay(sound, position)) return }
        queue += add@{
            sound.load(environment.assets)
            if (sound.buffer == null) return@add
            position?.let { if (!shouldPlay(sound, position)) return@add }
            val source = getAvailableSource()
            if (source == null) {
                Log.log(LogMessageType.AUDIO, LogLevels.WARN) { "No source available: $sound" }
                return@add
            }
            position?.let {
                source.relative = false
                source.position = Vec3f(it)
            } ?: let {
                source.position = Vec3f.EMPTY
                source.relative = true
            }
            source.sound = sound
            source.category = category
            source.volume = volume * sound.volume
            source.pitch = pitch * sound.pitch
            source.gain = source.volume * profile.volume.gain(category)
            source.play()
        }
    }

    private fun updateGains() {
        for (source in sources) {
            if (!source.isPlaying) continue
            source.gain = source.volume * profile.volume.gain(source.category)
        }
    }

    /** Streamed sounds are decoded on demand, not kept in memory between plays. */
    private fun unloadFinishedStreams() {
        for (source in sources) {
            val sound = source.sound ?: continue
            if (!sound.stream || !source.available) continue
            val inUse = sources.any { it !== source && it.isPlaying && it.sound === sound }
            source.sound = null
            if (!inUse) sound.unload()
        }
    }

    private fun calculateAvailableSources() {
        var availableSources = 0
        for (source in sources) {
            if (source.available) {
                availableSources++
            }
        }
        this.availableSources = availableSources
    }

    fun startLoop() {
        while (running) {
            if (session.established || session.error != null) {
                break
            }
            queue.workBlocking(500.milliseconds)
            unloadFinishedStreams()
            calculateAvailableSources()
            while (!enabled && running) {
                sleep(1.milliseconds)
                if (session.established || session.error != null) {
                    break
                }
            }
        }
    }

    fun exit() {
        Log.log(LogMessageType.AUDIO, LogLevels.INFO) { "Unloading OpenAL..." }

        Log.log(LogMessageType.AUDIO, LogLevels.VERBOSE) { "Unloading sounds..." }
        soundManager.unload()

        Log.log(LogMessageType.AUDIO, LogLevels.VERBOSE) { "Unloading sources..." }
        for (source in sources.toSynchronizedList()) {
            source.unload()
        }

        Log.log(LogMessageType.AUDIO, LogLevels.VERBOSE) { "Destroying OpenAL context..." }

        if (context != MemoryUtil.NULL) alcDestroyContext(context) // init may have failed
        if (device != MemoryUtil.NULL) alcCloseDevice(device)
        alcSetThreadContext(MemoryUtil.NULL)

        Log.log(LogMessageType.AUDIO, LogLevels.INFO) { "Unloaded OpenAL!" }
    }
}
