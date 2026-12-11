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
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.positions.BlockPosition
import java.util.*

/** A sound kind: event, category, volume, pitch, position and playback flags (sound/engine 6.1 and 6.2). */
open class SoundInstance(
    val sound: ResourceLocation,
    val category: SoundCategories,
    val random: Random = Random(),
    open var volume: Float = 1.0f,
    open var pitch: Float = 1.0f,
    var x: Double = 0.0,
    var y: Double = 0.0,
    var z: Double = 0.0,
    open val looping: Boolean = false,
    open val attenuation: SoundAttenuation = SoundAttenuation.LINEAR,
    open val relative: Boolean = false,
) {
    open val delay: Int get() = 0
    open val canStartSilent: Boolean get() = false
    open fun canPlay() = true

    val position: Vec3d get() = Vec3d(x, y, z)

    fun setPosition(x: Double, y: Double, z: Double) {
        this.x = x; this.y = y; this.z = z
    }

    /** Entity-following positions are rounded to single precision (sound/engine 6.1). */
    fun follow(position: Vec3d) = setPosition(position.x.toFloat().toDouble(), position.y.toFloat().toDouble(), position.z.toFloat().toDouble())

    override fun toString() = "$sound ($category)"

    companion object {
        val CLICK = minecraft("ui.button.click")

        fun positioned(sound: ResourceLocation, category: SoundCategories, volume: Float, pitch: Float, random: Random, position: Vec3d) = SoundInstance(sound, category, random, volume, pitch, position.x, position.y, position.z)

        fun positioned(sound: ResourceLocation, category: SoundCategories, volume: Float, pitch: Float, random: Random, position: BlockPosition) = SoundInstance(sound, category, random, volume, pitch, position.x + 0.5, position.y + 0.5, position.z + 0.5)

        fun ui(sound: ResourceLocation, volume: Float = 0.25f, pitch: Float = 1.0f) = SoundInstance(sound, SoundCategories.UI, volume = volume, pitch = pitch, attenuation = SoundAttenuation.NONE, relative = true)

        fun preview(sound: ResourceLocation, category: SoundCategories, value: Float) = SoundInstance(sound, category, volume = value, attenuation = SoundAttenuation.NONE, relative = true)

        fun music(sound: ResourceLocation) = SoundInstance(sound, SoundCategories.MUSIC, attenuation = SoundAttenuation.NONE, relative = true)

        fun record(sound: ResourceLocation, position: BlockPosition) = SoundInstance(sound, SoundCategories.RECORD, volume = 4.0f, x = position.x + 0.5, y = position.y + 0.5, z = position.z + 0.5)

        fun ambient(sound: ResourceLocation, volume: Float = 1.0f, pitch: Float = 1.0f) = SoundInstance(sound, SoundCategories.AMBIENT, volume = volume, pitch = pitch, attenuation = SoundAttenuation.NONE, relative = true)

        fun mood(sound: ResourceLocation, random: Random, position: Vec3d) = SoundInstance(sound, SoundCategories.AMBIENT, random, x = position.x, y = position.y, z = position.z)
    }
}

/** A sound kind with a per engine tick update (sound/engine 5.2 step 3). */
abstract class TickableSoundInstance(
    sound: ResourceLocation,
    category: SoundCategories,
    random: Random = Random(),
    volume: Float = 1.0f,
    pitch: Float = 1.0f,
    looping: Boolean = false,
    attenuation: SoundAttenuation = SoundAttenuation.LINEAR,
    relative: Boolean = false,
) : SoundInstance(sound, category, random, volume, pitch, looping = looping, attenuation = attenuation, relative = relative) {
    @Volatile
    var stopped = false
        private set

    abstract fun tick()

    fun stop() {
        stopped = true
    }
}
