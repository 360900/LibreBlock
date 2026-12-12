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
import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.ObserverOwner
import org.libreblock.client.resourcepack.PackService
import org.libreblock.data.SoundCategories
import org.libreblock.data.builtin.BuiltinRegistries
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.audio.AbstractAudioPlayer
import org.libreblock.data.world.audio.SoundAttenuation
import org.libreblock.data.world.audio.SoundInstance
import org.libreblock.data.world.audio.SoundStartResult
import org.libreblock.data.world.audio.TickableSoundInstance
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.events.CameraPositionChangeEvent
import org.libreblock.gui.rendering.gui.hud.elements.captions.SoundCaptions
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.*
import kotlin.time.Duration.Companion.milliseconds


class AudioPlayer(
    val session: PlaySession,
    val rendering: Rendering,
) : AbstractAudioPlayer, ObserverOwner {
    override val heldObservers = ObserverOwner.holder()
    private val environment get() = rendering.context.environment
    private val profile = environment.profiles.audio
    private val queue = Queue()
    val definitions = SoundManager()
    val captions = SoundCaptions<ResourceLocation>()
    val backend = OpenALBackend(session.assets, queue, { profile.directional }, { profile.device.ifEmpty { null } })
    val engine = SoundEngine(definitions, backend, profile.volume::get, captions, { environment.profiles.gui.hud.subtitles }, enabled = { profile.enabled }, events = { BuiltinRegistries["sound_event"].entries })
    var initialized = false
        private set

    /** Whether the credits screen is open; it runs an extra engine tick (sound/engine 5.1). */
    @Volatile
    var credits = false

    @Volatile
    private var running = true
    private val reloadListener = ::reload

    fun cacheStats(): Pair<Int, Long> = backend.cacheStats()

    val isRunning get() = running

    fun stop() {
        running = false
    }

    fun init(latch: AbstractLatch) {
        Log.log(LogMessageType.AUDIO, LogLevels.INFO) { "Loading OpenAL..." }
        definitions.load(session.assets)
        val preload = definitions.preload()
        backend.open()
        backend.preload(preload)
        engine.reload()

        for (category in SoundCategories.VALUES) {
            profile.volume.property(category).observe(this, false) { engine.updateVolume(category) }
        }
        engine.musicToast = { session.world.music.volumeChanged(profile.volume.master * profile.volume.music) }
        profile::directional.observe(this, false) { engine.restart(true) }
        profile::device.observe(this, false) { engine.restart(true) }
        profile::enabled.observe(this, false) { if (!it) engine.stopAll() }
        profile::musicFrequency.observe(this, true) { session.world.music.changeFrequency(it) }

        rendering.context.events.listen<CameraPositionChangeEvent> {
            val rotation = it.context.camera.view.view.rotation
            engine.listener(it.position, rotation.yaw, rotation.pitch)
        }

        DefaultAudioBehavior.register(session, rendering.context.events)
        PackService.reloadListeners += reloadListener

        Log.log(LogMessageType.AUDIO, LogLevels.INFO) { "OpenAL loaded!" }
        initialized = true
        session.world.audio = this
        latch.dec()
    }

    /** Resource reload: rebuilds the definitions and restarts the engine (sound/engine 1.1, 1.6 and 12.5). */
    override fun reload() {
        if (!initialized || !running) return
        engine.restart { definitions.load(session.assets) }
        backend.preload(definitions.preload())
    }

    override fun tick() = engine.clientTick(credits, false)

    override fun play(sound: SoundInstance) {
        engine.play(sound)
    }

    override fun start(sound: SoundInstance) = when (engine.play(sound)) {
        SoundEngine.StartResult.NOT_STARTED -> SoundStartResult.NOT_STARTED
        SoundEngine.StartResult.STARTED -> SoundStartResult.STARTED
        SoundEngine.StartResult.STARTED_SILENTLY -> SoundStartResult.STARTED_SILENTLY
    }

    override fun setCategoryGain(category: SoundCategories, gain: Float) = engine.setCategoryGain(category, gain)

    override fun playDelayed(sound: SoundInstance, delay: Int) = engine.playDelayed(sound, delay)

    override fun queueTicking(sound: TickableSoundInstance) = engine.queueTicking(sound)

    override fun isActive(sound: SoundInstance) = engine.isActive(sound)

    override fun variant(sound: SoundInstance) = engine.variant(sound)

    override fun stop(sound: SoundInstance) = engine.stop(sound)

    override fun play(sound: ResourceLocation, position: Vec3d?, volume: Float, pitch: Float, category: SoundCategories, seed: Long?) {
        val random = seed?.let { Random(it) } ?: Random()
        engine.play(if (position == null) SoundInstance(sound, category, random, volume, pitch, attenuation = SoundAttenuation.NONE, relative = true) else SoundInstance.positioned(sound, category, volume, pitch, random, position))
    }

    override fun playLevel(sound: ResourceLocation, position: Vec3d?, category: SoundCategories, volume: Float, pitch: Float, attenuation: SoundAttenuation, delay: Int, seed: Long?) {
        val random = seed?.let { Random(it) } ?: Random()
        val instance = if (position == null || attenuation == SoundAttenuation.NONE) SoundInstance(sound, category, random, volume, pitch, attenuation = SoundAttenuation.NONE, relative = true) else SoundInstance.positioned(sound, category, volume, pitch, random, position)
        if (delay > 0) engine.playDelayed(instance, delay) else engine.play(instance)
    }

    override fun play2D(sound: ResourceLocation, volume: Float, pitch: Float) {
        if (!environment.profiles.audio.gui.enabled) return
        engine.play(SoundInstance.ui(sound, volume, pitch))
    }

    override fun stop(sound: ResourceLocation) = engine.stop(sound, null)

    override fun stop(sound: ResourceLocation?, category: SoundCategories?) = engine.stop(sound, category)

    override fun stopAll() = engine.stopAll()

    fun startLoop() {
        while (running) {
            if (session.established || session.error != null) break
            queue.workBlocking(500.milliseconds)
        }
    }

    fun exit() {
        PackService.reloadListeners -= reloadListener
        Log.log(LogMessageType.AUDIO, LogLevels.INFO) { "Unloading OpenAL..." }
        queue.clear()
        backend.shutdown()
        Log.log(LogMessageType.AUDIO, LogLevels.INFO) { "Unloaded OpenAL!" }
    }
}
