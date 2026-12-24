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
import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.ObserverOwner
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.assets.sounds.DefaultSounds
import org.libreblock.config.options.OptionsSpec
import org.libreblock.data.SoundCategories
import org.libreblock.data.builtin.BuiltinRegistries
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.world.audio.AbstractAudioPlayer
import org.libreblock.data.world.audio.MusicManager
import org.libreblock.data.world.audio.PendingAudio
import org.libreblock.data.world.audio.SoundAttenuation
import org.libreblock.data.world.audio.SoundInstance
import org.libreblock.data.world.audio.SoundStartResult
import org.libreblock.data.world.audio.TickableSoundInstance
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.data.world.environment.MusicTrack
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.camera.Camera
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.hud.elements.captions.SoundCaptions
import org.libreblock.gui.rendering.profiling.ProfilingSources
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.*
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource


/** The client's sound engine and music player, running from client start; a session borrows them while attached (sound/engine 5.1 and 12.3, sound/music-jukebox rule 1). */
class AudioPlayer(
    val rendering: Rendering,
) : AbstractAudioPlayer, ObserverOwner {
    override val heldObservers = ObserverOwner.holder()
    private val environment get() = rendering.context.environment
    private val assets get() = environment.assets
    private val profile = environment.profiles.audio
    private val queue = Queue().also { ProfilingSources.taskLoop("Audio", it) }
    private val session get() = rendering.context.sessionOrPreparing
    val definitions = SoundManager()
    override fun knownSounds() = definitions.sounds.keys
    val captions = SoundCaptions<ChatComponent>()

    /** Whether the definitions come from the integrated assets before the first resource reload; what they lack is not missing yet. */
    @Volatile
    private var preReload = true

    /** Whether the definitions hold the game's own sounds, which lack none. */
    @Volatile
    private var vanillaSounds = false
    val backend = OpenALBackend({ assets }, queue, { profile.directional }, { profile.device.ifEmpty { null } })
    val engine = SoundEngine(definitions, backend, profile.volume::get, captions, { environment.profiles.gui.hud.subtitles }, enabled = { profile.enabled }, events = { if (preReload) emptyList() else BuiltinRegistries["sound_event"].entries }, known = { !vanillaSounds && DefaultSounds.lacks(it) }, translate = { (session?.language ?: IntegratedLanguage.LANGUAGE).forceTranslate(minecraft(it)) })
    val music: MusicManager = MusicManager({ this }, ::situational, ::targetVolume, frequency = profile.musicFrequency)
    var initialized = false
        private set
    @Volatile
    private var loaded: AssetsManager? = null

    /** Held for a whole reload, by the thread that does it only: the later one wins */
    private val reload = Any()

    /** Whether a reload from [refresh] is queued or runs; guarded by [engine]. */
    private var reloading = false

    /** The last reload from [refresh] if it threw; guarded by [engine], set in the same step that ends [reloading]. */
    private var failure: Failure? = null

    /** Sounds and stops of the level that wait until the definitions fit the assets and the device is open; guarded by [engine]. */
    private val held = ArrayDeque<() -> Unit>()
    private var holding = false

    @Volatile
    private var running = true
    @Volatile
    private var loading = false

    /** Over the menus the now-playing toast is the GUI's own. */
    private val menuToast: (MusicTrack?) -> Unit = { rendering.context.renderer[GUIRenderer]?.musicToast(it) }

    init {
        music.toast = menuToast
        music.levelLoading = { rendering.context.preparing?.world?.loaded == true || rendering.context.renderer[GUIRenderer]?.levelLoading == true }
        for (category in SoundCategories.VALUES) {
            profile.volume.property(category).observe(this, false) { engine.updateVolume(category, session?.world?.loaded == true) }
        }
        engine.musicToast = { music.volumeChanged(profile.volume.master * profile.volume.music) }
        profile::directional.observe(this, false) { engine.restart(true) }
        profile::device.observe(this, false) { value ->
            if (loading) return@observe
            if (value.isNotEmpty() && OptionsSpec.resolveAudioDevice(value, OpenALBackend.devices()) != value) {
                profile.device = ""
                return@observe
            }
            engine.restart(true)
        }
        profile::enabled.observe(this, false) { if (!it) engine.stopAll() }
        profile::musicFrequency.observe(this, false) { music.changeFrequency(it) }
        DefaultAudioBehavior.register(this, rendering.context.events)
    }

    private val level get() = session?.takeIf { it.world.loaded }

    /** Menu music until a session's level is loaded (sound/music-jukebox rules 1 and 3). */
    private fun situational() = MusicManager.client(level, music.credits, MusicManager::situational)

    private fun targetVolume() = MusicManager.volume(music.credits, level?.world?.environment?.get(EnvironmentAttributes.MUSIC_VOLUME, 1.0f) ?: 1.0f)

    fun cacheStats(): Pair<Int, Long> = backend.cacheStats()

    val isRunning get() = running

    fun stop() {
        running = false
    }

    fun init(latch: AbstractLatch) {
        Log.log(LogMessageType.AUDIO, LogLevels.INFO) { "Loading OpenAL..." }
        loading = true
        try {
            backend.open()
            load()
        } finally {
            loading = false
        }
        Log.log(LogMessageType.AUDIO, LogLevels.INFO) { "OpenAL loaded!" }
        latch.dec()
    }

    private fun define(assets: SessionAssetsManager, loaded: SoundManager = SoundManager().apply { load(assets) }) {
        definitions.replace(loaded)
        preReload = assets.preReload
        vanillaSounds = assets.vanillaSounds
    }

    /** Builds the definitions from the current assets and starts playing; the device is already open. */
    fun load() {
        val assets = this.assets
        define(assets)
        loaded = assets
        backend.preload(definitions.preload())
        engine.reload()
        initialized = true
        session?.world?.audio = this
        refresh()
    }

    /** [session] joins: it plays through this engine and music player; a level it already set stops everything (sound/engine 12.3, sound/music-jukebox rule 1). */
    fun attach(session: PlaySession) {
        session.world.music = music
        val pending = session.world.audio as? PendingAudio
        if (session.world.loaded) stopAll()
        refresh()
        if (initialized) {
            pending?.attach(this)
            session.world.audio = this
        } else if (pending != null) session.world.audio = null
    }

    /** [session] leaves: clearing the level stops everything (sound/engine 12.3). */
    fun detach(session: PlaySession) {
        if (session.world.audio === this) session.world.audio = null
        music.toast = menuToast
        stopAll()
    }

    /**
     * Rebuilds the definitions once the assets changed (client assets loaded, a session's assets attached or released); the same assets wait longer after every failure.
     * Several threads call this: whether a reload is due and its start are one step, otherwise a thread that looked just before a reload failed would start the next one at once.
     */
    private fun refresh() {
        if (!initialized || assets === loaded) return
        synchronized(engine) {
            val assets = this.assets
            if (assets === loaded || failed(assets)) return
            holding = true
            if (reloading) return
            reloading = true
        }
        DefaultThreadPool += {
            // they may have changed since the reload was queued; a failure counts for those that were tried
            var tried: AssetsManager = assets
            var failure: Failure? = null
            try {
                reload { tried = it }
            } catch (error: Throwable) {
                failure = Failure(tried, retryDelay(tried))
                Log.log(LogMessageType.AUDIO, LogLevels.WARN) { "Can not reload the audio: $error" }
            } finally {
                synchronized(engine) {
                    this.failure = failure
                    reloading = false
                }
            }
        }
    }

    private fun retryDelay(assets: AssetsManager) = synchronized(engine) { failure?.takeIf { it.assets === assets }?.let { minOf(it.delay * 2, MAX_RETRY) } ?: RETRY }

    /** Whether reloading for [assets] failed and is not due again. */
    private fun failed(assets: AssetsManager) = failure?.let { it.assets === assets && !it.retry.hasPassedNow() } == true

    private fun hold(action: () -> Unit): Unit = synchronized(engine) {
        if (!holding && held.isEmpty() && !engine.backend.restarting) return action()
        if (held.size >= PendingAudio.LIMIT) held.removeFirst()
        held.addLast(action)
    }

    /** Plays what was held once the reload ended; after a failed one with whatever definitions and device there are. */
    private fun release(): Unit = synchronized(engine) {
        if (reloading || engine.backend.restarting) return
        val assets = this.assets
        if (assets !== loaded && !failed(assets)) return
        holding = false
        while (held.isNotEmpty()) held.removeFirst()()
    }

    /** Resource reload: rebuilds the definitions and restarts the engine (sound/engine 1.1, 1.6 and 12.5). */
    override fun reload() = reload {}

    /** [trying] gets the assets before they are loaded. */
    private fun reload(trying: (AssetsManager) -> Unit) {
        if (!initialized || !running) return
        synchronized(reload) {
            val assets = this.assets
            trying(assets)
            // takes a while, the render thread must not wait for it
            val definitions = try {
                SoundManager().apply { load(assets) }
            } catch (error: Throwable) {
                if (assets !== this.assets) return // unloaded meanwhile; [refresh] loads the new ones
                throw error
            }
            synchronized(engine) {
                engine.restart { define(assets, definitions) }
                loaded = assets
            }
        }
        backend.preload(definitions.preload())
    }

    override fun tick(paused: Boolean) {
        refresh()
        release()
        engine.tick(paused)
    }

    /** A client tick without a ticking session: the music player, then the engine (sound/engine 5.1). */
    fun clientTick(paused: Boolean = false) {
        if (!initialized || rendering.context.assetsProgress?.finished == false) return
        refresh()
        music.clientTick(paused, ::tick)
    }

    /** Every frame after the camera is drawn and before rendering: the listener follows [camera], also when it did not move. */
    fun draw(camera: Camera) = engine.listener(camera)

    fun pause() = engine.pause()

    fun resume() = engine.resume()

    override fun play(sound: SoundInstance) = hold { engine.play(sound) }

    override fun start(sound: SoundInstance) = when (engine.play(sound)) {
        SoundEngine.StartResult.NOT_STARTED -> SoundStartResult.NOT_STARTED
        SoundEngine.StartResult.STARTED -> SoundStartResult.STARTED
        SoundEngine.StartResult.STARTED_SILENTLY -> SoundStartResult.STARTED_SILENTLY
    }

    override fun setCategoryGain(category: SoundCategories, gain: Float) = engine.setCategoryGain(category, gain)

    override fun playDelayed(sound: SoundInstance, delay: Int) = hold { engine.playDelayed(sound, delay) }

    override fun queueTicking(sound: TickableSoundInstance) = hold { engine.queueTicking(sound) }

    override fun isActive(sound: SoundInstance) = engine.isActive(sound)

    override fun variant(sound: SoundInstance) = engine.variant(sound)

    override fun stop(sound: SoundInstance) = hold { engine.stop(sound) }

    override fun play(sound: ResourceLocation, position: Vec3d?, volume: Float, pitch: Float, category: SoundCategories, seed: Long?) {
        val random = seed?.let { Random(it) } ?: Random()
        play(if (position == null) SoundInstance(sound, category, random, volume, pitch, attenuation = SoundAttenuation.NONE, relative = true) else SoundInstance.positioned(sound, category, volume, pitch, random, position))
    }

    override fun playLevel(sound: ResourceLocation, position: Vec3d?, category: SoundCategories, volume: Float, pitch: Float, attenuation: SoundAttenuation, delay: Int, seed: Long?) {
        val random = seed?.let { Random(it) } ?: Random()
        val instance = if (position == null || attenuation == SoundAttenuation.NONE) SoundInstance(sound, category, random, volume, pitch, attenuation = SoundAttenuation.NONE, relative = true) else SoundInstance.positioned(sound, category, volume, pitch, random, position)
        if (delay > 0) playDelayed(instance, delay) else play(instance)
    }

    override fun play2D(sound: ResourceLocation, volume: Float, pitch: Float) {
        if (!environment.profiles.audio.gui.enabled) return
        engine.play(SoundInstance.ui(sound, volume, pitch))
    }

    override fun stop(sound: ResourceLocation) = stop(sound, null)

    override fun stop(sound: ResourceLocation?, category: SoundCategories?) = if (sound == null && category == null) stopAll() else hold { engine.stop(sound, category) }

    override fun stopAll() = synchronized(engine) {
        held.clear()
        engine.stopAll()
    }

    fun startLoop() {
        while (running) queue.workBlocking(500.milliseconds)
    }

    fun exit() {
        Log.log(LogMessageType.AUDIO, LogLevels.INFO) { "Unloading OpenAL..." }
        queue.clear()
        backend.shutdown()
        Log.log(LogMessageType.AUDIO, LogLevels.INFO) { "Unloaded OpenAL!" }
    }

    private class Failure(val assets: AssetsManager, val delay: Duration) {
        val retry = TimeSource.Monotonic.markNow() + delay
    }

    private companion object {
        val RETRY = 5.seconds
        val MAX_RETRY = 5.minutes
    }
}
