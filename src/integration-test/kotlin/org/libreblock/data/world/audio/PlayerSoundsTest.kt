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
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.EntityEffects.followingSound
import org.libreblock.data.entities.EntityEffects.localSound
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.misc.event.world.LevelEventTestUtil
import org.libreblock.data.world.World
import org.libreblock.data.world.environment.AmbientSounds
import org.libreblock.data.world.environment.AttributeModifier
import org.libreblock.data.world.environment.DimensionEnvironment
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.physics.entities.living.player.local.LocalPlayerPhysics
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.test.testEntryGamemode
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.*

/** sound/engine section 8 and 6.10 on a test session. */
@Test(groups = ["sound"])
class PlayerSoundsTest {

    private class Recording : Random() {
        val draws = mutableListOf<String>()
        override fun nextFloat() = 0.5f.also { draws += "float" }
        override fun nextLong() = 0L.also { draws += "long" }
        override fun nextDouble() = 0.5.also { draws += "double" }
        override fun nextInt(bound: Int) = 0.also { draws += "int" }
    }

    private class Audio : AbstractAudioPlayer {
        val played = mutableListOf<ResourceLocation>()
        override fun play(sound: ResourceLocation, position: Vec3d?, volume: Float, pitch: Float, category: SoundCategories, seed: Long?) = Unit
        override fun playLevel(sound: ResourceLocation, position: Vec3d?, category: SoundCategories, volume: Float, pitch: Float, attenuation: SoundAttenuation, delay: Int, seed: Long?) {
            played += sound
        }

        override fun play(sound: SoundInstance) {
            played += sound.sound
        }

        override fun stopAll() = Unit
        override fun stop(sound: ResourceLocation) = Unit
    }

    private fun session(light: Boolean = false): Triple<PlaySession, Recording, Audio> {
        val ambient = AmbientSounds(mood = AmbientSounds.Mood(minecraft("ambient.cave")), additions = listOf(AmbientSounds.Addition(minecraft("ambient.test.additions"), 0.1)))
        val dimension = DimensionProperties(environment = DimensionEnvironment(attributes = mapOf(EnvironmentAttributes.AMBIENT_SOUNDS to AttributeModifier.Override(ambient))))
        val session = SessionTestUtil.createSession(1, light = light, dimension = dimension)
        val random = Recording()
        World::class.java.getDeclaredField("random").apply { isAccessible = true }.set(session.world, random)
        val audio = Audio()
        session.world.audio = audio
        session.player.forceTeleport(Vec3d(0.5, 64.0, 0.5))
        return Triple(session, random, audio)
    }

    private fun column(session: PlaySession, position: BlockPosition, drag: Boolean) {
        session.world[position] = LevelEventTestUtil.state(session, "bubble_column", BlockProperties.BUBBLE_COLUMN_DRAG to drag)
    }

    fun `draw order of the ambient handlers`() {
        val (session, random, audio) = session()
        val player = session.player
        LocalPlayerPhysics::class.java.getDeclaredField("wasEyeInWater").apply { isAccessible = true }.setBoolean(player.physics(), true)
        player.sounds.tick()
        column(session, BlockPosition(0, 64, 0), false)
        random.draws.clear()
        audio.played.clear()
        player.sounds.tick()
        assertEquals(random.draws, listOf("float", "long", "double", "int", "int", "int"))
        assertEquals(audio.played, listOf(PlayerSounds.UPWARDS))
    }

    fun `local sounds draw their seed without an audio player`() {
        val (session, random, _) = session()
        session.world.audio = null
        val player = session.player
        player.sounds.tick()
        column(session, BlockPosition(0, 64, 0), false)
        random.draws.clear()
        player.sounds.tick()
        assertEquals(random.draws, listOf("long", "double", "int", "int", "int"))
        for (sound in listOf<() -> Unit>(
            { player.sounds.underwater(true) },
            { player.localSound(PlayerSounds.ENTER, Vec3d.EMPTY, 1.0f, 1.0f) },
            { player.followingSound(PlayerSounds.ENTER, 1.0f, 1.0f) },
        )) {
            random.draws.clear()
            sound()
            assertEquals(random.draws, listOf("long"))
        }
    }

    fun `no bubble sound on the first handler tick`() {
        val (session, _, audio) = session()
        column(session, BlockPosition(0, 64, 0), true)
        session.player.sounds.tick()
        assertTrue(audio.played.isEmpty())
    }

    fun `whirlpool when the column drags down`() {
        val (session, _, audio) = session()
        session.player.sounds.tick()
        column(session, BlockPosition(0, 64, 0), true)
        session.player.sounds.tick()
        assertEquals(audio.played, listOf(PlayerSounds.WHIRLPOOL))
        session.player.sounds.tick()
        assertEquals(audio.played, listOf(PlayerSounds.WHIRLPOOL))
    }

    fun `moodiness that is not a number never plays the mood sound`() {
        val (session, _, audio) = session()
        session.player.sounds.moodiness = Float.NaN
        session.player.sounds.tick()
        assertTrue(audio.played.none { it == minecraft("ambient.cave") })
        assertTrue(session.player.sounds.moodiness.isNaN())
    }

    fun `mood sample in an unloaded column`() {
        for ((skyLight, expected) in listOf(true to 0.5f - 0.001f, false to 0.5f + 1 / 6000.0f)) {
            val (session, _, _) = session(skyLight)
            session.player.forceTeleport(Vec3d(1000.5, 64.0, 0.5))
            session.player.sounds.moodiness = 0.5f
            session.player.sounds.tick()
            assertEquals(session.player.sounds.moodiness, expected, 1.0E-6f)
        }
    }

    fun `entering and leaving water`() {
        val (session, _, audio) = session()
        session.player.sounds.underwater(true)
        assertEquals(audio.played, listOf(PlayerSounds.ENTER, UnderwaterLoopSound.LOOP))
        session.player.sounds.underwater(false)
        assertEquals(audio.played.last(), PlayerSounds.EXIT)
        audio.played.clear()
        session.player.testEntryGamemode(Gamemodes.SPECTATOR)
        session.player.sounds.underwater(true)
        assertTrue(audio.played.isEmpty())
    }

    fun `a removed player stops its own sounds`() {
        val (session, _, _) = session()
        val player = session.player
        LocalPlayerPhysics::class.java.getDeclaredField("wasEyeInWater").apply { isAccessible = true }.setBoolean(player.physics(), true)
        player.isFlyingWithElytra = true
        val sounds = listOf(UnderwaterLoopSound(player, player.sounds), UnderwaterAdditionSound(minecraft("ambient.underwater.loop.additions"), player, player.sounds), ElytraSound(player, player.sounds))
        for (sound in sounds) sound.tick()
        assertTrue(sounds.none { it.stopped })
        player.discard()
        for (sound in sounds) sound.tick()
        assertTrue(sounds.all { it.stopped })
    }

    fun `elytra starts again after gliding ended locally`() {
        val (session, _, audio) = session()
        val player = session.player
        player.isFlyingWithElytra = true
        player.sounds.flagsSet()
        player.isFlyingWithElytra = false
        player.isFlyingWithElytra = true
        player.sounds.flagsSet()
        assertEquals(audio.played, listOf(ElytraSound.FLYING, ElytraSound.FLYING))
        player.sounds.wasFallFlying = true
        player.sounds.flagsSet()
        assertEquals(audio.played.size, 2)
    }
}
