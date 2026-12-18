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

package org.libreblock.data.world.ambient

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.SoundCategories
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.misc.event.world.LevelEventTestUtil
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.audio.AbstractAudioPlayer
import org.libreblock.data.world.audio.BiomeLoopSound
import org.libreblock.data.world.audio.PlayerSounds
import org.libreblock.data.world.audio.SoundAttenuation
import org.libreblock.data.world.audio.SoundInstance
import org.libreblock.data.world.audio.UnderwaterAdditionSound
import org.libreblock.data.world.audio.UnderwaterLoopSound
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.physics.entities.living.player.local.LocalPlayerPhysics
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.test.testEntryGamemode
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.*

@Test(groups = ["ambient"])
class AmbientSoundHandlersTest {
    private val util = LevelEventTestUtil

    data class Played(val sound: ResourceLocation, val position: Vec3d?, val category: SoundCategories)

    class Audio : AbstractAudioPlayer {
        val played = mutableListOf<Played>()
        val instances = mutableListOf<SoundInstance>()
        override fun play(sound: ResourceLocation, position: Vec3d?, volume: Float, pitch: Float, category: SoundCategories, seed: Long?) {
            played += Played(sound, position, category)
        }

        override fun playLevel(sound: ResourceLocation, position: Vec3d?, category: SoundCategories, volume: Float, pitch: Float, attenuation: SoundAttenuation, delay: Int, seed: Long?) {
            played += Played(sound, position, category)
        }

        override fun play(sound: SoundInstance) {
            instances += sound
        }

        override fun stopAll() = Unit
        override fun stop(sound: ResourceLocation) = Unit
    }

    private class Floats(vararg values: Float) : Random() {
        private val values = ArrayDeque(values.toList())
        override fun nextFloat() = values.removeFirst()
        override fun nextLong() = 0L
    }

    private fun session(gamemode: Gamemodes = Gamemodes.SURVIVAL): Pair<PlaySession, Audio> {
        val session = util.session()
        val audio = Audio()
        session.world.audio = audio
        session.player.testEntryGamemode(gamemode)
        session.player.forceTeleport(Vec3d(0.0, 64.0, 0.0))
        return session to audio
    }

    private fun setUnderwater(session: PlaySession, underwater: Boolean) {
        LocalPlayerPhysics::class.java.getDeclaredField("wasEyeInWater").apply { isAccessible = true }.setBoolean(session.player.physics(), underwater)
    }

    fun `underwater enter and exit`() {
        val (session, audio) = session()
        val handlers = session.player.sounds
        handlers.underwater(true)
        assertEquals(audio.played.single(), Played(PlayerSounds.ENTER, Vec3d(0.0, 64.0, 0.0), SoundCategories.AMBIENT))
        val loop = audio.instances.single() as UnderwaterLoopSound
        assertEquals(loop.sound, UnderwaterLoopSound.LOOP)
        assertEquals(loop.volume, 1.0f)
        assertEquals(loop.fade, 0)
        assertTrue(loop.looping)
        assertTrue(loop.relative)
        assertEquals(loop.position, Vec3d.EMPTY)

        handlers.underwater(false)
        assertEquals(audio.played.last(), Played(PlayerSounds.EXIT, Vec3d(0.0, 64.0, 0.0), SoundCategories.AMBIENT))
    }

    fun `spectators get no underwater sounds`() {
        val (session, audio) = session(Gamemodes.SPECTATOR)
        val handlers = session.player.sounds
        handlers.underwater(true)
        handlers.underwater(false)
        assertTrue(audio.played.isEmpty())
        assertTrue(audio.instances.isEmpty())
    }

    fun `underwater loop fade`() {
        val (session, _) = session()
        setUnderwater(session, true)
        val loop = UnderwaterLoopSound(session.player, session.player.sounds)
        repeat(40) { loop.tick() }
        assertEquals(loop.fade, 40)
        assertEquals(loop.volume, 1.0f)
        loop.tick()
        assertEquals(loop.fade, 40)
        setUnderwater(session, false)
        loop.tick()
        assertEquals(loop.fade, 38)
        assertEquals(loop.volume, 0.95f)
        repeat(19) { loop.tick() }
        assertEquals(loop.fade, 0)
        assertEquals(loop.volume, 0.0f)
        loop.tick()
        assertEquals(loop.fade, -2)
        assertEquals(loop.volume, 0.0f)
        assertFalse(loop.stopped)
        loop.tick()
        assertTrue(loop.stopped)
        assertEquals(loop.fade, -2)
    }

