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

package org.libreblock.data.world.blockevents

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.SoundCategories
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BeaconBlockEntity
import org.libreblock.data.entities.block.BellBlockEntity
import org.libreblock.data.entities.block.ComparatorBlockEntity
import org.libreblock.data.entities.block.DecoratedPotBlockEntity
import org.libreblock.data.entities.block.EndGatewayBlockEntity
import org.libreblock.data.entities.block.MobSpawnerBlockEntity
import org.libreblock.data.entities.block.container.storage.ChestBlockEntity
import org.libreblock.data.entities.block.container.storage.ShulkerBoxBlockEntity
import org.libreblock.data.entities.block.container.storage.StorageBlockEntity
import org.libreblock.data.entities.block.redstone.piston.PistonBlockEntity
import org.libreblock.data.entities.block.skull.SkullBlockEntity
import org.libreblock.data.entities.block.sulfur.PotentSulfurBlockEntity
import org.libreblock.data.registries.blocks.TestBlocks
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.Instruments
import org.libreblock.data.registries.blocks.properties.MultipartDirections
import org.libreblock.data.registries.blocks.properties.PistonTypes
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.updates.ShapeUpdates
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.audio.AbstractAudioPlayer
import org.libreblock.data.world.particle.AbstractParticleRenderer
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.time.WorldTime
import org.libreblock.gui.rendering.particle.types.Particle
import org.libreblock.gui.rendering.particle.types.NoteParticle
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.Random

@Test(groups = ["block_events"])
class BlockEventSpecTest {

    private fun state(id: String): BlockState = IT.REGISTRIES.block["minecraft:$id"]?.states?.default
        ?: TestBlocks.TestBlock(minecraft(id)).states.default

    private fun session(worldSize: Int = 3): PlaySession = createSession(worldSize).also { it.world.neighborShapeUpdater = ShapeUpdates.UPDATER }

    private fun PlaySession.block(position: BlockPosition, state: BlockState?) {
        world[position] = state
        if (state?.block?.identifier?.path == "moving_piston") world.createMovingPiston(position)
    }

    private fun event(session: PlaySession, position: BlockPosition = BlockPosition(0, 64, 0), action: Int = 0, parameter: Int = 0) = BlockEvents.handle(session, position, action, parameter)

    private fun properties(state: BlockState, vararg values: Pair<String, Any>): BlockState {
        val map = state.properties.toMutableMap()
        for ((name, value) in values) {
            val property = state.properties.keys.firstOrNull { it.name == name } ?: error("No $name on $state")
            map[property] = value
        }
        return state.getStateWith(map)
    }

    private fun note(instrument: Instruments, note: Int = 0) = properties(state("note_block"), "instrument" to instrument, "note" to note)

    private fun piston(facing: Directions, sticky: Boolean = false, extended: Boolean = false) = properties(
        state(if (sticky) "sticky_piston" else "piston"),
        "facing" to facing,
        "extended" to extended,
    )

    private fun moving(facing: Directions, type: PistonTypes = PistonTypes.NORMAL) = properties(state("moving_piston"), "facing" to facing, "type" to type)

    private fun wire(north: MultipartDirections = MultipartDirections.NONE, east: MultipartDirections = MultipartDirections.NONE, south: MultipartDirections = MultipartDirections.NONE, west: MultipartDirections = MultipartDirections.NONE) = properties(
        state("redstone_wire"),
        "north" to north,
        "east" to east,
        "south" to south,
        "west" to west,
    )

    private fun property(state: BlockState, name: String) = state.properties.keys.first { it.name == name }

    private fun clearEntity(session: PlaySession, position: BlockPosition) {
        session.world.chunks[position.chunkPosition]?.get(position.sectionHeight)?.entities?.set(position.inSectionPosition, null)
    }

    private fun PistonBlockEntity.assertMovement(moved: String?, facing: Directions, extending: Boolean, source: Boolean) {
        assertEquals(movedState?.block?.identifier?.path, moved)
        assertEquals(this.facing, facing)
        assertEquals(this.extending, extending)
        assertEquals(this.source, source)
        assertEquals(progress, 0.0f)
        assertEquals(previousProgress, 0.0f)
    }

    private fun movingEntity(session: PlaySession, position: BlockPosition) = session.world.getBlockEntityOrNull(position) as? PistonBlockEntity

    private class TestParticles : AbstractParticleRenderer {
        override val random = Random()
        val particles = mutableListOf<Particle>()
        val spawns = mutableListOf<Pair<Vec3d, de.bixilon.kmath.vec.vec3.d.MVec3d>>()
        override fun spawn(session: PlaySession, type: org.libreblock.data.registries.particle.ParticleType, position: Vec3d, velocity: de.bixilon.kmath.vec.vec3.d.MVec3d, data: org.libreblock.data.registries.particle.data.ParticleData, configure: ((Particle) -> Unit)?): Particle? {
            spawns += position to velocity
            return super.spawn(session, type, position, velocity, data, configure)
        }

        override fun add(particle: Particle) {
            particles += particle
        }

        override fun removeAll() = particles.clear()
    }

    private class TestAudio : AbstractAudioPlayer {
        data class Call(val sound: ResourceLocation, val position: Vec3d?, val volume: Float, val pitch: Float, val category: SoundCategories, val seed: Long?)

        val calls = mutableListOf<Call>()

        override fun play(sound: ResourceLocation, position: Vec3d?, volume: Float, pitch: Float, category: SoundCategories, seed: Long?) {
            calls += Call(sound, position, volume, pitch, category, seed)
        }

        override fun stopAll() = Unit
        override fun stop(sound: ResourceLocation) = Unit
    }

    private class RandomCounter : Random() {
        var longs = 0
        var floats = 0
        var ints = 0
        var bound = 0
        val draws = mutableListOf<String>()

        override fun nextLong(): Long {
            longs++
            draws += "long"
            return 7L
        }

        override fun nextFloat(): Float {
            floats++
            draws += "float"
            return 0.5f
        }

        override fun nextInt(bound: Int): Int {
            ints++
            this.bound = bound
            draws += "int:$bound"
            return 0
        }
    }

