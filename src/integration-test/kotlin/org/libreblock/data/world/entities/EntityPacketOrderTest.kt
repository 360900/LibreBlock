/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.world.entities

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.SoundCategories
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.EntityTestUtil
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.animal.Bee
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.projectile.FireworkRocketEntity
import org.libreblock.data.entities.entities.projectile.FishingBobber
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.misc.event.world.LevelEventTestUtil
import org.libreblock.data.registries.particle.data.VibrationParticleData
import org.libreblock.data.registries.particle.data.vibration.EntitySource
import org.libreblock.data.world.audio.AbstractAudioPlayer
import org.libreblock.data.world.audio.BeeSound
import org.libreblock.data.world.audio.EntityFollowingSound
import org.libreblock.data.world.audio.MinecartRollingSound
import org.libreblock.data.world.audio.SoundInstance
import org.libreblock.data.world.audio.TickableSoundInstance
import org.libreblock.gui.rendering.particle.ParticleTestUtil
import org.libreblock.gui.rendering.particle.types.VibrationParticle
import org.libreblock.gui.rendering.sound.SoundBackend
import org.libreblock.gui.rendering.sound.SoundEngine
import org.libreblock.gui.rendering.sound.SoundManager
import org.libreblock.gui.rendering.sound.SoundVoice
import org.libreblock.gui.rendering.sound.sounds.ResolvedSound
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.s2c.play.sound.EntitySoundS2CP
import org.libreblock.protocol.packets.s2c.play.entity.SwingAnimationS2CP
import org.libreblock.protocol.packets.s2c.play.entity.passenger.EntityPassengerS2CP
import org.libreblock.protocol.packets.s2c.play.entity.player.CameraS2CP
import org.libreblock.protocol.packets.s2c.play.entity.spawn.EntityObjectSpawnS2CP
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.test.IT
import org.libreblock.test.LogCapture
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.*

/** Packets around the spawn of entity 7, which is unknown at the start. */
@Test(groups = ["entities"])
class EntityPacketOrderTest {
    private val position = Vec3d(3.0, 64.0, 4.0)

    private fun PlaySession.packet(write: PlayOutByteBuffer.() -> Unit) = PlayInByteBuffer(PlayOutByteBuffer(this).apply(write).toArray(), this)

    private fun PlaySession.spawn(name: String, id: Int = 7, position: Vec3d = this@EntityPacketOrderTest.position, uuid: UUID = UUID.randomUUID()): Entity? {
        EntityObjectSpawnS2CP(packet {
            writeVarInt(id)
            writeUUID(uuid)
            writeVarInt(registries.entityType.getId(registries.entityType[minecraft(name)]!!))
            writeVec3d(position)
            writeLpVec3(Vec3d.EMPTY)
            writeByte(0); writeByte(0); writeByte(0)
            writeVarInt(0)
        }).handle(this)
        return world.entities[id]
    }

    private fun PlaySession.sound(id: Int = 7) = EntitySoundS2CP(packet {
        writeVarInt(0)
        writeResourceLocation(minecraft("test"))
        writeBoolean(false)
        writeVarInt(SoundCategories.NEUTRAL.ordinal)
        writeVarInt(id)
        writeFloat(1.0f)
        writeFloat(1.0f)
        writeLong(1L)
    }).handle(this)

    private fun PlaySession.swing(id: Int = 7) = SwingAnimationS2CP(packet { repeat(3) { writeVarInt(if (it == 0) id else 0) }; writeVarInt(6) }).handle(this)

    private fun PlaySession.passengers(vehicle: Int, vararg passengers: Int) = EntityPassengerS2CP(packet {
        writeVarInt(vehicle)
        writeVarInt(passengers.size)
        passengers.forEach { writeVarInt(it) }
    }).handle(this)

    private fun PlaySession.audio() = LevelEventTestUtil.setup(this).second

    fun `a sound before the spawn is lost, one after it starts at the entity`() {
        val session = LevelEventTestUtil.session()
        val audio = session.audio()
        session.sound()
        val entity = session.spawn("pig")
        assertNotNull(entity)
        assertTrue(audio.started.isEmpty())

        session.sound()
        val sound = audio.started.single() as EntityFollowingSound
        assertSame(sound.entity, entity)
        assertEquals(sound.position, position)
    }

    fun `a swing before the spawn is lost`() {
        val session = LevelEventTestUtil.session()
        session.swing()
        val entity = session.spawn("zombie") as LivingEntity
        assertNull(entity.swing.active)
        session.swing()
        assertNotNull(entity.swing.active)
    }

    fun `a silent flag after the sound stops it in the next engine tick`() {
        val session = LevelEventTestUtil.session()
        val audio = EngineAudio().also { session.world.audio = it }
        val entity = session.spawn("pig")!!
        session.sound()
        entity.data[Entity.SILENT_DATA] = true
        val voice = audio.voices.single()
        assertFalse(voice.released)
        audio.engine.tick(true)
        assertFalse(voice.released)
        audio.engine.tick(false)
        assertTrue(voice.released)

        session.sound()
        assertEquals(audio.voices.size, 1)
    }

