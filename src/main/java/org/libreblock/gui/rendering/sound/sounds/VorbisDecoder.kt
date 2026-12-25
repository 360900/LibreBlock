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

package org.libreblock.gui.rendering.sound.sounds

import org.lwjgl.PointerBuffer
import org.lwjgl.stb.STBVorbis.*
import org.lwjgl.stb.STBVorbisAlloc
import org.lwjgl.stb.STBVorbisInfo
import org.lwjgl.system.MemoryStack
import org.lwjgl.system.MemoryUtil
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Ogg Vorbis decoding into 16-bit interleaved samples, one packet at a time (sound/engine 9.1 and 9.3). */
class VorbisDecoder(data: ByteArray) : AutoCloseable {
    private val memory: ByteBuffer = MemoryUtil.memAlloc(data.size).put(data).flip()
    private lateinit var work: ByteBuffer
    private val allocation = STBVorbisAlloc.malloc()
    private val handle: Long
    val channels: Int
    val sampleRate: Int
    private val output = PointerBuffer.allocateDirect(1)

    init {
        var size = 256 * 1024
        while (true) {
            work = MemoryUtil.memAlloc(size)
            val (handle, error) = MemoryStack.stackPush().use { stack ->
                val error = stack.mallocInt(1)
                Pair(stb_vorbis_open_memory(memory, error, allocation.alloc_buffer(work)), error[0])
            }
            if (handle != MemoryUtil.NULL) {
                this.handle = handle
                break
            }
            MemoryUtil.memFree(work)
            if (error != VORBIS_outofmem || size >= MAX_WORK) {
                MemoryUtil.memFree(memory)
                allocation.free()
                throw IOException("Can not decode vorbis: $error")
            }
            size *= 2
        }
        STBVorbisInfo.malloc().use {
            stb_vorbis_get_info(handle, it)
            channels = it.channels()
            sampleRate = it.sample_rate()
        }
    }

    /** One second of samples in bytes (sound/engine 9.3). */
    val bufferSize: Int get() = bufferSize(channels, sampleRate)

    /** Decodes the next packet into [into], returning false at the end of the stream. */
    fun packet(into: ShortList): Boolean {
        val samples = stb_vorbis_get_frame_float(handle, null as java.nio.IntBuffer?, output)
        if (samples <= 0) return false
        val pointers = MemoryUtil.memPointerBuffer(output[0], channels)
        val data = Array(channels) { MemoryUtil.memFloatBuffer(pointers[it], samples) }
        for (sample in 0 until samples) {
            for (channel in 0 until channels) into += convert(data[channel][sample])
        }
        return true
    }

    private val second by lazy(LazyThreadSafetyMode.NONE) { ShortList() }

    /** Decodes whole packets up to one second, from the start again at the end if [looping]; valid until the next call. */
    fun second(looping: Boolean): ShortList {
        val samples = second
        samples.clear()
        while (samples.bytes < bufferSize) {
            if (packet(samples)) continue
            if (!looping) break
            rewind()
            if (!packet(samples)) break
        }
        return samples
    }

    fun rewind() {
        stb_vorbis_seek_start(handle)
    }

    /** Decodes the whole stream. */
    fun all(): ShortList {
        val samples = ShortList()
        while (packet(samples)) Unit
        return samples
    }

    override fun close() {
        stb_vorbis_close(handle)
        MemoryUtil.memFree(work)
        MemoryUtil.memFree(memory)
        allocation.free()
    }

    class ShortList {
        var data = ShortArray(4096)
        var size = 0
            private set

        operator fun plusAssign(value: Short) {
            if (size == data.size) data = data.copyOf(size * 2)
            data[size++] = value
        }

        val bytes: Int get() = size * 2

        fun clear() {
            size = 0
        }

        fun toBuffer(): ByteBuffer {
            val buffer = MemoryUtil.memAlloc(bytes).order(ByteOrder.nativeOrder())
            buffer.asShortBuffer().put(data, 0, size)
            return buffer
        }
    }

    companion object {
        private const val MAX_WORK = 16 * 1024 * 1024

        /** Float sample to 16-bit integer: clamp(trunc(x × 32767.5 − 0.5)) in single precision (sound/engine 9.1). */
        fun convert(sample: Float): Short = (sample * 32767.5f - 0.5f).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()

        fun bufferSize(channels: Int, sampleRate: Int) = 2 * channels * sampleRate
    }
}