    fun `underwater additions`() {
        val (session, audio) = session()
        setUnderwater(session, true)
        util.setRandom(session, Floats(0.00005f, 0.0005f, 0.005f, 0.01f))
        repeat(4) { session.player.sounds.tick() }
        assertEquals(
            audio.instances.map { it.sound },
            listOf(
                minecraft("ambient.underwater.loop.additions.ultra_rare"),
                minecraft("ambient.underwater.loop.additions.rare"),
                minecraft("ambient.underwater.loop.additions"),
            ),
        )
        val addition = audio.instances.first() as UnderwaterAdditionSound
        assertFalse(addition.looping)
        setUnderwater(session, false)
        addition.tick()
        assertTrue(addition.stopped)
    }

    private fun column(session: PlaySession, drag: Boolean) {
        session.world[BlockPosition(0, 64, 0)] = util.state(session, "bubble_column", BlockProperties.BUBBLE_COLUMN_DRAG to drag)
    }

    private val standing = AABB(0.2, 64.0, 0.2, 0.8, 65.8, 0.8)
    private val swimming = AABB(0.2, 64.0, 0.2, 0.8, 64.6, 0.8)
    private val outside = AABB(5.2, 64.0, 0.2, 5.8, 65.8, 0.8)

    fun `bubble column first tick suppression`() {
        val (session, audio) = session()
        column(session, false)
        val handlers = session.player.sounds
        handlers.tickBubbleColumn(standing)
        handlers.tickBubbleColumn(standing)
        assertTrue(audio.played.isEmpty())
    }

    fun `swimming player enters a bubble column`() {
        for ((drag, sound) in listOf(true to PlayerSounds.WHIRLPOOL, false to PlayerSounds.UPWARDS)) {
            val (session, audio) = session()
            column(session, drag)
            val handlers = session.player.sounds
            handlers.tickBubbleColumn(outside)
            handlers.tickBubbleColumn(swimming)
            assertEquals(audio.played.single(), Played(sound, Vec3d(0.0, 64.0, 0.0), SoundCategories.PLAYER))
        }
    }

    fun `spectator entering a bubble column`() {
        val (session, audio) = session(Gamemodes.SPECTATOR)
        column(session, true)
        val handlers = session.player.sounds
        handlers.tickBubbleColumn(outside)
        handlers.tickBubbleColumn(standing)
        assertTrue(audio.played.isEmpty())
        session.player.testEntryGamemode(Gamemodes.SURVIVAL)
        handlers.tickBubbleColumn(outside)
        handlers.tickBubbleColumn(standing)
        assertEquals(audio.played.single().sound, PlayerSounds.WHIRLPOOL)
    }

    fun `bubble column build height guard`() {
        val (session, audio) = session()
        val top = session.world.dimension.maxY
        session.world[BlockPosition(0, top, 0)] = util.state(session, "bubble_column", BlockProperties.BUBBLE_COLUMN_DRAG to true)
        val handlers = session.player.sounds
        handlers.tickBubbleColumn(outside)
        handlers.tickBubbleColumn(AABB(0.2, top + 1.0, 0.2, 0.8, top + 2.8, 0.8))
        assertTrue(audio.played.isEmpty())
    }

    fun `biome loop fades out and is reused`() {
        val loop = BiomeLoopSound(UnderwaterLoopSound.LOOP)
        loop.fadeIn()
        repeat(100) { loop.tick() }
        assertEquals(loop.fade, 100)
        assertEquals(loop.volume, 1.0f)
        loop.fadeOut()
        assertEquals(loop.fade, 40)
        loop.tick()
        assertEquals(loop.fade, 39)
        assertEquals(loop.volume, 0.975f)
        repeat(40) { loop.tick() }
        assertEquals(loop.fade, -1)
        assertEquals(loop.volume, 0.0f)
        assertFalse(loop.stopped)

        val reused = BiomeLoopSound(UnderwaterLoopSound.LOOP)
        reused.fade = -1
        reused.fadeIn()
        assertEquals(reused.fade, 0)
        reused.tick()
        assertEquals(reused.fade, 1)
        assertEquals(reused.volume, 0.025f)

        loop.tick()
        assertTrue(loop.stopped)
    }
}