    fun `an entity removed after its sound stops it in the next engine tick`() {
        val session = LevelEventTestUtil.session()
        val audio = EngineAudio().also { session.world.audio = it }
        session.spawn("pig")
        session.sound()
        session.world.entities.remove(7)
        assertFalse(audio.voices.single().released)
        audio.engine.tick(false)
        assertTrue(audio.voices.single().released)
    }

    fun `a minecart starts its sound before its metadata, a bee queues the flying loop`() {
        val session = LevelEventTestUtil.session()
        val audio = EngineAudio().also { session.world.audio = it }
        val minecart = session.spawn("minecart")!!
        minecart.data[Entity.SILENT_DATA] = true
        assertTrue(audio.played.single() is MinecartRollingSound)
        assertEquals(audio.voices.size, 1)

        val bee = session.spawn("bee", 8) as Bee
        val loop = audio.queued.single() as BeeSound
        assertSame(loop.bee, bee)
        assertFalse(loop.aggressive)
        bee.data[Entity.SILENT_DATA] = true
        audio.engine.tick(false)
        assertEquals(audio.voices.size, 1)
        assertTrue(audio.voices.single().released)
    }

    fun `passengers of an unknown vehicle are dropped with one warning`() {
        val session = LevelEventTestUtil.session()
        val riders = listOf(session.spawn("zombie", 4)!!, session.spawn("pig", 5)!!)
        assertEquals(LogCapture.warnings { session.passengers(77, 4, 5, 6) }, listOf("Received passengers for unknown entity"))
        val vehicle = session.spawn("pig", 77)!!
        for (rider in riders) assertNull(rider.attachment.vehicle)
        assertTrue(vehicle.attachment.passengers.isEmpty())
        session.passengers(77, 5, 4)
        assertEquals(vehicle.attachment.passengers.toList(), listOf(riders[1], riders[0]))
    }

    fun `an unknown passenger empties the vehicle for good`() {
        val session = LevelEventTestUtil.session()
        val vehicle = session.spawn("pig", 3)!!
        val rider = session.spawn("zombie", 4)!!
        session.passengers(3, 4)
        assertSame(rider.attachment.vehicle, vehicle)
        session.passengers(3, 7)
        assertNull(rider.attachment.vehicle)
        assertTrue(vehicle.attachment.passengers.isEmpty())
        assertNull(session.spawn("zombie")!!.attachment.vehicle)
        assertTrue(vehicle.attachment.passengers.isEmpty())
    }

    fun `a bobber hooked to an unknown entity stays unhooked`() {
        val session = LevelEventTestUtil.session()
        val bobber = FishingBobber(session, session.registries.entityType[FishingBobber]!!, EntityData(session), position, EntityRotation.EMPTY)
        bobber.init()
        bobber.data[FishingBobber.HOOKED_ENTITY_DATA] = 8
        session.spawn("pig")
        assertNull(bobber.hooked)
        bobber.data[FishingBobber.HOOKED_ENTITY_DATA] = 0
        bobber.data[FishingBobber.HOOKED_ENTITY_DATA] = 8
        assertSame(bobber.hooked, session.world.entities[7])
    }

    fun `a camera on an unknown entity changes nothing`() {
        val session = LevelEventTestUtil.session()
        session.world.entities.add(1, null, session.player)
        session.tabList.uuid[session.player.uuid] = PlayerAdditional("me", gamemode = Gamemodes.SPECTATOR)
        val camera = { id: Int -> CameraS2CP(session.packet { writeVarInt(id) }).handle(session) }
        val pig = session.spawn("pig")!!
        camera(7)
        assertSame(session.camera.entity, pig)
        camera(9)
        assertSame(session.camera.entity, pig)
        camera(1)
        assertSame(session.camera.entity, session.player as Entity)
    }

    fun `a player missing in the player list keeps the older entity`() {
        val session = LevelEventTestUtil.session()
        val uuid = UUID.randomUUID()
        val pig = session.spawn("pig")!!
        assertSame(session.spawn("player", uuid = uuid), pig)
        assertFalse(pig.removed)
        session.tabList.uuid[uuid] = PlayerAdditional("Late")
        assertSame(session.world.entities[7], pig)
        assertTrue(session.spawn("player", uuid = uuid) is RemotePlayerEntity)
    }

    fun `a rocket finds the entity it is attached to once that spawns`() {
        val session = LevelEventTestUtil.session()
        val rocket = FireworkRocketEntity(session, session.registries.entityType[FireworkRocketEntity]!!, EntityData(session), Vec3d(0.5, 100.0, 0.5), EntityRotation.EMPTY)
        rocket.init()
        rocket.data[FireworkRocketEntity.ATTACHED_ENTITY_DATA] = 7
        rocket.tick()
        assertEquals(rocket.physics.position.x, 0.5)
        val zombie = session.spawn("zombie")!!
        rocket.tick()
        assertEquals(rocket.physics.position.x, zombie.physics.position.x, 1.0)
        assertEquals(rocket.physics.position.z, zombie.physics.position.z, 1.0)
    }