    fun `1 note block plays from state`() {
        val session = session()
        val position = BlockPosition(2, 64, 3)
        session.player.physics.forceTeleport(Vec3d(2.0, 64.0, 3.0))
        session.block(position, note(Instruments.HARP, 12))
        val particles = TestParticles()
        val audio = TestAudio()
        val random = RandomCounter()
        session.world.particle = particles
        session.world.audio = audio
        session.world::random.forceSet(random)

        val request = event(session, position, 7, 99)!!

        assertEquals(particles.particles.size, 1)
        assertEquals(particles.spawns.size, 1)
        val particle = particles.particles[0] as NoteParticle
        assertEquals(particle.position, Vec3d(2.5, 65.2, 3.5))
        assertEquals(particles.spawns[0].first, Vec3d(2.5, 65.2, 3.5))
        assertEquals(particles.spawns[0].second, de.bixilon.kmath.vec.vec3.d.MVec3d(0.5, 0.0, 0.0))
        assertTrue(audio.calls.isEmpty())
        assertEquals(request, BlockEvents.SoundRequest(minecraft("block.note_block.harp"), Vec3d(2.5, 64.5, 3.5), SoundCategories.RECORD, 3.0f, 1.0f))
        assertEquals(random.longs, 1)
        assertEquals(session.world[position], note(Instruments.HARP, 12))
    }

    fun `2 note block note zero`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.player.physics.forceTeleport(Vec3d(0.0, 64.0, 0.0))
        session.block(position, note(Instruments.HARP, 0))
        val particles = TestParticles()
        val audio = TestAudio()
        session.world.particle = particles
        session.world.audio = audio

        val request = event(session, position, 0, 0)

