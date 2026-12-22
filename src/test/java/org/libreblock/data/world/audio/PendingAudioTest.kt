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
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.libreblock.data.SoundCategories
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation

class PendingAudioTest {

    private class Recorder : AbstractAudioPlayer {
        val played = mutableListOf<String>()
        override fun play(sound: ResourceLocation, position: Vec3d?, volume: Float, pitch: Float, category: SoundCategories, seed: Long?) {
            played += sound.path
        }
        override fun playLevel(sound: ResourceLocation, position: Vec3d?, category: SoundCategories, volume: Float, pitch: Float, attenuation: SoundAttenuation, delay: Int, seed: Long?) {
            played += "level ${sound.path} $delay"
        }
        override fun stopAll() {
            played += "stop all"
        }
        override fun stop(sound: ResourceLocation) {
            played += "stop ${sound.path}"
        }
        override fun stop(sound: ResourceLocation?, category: SoundCategories?) {
            played += "stop ${sound?.path} $category"
        }
    }

    @Test
    fun `sounds before attaching play on attaching, in order`() {
        val pending = PendingAudio()
        pending.play(minecraft("a"), null as Vec3d?)
        pending.playLevel(minecraft("b"), Vec3d(1.0, 2.0, 3.0), SoundCategories.NEUTRAL, 1.0f, 1.0f, delay = 4)
        pending.stop(minecraft("a"))
        assertEquals(3, pending.size)
        val player = Recorder()
        pending.attach(player)
        assertEquals(listOf("a", "level b 4", "stop a"), player.played)
        assertEquals(0, pending.size)
    }

    @Test
    fun `stops by category before attaching reach the player`() {
        val pending = PendingAudio()
        pending.play(minecraft("a"), null as Vec3d?)
        pending.stop(minecraft("a"), SoundCategories.HOSTILE)
        pending.stop(null, SoundCategories.MASTER)
        val player = Recorder()
        pending.attach(player)
        assertEquals(listOf("a", "stop a HOSTILE", "stop null MASTER"), player.played)

        val stopped = PendingAudio()
        stopped.play(minecraft("a"), null as Vec3d?)
        stopped.stop(null, null)
        assertEquals(0, stopped.size)
    }

    @Test
    fun `after attaching every call goes to the player`() {
        val pending = PendingAudio()
        val player = Recorder()
        pending.attach(player)
        pending.play(minecraft("c"), null as Vec3d?)
        pending.stopAll()
        assertEquals(listOf("c", "stop all"), player.played)
        assertEquals(0, pending.size)
    }

    @Test
    fun `stopping everything before attaching drops what was held`() {
        val pending = PendingAudio()
        pending.play(minecraft("a"), null as Vec3d?)
        pending.stopAll()
        val player = Recorder()
        pending.attach(player)
        assertEquals(emptyList<String>(), player.played)
    }

    @Test
    fun `the oldest sound goes once the limit is reached`() {
        val pending = PendingAudio(limit = 2)
        for (name in listOf("a", "b", "c")) pending.play(minecraft(name), null as Vec3d?)
        val player = Recorder()
        pending.attach(player)
        assertEquals(listOf("b", "c"), player.played)
    }

    @Test
    fun `interface sounds without a volume are quiet`() {
        var played: Float? = null
        val player = object : AbstractAudioPlayer {
            override fun play(sound: ResourceLocation, position: Vec3d?, volume: Float, pitch: Float, category: SoundCategories, seed: Long?) {
                played = volume
            }

            override fun stopAll() = Unit
            override fun stop(sound: ResourceLocation) = Unit
        }
        player.play2D(minecraft("ui.button.click"))
        assertEquals(0.25f, played)
        player.play2D(minecraft("ui.toast.in"), 1.0f)
        assertEquals(1.0f, played)
    }
}
