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
import org.libreblock.gui.rendering.sound.sounds.ResolvedSound

/** Records voice commands; voices end when [Voice.end] is called or they are stopped. */
class FakeSoundBackend(var staticLimit: Int = 25, var streamingLimit: Int = 5) : SoundBackend {
    override var running = true
    val voices: MutableList<Voice> = mutableListOf()
    var restarts = 0
    var releases = 0

    val live get() = voices.filter { !it.released }

    override fun acquire(stream: Boolean): SoundVoice? {
        if (live.count { it.stream == stream } >= if (stream) streamingLimit else staticLimit) return null
        return Voice(stream).also { voices += it }
    }

    override fun service() {
        for (voice in voices) if (voice.stopped || voice.ended) voice.released = true
    }

    override fun releaseAll() {
        releases++
        for (voice in voices) voice.released = true
    }

    override fun listener(position: Vec3d, forward: Vec3f, up: Vec3f) = Unit

    /** Whether a restart waits for [reopen], as the audio thread does. */
    var async = false
    private var reopened: () -> Unit = {}

    override fun restart(reopened: () -> Unit) {
        restarts++
        if (!async) return reopened()
        running = false
        this.reopened = reopened
    }

    fun reopen() {
        running = true
        reopened()
    }

    class Voice(val stream: Boolean) : SoundVoice {
        override var released = false
        override var playing = false
        var stopped = false
        var ended = false
        var paused = false
        var pitch = Float.NaN
        var gain = Float.NaN
        var linear = false
        var distance = Float.NaN
        var looping = false
        var relative = false
        var position: Vec3d? = null
        var sound: ResolvedSound? = null
        val gains: MutableList<Float> = mutableListOf()

        override fun pitch(pitch: Float) {
            this.pitch = pitch
        }

        override fun gain(gain: Float) {
            this.gain = gain
            gains += gain
        }

        override fun attenuation(linear: Boolean, distance: Float) {
            this.linear = linear
            this.distance = distance
        }

        override fun looping(looping: Boolean) {
            this.looping = looping
        }

        override fun position(position: Vec3d) {
            this.position = position
        }

        override fun relative(relative: Boolean) {
            this.relative = relative
        }

        override fun play(sound: ResolvedSound, looping: Boolean) {
            this.sound = sound
            playing = true
        }

        override fun stop() {
            stopped = true
            playing = false
        }

        override fun pause() {
            paused = true
        }

        override fun resume() {
            paused = false
        }

        fun end() {
            ended = true
            playing = false
        }
    }
}