        val particle = particles.particles[0] as NoteParticle
        assertEquals(particle.position, Vec3d(0.5, 65.2, 0.5))
        assertEquals(particles.spawns[0].second, de.bixilon.kmath.vec.vec3.d.MVec3d(0.0, 0.0, 0.0))
        assertEquals(request, BlockEvents.SoundRequest(minecraft("block.note_block.harp"), Vec3d(0.5, 64.5, 0.5), SoundCategories.RECORD, 3.0f, 0.5f))
        assertTrue(audio.calls.isEmpty())
    }

    fun `3 note block imitation`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, note(Instruments.ZOMBIE))
        val particles = TestParticles()
        val audio = TestAudio()
        session.world.particle = particles
        session.world.audio = audio

        val request = event(session, position, 0, 0)

        assertTrue(particles.particles.isEmpty())
        assertEquals(request, BlockEvents.SoundRequest(minecraft("block.note_block.imitate.zombie"), Vec3d(0.5, 64.5, 0.5), SoundCategories.RECORD, 3.0f, 1.0f))
        assertTrue(audio.calls.isEmpty())
    }

    fun `4 custom head without sound`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, note(Instruments.CUSTOM_HEAD))
        session.block(position + Directions.UP, state("skeleton_skull"))
        val skull = session.world.getBlockEntity(position + Directions.UP)
        val particles = TestParticles()
        val audio = TestAudio()
        session.world.particle = particles
        session.world.audio = audio

        val state = session.world[position]
        assertNull(event(session, position, 0, 0))

        assertTrue(particles.particles.isEmpty())
        assertTrue(audio.calls.isEmpty())
        assertSame(session.world[position], state)
        assertSame(session.world.getBlockEntityOrNull(position + Directions.UP), skull)
    }

    fun `5 custom head with sound`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        val above = position + Directions.UP
        session.block(position, note(Instruments.CUSTOM_HEAD))
        session.block(above, state("skeleton_skull"))
        (session.world.getBlockEntity(above) as SkullBlockEntity).noteBlockSound = "minecraft:custom.note"
        val audio = TestAudio()
        session.world.audio = audio

        val particles = TestParticles()
        session.world.particle = particles

        val request = event(session, position, 0, 0)

        assertEquals(request, BlockEvents.SoundRequest(minecraft("custom.note"), Vec3d(0.5, 64.5, 0.5), SoundCategories.RECORD, 3.0f, 1.0f))
        assertTrue(particles.particles.isEmpty())
        assertTrue(audio.calls.isEmpty())
    }

    fun `6 chest opens`() {
        val session = session()
        val position = BlockPosition(10, 64, 10)
        session.block(position, state("copper_chest"))
        val entity = session.world.getBlockEntity(position) as ChestBlockEntity
        val audio = TestAudio()
        session.world.audio = audio

        event(session, position, 1, 200)

        assertEquals(entity.target, 1)
        assertEquals(entity.openness, 0.0f)
        assertTrue(audio.calls.isEmpty())
    }

    fun `7 ender chest closes`() {
        val session = session()
        val position = BlockPosition(10, 64, 10)
        session.block(position, state("ender_chest"))
        val entity = session.world.getBlockEntity(position) as StorageBlockEntity
        entity.setBlockActionData(1, 1)
        repeat(10) { entity.tick() }
        assertEquals(entity.openness, 1.0f)

        event(session, position, 1, 0)

        assertEquals(entity.target, 0)
        assertEquals(entity.openness, 1.0f)
    }

    fun `8 chest ignores other action`() {
        val session = session()
        val position = BlockPosition(4, 64, 4)
        session.block(position, state("chest"))
        val entity = session.world.getBlockEntity(position) as ChestBlockEntity
        entity.setBlockActionData(1, 1)

        event(session, position, 2, 5)

        assertEquals(entity.target, 1)
    }

    fun `9 shulker count and status`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, state("shulker_box"))
        val entity = session.world.getBlockEntity(position) as ShulkerBoxBlockEntity
        entity.setBlockActionData(1, 1)
        repeat(10) { entity.tick() }

        event(session, position, 1, 5)
        assertEquals(entity.openerCount, 5)
        assertEquals(entity.status, ShulkerBoxBlockEntity.Status.OPENED)

        event(session, position, 1, 0)
        assertEquals(entity.openerCount, 0)
        assertEquals(entity.status, ShulkerBoxBlockEntity.Status.CLOSING)
    }

    fun `10 shulker opens and ignores other action`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, state("shulker_box"))
        val entity = session.world.getBlockEntity(position) as ShulkerBoxBlockEntity

        event(session, position, 1, 1)
        assertEquals(entity.openerCount, 1)
        assertEquals(entity.status, ShulkerBoxBlockEntity.Status.OPENING)

        event(session, position, 1, 3)
        assertEquals(entity.openerCount, 3)
        assertEquals(entity.status, ShulkerBoxBlockEntity.Status.OPENING)

        event(session, position, 2, 5)
        assertEquals(entity.openerCount, 3)
        assertEquals(entity.status, ShulkerBoxBlockEntity.Status.OPENING)
    }

    fun `11 bell rings and refreshes`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, state("bell"))
        val entity = session.world.getBlockEntity(position) as BellBlockEntity
        session.world.time = WorldTime(age = 900)
        entity.setBlockActionData(1, 2)
        repeat(17) { entity.tick() }
        assertEquals(entity.clickDirection, Directions.NORTH)
        assertEquals(entity.ticks, 17)
        session.world.time = WorldTime(age = 1000)

        event(session, position, 1, 6)

        assertEquals(entity.clickDirection, Directions.DOWN)
        assertEquals(entity.ticks, 0)
        assertTrue(entity.shaking)
        assertEquals(entity.resonation, 0)
        assertEquals(entity.lastRefresh, 1000L)
    }

    fun `12 bell keeps fresh list`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, state("bell"))
        val entity = session.world.getBlockEntity(position) as BellBlockEntity
        session.world.time = WorldTime(age = 950)
        entity.setBlockActionData(1, 2)
        val list = entity.nearby
        session.world.time = WorldTime(age = 1000)

        event(session, position, 1, 0)

        assertSame(entity.nearby, list)
        assertEquals(entity.lastRefresh, 950L)
        assertEquals(entity.clickDirection, Directions.DOWN)
    }

    fun `13 bell ignores other action`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, state("bell"))
        val entity = session.world.getBlockEntity(position) as BellBlockEntity
        entity.setBlockActionData(1, 2)
        val direction = entity.clickDirection
        val ticks = entity.ticks

        event(session, position, 0, 1)

        assertEquals(entity.clickDirection, direction)
        assertEquals(entity.ticks, ticks)
    }

    fun `14 end gateway cooldown`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, state("end_gateway"))
        val entity = session.world.getBlockEntity(position) as EndGatewayBlockEntity
        entity.load(mapOf("Age" to 120L))

        event(session, position, 1, 0)
        assertEquals(entity.cooldown, 40)
        assertEquals(entity.age, 120L)

        val fresh = EndGatewayBlockEntity(session, position, state("end_gateway"))
        fresh.load(mapOf("Age" to 120L))
        fresh.setBlockActionData(0, 1)
        assertEquals(fresh.cooldown, 0)
        assertEquals(fresh.age, 120L)
    }

    fun `15 spawner delay`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, state("spawner"))
        val entity = session.world.getBlockEntity(position) as MobSpawnerBlockEntity
        entity.load(mapOf("Delay" to 73.toShort(), "MinSpawnDelay" to 200))

        event(session, position, 1, 0)
        assertEquals(entity.delay, 200)

        entity.load(mapOf("Delay" to 73.toShort(), "MinSpawnDelay" to 200))
        event(session, position, 0, 1)
        assertEquals(entity.delay, 73)
    }

    fun `16 decorated pot wobble`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, state("decorated_pot"))
        val entity = session.world.getBlockEntity(position) as DecoratedPotBlockEntity
        entity.wobbleStart = 100
        entity.wobble = DecoratedPotBlockEntity.Wobble.NEGATIVE
        session.world.time = WorldTime(age = 250)

        event(session, position, 1, 0)
        assertEquals(entity.wobbleStart, 250L)
        assertEquals(entity.wobble, DecoratedPotBlockEntity.Wobble.POSITIVE)

        session.world.time = WorldTime(age = 300)
        event(session, position, 1, 1)
        assertEquals(entity.wobbleStart, 300L)
        assertEquals(entity.wobble, DecoratedPotBlockEntity.Wobble.NEGATIVE)

        event(session, position, 1, 2)
        assertEquals(entity.wobbleStart, 300L)
        event(session, position, 0, 0)
        assertEquals(entity.wobbleStart, 300L)
    }

    fun `17 potent sulfur eruption`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, state("potent_sulfur"))
        val entity = session.world.getBlockEntity(position) as PotentSulfurBlockEntity
        entity.eruptionStart = 100
        session.world.time = WorldTime(age = 500)
        val audio = TestAudio()
        session.world.audio = audio

        event(session, position, 9, 200)

        assertEquals(entity.eruptionStart, 500L)
        assertTrue(audio.calls.isEmpty())
    }

    fun `18 piston extends into air`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, piston(Directions.EAST))
        val audio = TestAudio()
        val random = RandomCounter()
        session.world.audio = audio
        session.world::random.forceSet(random)

        val request = event(session, position, 0, 5)!!

        assertEquals(session.world[position]!!.getOrNull(BlockProperties.PISTON_EXTENDED), true)
        val front = position + Directions.EAST
        val moving = session.world[front]!!
        assertEquals(moving.block.identifier.path, "moving_piston")
        assertEquals(moving.getOrNull(BlockProperties.FACING), Directions.EAST)
        assertEquals(moving.getOrNull(BlockProperties.PISTON_TYPE), PistonTypes.NORMAL)
        val entity = movingEntity(session, front)!!
        entity.assertMovement("piston_head", Directions.EAST, extending = true, source = true)
        assertEquals(entity.movedState!!.getOrNull(BlockProperties.FACING), Directions.EAST)
        assertEquals(request, BlockEvents.SoundRequest(minecraft("block.piston.extend"), Vec3d(0.5, 64.5, 0.5), SoundCategories.BLOCK, 0.5f, 0.6f + 0.25f * 0.5f))
        assertTrue(audio.calls.isEmpty())
        assertEquals(random.floats, 1)
    }

    fun `19 sticky piston extends into air`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, piston(Directions.EAST, sticky = true))
        val request = event(session, position, 0, 5)!!

        assertEquals(session.world[position]!!.getOrNull(BlockProperties.PISTON_EXTENDED), true)
        assertEquals(request.sound, minecraft("block.piston.extend"))
        assertTrue(request.pitch >= 0.6f && request.pitch < 0.85f)
        val moving = session.world[position + Directions.EAST]!!
        assertEquals(moving.getOrNull(BlockProperties.PISTON_TYPE), PistonTypes.STICKY)
        val entity = movingEntity(session, position + Directions.EAST)!!
        assertEquals(entity.movedState!!.block.identifier.path, "piston_head")
        assertEquals(entity.movedState!!.getOrNull(BlockProperties.PISTON_TYPE), PistonTypes.STICKY)
        entity.assertMovement("piston_head", Directions.EAST, extending = true, source = true)
    }

    fun `20 piston pushes stone`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, piston(Directions.EAST))
        session.block(position + Directions.EAST, state("stone"))
        event(session, position, 0, 5)

        assertEquals(session.world[position]!!.getOrNull(BlockProperties.PISTON_EXTENDED), true)
        movingEntity(session, position + Directions.EAST)!!.assertMovement("piston_head", Directions.EAST, true, true)
        val pushed = movingEntity(session, position + Directions.EAST + Directions.EAST)!!
        pushed.assertMovement("stone", Directions.EAST, extending = true, source = false)
    }

    fun `21 piston blocked by obsidian`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, piston(Directions.EAST))
        session.block(position + Directions.EAST, state("obsidian"))
        val audio = TestAudio()
        val random = RandomCounter()
        session.world.audio = audio
        session.world::random.forceSet(random)

        assertNull(event(session, position, 0, 5))

        assertEquals(session.world[position]!!.getOrNull(BlockProperties.PISTON_EXTENDED), false)
        assertEquals(session.world[position + Directions.EAST]!!.block.identifier.path, "obsidian")
        assertNull(session.world[position + Directions.EAST + Directions.EAST])
        assertTrue(audio.calls.isEmpty())
        assertEquals(random.floats, 0)
    }

    fun `22 piston destroys torch`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, piston(Directions.EAST))
        session.block(position + Directions.EAST, state("torch"))
        val particles = TestParticles()
        session.world.particle = particles

        event(session, position, 0, 5)

        assertEquals(session.world[position]!!.getOrNull(BlockProperties.PISTON_EXTENDED), true)
        movingEntity(session, position + Directions.EAST)!!.assertMovement("piston_head", Directions.EAST, true, true)
        assertTrue(particles.particles.isNotEmpty())
    }

    fun `23 sticky piston retracts`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, piston(Directions.EAST, sticky = true, extended = true))
        val audio = TestAudio()
        val random = RandomCounter()
        session.world.audio = audio
        session.world::random.forceSet(random)

        val request = event(session, position, 1, 5)!!

        val moving = session.world[position]!!
        assertEquals(moving.block.identifier.path, "moving_piston")
        assertEquals(moving.getOrNull(BlockProperties.PISTON_TYPE), PistonTypes.STICKY)
        val entity = movingEntity(session, position)!!
        entity.assertMovement("sticky_piston", Directions.EAST, extending = false, source = true)
        assertEquals(entity.movedState!!.getOrNull(BlockProperties.FACING), Directions.EAST)
        assertEquals(session.world[position + Directions.EAST], null)
        assertEquals(request, BlockEvents.SoundRequest(minecraft("block.piston.contract"), Vec3d(0.5, 64.5, 0.5), SoundCategories.BLOCK, 0.5f, 0.6f + 0.15f * 0.5f))
        assertTrue(audio.calls.isEmpty())
        assertEquals(random.floats, 1)
    }

    fun `24 sticky piston drops`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, piston(Directions.EAST, sticky = true, extended = true))
        session.block(position + Directions.EAST + Directions.EAST, state("stone"))

        event(session, position, 2, 5)

        assertEquals(session.world[position]!!.block.identifier.path, "moving_piston")
        assertEquals(session.world[position + Directions.EAST], null)
        assertEquals(session.world[position + Directions.EAST + Directions.EAST]!!.block.identifier.path, "stone")
        movingEntity(session, position)!!.assertMovement("sticky_piston", Directions.EAST, false, true)
    }

    fun `25 sticky piston pulls stone`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        val front = position + Directions.EAST
        val two = front + Directions.EAST
        session.block(position, piston(Directions.EAST, sticky = true, extended = true))
        session.block(two, state("stone"))

        event(session, position, 1, 5)

        movingEntity(session, front)!!.assertMovement("stone", Directions.EAST, extending = false, source = false)
        assertEquals(session.world[two], null)
        movingEntity(session, position)!!.assertMovement("sticky_piston", Directions.EAST, false, true)
    }

    fun `26 sticky piston keeps blocked front`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        val front = position + Directions.EAST
        val two = front + Directions.EAST
        session.block(position, piston(Directions.EAST, sticky = true, extended = true))
        session.block(front, state("stone"))
        event(session, position, 1, 5)

        assertEquals(session.world[front], null)
        movingEntity(session, position)!!.assertMovement("sticky_piston", Directions.EAST, false, true)
    }

    fun `27 sticky piston pull fails`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        val front = position + Directions.EAST
        val two = front + Directions.EAST
        val three = two + Directions.EAST
        session.block(position, piston(Directions.EAST, sticky = true, extended = true))
        session.block(front, state("stone"))
        session.block(two, state("dirt"))
        event(session, position, 1, 5)

        assertEquals(session.world[front]!!.block.identifier.path, "stone")
        assertEquals(session.world[two]!!.block.identifier.path, "dirt")
        assertNull(session.world[three])
        movingEntity(session, position)!!.assertMovement("sticky_piston", Directions.EAST, false, true)
    }

    fun `28 piston pushes line`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, piston(Directions.EAST))
        session.block(position + Directions.EAST, state("stone"))
        session.block(position + Directions.EAST + Directions.EAST, state("dirt"))
        event(session, position, 0, 5)

        val head = movingEntity(session, position + Directions.EAST)!!
        head.assertMovement("piston_head", Directions.EAST, true, true)
        val stone = movingEntity(session, position + Directions.EAST + Directions.EAST)!!
        stone.assertMovement("stone", Directions.EAST, true, false)
        val dirt = movingEntity(session, position + Directions.EAST + Directions.EAST + Directions.EAST)!!
        dirt.assertMovement("dirt", Directions.EAST, true, false)
    }

    fun `29 piston moves twelve`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, piston(Directions.EAST))
        for (x in 1..12) session.block(BlockPosition(x, 64, 0), state("stone"))
        event(session, position, 0, 5)

        assertEquals(session.world[position]!!.getOrNull(BlockProperties.PISTON_EXTENDED), true)
        for (x in 2..13) {
            val entity = movingEntity(session, BlockPosition(x, 64, 0))!!
            assertEquals(entity.movedState?.block?.identifier?.path, "stone")
            assertEquals(entity.facing, Directions.EAST)
            assertTrue(entity.extending)
            assertFalse(entity.source)
        }
        movingEntity(session, BlockPosition(1, 64, 0))!!.assertMovement("piston_head", Directions.EAST, true, true)
    }

    fun `30 piston refuses thirteen`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, piston(Directions.EAST))
        for (x in 1..13) session.block(BlockPosition(x, 64, 0), state("stone"))
        val audio = TestAudio()
        val random = RandomCounter()
        session.world.audio = audio
        session.world::random.forceSet(random)

        assertNull(event(session, position, 0, 5))

        assertEquals(session.world[position]!!.getOrNull(BlockProperties.PISTON_EXTENDED), false)
        for (x in 1..13) assertEquals(session.world[BlockPosition(x, 64, 0)]!!.block.identifier.path, "stone")
        assertTrue(audio.calls.isEmpty())
        assertEquals(random.floats, 0)
    }

    fun `31 sticky pulls slime line`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        val front = position + Directions.EAST
        val two = front + Directions.EAST
        val three = two + Directions.EAST
        session.block(position, piston(Directions.EAST, sticky = true, extended = true))
        session.block(front, properties(state("piston_head"), "facing" to Directions.EAST, "type" to PistonTypes.STICKY, "short" to false))
        session.block(two, state("slime_block"))
        session.block(three, state("slime_block"))

        event(session, position, 1, 5)

        movingEntity(session, front)!!.assertMovement("slime_block", Directions.EAST, false, false)
        movingEntity(session, two)!!.assertMovement("slime_block", Directions.EAST, false, false)
        assertEquals(session.world[three], null)
        movingEntity(session, position)!!.assertMovement("sticky_piston", Directions.EAST, false, true)
    }

    fun `32 slime branches and wire`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, piston(Directions.EAST))
        session.block(BlockPosition(1, 64, 0), state("slime_block"))
        session.block(BlockPosition(1, 64, 1), state("redstone_block"))
        session.block(BlockPosition(2, 64, 1), state("stone"))
        session.block(BlockPosition(1, 63, 2), state("stone"))
        session.block(BlockPosition(1, 64, 2), wire(north = MultipartDirections.SIDE))

        event(session, position, 0, 5)

        movingEntity(session, BlockPosition(2, 64, 0))!!.assertMovement("slime_block", Directions.EAST, true, false)
        movingEntity(session, BlockPosition(2, 64, 1))!!.assertMovement("redstone_block", Directions.EAST, true, false)
        movingEntity(session, BlockPosition(3, 64, 1))!!.assertMovement("stone", Directions.EAST, true, false)
        assertEquals(session.world[BlockPosition(1, 64, 1)], null)
        val wire = session.world[BlockPosition(1, 64, 2)]!!
        assertEquals(wire.getOrNull(property(wire, "north")), MultipartDirections.SIDE)
        assertEquals(wire.getOrNull(property(wire, "east")), MultipartDirections.SIDE)
        assertEquals(wire.getOrNull(property(wire, "south")), MultipartDirections.SIDE)
        assertEquals(wire.getOrNull(property(wire, "west")), MultipartDirections.SIDE)
    }

    fun `air variants end push and pull lines`() {
        for (variant in listOf("cave_air", "void_air")) {
            val air = state(variant)
            val session = session()
            val pusher = BlockPosition(0, 64, 0)
            session.block(pusher, piston(Directions.EAST))
            session.block(BlockPosition(1, 64, 0), state("slime_block"))
            for (position in listOf(BlockPosition(2, 64, 0), BlockPosition(1, 65, 0), BlockPosition(1, 64, 1))) session.block(position, air)

            event(session, pusher, 0, 5)

            movingEntity(session, BlockPosition(2, 64, 0))!!.assertMovement("slime_block", Directions.EAST, true, false)
            for (position in listOf(BlockPosition(3, 64, 0), BlockPosition(2, 65, 0), BlockPosition(2, 64, 1))) assertNull(movingEntity(session, position), "$variant $position")
            assertSame(session.world[BlockPosition(1, 65, 0)], air, variant)

            val puller = BlockPosition(0, 64, 4)
            session.block(puller, piston(Directions.EAST, sticky = true, extended = true))
            session.block(puller + Directions.EAST, properties(state("piston_head"), "facing" to Directions.EAST, "type" to PistonTypes.STICKY, "short" to false))
            session.block(BlockPosition(2, 64, 4), state("slime_block"))
            for (position in listOf(BlockPosition(3, 64, 4), BlockPosition(2, 65, 4))) session.block(position, air)

            event(session, puller, 1, 5)

            movingEntity(session, BlockPosition(1, 64, 4))!!.assertMovement("slime_block", Directions.EAST, false, false)
            assertNull(movingEntity(session, BlockPosition(2, 64, 4)), variant)
            assertNull(movingEntity(session, BlockPosition(2, 65, 4)), variant)
            assertSame(session.world[BlockPosition(3, 64, 4)], air, variant)
            assertSame(session.world[BlockPosition(2, 65, 4)], air, variant)
        }
    }

    fun `33 pending deletion order`() {
        val session = session()
        val position = BlockPosition(0, 64, 6)
        session.block(position, piston(Directions.EAST))
        session.block(BlockPosition(1, 64, 6), state("slime_block"))
        session.block(BlockPosition(1, 64, 5), state("slime_block"))
        session.block(BlockPosition(1, 64, 4), state("slime_block"))
        session.block(BlockPosition(0, 64, 4), state("slime_block"))
        session.block(BlockPosition(0, 63, 5), state("stone"))
        session.block(BlockPosition(0, 64, 5), wire(east = MultipartDirections.SIDE))

        event(session, position, 0, 5)

        movingEntity(session, BlockPosition(2, 64, 6))!!.assertMovement("slime_block", Directions.EAST, true, false)
        movingEntity(session, BlockPosition(2, 64, 5))!!.assertMovement("slime_block", Directions.EAST, true, false)
        movingEntity(session, BlockPosition(2, 64, 4))!!.assertMovement("slime_block", Directions.EAST, true, false)
        movingEntity(session, BlockPosition(1, 64, 4))!!.assertMovement("slime_block", Directions.EAST, true, false)
        assertEquals(session.world[BlockPosition(1, 64, 5)], null)
        assertEquals(session.world[BlockPosition(0, 64, 4)], null)
        val wire = session.world[BlockPosition(0, 64, 5)]!!
        for (side in listOf("north", "east", "south", "west")) {
            assertEquals(wire.getOrNull(property(wire, side)), MultipartDirections.SIDE)
        }
    }

    fun `34 wire loses connection immediately`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, piston(Directions.EAST))
        session.block(BlockPosition(1, 64, 0), state("stone"))
        session.block(BlockPosition(2, 64, 0), state("redstone_block"))
        session.block(BlockPosition(2, 63, 1), state("stone"))
        session.block(BlockPosition(2, 64, 1), wire(north = MultipartDirections.SIDE))

        event(session, position, 0, 5)

        movingEntity(session, BlockPosition(3, 64, 0))!!.assertMovement("redstone_block", Directions.EAST, true, false)
        movingEntity(session, BlockPosition(2, 64, 0))!!.assertMovement("stone", Directions.EAST, true, false)
        val wire = session.world[BlockPosition(2, 64, 1)]!!
        for (side in listOf("north", "east", "south", "west")) {
            assertEquals(wire.getOrNull(property(wire, side)), MultipartDirections.SIDE)
        }
    }

    fun `35 finish extending moving piston`() {
        for (action in listOf(1, 2)) {
            val session = session()
            val position = BlockPosition(0, 64, 0)
            val front = position + Directions.EAST
            val two = front + Directions.EAST
            session.block(position, piston(Directions.EAST, sticky = true, extended = true))
            session.block(front, state("stone"))
            session.block(two, moving(Directions.EAST))
            movingEntity(session, two)!!.setMovement(state("dirt"), Directions.EAST, extending = true, source = false, progress = 0.0f)

            event(session, position, action, 5)

            assertEquals(session.world[two]!!.block.identifier.path, "dirt")
            assertEquals(session.world[front]!!.block.identifier.path, "stone")
            movingEntity(session, position)!!.assertMovement("sticky_piston", Directions.EAST, false, true)
        }
    }

    fun `36 non sticky does not finish`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        val front = position + Directions.EAST
        val two = front + Directions.EAST
        session.block(position, piston(Directions.EAST, extended = true))
        session.block(front, state("stone"))
        session.block(two, moving(Directions.EAST))
        movingEntity(session, two)!!.setMovement(state("dirt"), Directions.EAST, extending = true, source = false, progress = 0.0f)

        event(session, position, 1, 5)

        assertEquals(session.world[two]!!.block.identifier.path, "moving_piston")
        assertEquals(session.world[front], null)
        movingEntity(session, position)!!.assertMovement("piston", Directions.EAST, false, true)
    }

    fun `37 retract uses parameter facing`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, piston(Directions.EAST, sticky = true, extended = true))

        event(session, position, 1, 2)

        val entity = movingEntity(session, position)!!
        entity.assertMovement("sticky_piston", Directions.EAST, false, true)
        assertEquals(entity.movedState!!.getOrNull(BlockProperties.FACING), Directions.NORTH)
    }

    fun `38 head pull`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        val front = position + Directions.EAST
        val two = front + Directions.EAST
        session.block(position, piston(Directions.EAST, sticky = true, extended = true))
        session.block(front, properties(state("piston_head"), "facing" to Directions.EAST, "type" to PistonTypes.STICKY, "short" to false))
        session.block(two, state("stone"))

        event(session, position, 1, 5)

        movingEntity(session, front)!!.assertMovement("stone", Directions.EAST, false, false)
        assertEquals(session.world[two], null)
        movingEntity(session, position)!!.assertMovement("sticky_piston", Directions.EAST, false, true)
    }

    fun `39 head pull limit`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        val front = position + Directions.EAST
        val two = front + Directions.EAST
        session.block(position, piston(Directions.EAST, sticky = true, extended = true))
        session.block(front, properties(state("piston_head"), "facing" to Directions.EAST, "type" to PistonTypes.STICKY, "short" to false))
        for (x in 2..14) session.block(BlockPosition(x, 64, 0), state("slime_block"))

        event(session, position, 1, 5)

        assertEquals(session.world[front], null)
        for (x in 2..14) assertEquals(session.world[BlockPosition(x, 64, 0)]!!.block.identifier.path, "slime_block")
        movingEntity(session, position)!!.assertMovement("sticky_piston", Directions.EAST, false, true)
    }

    fun `40 extended piston with head`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        val front = position + Directions.EAST
        session.block(position, piston(Directions.EAST, extended = true))
        session.block(front, properties(state("piston_head"), "facing" to Directions.EAST, "type" to PistonTypes.NORMAL, "short" to false))
        val audio = TestAudio()
        val random = RandomCounter()
        session.world.audio = audio
        session.world::random.forceSet(random)
        val head = session.world[front]

        assertNull(event(session, position, 0, 5))

        assertSame(session.world[front], head)
        assertTrue(audio.calls.isEmpty())
        assertEquals(random.floats, 0)
    }

    fun `41 slime branch order`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, piston(Directions.EAST))
        session.block(BlockPosition(1, 64, 0), state("slime_block"))
        session.block(BlockPosition(1, 64, -1), state("slime_block"))
        session.block(BlockPosition(0, 64, -1), state("stone"))
        session.block(BlockPosition(0, 64, -2), state("slime_block"))
        session.block(BlockPosition(1, 64, -2), state("slime_block"))

        event(session, position, 0, 5)

        movingEntity(session, BlockPosition(2, 64, 0))!!.assertMovement("slime_block", Directions.EAST, true, false)
        movingEntity(session, BlockPosition(1, 64, -1))!!.assertMovement("stone", Directions.EAST, true, false)
        movingEntity(session, BlockPosition(2, 64, -1))!!.assertMovement("slime_block", Directions.EAST, true, false)
        movingEntity(session, BlockPosition(1, 64, -2))!!.assertMovement("slime_block", Directions.EAST, true, false)
        movingEntity(session, BlockPosition(2, 64, -2))!!.assertMovement("slime_block", Directions.EAST, true, false)
        assertEquals(session.world[BlockPosition(0, 64, -1)], null)
        assertEquals(session.world[BlockPosition(0, 64, -2)], null)
    }

    fun `42 reorder branches`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, piston(Directions.EAST))
        for (p in listOf(
            BlockPosition(1, 64, 0), BlockPosition(2, 64, 0), BlockPosition(1, 64, -1),
            BlockPosition(1, 65, -1), BlockPosition(1, 66, -1), BlockPosition(1, 66, 0),
            BlockPosition(1, 66, 1), BlockPosition(2, 65, 0),
        )) session.block(p, state("slime_block"))
        session.block(BlockPosition(1, 65, 1), state("stone"))
        session.block(BlockPosition(2, 65, 1), state("dirt"))

        event(session, position, 0, 5)

        val expected = listOf(
            BlockPosition(2, 64, 0) to "slime_block",
            BlockPosition(3, 64, 0) to "slime_block",
            BlockPosition(2, 64, -1) to "slime_block",
            BlockPosition(3, 65, 0) to "slime_block",
            BlockPosition(2, 65, -1) to "slime_block",
            BlockPosition(2, 65, 1) to "stone",
            BlockPosition(3, 65, 1) to "dirt",
            BlockPosition(2, 66, -1) to "slime_block",
            BlockPosition(2, 66, 0) to "slime_block",
            BlockPosition(2, 66, 1) to "slime_block",
        )
        for ((p, id) in expected) {
            assertEquals(session.world[p]!!.block.identifier.path, "moving_piston", "at $p")
            assertEquals(movingEntity(session, p)!!.movedState?.block?.identifier?.path, id, "at $p")
        }
        for (p in listOf(BlockPosition(1, 64, -1), BlockPosition(2, 65, 0), BlockPosition(1, 65, -1), BlockPosition(1, 65, 1), BlockPosition(1, 66, -1), BlockPosition(1, 66, 0), BlockPosition(1, 66, 1))) {
            assertEquals(session.world[p], null, "at $p")
        }
    }

    fun `43 chest front entity blocks pull`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        val front = position + Directions.EAST
        val two = front + Directions.EAST
        session.block(position, piston(Directions.EAST, sticky = true, extended = true))
        session.block(front, state("chest"))
        session.block(two, state("stone"))
        clearEntity(session, front)

        event(session, position, 1, 5)

        assertTrue(session.world.getBlockEntityOrNull(front) is ChestBlockEntity)
        assertTrue(front in session.world.invalidated)
        assertEquals(session.world[front]!!.block.identifier.path, "chest")
        assertEquals(session.world[two]!!.block.identifier.path, "stone")
        movingEntity(session, position)!!.assertMovement("sticky_piston", Directions.EAST, false, true)
    }

    fun `44 non sticky removes front entity`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        val front = position + Directions.EAST
        session.block(position, piston(Directions.EAST, extended = true))
        session.block(front, state("chest"))
        clearEntity(session, front)

        event(session, position, 1, 5)

        assertEquals(session.world[front], null)
        assertNull(session.world.getBlockEntityOrNull(front))
        movingEntity(session, position)!!.assertMovement("piston", Directions.EAST, false, true)
    }

    fun `retract leaves the water of an underwater plant`() {
        for (id in arrayOf("kelp", "kelp_plant", "seagrass", "tall_seagrass", "bubble_column")) {
            val session = session()
            val position = BlockPosition(0, 64, 0)
            val front = position + Directions.EAST
            session.block(position, piston(Directions.EAST, extended = true))
            session.block(front, state(id))

            event(session, position, 1, 5)

            assertEquals(session.world[front], state("water"), id)
        }
    }

    fun `retract replaces falling liquid and updates its neighbors`() {
        val position = BlockPosition(0, 64, 0)
        val front = position + Directions.EAST
        val neighbor = front + Directions.EAST
        val fence = state("oak_fence")
        for (id in listOf("water", "lava")) {
            val liquid = state(id)
            val replacement = properties(liquid, "level" to 8)
            for (level in 9..15) {
                val session = session()
                session.block(position, piston(Directions.EAST, extended = true))
                session.block(front, properties(liquid, "level" to level))
                session.block(neighbor, properties(fence, "west" to true))

                event(session, position, 1, 5)

                assertEquals(session.world[front], replacement, "$id level $level")
                assertEquals(session.world[neighbor], fence, "$id level $level")
            }
        }
    }

    fun `45 extended piston empty front`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        val front = position + Directions.EAST
        session.block(position, piston(Directions.EAST, extended = true))
        val audio = TestAudio()
        val random = RandomCounter()
        session.world.audio = audio
        session.world::random.forceSet(random)

        val base = session.world[position]
        val request = event(session, position, 0, 5)!!

        movingEntity(session, front)!!.assertMovement("piston_head", Directions.EAST, true, true)
        assertSame(session.world[position], base)
        assertEquals(request.sound, minecraft("block.piston.extend"))
        assertTrue(audio.calls.isEmpty())
        assertEquals(random.floats, 1)
    }

    fun `46 piston ignores other action`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, piston(Directions.EAST))

        event(session, position, 3, 0)

        assertEquals(session.world[position]!!.block.identifier.path, "piston")
        assertNull(session.world[position + Directions.EAST])
    }

    fun `47 barrel forwards and creates`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, state("barrel"))
        clearEntity(session, position)

        event(session, position, 1, 1)

        assertTrue(session.world.getBlockEntityOrNull(position) != null)
        assertTrue(position in session.world.invalidated)
        assertEquals(session.world[position]!!.block.identifier.path, "barrel")
    }

    fun `48 comparator forwards without change`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, state("comparator"))
        val entity = session.world.getBlockEntity(position) as ComparatorBlockEntity
        entity.outputSignal = 0

        event(session, position, 2, 0)

        assertSame(session.world.getBlockEntityOrNull(position), entity)
        assertTrue(session.world.invalidated.isEmpty())
        assertEquals(entity.outputSignal, 0)
        assertEquals(session.world[position]!!.block.identifier.path, "comparator")
    }

    fun `49 trial spawner creates`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, TestBlocks.TestBlock(minecraft("trial_spawner")).states.default)
        clearEntity(session, position)

        event(session, position, 1, 0)

        assertTrue(session.world.getBlockEntityOrNull(position) != null)
        assertTrue(position in session.world.invalidated)
        assertEquals(session.world[position]!!.block.identifier.path, "trial_spawner")
    }

    fun `50 furnace creates`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, state("furnace"))
        clearEntity(session, position)

        event(session, position, 5, 3)

        assertTrue(session.world.getBlockEntityOrNull(position) != null)
        assertTrue(position in session.world.invalidated)
    }

    fun `51 beacon creates and ticks`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, state("beacon"))
        clearEntity(session, position)

        event(session, position, 1, 0)

        val entity = session.world.getBlockEntityOrNull(position)
        assertTrue(entity is BeaconBlockEntity)
        assertTrue(position in session.world.invalidated)
        entity!!.tick()
    }

    fun `52 jigsaw does not create`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, state("jigsaw"))
        clearEntity(session, position)

        event(session, position, 1, 0)

        assertNull(session.world.getBlockEntityOrNull(position))
    }

    fun `53 moving piston does not create`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, moving(Directions.EAST))
        clearEntity(session, position)

        event(session, position, 0, 0)

        assertNull(session.world.getBlockEntityOrNull(position))
    }

    fun `54 custom head creates skull`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, note(Instruments.CUSTOM_HEAD))
        session.block(position + Directions.UP, state("skeleton_skull"))
        clearEntity(session, position + Directions.UP)
        val audio = TestAudio()
        session.world.audio = audio

        assertNull(event(session, position, 0, 0))

        val skull = session.world.getBlockEntityOrNull(position + Directions.UP)
        assertTrue(skull is SkullBlockEntity)
        assertTrue(position + Directions.UP in session.world.invalidated)
        assertNull((skull as SkullBlockEntity).noteBlockSound)
        assertTrue(audio.calls.isEmpty())
    }

    fun `55 wire stays without support`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, piston(Directions.EAST))
        session.block(BlockPosition(1, 64, 0), state("stone"))
        session.block(BlockPosition(1, 65, 0), wire(MultipartDirections.SIDE, MultipartDirections.SIDE, MultipartDirections.SIDE, MultipartDirections.SIDE))

        event(session, position, 0, 5)

        movingEntity(session, BlockPosition(2, 64, 0))!!.assertMovement("stone", Directions.EAST, true, false)
        movingEntity(session, BlockPosition(1, 64, 0))!!.assertMovement("piston_head", Directions.EAST, true, true)
        val wire = session.world[BlockPosition(1, 65, 0)]!!
        for (side in listOf("north", "east", "south", "west")) {
            assertEquals(wire.getOrNull(property(wire, side)), MultipartDirections.SIDE)
        }
    }

    fun `56 sent type is ignored`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, state("barrel"))

        event(session, position, 1, 1)

        assertTrue(session.world.getBlockEntityOrNull(position) != null)
        assertNotSame(session.world[position]!!.block.identifier, minecraft("chest"))
    }

    fun `57 rejected action still creates entity`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, state("chest"))
        clearEntity(session, position)
        assertNull(session.world.getBlockEntityOrNull(position))

        event(session, position, 2, 5)

        val entity = session.world.getBlockEntityOrNull(position)
        assertTrue(entity is ChestBlockEntity)
        assertEquals((entity as StorageBlockEntity).target, 0)
        assertEquals(session.world[position]!!.block.identifier.path, "chest")
    }

    fun `58 redstone experiments draws one orientation before the pitch draw`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, piston(Directions.EAST))
        session.features = setOf(minecraft("vanilla"), minecraft("redstone_experiments"))
        val random = RandomCounter()
        session.world::random.forceSet(random)

        event(session, position, 0, 5)

        assertEquals(random.ints, 1)
        assertEquals(random.bound, 48)
        assertEquals(random.floats, 1)
        assertEquals(random.draws, listOf("int:48", "float"))
    }

    fun `piston sound seeds come from the sound-seed source`() {
        val session = session()
        val position = BlockPosition(0, 64, 0)
        session.block(position, piston(Directions.EAST))
        val random = RandomCounter()
        val seeds = RandomCounter()
        session.world::random.forceSet(random)
        session.world::soundSeeds.forceSet(seeds)

        event(session, position, 0, 5)
        assertEquals(random.draws, listOf("float"))
        assertEquals(seeds.draws, listOf("long"))

        event(session, position, 1, 5)
        assertEquals(random.draws, listOf("float", "float"))
        assertEquals(seeds.draws, listOf("long", "long"))
    }

    fun `59 pending deletions treeify a bucket at 64 buckets`() {
        val type = Class.forName("org.libreblock.data.world.blockevents.BlockEvents\$PendingDeletions")
        val pending = type.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
        val add = type.declaredMethods.single { it.name.startsWith("plusAssign") }.apply { isAccessible = true }
        val entries = type.declaredMethods.single { it.name == "entries" }.apply { isAccessible = true }
        val inserted = (10 downTo 0).map { BlockPosition(it * 64, 64, 0) }
        for (position in inserted) add.invoke(pending, position.raw)

        val actual = entries.invoke(pending) as List<*>
        assertEquals(actual.toSet(), inserted.toSet())
        assertTrue(actual != inserted)
    }
}
