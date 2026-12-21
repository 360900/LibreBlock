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

package org.libreblock.data.world.audio

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.SoundCategories
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPositionUtil.center

enum class SoundAttenuation {
    NONE,
    LINEAR,
}

enum class SoundStartResult {
    NOT_STARTED,
    STARTED,
    STARTED_SILENTLY,
}

interface AbstractAudioPlayer {

    /** The event ids of the loaded sound definitions. */
    fun knownSounds(): Collection<ResourceLocation> = emptyList()

    fun play(sound: ResourceLocation, position: BlockPosition? = null, volume: Float = 1.0f, pitch: Float = 1.0f, category: SoundCategories = SoundCategories.BLOCK, seed: Long? = null) = play(sound, position?.center, volume, pitch, category, seed)

    /** A positioned sound, or a listener-relative one without attenuation when [position] is null. */
    fun play(sound: ResourceLocation, position: Vec3d? = null, volume: Float = 1.0f, pitch: Float = 1.0f, category: SoundCategories = SoundCategories.BLOCK, seed: Long? = null)

    /** A local sound with the metadata a level event gives it; without attenuation it is local ambience at the listener (sound/engine 6.2). */
    fun playLevel(
        sound: ResourceLocation,
        position: Vec3d?,
        category: SoundCategories,
        volume: Float,
        pitch: Float,
        attenuation: SoundAttenuation = SoundAttenuation.LINEAR,
        delay: Int = 0,
        seed: Long? = null,
    ) = play(sound, position, volume, pitch, category, seed)

    /** An interface sound. */
    fun play2D(sound: ResourceLocation, volume: Float = 0.25f, pitch: Float = 1.0f) {
        play(sound, null as Vec3d?, volume, pitch, SoundCategories.UI)
    }

    fun play(sound: SoundInstance) = Unit

    /** Starts [sound] and reports whether it started, started silently or failed (sound/engine 3.1). */
    fun start(sound: SoundInstance): SoundStartResult {
        play(sound)
        return SoundStartResult.NOT_STARTED
    }

    fun playDelayed(sound: SoundInstance, delay: Int) = Unit

    /** Queues a tickable sound to start on the next engine tick (sound/engine 5.2 step 2). */
    fun queueTicking(sound: TickableSoundInstance) = Unit

    fun isActive(sound: SoundInstance) = false

    /** The ogg resource of the variant [sound] plays, null while it is not active; only shown, by the now-playing panel. */
    fun variant(sound: SoundInstance): ResourceLocation? = null

    fun stop(sound: SoundInstance) = Unit

    /** The category gain K of sound/engine 4.1, only set by the music player. */
    fun setCategoryGain(category: SoundCategories, gain: Float) = Unit

    /** Resource reload (sound/engine 1.1 and 12.5). */
    fun reload() = Unit

    /** One engine tick, after the level's entities (sound/engine 5.1). */
    fun tick(paused: Boolean = false) = Unit

    fun stopAll()

    fun stop(sound: ResourceLocation)

    /** Stop sound packet: by category, by id, by both, or everything (sound/engine 12.2). */
    fun stop(sound: ResourceLocation?, category: SoundCategories?) {
        if (sound == null && category == null) return stopAll()
        if (category == null) stop(sound!!)
    }
}