    fun `only players tick in a chunk that never arrived`() {
        val session = LevelEventTestUtil.session()
        val far = Vec3d(1000.0, 64.0, 0.0)
        val player = RemotePlayerEntity(session, IT.REGISTRIES.entityType[PlayerEntity]!!, EntityData(session), far, EntityRotation.EMPTY, PlayerAdditional("Dummy"))
        player.init()
        session.world.entities.add(7, UUID.randomUUID(), player)
        val pig = session.spawn("pig", 8, far)!!
        val above = session.spawn("pig", 9, Vec3d(1000.0, 5000.0, 0.0))!!
        session.world.entities.tick()
        assertEquals(listOf(player, pig, above).map { it.age }, listOf(1, 0, 0))

        assertTrue(player.attachment.mount(pig))
        session.world.entities.tick()
        assertEquals(listOf(player, pig).map { it.age }, listOf(1, 0))
    }

    private fun vibration(session: PlaySession): Pair<ParticleTestUtil.Recorder, VibrationParticle> {
        val particles = ParticleTestUtil.recorder(session)
        val type = ParticleTestUtil.type(session, "vibration")
        val particle = ParticleTestUtil.create(session, "vibration", 0.0, 64.0, 0.0, data = VibrationParticleData(EntitySource(7), 20, type)) as VibrationParticle
        particles.add(particle)
        return particles to particle
    }

    fun `a vibration without its target is drawn for one tick`() {
        val (particles, particle) = vibration(ParticleTestUtil.session())
        particles.engine.tick()
        assertFalse(particle.removed)
        assertEquals(listOf(particle.yaw, particle.pitch, particle.previousYaw, particle.previousPitch), List(4) { 0.0f })
        particles.engine.tick()
        assertTrue(particle.removed)
    }

    fun `a vibration flies to a target spawned in the same batch`() {
        val session = ParticleTestUtil.session()
        val (particles, particle) = vibration(session)
        val pig = EntityTestUtil.createEntity(session, Pig)!!
        pig.init()
        pig.forceTeleport(Vec3d(20.0, 64.0, 0.0))
        session.world.entities.add(7, UUID.randomUUID(), pig)
        repeat(2) { particles.engine.tick() }
        assertFalse(particle.removed)
        assertTrue(particle.x > 0.0)
        assertEquals(particle.previousYaw, 0.0f)
        assertTrue(particle.yaw != 0.0f)
    }

    fun `entities of a running bundle are unfinished until it ends`() {
        val session = LevelEventTestUtil.session()
        val entities = session.world.entities
        val before = session.spawn("pig", 3)!!
        entities.bundle {
            val pig = session.spawn("pig")!!
            assertTrue(entities.isUnfinished(pig))
            assertFalse(entities.isUnfinished(before))
        }
        assertFalse(entities.isUnfinished(entities[7]!!))
    }

    /** A sound engine without a device. */
    private class EngineAudio : AbstractAudioPlayer {
        val voices = mutableListOf<Voice>()
        val played = mutableListOf<SoundInstance>()
        val queued = mutableListOf<TickableSoundInstance>()
        val engine = SoundEngine(SoundManager().apply {
            add("minecraft", listOf("test", "entity.minecart.riding", "entity.bee.loop").associateWith { mapOf("sounds" to listOf("a")) }) { true }
        }, object : SoundBackend {
            override val running get() = true
            override fun acquire(stream: Boolean) = Voice().also { voices += it }
            override fun service() = Unit
            override fun releaseAll() = Unit
            override fun listener(position: Vec3d, forward: Vec3f, up: Vec3f) = Unit
            override fun restart(reopened: () -> Unit) = reopened()
        }, { 1.0f })

        override fun play(sound: SoundInstance) {
            played += sound
            engine.play(sound)
        }

        override fun queueTicking(sound: TickableSoundInstance) {
            queued += sound
            engine.queueTicking(sound)
        }

        override fun play(sound: ResourceLocation, position: Vec3d?, volume: Float, pitch: Float, category: SoundCategories, seed: Long?) = Unit
        override fun stopAll() = Unit
        override fun stop(sound: ResourceLocation) = Unit
    }

    private class Voice : SoundVoice {
        override var released = false
        override var playing = false
        override fun pitch(pitch: Float) = Unit
        override fun gain(gain: Float) = Unit
        override fun attenuation(linear: Boolean, distance: Float) = Unit
        override fun looping(looping: Boolean) = Unit
        override fun position(position: Vec3d) = Unit
        override fun relative(relative: Boolean) = Unit
        override fun pause() = Unit
        override fun resume() = Unit
        override fun play(sound: ResolvedSound, looping: Boolean) {
            playing = true
        }

        override fun stop() {
            released = true
            playing = false
        }
    }
}
