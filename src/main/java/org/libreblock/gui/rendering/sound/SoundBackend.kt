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

/** The audio side of the engine: voices, pools and the listener (sound/engine 3.2, 7 and 9.4). */
interface SoundBackend {
    val running: Boolean

    /** Whether the device is being reopened. */
    val restarting: Boolean get() = false

    /** Takes a voice from the streaming or static pool, null if the pool is full (sound/engine 7.2). */
    fun acquire(stream: Boolean): SoundVoice?

    /** Releases finished voices and refills streams (sound/engine 9.4). */
    fun service()

    /** Releases every voice at once and drops pending commands (sound/engine 12.3). */
    fun releaseAll()

    fun listener(position: Vec3d, forward: Vec3f, up: Vec3f)

    /** Whether the device was lost or the device list changed in a way that matters (sound/engine 12.5). */
    fun deviceChanged(): Boolean = false

    /** Reopens the device, then runs [reopened]. */
    fun restart(reopened: () -> Unit = {}) = Unit
}

/** One playing source; commands apply asynchronously in issue order (sound/engine 3.2). */
interface SoundVoice {
    /** Set by voice service once playback ended or the voice was stopped (sound/engine 9.4). */
    val released: Boolean
    val playing: Boolean

    fun pitch(pitch: Float)
    fun gain(gain: Float)

    /** Linear attenuation with maximum distance [distance], or none (sound/engine 4.4). */
    fun attenuation(linear: Boolean, distance: Float)
    fun looping(looping: Boolean)
    fun position(position: Vec3d)
    fun relative(relative: Boolean)

    /** Loads the audio and starts playback once loaded; a looping stream restarts decoding at its end (sound/engine 3.1 step 7 and 9.3). */
    fun play(sound: ResolvedSound, looping: Boolean)
    fun stop()
    fun pause()
    fun resume()
}

/** Pool sizes from the device's mono source count (sound/engine 7.1). */
object VoicePools {
    const val DEFAULT_SOURCES = 30

    fun streaming(sources: Int) = kotlin.math.floor(kotlin.math.sqrt(sources.toDouble())).toInt().coerceIn(2, 8)

    fun static(sources: Int) = (sources - streaming(sources)).coerceIn(8, 255)
}
