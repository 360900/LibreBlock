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
import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.stream.InputStreamUtil.readAll
import org.libreblock.assets.AssetsManager
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.profiling.ProfilingSources
import org.libreblock.gui.rendering.sound.sounds.ResolvedSound
import org.libreblock.gui.rendering.sound.sounds.VorbisDecoder
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import org.lwjgl.BufferUtils
import org.lwjgl.openal.AL
import org.lwjgl.openal.AL10.*
import org.lwjgl.openal.AL11.AL_LINEAR_DISTANCE
import org.lwjgl.openal.ALC
import org.lwjgl.openal.ALC10.*
import org.lwjgl.openal.ALC11.ALC_MONO_SOURCES
import org.lwjgl.openal.ALCCapabilities
import org.lwjgl.openal.ALUtil
import org.lwjgl.openal.EnumerateAllExt.ALC_ALL_DEVICES_SPECIFIER
import org.lwjgl.openal.EnumerateAllExt.ALC_DEFAULT_ALL_DEVICES_SPECIFIER
import org.lwjgl.openal.EXTDisconnect.ALC_CONNECTED
import org.lwjgl.openal.EXTSourceDistanceModel.AL_SOURCE_DISTANCE_MODEL
import org.lwjgl.openal.EXTThreadLocalContext.alcSetThreadContext
import org.lwjgl.openal.SOFTHRTF.*
import org.lwjgl.openal.SOFTOutputLimiter.ALC_OUTPUT_LIMITER_SOFT
import org.lwjgl.system.MemoryUtil
import java.nio.ByteBuffer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** OpenAL 1.1 / OpenAL Soft voices; device and context changes run on the audio thread through [queue]. */
class OpenALBackend(
    private val assets: () -> AssetsManager,
    val queue: Queue,
    private val directional: () -> Boolean = { false },
    private val preferred: () -> String? = { null },
    private val system: Devices = Devices(),
) : SoundBackend {
    @Volatile
    override var running = false
        private set
    private var device = MemoryUtil.NULL
    private var context = MemoryUtil.NULL
    private var name: String? = null
    private var systemDefault: String? = null
    private var nextPoll = TimeSource.Monotonic.markNow()
    @Volatile
    private var lost = false
    private var absent: String? = null

    /** Last enumeration when no device opened. */
    @Volatile
    private var missing: Pair<List<String>, String?>? = null
    override val restarting get() = !running && missing == null
    private val reopened = AtomicReference<(() -> Unit)?>()
    private val voices: MutableList<Voice> = mutableListOf()
    private val static = AtomicInteger()
    private val streaming = AtomicInteger()
    private var staticLimit = 0
    private var streamingLimit = 0
    private val buffers: MutableMap<ResourceLocation, CompletableFuture<StaticBuffer?>> = HashMap()
    private val decoder = ProfilingSources.newSingleThreadExecutor("Sound decoding") { Thread(it, "Sound decoding").apply { isDaemon = true } }

    /** Opened streams whose start is still in [queue], which can be cleared before. */
    private val opened: MutableSet<VorbisDecoder> = ConcurrentHashMap.newKeySet()

    val staticCount: Int get() = static.get()
    val staticCapacity: Int get() = staticLimit
    val streamingCount: Int get() = streaming.get()
    val streamingCapacity: Int get() = streamingLimit

    val debug: String get() = "${static.get()}/$staticLimit + ${streaming.get()}/$streamingLimit"

    fun cacheStats(): Pair<Int, Long> = synchronized(buffers) {
        var count = 0
        var bytes = 0L
        for (future in buffers.values) {
            val buffer = future.getNow(null) ?: continue
            count++
            bytes += buffer.bytes
        }
        count to bytes
    }

    /** Opens the preferred device, else the system default, else any; must run on the audio thread (sound/engine 12.5). */
    fun open() {
        val devices = system.list()
        val default = system.default()
        val preferred = preferred()?.takeIf { it in devices }
        val candidates = listOf(preferred, null) + devices
        for (candidate in candidates.distinct()) {
            val device = system.open(candidate)
            if (device == MemoryUtil.NULL) continue
            try {
                if (create(device)) return warnAbsent()
            } finally {
                if (this.device != device) alcCloseDevice(device)
            }
        }
        if (missing == null) Log.log(LogMessageType.AUDIO, LogLevels.WARN) { "No usable OpenAL device, sound stays off" }
        missing = devices to default
    }

    /** Once until the device is back: the engine opens again on every resource reload. */
    private fun warnAbsent() {
        val preferred = preferred()?.takeIf { it != name }
        if (preferred != null && preferred != absent) Log.log(LogMessageType.AUDIO, LogLevels.WARN) { "Can not open the selected sound device $preferred, using $name" }
        absent = preferred
    }

    private fun create(device: Long): Boolean {
        val capabilities = ALC.createCapabilities(device)
        if (!capabilities.OpenALC11) return false
        val attributes = BufferUtils.createIntBuffer(7)
        attributes.put(ALC_OUTPUT_LIMITER_SOFT).put(ALC_TRUE)
        hrtf(capabilities.ALC_SOFT_HRTF, directional()) { alcGetInteger(device, ALC_NUM_HRTF_SPECIFIERS_SOFT) }?.let { attributes.put(ALC_HRTF_SOFT).put(it).put(ALC_HRTF_ID_SOFT).put(0) }
        attributes.put(0).flip()
        val context = alcCreateContext(device, attributes)
        if (context == MemoryUtil.NULL) return false
        try {
            if (!alcSetThreadContext(context)) return false
            val al = AL.createCapabilities(capabilities)
            if (!al.OpenAL11 || !al.AL_EXT_source_distance_model || !al.AL_EXT_LINEAR_DISTANCE) return false
            alEnable(AL_SOURCE_DISTANCE_MODEL)
            val mono = alcGetInteger(device, ALC_MONO_SOURCES).takeIf { it > 0 } ?: VoicePools.DEFAULT_SOURCES
            streamingLimit = VoicePools.streaming(mono)
            staticLimit = VoicePools.static(mono)
            alListener3f(AL_POSITION, 0.0f, 0.0f, 0.0f)
            alListenerfv(AL_ORIENTATION, floatArrayOf(0.0f, 0.0f, -1.0f, 0.0f, 1.0f, 0.0f))
            this.name = alcGetString(device, ALC_ALL_DEVICES_SPECIFIER)
            this.systemDefault = system.default()
            this.device = device
            this.context = context
            lost = false
            missing = null
            running = true
            Log.log(LogMessageType.AUDIO, LogLevels.INFO) { "OpenAL device $name: $staticLimit static and $streamingLimit streaming voices" }
            return true
        } finally {
            if (this.context != context) {
                alcSetThreadContext(MemoryUtil.NULL)
                alcDestroyContext(context)
            }
        }
    }

    private fun capabilities(): ALCCapabilities? = if (device == MemoryUtil.NULL) null else ALC.createCapabilities(device)

    private var preload: Collection<ResourceLocation> = emptySet()

    /** Decodes [paths] ahead of use, again on every engine start (sound/engine 1.6). */
    fun preload(paths: Collection<ResourceLocation>) {
        preload = paths
        if (running) for (path in paths) buffer(path)
    }

    override fun deviceChanged(): Boolean {
        if (running && lost) return true
        if (!nextPoll.hasPassedNow()) return false
        nextPoll = TimeSource.Monotonic.markNow() + 1.seconds

        if (!running) {
            val missing = this.missing ?: return false
            if (system.list() != missing.first || system.default() != missing.second) return true
            // A restarted server can advertise the same devices as before.
            queue += { if (this.missing === missing) resetDevice() }
            return false
        }
        val devices = system.list()
        val preferred = preferred()
        lost = when {
            name != null && name !in devices -> true
            preferred == null && system.default() != systemDefault -> true
            preferred != null && name != preferred && preferred in devices -> true
            else -> false
        }
        if (!lost) queue += { if (device != MemoryUtil.NULL && capabilities()?.ALC_EXT_disconnect == true && alcGetInteger(device, ALC_CONNECTED) == 0) lost = true }
        return lost
    }

    override fun restart(reopened: () -> Unit) {
        running = false
        missing = null
        this.reopened.set(reopened)
        queue += ::reopen
    }

    private fun reopen() {
        val reopened = this.reopened.getAndSet(null) ?: return
        resetDevice()
        reopened()
    }

    private fun resetDevice() {
        try {
            close()
            open()
            preload(preload)
        } catch (error: Throwable) {
            if (!running && missing == null) missing = system.list() to system.default()
            Log.log(LogMessageType.AUDIO, LogLevels.WARN) { "Can not reopen the OpenAL device: $error" }
        }
    }

    override fun acquire(stream: Boolean): SoundVoice? {
        val counter = if (stream) streaming else static
        val limit = if (stream) streamingLimit else staticLimit
        while (true) {
            val count = counter.get()
            if (count >= limit) return null
            if (counter.compareAndSet(count, count + 1)) break
        }
        val voice = Voice(stream)
        queue += {
            voice.source = alGenSources()
            voices += voice
        }
        return voice
    }

    override fun service() {
        queue += {
            val iterator = voices.iterator()
            while (iterator.hasNext()) {
                val voice = iterator.next()
                if (!voice.service()) continue
                iterator.remove()
                voice.release()
            }
        }
    }

    override fun releaseAll() {
        queue.clear()
        closeOpened()
        static.set(0)
        streaming.set(0)
        queue += {
            for (voice in voices) voice.release(false)
            voices.clear()
        }
        if (reopened.get() != null) queue += ::reopen
    }

    private fun closeOpened() {
        for (decoder in opened) if (opened.remove(decoder)) decoder.close()
    }

    override fun listener(position: Vec3d, forward: Vec3f, up: Vec3f) {
        queue += {
            if (running) {
                alListener3f(AL_POSITION, position.x.toFloat(), position.y.toFloat(), position.z.toFloat())
                alListenerfv(AL_ORIENTATION, floatArrayOf(forward.x, forward.y, forward.z, up.x, up.y, up.z))
            }
        }
    }

    private fun buffer(path: ResourceLocation): CompletableFuture<StaticBuffer?> = synchronized(buffers) {
        buffers.getOrPut(path) {
            CompletableFuture.supplyAsync({
                try {
                    VorbisDecoder(assets()[path].readAll()).use { StaticBuffer(it.channels, it.sampleRate, it.all().toBuffer()) }
                } catch (error: Throwable) {
                    Log.log(LogMessageType.AUDIO, LogLevels.WARN) { "Can not decode $path: $error" }
                    null
                }
            }, decoder)
        }
    }

    /** Must run on the audio thread. */
    fun close() {
        running = false
        for (voice in voices) voice.release(false)
        voices.clear()
        closeOpened()
        static.set(0)
        streaming.set(0)
        synchronized(buffers) {
            for (future in buffers.values) future.thenAccept { it?.delete() } // one that is still decoded is freed once it is done
            buffers.clear()
        }
        if (context != MemoryUtil.NULL) {
            alcSetThreadContext(MemoryUtil.NULL)
            alcDestroyContext(context)
        }
        if (device != MemoryUtil.NULL) alcCloseDevice(device)
        context = MemoryUtil.NULL
        device = MemoryUtil.NULL
    }

    fun shutdown() {
        missing = null
        close()
        decoder.shutdownNow()
    }

    private class StaticBuffer(val channels: Int, val rate: Int, val data: ByteBuffer) {
        val bytes: Long = data.capacity().toLong()
        var buffer = 0

        /** Creates the OpenAL buffer on first use; fails for more than 2 channels (sound/engine 9.1). */
        fun get(): Int {
            if (buffer != 0) return buffer
            val format = format(channels) ?: throw IllegalArgumentException("Can not play $channels channels")
            buffer = alGenBuffers()
            alBufferData(buffer, format, data, rate)
            return buffer
        }

        fun delete() {
            if (buffer != 0) alDeleteBuffers(buffer)
            buffer = 0
            MemoryUtil.memFree(data)
        }
    }

    private inner class Voice(val stream: Boolean) : SoundVoice {
        var source = 0

        @Volatile
        override var released = false

        @Volatile
        override var playing = false

        @Volatile
        private var stopped = false
        private var started = false
        private var looping = false
        private var decoder: VorbisDecoder? = null
        private val streamBuffers: MutableList<Int> = mutableListOf()

        private fun command(command: () -> Unit) {
            queue += { if (source != 0 && !released) command() }
        }

        override fun pitch(pitch: Float) = command { alSourcef(source, AL_PITCH, pitch) }
        override fun gain(gain: Float) = command { alSourcef(source, AL_GAIN, gain) }

        override fun attenuation(linear: Boolean, distance: Float) = command {
            alSourcei(source, AL_DISTANCE_MODEL, if (linear) AL_LINEAR_DISTANCE else AL_NONE)
            if (!linear) return@command
            alSourcef(source, AL_MAX_DISTANCE, distance)
            alSourcef(source, AL_ROLLOFF_FACTOR, 1.0f)
            alSourcef(source, AL_REFERENCE_DISTANCE, 0.0f)
            alGetError()
        }

        override fun looping(looping: Boolean) = command {
            alSourcei(source, AL_LOOPING, if (looping) AL_TRUE else AL_FALSE)
        }

        override fun position(position: Vec3d) = command { alSource3f(source, AL_POSITION, position.x.toFloat(), position.y.toFloat(), position.z.toFloat()) }
        override fun relative(relative: Boolean) = command { alSourcei(source, AL_SOURCE_RELATIVE, if (relative) AL_TRUE else AL_FALSE) }

        override fun play(sound: ResolvedSound, looping: Boolean) {
            if (stream) {
                CompletableFuture.supplyAsync({ VorbisDecoder(assets()[sound.path].readAll()) }, this@OpenALBackend.decoder).whenComplete { decoder, error ->
                    if (error != null) return@whenComplete Log.log(LogMessageType.AUDIO, LogLevels.WARN) { "Can not stream ${sound.path}: $error" }
                    opened += decoder
                    queue += { if (opened.remove(decoder)) startStream(decoder, looping) }
                }
                return
            }
            buffer(sound.path).thenAccept { buffer ->
                if (buffer == null) return@thenAccept
                command {
                    if (stopped) return@command
                    try {
                        alSourcei(source, AL_BUFFER, buffer.get())
                    } catch (error: Throwable) {
                        return@command Log.log(LogMessageType.AUDIO, LogLevels.WARN) { "Can not create buffer for ${sound.path}: $error" }
                    }
                    alSourcePlay(source)
                    started = true
                    playing = true
                }
            }
        }

        private fun startStream(decoder: VorbisDecoder, looping: Boolean) {
            if (source == 0 || released || stopped) return decoder.close()
            this.decoder = decoder
            this.looping = looping
            if (format(decoder.channels) == null) return Log.log(LogMessageType.AUDIO, LogLevels.WARN) { "Can not stream ${decoder.channels} channels" }
            repeat(4) { fill(alGenBuffers().also { streamBuffers += it }) }
            alSourcePlay(source)
            started = true
            playing = true
        }

        /** Fills one streaming buffer with whole packets up to one second (sound/engine 9.3). */
        private fun fill(buffer: Int): Boolean {
            val decoder = this.decoder ?: return false
            val samples = decoder.second(looping)
            if (samples.size == 0) return false
            val data = samples.toBuffer()
            alBufferData(buffer, format(decoder.channels)!!, data, decoder.sampleRate)
            MemoryUtil.memFree(data)
            alSourceQueueBuffers(source, buffer)
            return true
        }

        override fun stop() {
            stopped = true
            command { alSourceStop(source) }
        }

        override fun pause() = command {
            if (alGetSourcei(source, AL_SOURCE_STATE) == AL_PLAYING) alSourcePause(source)
            playing = false
        }

        override fun resume() = command {
            if (alGetSourcei(source, AL_SOURCE_STATE) == AL_PAUSED) alSourcePlay(source)
            playing = started && !stopped
        }

        /** Returns true when the voice ended or was stopped (sound/engine 9.4). */
        fun service(): Boolean {
            if (source == 0) return false
            if (stopped) return true
            if (!started) return false
            val state = alGetSourcei(source, AL_SOURCE_STATE)
            if (stream && state != AL_STOPPED) {
                repeat(alGetSourcei(source, AL_BUFFERS_PROCESSED)) {
                    val buffer = alSourceUnqueueBuffers(source)
                    if (!fill(buffer)) {
                        alDeleteBuffers(buffer)
                        streamBuffers.remove(buffer)
                    }
                }
            }
            return state == AL_STOPPED
        }

        fun release(count: Boolean = true) {
            if (released) return
            released = true
            playing = false
            if (count) (if (stream) streaming else static).decrementAndGet()
            if (source == 0) return
            alSourceStop(source)
            alSourcei(source, AL_BUFFER, 0)
            alDeleteSources(source)
            for (buffer in streamBuffers) alDeleteBuffers(buffer)
            streamBuffers.clear()
            decoder?.close()
            decoder = null
        }
    }

    /** The OpenAL devices: their names, the system default and opening one by name, null for the default. */
    open class Devices {
        open fun list(): List<String> = devices()
        open fun default(): String? = synchronized(NAMES) { alcGetString(MemoryUtil.NULL, ALC_DEFAULT_ALL_DEVICES_SPECIFIER) }

        open fun open(name: String?): Long = alcOpenDevice(name)
    }

    companion object {

        /**
         * The `ALC_HRTF_SOFT` value requested whenever the device reports HRTF [specifiers], or null to leave it unset.
         * Without `ALC_SOFT_HRTF` the specifier count is not a valid query, so it is never made.
         */
        internal fun hrtf(supported: Boolean, directional: Boolean, specifiers: () -> Int): Int? = when {
            !supported || specifiers() <= 0 -> null
            directional -> ALC_TRUE
            else -> ALC_FALSE
        }

        /** Every query frees the names returned before, also those another thread still reads. */
        private val NAMES = Any()

        fun devices(): List<String> = try {
            synchronized(NAMES) { ALUtil.getStringList(MemoryUtil.NULL, ALC_ALL_DEVICES_SPECIFIER) } ?: emptyList()
        } catch (_: Throwable) {
            emptyList()
        }

        fun format(channels: Int) = when (channels) {
            1 -> AL_FORMAT_MONO16
            2 -> AL_FORMAT_STEREO16
            else -> null
        }
    }
}
