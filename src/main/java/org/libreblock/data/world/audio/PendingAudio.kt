/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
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

/** Takes the sounds of a session whose audio player is not attached yet; [attach] plays them on the player, which then also gets every later one, so none is dropped. */
class PendingAudio(private val limit: Int = LIMIT) : AbstractAudioPlayer {
    private val actions = ArrayDeque<(AbstractAudioPlayer) -> Unit>()
    private var target: AbstractAudioPlayer? = null

    val size get() = synchronized(actions) { actions.size }

    private fun queue(action: (AbstractAudioPlayer) -> Unit) {
        synchronized(actions) {
            if (target == null) {
                if (actions.size >= limit) actions.removeFirst()
                actions.addLast(action)
                return
            }
        }
        action(target!!)
    }

    override fun play(sound: ResourceLocation, position: Vec3d?, volume: Float, pitch: Float, category: SoundCategories, seed: Long?) = queue { it.play(sound, position, volume, pitch, category, seed) }

    override fun playLevel(sound: ResourceLocation, position: Vec3d?, category: SoundCategories, volume: Float, pitch: Float, attenuation: SoundAttenuation, delay: Int, seed: Long?) = queue { it.playLevel(sound, position, category, volume, pitch, attenuation, delay, seed) }

    override fun play(sound: SoundInstance) = queue { it.play(sound) }

    override fun playDelayed(sound: SoundInstance, delay: Int) = queue { it.playDelayed(sound, delay) }

    override fun queueTicking(sound: TickableSoundInstance) = queue { it.queueTicking(sound) }

    override fun stop(sound: SoundInstance) = queue { it.stop(sound) }

    override fun stop(sound: ResourceLocation) = queue { it.stop(sound) }

    override fun stop(sound: ResourceLocation?, category: SoundCategories?) = if (sound == null && category == null) stopAll() else queue { it.stop(sound, category) }

    override fun stopAll() {
        synchronized(actions) {
            if (target == null) return actions.clear()
        }
        target!!.stopAll()
    }

    fun attach(player: AbstractAudioPlayer) {
        val held = synchronized(actions) {
            target = player
            actions.toList().also { actions.clear() }
        }
        for (action in held) action(player)
    }

    companion object {
        const val LIMIT = 256
    }
}
