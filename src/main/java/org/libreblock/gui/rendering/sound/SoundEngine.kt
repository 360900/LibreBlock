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
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.SoundCategories
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.world.audio.SoundAttenuation
import org.libreblock.data.world.audio.SoundInstance
import org.libreblock.data.world.audio.TickableSoundInstance
import org.libreblock.gui.rendering.camera.Camera
import org.libreblock.gui.rendering.gui.hud.elements.captions.SoundCaptions
import org.libreblock.gui.rendering.sound.sounds.ResolvedSound
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.*
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** The client sound engine: start attempts, ticks, gains, captions and stopping (sound/engine sections 3 to 5, 10 to 12). [events] are the built-in sound events in id order. */
class SoundEngine(
    val definitions: SoundManager,
    var backend: SoundBackend,
    private val option: (SoundCategories) -> Float,
    private val captions: SoundCaptions<ChatComponent>? = null,
    private val subtitles: () -> Boolean = { false },
    private val time: () -> Long = System::currentTimeMillis,
    private val enabled: () -> Boolean = { true },
    private val events: () -> List<ResourceLocation> = { emptyList() },
    /** Events the default sounds lack: silent on purpose, so noted once per start only. */
    private val known: (ResourceLocation) -> Boolean = { false },
    private val noted: AtomicBoolean = NOTED,
    private val warn: (String) -> Unit = { Log.log(LogMessageType.AUDIO, LogLevels.WARN, it) },
    private val detail: (String) -> Unit = { Log.log(LogMessageType.AUDIO, LogLevels.VERBOSE, it) },
    private val translate: (String) -> ChatComponent = { TextComponent(it) },
) {
    private class Channel(val variant: ResolvedSound, val voice: SoundVoice, val removeAt: Int)

    private val active: MutableMap<SoundInstance, Channel> = LinkedHashMap()
    private val ticking: MutableList<TickableSoundInstance> = mutableListOf()
    private val delayed: MutableMap<SoundInstance, Int> = LinkedHashMap()
    private val queued: MutableList<TickableSoundInstance> = mutableListOf()
    private val gains = EnumMap<SoundCategories, Float>(SoundCategories::class.java)
    private val warned: MutableSet<ResourceLocation> = mutableSetOf()
    private var preview: SoundInstance? = null

    /** Engine tick counter T (sound/engine 5.1). */
    var tick = 0
        private set

    /** Music player hook for the now-playing toast (sound/engine 4.2 and 11). */
    var musicToast: () -> Unit = {}

    @Synchronized
    fun isActive(sound: SoundInstance) = sound in active

    @Synchronized
    fun variant(sound: SoundInstance) = active[sound]?.variant?.path

    @Synchronized
    fun categoryGain(category: SoundCategories) = gains[category] ?: 1.0f

    /** Sets the category gain K, used by the music player for fading (sound/engine 4.1 and 11). */
    @Synchronized
    fun setCategoryGain(category: SoundCategories, gain: Float) {
        gains[category] = gain.coerceIn(0.0f, 1.0f)
        refresh(category)
    }

    fun volume(sound: SoundInstance, variant: ResolvedSound) = sound.volume * variant.volume

    /** Start gain G (sound/engine 4.1). */
    fun gain(category: SoundCategories, volume: Float): Float {
        val master = option(SoundCategories.MASTER).coerceIn(0.0f, 1.0f)
        val options = if (category == SoundCategories.MASTER) master else (option(category) * option(SoundCategories.MASTER)).coerceIn(0.0f, 1.0f)
        return volume.coerceIn(0.0f, 1.0f) * options * categoryGain(category)
    }

    private fun gain(sound: SoundInstance, variant: ResolvedSound) = gain(sound.category, volume(sound, variant))

    /** Pitch P (sound/engine 4.3). */
    fun pitch(sound: SoundInstance, variant: ResolvedSound) = (sound.pitch * variant.pitch).coerceIn(0.5f, 2.0f)

    /** Starts [sound]; every request is logged at verbose level with its result. */
    @Synchronized
    fun play(sound: SoundInstance): StartResult = start(sound).also { result ->
        Log.log(LogMessageType.AUDIO, LogLevels.VERBOSE) { "Sound ${sound.sound} (${sound.category.name.lowercase()}) at ${sound.position} volume ${sound.volume} pitch ${sound.pitch}: $result${active[sound]?.let { ", gain ${gain(sound, it.variant)}, pitch ${pitch(sound, it.variant)}, ${it.variant.path}" } ?: ""}" }
    }

    private fun start(sound: SoundInstance): StartResult {
        if (!sound.canPlay()) return StartResult.NOT_STARTED
        Log.log(LogMessageType.AUDIO, LogLevels.VERBOSE) { "Play sound ${sound.sound} (category=${sound.category}, volume=${sound.volume}, pitch=${sound.pitch}, position=${sound.position})" }
        val variant = definitions.select(sound.sound, sound.random)
        if (variant == null) {
            if (warned.add(sound.sound)) warn("Unable to play sound ${sound.sound}")
            return StartResult.NOT_STARTED
        }
        caption(sound, volume(sound, variant), variant)
        if (!backend.running || !enabled()) return StartResult.NOT_STARTED
        val gain = gain(sound, variant)
        if (gain == 0.0f && !sound.canStartSilent && sound.category != SoundCategories.MUSIC) return StartResult.NOT_STARTED
        val voice = backend.acquire(variant.stream) ?: return StartResult.NOT_STARTED
        active[sound] = Channel(variant, voice, tick + 20)
        val linear = sound.attenuation == SoundAttenuation.LINEAR
        voice.pitch(pitch(sound, variant))
        voice.gain(gain)
        voice.attenuation(linear, maxOf(volume(sound, variant), 1.0f) * variant.attenuationDistance)
        voice.looping(sound.looping && sound.delay <= 0 && !variant.stream)
        voice.position(sound.position)
        voice.relative(sound.relative)
        voice.play(variant, sound.looping)
        if (sound is TickableSoundInstance) ticking += sound
        return if (gain > 0.0f) StartResult.STARTED else StartResult.STARTED_SILENTLY
    }

    @Synchronized
    fun playDelayed(sound: SoundInstance, delay: Int) {
        delayed[sound] = tick + delay
    }

    @Synchronized
    fun queueTicking(sound: TickableSoundInstance) {
        queued += sound
    }

    private fun caption(sound: SoundInstance, volume: Float, variant: ResolvedSound) {
        val captions = this.captions ?: return
        if (!subtitles()) return
        val subtitle = definitions.subtitle(sound.sound) ?: return
        val range = if (sound.relative || sound.attenuation == SoundAttenuation.NONE) Double.POSITIVE_INFINITY else (maxOf(volume, 1.0f) * variant.attenuationDistance).toDouble()
        captions.play(translate(subtitle), sound.position, range, sound.looping, time())
    }

    @Synchronized
    fun tick(paused: Boolean) {
        if (backend.deviceChanged()) restart()
        if (paused) {
            active.entries.removeIf { (sound, channel) -> (sound.category == SoundCategories.MUSIC && channel.voice.released).also { if (it) ticking.remove(sound) } }
            backend.service()
            return
        }
        tick++
        val queued = this.queued.toList()
        this.queued.clear()
        for (sound in queued) play(sound)
        for (sound in ticking.toList()) {
            val channel = active[sound] ?: continue
            if (!sound.canPlay()) channel.voice.stop()
            sound.tick()
            if (sound.stopped) {
                channel.voice.stop()
                continue
            }
            val volume = volume(sound, channel.variant)
            val gain = gain(sound.category, volume)
            channel.voice.gain(gain)
            channel.voice.pitch(pitch(sound, channel.variant))
            channel.voice.position(sound.position)
            if (sound.looping && tick % 10 == 0 && gain > 0.0f) caption(sound, volume, channel.variant)
        }
        val iterator = active.entries.iterator()
        while (iterator.hasNext()) {
            val (sound, channel) = iterator.next()
            if (!channel.voice.released || tick < channel.removeAt) continue
            if (sound.looping && sound.delay > 0) delayed[sound] = tick + sound.delay
            iterator.remove()
            ticking.remove(sound)
        }
        val due = delayed.entries.filter { it.value <= tick }.map { it.key }
        for (sound in due) {
            delayed.remove(sound)
            if (sound is TickableSoundInstance) sound.tick()
            play(sound)
        }
        backend.service()
    }

    @Synchronized
    fun stop(sound: SoundInstance) {
        active[sound]?.voice?.stop()
    }

    /** Stop sound packet (sound/engine 12.2). */
    @Synchronized
    fun stop(sound: ResourceLocation?, category: SoundCategories?) {
        if (sound == null && category == null) return stopAll()
        for ((instance, channel) in active) {
            if (category != null && instance.category != category) continue
            if (sound != null && instance.sound != sound) continue
            channel.voice.stop()
        }
    }

    /** Stop everything (sound/engine 12.3). */
    @Synchronized
    fun stopAll() {
        backend.releaseAll()
        active.clear()
        ticking.clear()
        delayed.clear()
        queued.clear()
        gains.clear()
    }

    /** Pauses playing voices outside music and ui when the client pauses (sound/engine 12.1). */
    @Synchronized
    fun pause() {
        for ((sound, channel) in active) {
            if (sound.category == SoundCategories.MUSIC || sound.category == SoundCategories.UI || !channel.voice.playing) continue
            channel.voice.pause()
        }
    }

    @Synchronized
    fun resume() {
        for (channel in active.values) channel.voice.resume()
    }

    /** Volume option change (sound/engine 4.2); [level] is whether a level is loaded. */
    @Synchronized
    fun updateVolume(category: SoundCategories, level: Boolean = true) {
        if ((category == SoundCategories.MASTER || category == SoundCategories.MUSIC) && option(SoundCategories.MUSIC) * option(SoundCategories.MASTER) > 0.0f) musicToast()
        refresh(category)
        if (!level) preview(category, option(category))
    }

    private fun refresh(category: SoundCategories) {
        for ((sound, channel) in active) {
            if (category != SoundCategories.MASTER && sound.category != category) continue
            channel.voice.gain(gain(sound, channel.variant))
        }
    }

    /** Volume slider preview with no level loaded (sound/engine 12.6). */
    private fun preview(category: SoundCategories, value: Float) {
        val previous = preview
        if (previous != null) {
            if (previous.category == category && previous in active) return
            if (previous.category != category) stop(previous)
        }
        preview = null
        val sound = PREVIEW[category] ?: return
        preview = SoundInstance.preview(sound, category, value).also { play(it) }
    }

    /** Engine restart, followed by an interface click when an option changed; a resource reload first rebuilds the definitions with [rebuild], and nothing stops if that throws. */
    @Synchronized
    fun restart(click: Boolean = false, rebuild: () -> Unit = {}) {
        rebuild()
        stopAll()
        backend.restart { if (click) play(SoundInstance.ui(SoundInstance.CLICK)) }
        reload()
    }

    /** On every engine reload, walks all built-in sound events in numeric order, marks each without a definition warned until the next reload and warns once with the number of those that are not [known]; [detail] gets the names. */
    @Synchronized
    fun reload() {
        warned.clear()
        val missing = events().filter { definitions[it] == null && warned.add(it) }
        val (silent, unexpected) = missing.partition(known)
        if (unexpected.isNotEmpty()) {
            warn("Missing sounds for ${unexpected.size} events")
            detail("Events without a sound: ${unexpected.joinToString()}")
        }
        if (silent.isNotEmpty() && noted.compareAndSet(false, true)) detail("The default sounds have none for ${silent.size} events: ${silent.joinToString()}")
    }

    /** Listener from the camera (sound/engine 4.6 and 5.6). */
    fun listener(position: Vec3d, yaw: Float, pitch: Float) {
        val (forward, up) = orientation(yaw, pitch)
        backend.listener(position, forward, up)
    }

    /** Listener from the camera as drawn this frame. */
    fun listener(camera: Camera) {
        val rotation = camera.view.view.rotation
        listener(camera.matrix.eyePosition, rotation.yaw, rotation.pitch)
    }

    enum class StartResult {
        NOT_STARTED,
        STARTED,
        STARTED_SILENTLY,
    }

    companion object {
        private val NOTED = AtomicBoolean()

        val PREVIEW = mapOf(
            SoundCategories.RECORD to minecraft("block.note_block.guitar"),
            SoundCategories.WEATHER to minecraft("entity.lightning_bolt.thunder"),
            SoundCategories.BLOCK to minecraft("block.grass.place"),
            SoundCategories.HOSTILE to minecraft("entity.zombie.ambient"),
            SoundCategories.NEUTRAL to minecraft("entity.cow.ambient"),
            SoundCategories.PLAYER to minecraft("entity.generic.eat"),
            SoundCategories.AMBIENT to minecraft("ambient.cave"),
            SoundCategories.UI to minecraft("ui.button.click"),
        )

        /** Delay of a local sound with distance delay from its squared camera distance (sound/engine 5.5). */
        fun distanceDelay(squared: Double): Int = if (squared > 100.0) ((sqrt(squared) / 40.0) * 20.0).toInt() else 0

        /** Listener forward and up vectors from camera yaw and pitch in degrees (sound/engine 4.6). */
        fun orientation(yaw: Float, pitch: Float): Pair<Vec3f, Vec3f> {
            val y = Math.toRadians(yaw.toDouble())
            val p = Math.toRadians(pitch.toDouble())
            val sy = sin(y).toFloat()
            val cy = cos(y).toFloat()
            val sp = sin(p).toFloat()
            val cp = cos(p).toFloat()
            return Pair(Vec3f(-sy * cp, -sp, cy * cp), Vec3f(-sy * sp, cp, cy * sp))
        }
    }
}
