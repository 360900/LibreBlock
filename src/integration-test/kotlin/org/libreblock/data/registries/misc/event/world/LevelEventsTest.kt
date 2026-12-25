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
package org.libreblock.data.registries.misc.event.world

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.Axes
import org.libreblock.data.SoundCategories
import org.libreblock.data.entities.block.container.storage.ShulkerBoxBlockEntity
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.VerticalDirections
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.jukebox.JukeboxSong
import org.libreblock.data.registries.particle.data.BlockParticleData
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.world.WorldTestUtil.initialize
import org.libreblock.data.world.ambient.AmbientEmit
import org.libreblock.data.world.ambient.BlockEmitters
import org.libreblock.data.world.biome.source.DummyBiomeSource
import org.libreblock.data.world.environment.AttributeModifier
import org.libreblock.data.world.environment.ConfiguredParticle
import org.libreblock.data.world.environment.DimensionEnvironment
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.particle.types.BillboardParticle
import org.libreblock.input.interaction.use.UseHandler
import org.libreblock.modding.event.events.NowPlayingEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.test.IT
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.common.SettingsC2SP.ParticleStatuses
import org.libreblock.util.KUtil.toResourceLocation
import org.libreblock.util.math.SineTable
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.Assert.assertThrows
import org.testng.annotations.Test
import java.util.*

@Test(groups = ["level_event"])
class LevelEventsTest {
    private val util = LevelEventTestUtil

    private fun PlaySession.camera(x: Double, y: Double, z: Double) {
        val position = Vec3d(x, y, z)
        player.forceTeleport(position)
        world.environment.camera = { position }
    }

    private fun PlaySession.block(position: BlockPosition, id: String, vararg properties: Pair<org.libreblock.data.registries.blocks.properties.BlockProperty<*>, Any>) {
        world[position] = LevelEventTestUtil.state(this, id, *properties)
    }

    private class Scripted(vararg values: Any) : Random() {
        private val values = ArrayDeque(values.toList())
        private fun take(fallback: Any): Any = if (values.isEmpty()) fallback else values.removeFirst()
        override fun nextInt(bound: Int): Int = take(0) as Int
        override fun nextInt(): Int = take(0) as Int
        override fun nextFloat(): Float = take(0.0f) as Float
        override fun nextDouble(): Double = take(0.0) as Double
        override fun nextGaussian(): Double = take(0.0) as Double
        override fun nextLong(): Long = take(0L) as Long
    }

    private class Constant(val intValue: Int, val doubleValue: Double) : Random() {
        override fun nextInt(bound: Int) = intValue
        override fun nextInt() = intValue
        override fun nextFloat() = doubleValue.toFloat()
        override fun nextDouble() = doubleValue
        override fun nextGaussian() = doubleValue
        override fun nextLong() = doubleValue.toLong()
    }

    private fun sound(session: PlaySession, id: Int, position: BlockPosition = BlockPosition(0, 64, 0), data: Int = 0, global: Boolean = false) =
        util.handle(session, id, position, data, global)

    fun `1000 and 1001 dispenser`() {
        val session = util.session()
        val (particles, audio) = util.setup(session)
        sound(session, 1000, BlockPosition(10, 64, -3), 7)
        assertEquals(audio.played.last().sound, minecraft("block.dispenser.dispense"))
        assertEquals(audio.played.last().position, Vec3d(10.5, 64.5, -2.5))
        assertEquals(audio.played.last().category, SoundCategories.BLOCK)
        assertEquals(audio.played.last().volume, 1.0f)
        assertEquals(audio.played.last().pitch, 1.0f)
        sound(session, 1001)
        assertEquals(audio.played.last().sound, minecraft("block.dispenser.fail"))
        assertEquals(audio.played.last().pitch, 1.2f)
        assertEquals(particles.counts.size, 0)
    }

    fun `1009 and 1032 sounds`() {
        val session = util.session()
        val (_, audio) = util.setup(session)
        util.setRandom(session, Scripted(0.5f, 0.5f, 7L))
        sound(session, 1009)
        val fire = audio.played.last()
        assertEquals(fire.sound, minecraft("block.fire.extinguish"))
        assertEquals(fire.position, Vec3d(0.5, 64.5, 0.5))
        assertEquals(fire.volume, 0.5f)
        assertEquals(fire.pitch, 2.6f)
        assertEquals(fire.seed, 7L)
        audio.played.clear()
        util.setRandom(session, Scripted(0.5f))
        sound(session, 1032, BlockPosition(100, 70, -50), 7)
        val portal = audio.played.last()
        assertEquals(portal.sound, minecraft("block.portal.travel"))
        assertEquals(portal.position, Vec3d.EMPTY)
        assertEquals(portal.category, SoundCategories.AMBIENT)
        assertEquals(portal.volume, 0.25f)
        assertEquals(portal.pitch, 1.0f)
        assertEquals(portal.attenuation, org.libreblock.data.world.audio.SoundAttenuation.NONE)
        assertNull(portal.seed)
    }

    private class NoDraw : Random() {
        override fun next(bits: Int): Int = throw AssertionError("drew from the level random")
    }

    private fun songs(session: PlaySession): JukeboxSong {
        val cat = JukeboxSong(minecraft("cat"), minecraft("music_disc.cat"), ChatComponent.of("jukebox_song.minecraft.cat"), 185.0f, 2)
        session.registries.jukeboxSong.add(1, cat)
        return cat
    }

    fun `1010 and 1011 records`() {
        val session = util.session()
        val (_, audio) = util.setup(session)
        songs(session)
        util.setRandom(session, NoDraw())
        val position = BlockPosition(10, 64, 20)
        val inside = util.parrot(session, Vec3d(10.5, 64.0, 23.0))
        val outside = util.parrot(session, Vec3d(30.0, 64.0, 30.0))
        val nowPlaying = mutableListOf<ChatComponent>()
        session.events.listen<NowPlayingEvent> { nowPlaying += it.description }
        sound(session, 1010, position, 1)
        val started = audio.started.single()
        assertEquals(started.sound, minecraft("music_disc.cat"))
        assertEquals(started.position, Vec3d(10.5, 64.5, 20.5))
        assertEquals(started.category, SoundCategories.RECORD)
        assertEquals(started.volume, 4.0f)
        assertEquals(started.pitch, 1.0f)
        assertEquals(started.attenuation, org.libreblock.data.world.audio.SoundAttenuation.LINEAR)
        assertFalse(started.relative)
        assertFalse(started.looping)
        assertTrue(audio.played.isEmpty())
        assertEquals(session.world.records[position], started)
        assertEquals(nowPlaying.map { it.message }, listOf("jukebox_song.minecraft.cat"))
        assertEquals(inside.jukeboxPosition, position)
        assertTrue(inside.jukeboxPlaying)
        assertNull(outside.jukeboxPosition)

        sound(session, 1011, position)
        assertTrue(started in audio.stopped)
        assertNull(session.world.records[position])
        assertFalse(inside.jukeboxPlaying)
        assertEquals(inside.jukeboxPosition, position)
        assertEquals(nowPlaying.size, 1)
        sound(session, 1010, position, 1)
        sound(session, 1010, BlockPosition(12, 64, 20), 1)
        assertEquals(nowPlaying.size, 3)
    }

    fun `1010 out of range data is ignored`() {
        val session = util.session()
        val (_, audio) = util.setup(session)
        songs(session)
        val parrot = util.parrot(session, Vec3d(10.5, 64.0, 21.0))
        val nowPlaying = mutableListOf<ChatComponent>()
        session.events.listen<NowPlayingEvent> { nowPlaying += it.description }
        for (data in intArrayOf(-1, 999)) sound(session, 1010, BlockPosition(10, 64, 20), data)
        assertTrue(audio.started.isEmpty())
        assertTrue(session.world.records.isEmpty())
        assertTrue(nowPlaying.isEmpty())
        assertNull(parrot.jukeboxPosition)
    }

    fun `1010 tracks songs per block position`() {
        val session = util.session()
        val (_, audio) = util.setup(session)
        songs(session)
        val a = BlockPosition(1, 64, 1)
        val b = BlockPosition(20, 64, 1)
        sound(session, 1010, a, 1)
        sound(session, 1010, b, 1)
        val (first, second) = audio.started
        assertTrue(audio.stopped.isEmpty())
        sound(session, 1010, a, 1)
        assertEquals(audio.stopped, setOf(first))
        assertEquals(session.world.records[a], audio.started[2])
        assertEquals(session.world.records[b], second)
    }

    fun `record notification uses strict box overlap`() {
        val session = util.session()
        util.setup(session)
        songs(session)
        val touching = util.parrot(session, Vec3d(5.25, 2.0, 3.0))
        sound(session, 1011, BlockPosition(1, 2, 3))
        assertNull(touching.jukeboxPosition)
    }

    fun `parrot stops dancing at 3_46 blocks`() {
        val session = util.session()
        util.setup(session)
        val position = BlockPosition(10, 64, 20)
        session.block(position, "jukebox")
        val near = util.parrot(session, Vec3d(10.5, 64.5, 23.95))
        val far = util.parrot(session, Vec3d(10.5, 64.5, 23.96))
        near.setJukebox(position, true)
        far.setJukebox(position, true)
        near.tick()
        far.tick()
        assertTrue(near.jukeboxPlaying)
        assertEquals(near.jukeboxPosition, position)
        assertFalse(far.jukeboxPlaying)
        assertNull(far.jukeboxPosition)
        session.block(position, "stone")
        near.tick()
        assertFalse(near.jukeboxPlaying)
    }

    fun `jukebox use predicts only a swing`() {
        val session = util.session()
        val position = BlockPosition(10, 64, 20)
        val block = util.state(session, "jukebox").block
        assertTrue(block is org.libreblock.data.registries.blocks.types.entity.jukebox.JukeboxBlock)
        val disc = org.libreblock.data.container.stack.ItemStack(session.registries.item[minecraft("music_disc_cat")] ?: IT.REGISTRIES.item[minecraft("music_disc_cat")]!!)
        val stone = org.libreblock.data.container.stack.ItemStack(session.registries.item[minecraft("stone")] ?: IT.REGISTRIES.item[minecraft("stone")]!!)
        fun interact(state: org.libreblock.data.registries.blocks.state.BlockState, stack: org.libreblock.data.container.stack.ItemStack?): UseHandler.Results? {
            val target = org.libreblock.camera.target.targets.BlockTarget(Vec3d(10.5, 65.0, 20.5), 1.0, Directions.UP, state, null, position)
            return session.camera.interactions.use.reactions.use(target, org.libreblock.data.entities.entities.player.Hands.MAIN, stack)
        }
        val empty = util.state(session, "jukebox", BlockProperties.JUKEBOX_HAS_RECORD to false)
        val full = util.state(session, "jukebox", BlockProperties.JUKEBOX_HAS_RECORD to true)
        assertEquals(interact(empty, disc), UseHandler.Results.SUCCESS)
        assertEquals(interact(empty, stone), UseHandler.Results.PASS)
        assertEquals(interact(empty, null), UseHandler.Results.PASS)
        assertEquals(interact(full, null), UseHandler.Results.SUCCESS)
        assertEquals(interact(full, stone), UseHandler.Results.SUCCESS)
        assertTrue(session.world.records.isEmpty())
    }

    fun `global sounds`() {
        val session = util.session()
        val (_, audio) = util.setup(session)
        session.camera(0.5, 0.5, 0.0)
        sound(session, 1023, BlockPosition(0, 0, 10), global = true)
        assertEquals(audio.played.last().sound, minecraft("entity.wither.spawn"))
        assertEquals(audio.played.last().position, Vec3d(0.5, 0.5, 2.0))
        assertEquals(audio.played.last().category, SoundCategories.HOSTILE)
        sound(session, 1028, BlockPosition(0, 0, 10), global = true)
        assertEquals(audio.played.last().sound, minecraft("entity.ender_dragon.death"))
        assertEquals(audio.played.last().volume, 5.0f)
        sound(session, 1038, BlockPosition(0, 0, 10), global = true)
        assertEquals(audio.played.last().sound, minecraft("block.end_portal.spawn"))
        session.camera(0.0, 0.0, 0.0)
        sound(session, 1023, BlockPosition(0, 0, 10), global = true)
        assertEquals(audio.played.last().position, Vec3d(0.09502286762911598, 0.09502286762911598, 1.9954802202114357))
        session.camera(0.5, 64.5, 0.5)
        sound(session, 1023, BlockPosition(0, 64, 0), global = true)
        assertEquals(audio.played.last().position, Vec3d(0.5, 64.5, 0.5))
        val before = audio.played.size
        sound(session, 1023, BlockPosition(0, 0, 10), global = false)
        sound(session, 1000, global = true)
        assertEquals(audio.played.size, before)
    }

    fun `camera sounds use the main camera, not the camera entity's feet`() {
        val session = util.session()
        val (_, audio) = util.setup(session)
        session.player.forceTeleport(Vec3d(40.5, 0.5, 0.0))
        session.world.environment.camera = { Vec3d(0.5, 0.5, 0.0) }
        sound(session, 1023, BlockPosition(0, 0, 10), global = true)
        assertEquals(audio.played.last().position, Vec3d(0.5, 0.5, 2.0))
        sound(session, 3013, BlockPosition(0, 0, 100))
        assertEquals(audio.played.last().delay, 50)
        session.world.environment.camera = { null }
        val before = audio.played.size
        sound(session, 1023, BlockPosition(0, 0, 10), global = true)
        assertEquals(audio.played.size, before)
    }

    fun `1500 composter`() {
        val session = util.session()
        val (particles, audio) = util.setup(session)
        session.camera(0.5, 64.5, 0.5)
        val slab = util.state(session, "oak_slab")
        session.world[BlockPosition(0, 64, 0)] = slab
        sound(session, 1500, data = 1)
        assertEquals(audio.played.last().sound, minecraft("block.composter.fill_success"))
        assertEquals(particles.counts[minecraft("composter")], 10)
        particles.spawns.forEach {
            assertTrue(it.position.x in 0.1875..0.8125)
            assertTrue(it.position.z in 0.1875..0.8125)
            assertTrue(it.position.y in 64.53125..65.0)
        }
        particles.counts.clear(); particles.spawns.clear()
        sound(session, 1500, data = 0)
        assertEquals(audio.played.last().sound, minecraft("block.composter.fill"))
        assertEquals(particles.counts[minecraft("composter")], 10)
        session.world[BlockPosition(0, 64, 0)] = null
        particles.counts.clear(); particles.spawns.clear()
        sound(session, 1500)
        assertEquals(particles.counts[minecraft("composter")], 10)
        assertTrue(particles.spawns.all { it.position.y.isNaN() })
    }

    fun `1501 to 1503 particles`() {
        val session = util.session()
        val (particles, audio) = util.setup(session)
        session.camera(0.5, 64.5, 0.5)
        sound(session, 1501)
        assertEquals(audio.played.last().sound, minecraft("block.lava.extinguish"))
        assertEquals(particles.counts[minecraft("large_smoke")], 8)
        assertTrue(particles.spawns.all { it.position.y == 65.2 })
        particles.counts.clear(); particles.spawns.clear()
        sound(session, 1502)
        assertEquals(particles.counts[minecraft("smoke")], 5)
        assertTrue(particles.spawns.all { it.position.x in 0.2..0.8 && it.position.y in 64.2..64.8 && it.position.z in 0.2..0.8 })
        particles.counts.clear(); particles.spawns.clear()
        sound(session, 1503)
        assertEquals(particles.counts[minecraft("smoke")], 16)
        assertTrue(particles.spawns.all { it.position.x in 0.3125..0.6875 && it.position.y == 64.8125 })
    }

    fun `1504 dripstone`() {
        val session = util.session(DimensionProperties(minY = -64, height = 384))
        val (particles, audio) = util.setup(session)
        session.camera(0.5, 64.5, 0.5)
        val drip = util.state(session, "pointed_dripstone", BlockProperties.VERTICAL_DIRECTION to VerticalDirections.DOWN)
        session.world[BlockPosition(0, 64, 0)] = drip
        for (y in 65..73) session.world[BlockPosition(0, y, 0)] = drip
        session.block(BlockPosition(0, 75, 0), "water")
        sound(session, 1504)
        assertEquals(particles.counts[minecraft("dripping_dripstone_water")], 1)
        assertEquals(particles.spawns.last().position, Vec3d(0.375, 64.25, 0.375))
        assertEquals(audio.played.size, 0)
        particles.counts.clear(); particles.spawns.clear()
        session.block(BlockPosition(0, 75, 0), "oak_stairs", BlockProperties.WATERLOGGED to true)
        sound(session, 1504)
        assertEquals(particles.counts[minecraft("dripping_dripstone_water")], 1)
        particles.counts.clear(); particles.spawns.clear()
        session.world[BlockPosition(0, 74, 0)] = drip
        sound(session, 1504)
        assertEquals(particles.counts.size, 0)
        session.world[BlockPosition(0, 74, 0)] = null
        val spike = util.dripState("sulfur_spike")
        for (y in 64..73) session.world[BlockPosition(0, y, 0)] = spike
        sound(session, 1504)
        assertEquals(particles.counts[minecraft("dripping_dripstone_water")], 1)
        particles.counts.clear(); particles.spawns.clear()
        for (y in 64..73) session.world[BlockPosition(0, y, 0)] = drip
        session.world[BlockPosition(0, 75, 0)] = null
        sound(session, 1504)
        assertEquals(particles.counts[minecraft("dripping_dripstone_water")], 1)
        particles.counts.clear(); particles.spawns.clear()
        val icicle = util.dripState("icicle")
        for (y in 64..73) session.world[BlockPosition(0, y, 0)] = icicle
        session.block(BlockPosition(0, 75, 0), "water")
        sound(session, 1504)
        assertEquals(particles.spawns.last().position, Vec3d(0.5, 64.25, 0.5))
        particles.counts.clear(); particles.spawns.clear()
        for (y in 64..73) session.world[BlockPosition(0, y, 0)] = drip
        session.world[BlockPosition(0, 75, 0)] = null
        val environment = session.world.dimension.environment
        session.world.dimension = session.world.dimension.copy(environment = DimensionEnvironment(attributes = mapOf(EnvironmentAttributes.DEFAULT_DRIPSTONE_PARTICLE to AttributeModifier.Override(ConfiguredParticle(minecraft("ash"))))))
        sound(session, 1504)
        assertEquals(particles.counts[minecraft("ash")], 1)
        particles.counts.clear(); particles.spawns.clear()
        session.world.dimension = session.world.dimension.copy(environment = environment)
        session.block(BlockPosition(0, 75, 0), "lava", org.libreblock.data.registries.blocks.types.fluid.FluidBlock.LEVEL to 1)
        sound(session, 1504)
        assertEquals(particles.counts[minecraft("dripping_dripstone_lava")], 1)
        particles.counts.clear(); particles.spawns.clear()
        session.block(BlockPosition(0, 75, 0), "mud")
        sound(session, 1504)
        assertEquals(particles.counts[minecraft("dripping_dripstone_water")], 1)
        particles.counts.clear(); particles.spawns.clear()
        session.world.dimension = session.world.dimension.copy(environment = DimensionEnvironment.SHIPPED[DimensionEnvironment.NETHER]!!)
        sound(session, 1504)
        assertEquals(particles.counts[minecraft("dripping_dripstone_lava")], 1)
        particles.counts.clear(); particles.spawns.clear()
        session.world.dimension = session.world.dimension.copy(environment = environment)
        session.world[BlockPosition(0, 64, 0)] = util.state(session, "pointed_dripstone", BlockProperties.VERTICAL_DIRECTION to VerticalDirections.UP)
        sound(session, 1504)
        assertEquals(particles.counts.size, 0)
        val bad = util.state(session, "pointed_dripstone", BlockProperties.VERTICAL_DIRECTION to VerticalDirections.UP)
        session.world[BlockPosition(0, 64, 0)] = drip
        session.world[BlockPosition(0, 65, 0)] = bad
        sound(session, 1504)
        assertEquals(particles.counts.size, 0)
    }

    fun `a default dripstone particle keeps its block state`() {
        val session = util.session(DimensionProperties(minY = -64, height = 384))
        val (particles, _) = util.setup(session)
        session.camera(0.5, 64.5, 0.5)
        session.world[BlockPosition(0, 64, 0)] = util.state(session, "pointed_dripstone", BlockProperties.VERTICAL_DIRECTION to VerticalDirections.DOWN)
        val sand = session.registries.block[minecraft("sand")]!!.states.default
        val log = LevelEventTestUtil.state(session, "oak_log", BlockProperties.AXIS to Axes.X)
        for ((state, expected) in listOf("minecraft:sand" to sand, mapOf("id" to "minecraft:oak_log", "properties" to mapOf("axis" to "x")) to log)) {
            val data = mapOf("minecraft:visual/default_dripstone_particle" to mapOf("type" to "minecraft:falling_dust", "block_state" to state))
            session.world.dimension = session.world.dimension.copy(environment = DimensionProperties.deserialize(null, mapOf("attributes" to data)).environment)
            sound(session, 1504)
            val spawn = particles.spawns.last()
            assertEquals(spawn.type, minecraft("falling_dust"))
            assertEquals((spawn.data as BlockParticleData).blockState, expected)

            particles.spawns.clear()
            BlockEmitters.emit(AmbientEmit(session, BlockPosition(0, 64, 0), session.world[BlockPosition(0, 64, 0)], Scripted(0.01f)))
            assertEquals((particles.spawns.single().data as BlockParticleData).blockState, expected)
            particles.spawns.clear()
        }
    }

    fun `1504 dripstone biome attributes`() {
        val session = util.session(DimensionProperties(minY = -64, height = 384))
        val (particles, _) = util.setup(session)
        session.camera(0.5, 64.5, 0.5)
        val biome = Biome(minecraft("evaporating"), 0.5f, 0.5f, attributes = mapOf(EnvironmentAttributes.WATER_EVAPORATES to AttributeModifier.Override(true), EnvironmentAttributes.DEFAULT_DRIPSTONE_PARTICLE to AttributeModifier.Override(ConfiguredParticle(minecraft("ash")))))
        session.registries.biome.add(0, biome)
        session.world.initialize(1) { DummyBiomeSource(biome) }
        val drip = util.state(session, "pointed_dripstone", BlockProperties.VERTICAL_DIRECTION to VerticalDirections.DOWN)
        for (y in 64..73) session.world[BlockPosition(0, y, 0)] = drip
        session.block(BlockPosition(0, 75, 0), "mud")
        sound(session, 1504)
        assertEquals(particles.counts[minecraft("ash")], 1)
        particles.counts.clear(); particles.spawns.clear()
        session.block(BlockPosition(0, 75, 0), "water")
        sound(session, 1504)
        assertEquals(particles.counts[minecraft("dripping_dripstone_water")], 1)
    }

    fun `1504 root outside build height`() {
        val session = util.session(DimensionProperties(minY = -64, height = 384))
        val (particles, _) = util.setup(session)
        session.camera(0.5, 310.5, 0.5)
        val drip = util.state(session, "pointed_dripstone", BlockProperties.VERTICAL_DIRECTION to VerticalDirections.DOWN)
        for (y in 310..319) session.world[BlockPosition(0, y, 0)] = drip
        sound(session, 1504, BlockPosition(0, 310, 0))
        assertEquals(particles.counts[minecraft("dripping_dripstone_water")], 1)
        assertEquals(particles.spawns.last().position, Vec3d(0.375, 310.25, 0.375))
    }

    fun `1505 bone meal`() {
        val session = util.session()
        val (particles, audio) = util.setup(session)
        session.camera(0.5, 64.5, 0.5)
        for (x in -3..3) for (z in -3..3) session.block(BlockPosition(x, 63, z), "stone")
        session.block(BlockPosition(0, 64, 0), "water")
        sound(session, 1505, data = 3)
        assertEquals(audio.played.last().sound, minecraft("item.bone_meal.use"))
        assertEquals(particles.counts[minecraft("happy_villager")], 9)
        assertTrue(particles.spawns.all { it.position.x in -2.5..3.5 && it.position.y in 64.0..65.0 })
        particles.counts.clear(); particles.spawns.clear()
        for (x in -3..3) for (z in -3..3) session.block(BlockPosition(x, 64, z), "stone")
        session.block(BlockPosition(0, 64, 0), "grass_block")
        sound(session, 1505, data = 3)
        assertEquals(particles.counts[minecraft("happy_villager")], 9)
        assertTrue(particles.spawns.all { it.position.y in 65.0..66.0 })
        particles.counts.clear(); particles.spawns.clear()
        session.block(BlockPosition(0, 64, 0), "oak_sapling")
        sound(session, 1505, data = 2)
        assertEquals(particles.counts[minecraft("happy_villager")], 2)
        particles.counts.clear(); particles.spawns.clear()
        session.block(BlockPosition(0, 64, 0), "mangrove_leaves")
        session.world[BlockPosition(0, 63, 0)] = null
        sound(session, 1505, data = 2)
        assertTrue(particles.spawns.all { it.position.y in 63.0..64.0 })
        particles.counts.clear(); particles.spawns.clear()
        session.block(BlockPosition(0, 64, 0), "rooted_dirt")
        sound(session, 1505, data = 2)
        assertTrue(particles.spawns.all { it.position.y in 63.0..64.0 })
        particles.counts.clear(); particles.spawns.clear()
        session.block(BlockPosition(0, 64, 0), "stone")
        sound(session, 1505, data = 3)
        assertEquals(particles.counts.size, 0)
        session.block(BlockPosition(0, 64, 0), "water")
        sound(session, 1505, data = 0)
        assertEquals(particles.counts.size, 0)
        for (x in -3..3) for (z in -3..3) session.world[BlockPosition(x, 63, z)] = null
        sound(session, 1505, data = 3)
        assertEquals(particles.counts.size, 0)
        for (x in -3..3) for (z in -3..3) session.block(BlockPosition(x, 63, z), "stone")
        particles.counts.clear(); particles.spawns.clear()
        sound(session, 1505, data = -1431655765)
        assertEquals(particles.counts[minecraft("happy_villager")], 1)
        particles.counts.clear(); particles.spawns.clear()
        sound(session, 1505, data = 1431655765)
        assertEquals(particles.counts.size, 0)
        session.block(BlockPosition(0, 64, 0), "oak_stairs", BlockProperties.WATERLOGGED to true)
        sound(session, 1505, data = 3)
        assertEquals(particles.counts.size, 0)
    }

    fun `2000 and 2010 smoke directions`() {
        val session = util.session()
        val (particles, audio) = util.setup(session)
        session.camera(0.5, 64.5, 0.5)
        sound(session, 2000, data = 1)
        assertEquals(particles.counts[minecraft("smoke")], 10)
        assertTrue(particles.spawns.all { it.position.x == 0.5 && it.position.z == 0.5 && it.position.y in 64.86..65.36 })
        particles.counts.clear(); particles.spawns.clear()
        sound(session, 2000, data = -1)
        assertEquals(particles.counts[minecraft("smoke")], 10)
        particles.counts.clear(); particles.spawns.clear()
        sound(session, 2010, data = 1)
        assertEquals(particles.counts[minecraft("white_smoke")], 10)
        assertEquals(audio.played.size, 0)
    }

    fun `2001 block destroyed`() {
        val session = util.session()
        val (particles, audio) = util.setup(session)
        util.soundSets(session, "anvil" to mapOf("volume" to 0.3f, "break_sound" to "minecraft:block.anvil.break"), "fire" to mapOf("break_sound" to "minecraft:block.fire.extinguish"))
        sound(session, 2001, data = 0)
        assertEquals(particles.counts.size, 0)
        val anvil = util.state(session, "anvil")
        sound(session, 2001, data = util.stateId(session, anvil))
        assertEquals(audio.played.last().sound, minecraft("block.anvil.break"))
        assertEquals(audio.played.last().volume, 0.65f)
        assertEquals(audio.played.last().pitch, 0.8f)
        assertEquals(audio.played.last().delay, 0)
        assertTrue(particles.counts[minecraft("block")]!! > 0)
        particles.counts.clear(); particles.spawns.clear()
        val water = util.state(session, "water")
        val played = audio.played.size
        sound(session, 2001, data = util.stateId(session, water))
        assertEquals(particles.counts.size, 0)
        assertEquals(audio.played.size, played)
        val fire = util.state(session, "fire")
        sound(session, 2001, data = util.stateId(session, fire))
        assertEquals(particles.counts.size, 0)
        assertEquals(audio.played.last().sound, minecraft("block.fire.extinguish"))
        assertEquals(audio.played.last().volume, 1.0f)
        assertEquals(audio.played.last().pitch, 0.8f)
    }

    fun `2002 and 2007 potions`() {
        val session = util.session()
        val (particles, audio) = util.setup(session)
        session.camera(0.5, 64.5, 0.5)
        sound(session, 2002, data = 8364543)
        assertEquals(particles.counts[minecraft("item")], 8)
        assertEquals(particles.counts[minecraft("effect")], 100)
        assertEquals(audio.played.size, 0)
        particles.counts.clear(); particles.spawns.clear()
        sound(session, 2007, data = 8364543)
        assertEquals(particles.counts[minecraft("item")], 8)
        assertEquals(particles.counts[minecraft("instant_effect")], 100)
    }

    fun `2002 and 2007 colour the potion particles by data times brightness`() {
        val session = util.session()
        val (particles, _) = util.setup(session)
        session.camera(0.5, 64.5, 0.5)
        util.setRandom(session, Constant(0, 0.5))
        for (id in intArrayOf(2002, 2007)) {
            particles.spawns.clear()
            sound(session, id, data = 0xFFF82423.toInt())
            val effect = particles.spawns.first { it.type != minecraft("item") }
            val particle = object : BillboardParticle(session, 0.0, 0.0, 0.0) {}
            effect.configure!!.invoke(particle)
            assertEquals(particle.red, 248 / 255.0f * 0.875f, 1.0e-6f)
            assertEquals(particle.green, 36 / 255.0f * 0.875f, 1.0e-6f)
            assertEquals(particle.blue, 35 / 255.0f * 0.875f, 1.0e-6f)
        }
    }

    fun `2003 ender eye`() {
        val session = util.session()
        val (particles, audio) = util.setup(session)
        session.camera(0.5, 64.5, 0.5)
        sound(session, 2003)
        assertEquals(particles.counts[minecraft("item")], 8)
        assertEquals(particles.counts[minecraft("portal")], 80)
        assertEquals(particles.spawns.first { it.type == minecraft("portal") }.position, Vec3d(5.5, 63.6, 0.5))
        assertEquals(audio.played.size, 0)
    }

    fun `2004 smoke and flame`() {
        val session = util.session()
        val (particles, _) = util.setup(session)
        session.camera(0.5, 64.5, 0.5)
        sound(session, 2004)
        assertEquals(particles.counts[minecraft("smoke")], 20)
        assertEquals(particles.counts[minecraft("flame")], 20)
        for (i in 0 until 20) assertEquals(particles.spawns[i * 2].position, particles.spawns[i * 2 + 1].position)
    }

    fun `2006 dragon breath`() {
        val session = util.session()
        val (particles, audio) = util.setup(session)
        session.camera(0.5, 64.5, 0.5)
        sound(session, 2006)
        assertEquals(particles.counts[minecraft("dragon_breath")], 200)
        assertEquals(audio.played.size, 0)
        particles.counts.clear(); particles.spawns.clear()
        sound(session, 2006, data = 1)
        assertEquals(particles.counts[minecraft("dragon_breath")], 200)
        assertEquals(audio.played.last().sound, minecraft("entity.dragon_fireball.explode"))
        assertEquals(audio.played.last().category, SoundCategories.HOSTILE)
    }

    fun `2006 angle is a single-precision product`() {
        val session = util.session()
        val (particles, _) = util.setup(session)
        session.camera(0.5, 64.5, 0.5)
        util.setRandom(session, Scripted(0.25f, 0.00873565673828125f))
        sound(session, 2006)
        val angle = 0.05488775297999382
        assertEquals(particles.spawns.first().velocity.x, SineTable.cos(angle).toDouble())
        assertEquals(particles.spawns.first().velocity.z, SineTable.sin(angle).toDouble())
    }

    fun `2008 and 2009`() {
        val session = util.session()
        val (particles, _) = util.setup(session)
        session.camera(0.5, 64.5, 0.5)
        sound(session, 2008)
        assertEquals(particles.counts[minecraft("explosion")], 1)
        assertEquals(particles.spawns.last().position, Vec3d(0.5, 64.5, 0.5))
        particles.counts.clear(); particles.spawns.clear()
        sound(session, 2009)
        assertEquals(particles.counts[minecraft("cloud")], 8)
        particles.counts.clear(); particles.spawns.clear()
        session.camera(0.5, 64.5, 100.5)
        sound(session, 2009)
        assertEquals(particles.counts.size, 0)
        particles.counts.clear(); particles.spawns.clear()
        session.camera(0.5, 64.5, 0.5)
        session.profiles.particle.status = ParticleStatuses.MINIMAL
        sound(session, 2009)
        assertEquals(particles.counts.size, 0)
        session.profiles.particle.status = ParticleStatuses.ALL
        particles.counts.clear()
        session.camera(0.5, 64.5, 100.5)
        session.profiles.particle.status = ParticleStatuses.MINIMAL
        sound(session, 2008)
        assertEquals(particles.counts[minecraft("explosion")], 1)
    }

    fun `2011 and 2012 happy villager`() {
        val session = util.session()
        val (particles, _) = util.setup(session)
        session.camera(0.5, 64.5, 0.5)
        util.setRandom(session, Scripted(0.0, 0.0, 0.0, 0.25, 0.5, 0.75))
        sound(session, 2011, data = 1)
        assertEquals(particles.spawns.single().position, Vec3d(0.25, 64.5, 0.75))
        assertEquals(particles.spawns.single().velocity, Vec3d.EMPTY)
        particles.counts.clear(); particles.spawns.clear()
        sound(session, 2011, data = 0)
        assertEquals(particles.counts.size, 0)
        particles.counts.clear()
        session.block(BlockPosition(0, 64, 0), "water")
        util.setRandom(session, Scripted(0.0, 0.0, 0.0, 0.5, 0.0, 0.5, 0.0, 0.0, 0.0, 0.5, 0.5, 0.5, 0.0, 0.0, 0.0, 0.5, 0.5, 0.5, 0.0, 0.0, 0.0, 0.5, 0.5, 0.5, 0.0, 0.0, 0.0, 0.5, 0.5, 0.5))
        sound(session, 2011, data = 5)
        assertEquals(particles.counts[minecraft("happy_villager")], 1)
        assertTrue(particles.spawns.single().position.y.isNaN())
        particles.counts.clear()
        session.world[BlockPosition(0, 64, 0)] = null
        sound(session, 2011, data = 5)
        assertEquals(particles.counts[minecraft("happy_villager")], 5)
    }

    fun `happy villager height is one for air variants`() {
        for (variant in listOf("cave_air", "void_air")) {
            val session = util.session()
            val (particles, _) = util.setup(session)
            session.camera(0.5, 64.5, 0.5)
            session.block(BlockPosition(1, 64, 0), "stone")
            session.block(BlockPosition(0, 64, 0), variant)
            for (id in listOf(2011, 2012)) {
                particles.counts.clear(); particles.spawns.clear()
                util.setRandom(session, Scripted(0.0, 0.0, 0.0, 0.25, 0.5, 0.75))
                sound(session, id, data = 1)
                assertEquals(particles.spawns.single().position, Vec3d(0.25, 64.5, 0.75), "$variant $id")
            }
            particles.counts.clear(); particles.spawns.clear()
            session.block(BlockPosition(1, 63, 0), "stone")
            session.block(BlockPosition(0, 63, 0), variant)
            session.block(BlockPosition(0, 64, 0), "mangrove_leaves")
            sound(session, 1505, data = 2)
            assertEquals(particles.counts[minecraft("happy_villager")], 2, variant)
            assertTrue(particles.spawns.all { it.position.y in 63.0..64.0 }, variant)
        }
    }

    fun `2013 dust pillar`() {
        val session = util.session()
        val (particles, _) = util.setup(session)
        session.camera(0.5, 64.5, 0.5)
        session.block(BlockPosition(0, 64, 0), "stone")
        sound(session, 2013, data = 750)
        assertEquals(particles.counts[minecraft("dust_pillar")], 750)
        assertTrue(particles.spawns.all { it.position.y == 65.0 })
        particles.counts.clear(); particles.spawns.clear()
        sound(session, 2013, data = 0)
        assertEquals(particles.counts.size, 0)
        particles.recordLimit = 0
        session.world[BlockPosition(0, 64, 0)] = null
        session.profiles.particle.status = ParticleStatuses.DECREASED
        sound(session, 2013, data = 3)
        assertEquals(particles.counts.size, 0)
        session.profiles.particle.status = ParticleStatuses.ALL
        session.block(BlockPosition(0, 64, 0), "stone")
        sound(session, 2013, data = 16777214)
        assertEquals(particles.counts[minecraft("dust_pillar")], 5592405 + 11184809)
        particles.counts.clear()
        sound(session, 2013, data = 16777225)
        assertEquals(particles.counts[minecraft("dust_pillar")], 5592408 + 11184816)
    }

    fun `2013 dust pillar terminates on large counts`() {
        val session = util.session()
        val (particles, _) = util.setup(session)
        session.camera(0.5, 64.5, 0.5)
        val expectedLoops = 8388609 + 16777218
        var draws = 0
        util.setRandom(session, object : Random() {
            override fun nextGaussian(): Double {
                if (++draws > expectedLoops * 5) throw AssertionError("dust pillar loops do not terminate")
                return 0.0
            }
        })
        sound(session, 2013, data = 25165826)
        assertEquals(draws, expectedLoops * 5)
        assertEquals(particles.counts.size, 0)
    }

    fun `2013 draws five normals with widened single-precision factors`() {
        val session = util.session()
        val (particles, _) = util.setup(session)
        session.camera(0.5, 64.5, 0.5)
        session.block(BlockPosition(0, 64, 0), "stone")
        util.setRandom(session, Scripted(0.1, 0.2, 0.3, 0.4, 0.5, 0.1, 0.2, 0.3, 0.4, 0.5))
        sound(session, 2013, data = 1)
        assertEquals(particles.spawns.size, 2)
        assertEquals(particles.spawns[0].position, Vec3d(0.55, 65.0, 0.6))
        assertEquals(particles.spawns[0].velocity, Vec3d(0.06000000089406967, 0.0800000011920929, 0.10000000149011612))
        util.assertNear(4.05, particles.spawns[1].position.x)
        util.assertNear(0.6, particles.spawns[1].position.z)
        assertEquals(particles.spawns[1].velocity.x, 0.05000000074505806 * 0.3)
    }

    fun `2014 destroy particles and shapes`() {
        val session = util.session()
        val (particles, audio) = util.setup(session)
        val stone = util.state(session, "stone")
        sound(session, 2014, data = util.stateId(session, stone))
        assertEquals(particles.counts[minecraft("block")], 64)
        assertEquals(particles.spawns.first().position, Vec3d(0.125, 64.125, 0.125))
        assertEquals(particles.spawns.first().velocity, Vec3d(-0.375, -0.375, -0.375))
        assertEquals(particles.spawns.last().position, Vec3d(0.875, 64.875, 0.875))
        assertEquals(audio.played.size, 0)
        particles.counts.clear(); particles.spawns.clear()
        sound(session, 2014, data = 999999)
        assertEquals(particles.counts.size, 0)
        val fire = util.state(session, "fire")
        sound(session, 2014, data = util.stateId(session, fire))
        assertEquals(particles.counts.size, 0)
        val fence = util.state(session, "oak_fence")
        particles.counts.clear()
        sound(session, 2014, data = util.stateId(session, fence))
        assertTrue(particles.counts[minecraft("block")]!! > 0)
    }

    fun `2015 to 2018 portal teleports`() {
        val session = util.session()
        val (particles, _) = util.setup(session)
        session.camera(0.5, 64.5, 0.5)
        sound(session, 2015, data = 1116691)
        assertEquals(particles.counts[minecraft("portal")], 128)
        particles.counts.clear()
        sound(session, 2016, data = 657417)
        assertEquals(particles.counts[minecraft("portal")], 128)
        particles.counts.clear()
        sound(session, 2017, data = 8421504)
        assertEquals(particles.counts[minecraft("portal")], 128)
        particles.counts.clear(); particles.spawns.clear()
        util.setRandom(session, Scripted(0.5, 0.75f, 0.25f, 0.5f, 0.25, 0.5, 0.75))
        sound(session, 2018, data = 8355711)
        val first = particles.spawns.first()
        assertEquals(first.position, Vec3d(-0.30000001192092896, 65.45000004768372, 0.30000001192092896))
        assertEquals(first.velocity, Vec3d(0.05000000074505806, -0.05000000074505806, 0.0))
    }

    fun `2019 and 2020 block faces`() {
        val session = util.session()
        val (particles, audio) = util.setup(session)
        util.soundSets(session, "stone" to mapOf("hit_sound" to "minecraft:block.stone.hit"), "fire" to mapOf("hit_sound" to "minecraft:block.wool.hit"))
        session.block(BlockPosition(0, 64, 0), "stone")
        util.setRandom(session, Constant(0, 0.5))
        sound(session, 2019, data = 1)
        val first = particles.spawns.single()
        assertTrue(first.position.x in 0.10000000149011612..0.8999999985098839)
        assertEquals(first.position.y, 65.100000001490116)
        assertEquals(first.data.toString().contains("stone"), true)
        assertEquals(first.velocity, Vec3d.EMPTY)
        assertEquals(audio.played.size, 0)
        particles.counts.clear(); particles.spawns.clear()
        sound(session, 2020, data = 1)
        assertEquals(audio.played.last().sound, minecraft("block.stone.hit"))
        assertEquals(audio.played.last().volume, 0.25f)
        assertEquals(audio.played.last().pitch, 0.5f)
        assertEquals(particles.counts[minecraft("block")], 1)
        particles.counts.clear(); particles.spawns.clear()
        sound(session, 2019, data = 6)
        assertEquals(particles.spawns.single().position.x, 1.1000000014901161)
        particles.counts.clear(); particles.spawns.clear()
        sound(session, 2020, data = 0)
        assertEquals(particles.spawns.single().position.y, 63.899999998509884)
        particles.counts.clear()
        session.world[BlockPosition(0, 64, 0)] = null
        sound(session, 2019, data = 1)
        sound(session, 2020, data = 1)
        assertEquals(particles.counts.size, 0)
        val fire = util.state(session, "fire")
        session.world[BlockPosition(0, 64, 0)] = fire
        sound(session, 2019, data = 1)
        assertEquals(particles.counts.size, 0)
        sound(session, 2020, data = 1)
        assertEquals(audio.played.last().sound, minecraft("block.wool.hit"))
        assertEquals(particles.counts.size, 0)
    }

    fun `2020 hit sound draws no seed`() {
        val session = util.session()
        val (_, audio) = util.setup(session)
        util.soundSets(session, "stone" to mapOf("hit_sound" to "minecraft:block.stone.hit"))
        session.block(BlockPosition(0, 64, 0), "stone")
        util.setRandom(session, Scripted(0.5, 0.5, 0.5))
        sound(session, 2020, data = 1)
        assertEquals(audio.played.single().sound, minecraft("block.stone.hit"))
        assertNull(audio.played.single().seed)
    }

    fun `3000 end gateway`() {
        val session = util.session()
        val (particles, audio) = util.setup(session)
        session.camera(0.5, 64.5, 0.5)
        util.setRandom(session, Scripted(0.5f, 0.5f, 3L))
        sound(session, 3000)
        assertEquals(particles.counts[minecraft("explosion_emitter")], 1)
        assertEquals(audio.played.last().sound, minecraft("block.end_gateway.spawn"))
        assertEquals(audio.played.last().volume, 10.0f)
        assertEquals(audio.played.last().pitch, 0.7f)
        particles.counts.clear()
        session.profiles.particle.status = ParticleStatuses.MINIMAL
        util.setRandom(session, Scripted(0, 0, 0.5f, 0.5f, 3L))
        sound(session, 3000)
        assertEquals(particles.counts[minecraft("explosion_emitter")], 1)
    }

    fun `3001 growl`() {
        val session = util.session()
        val (_, audio) = util.setup(session)
        sound(session, 3001)
        assertEquals(audio.played.last().sound, minecraft("entity.ender_dragon.growl"))
        assertEquals(audio.played.last().volume, 64.0f)
        assertTrue(audio.played.last().pitch in 0.8f..1.1f)
    }

    fun `3002 electric spark`() {
        val session = util.session()
        val (particles, _) = util.setup(session)
        session.camera(0.5, 64.5, 0.5)
        util.setRandom(session, Scripted(0, 0.25, 0.5, 0.75, 0.5))
        sound(session, 3002, data = 0)
        assertEquals(particles.counts[minecraft("electric_spark")], 10)
        assertEquals(particles.spawns.first().position, Vec3d(0.25, 64.5, 0.5625))
        assertEquals(particles.spawns.first().velocity, Vec3d.EMPTY)
        particles.counts.clear(); particles.spawns.clear()
        sound(session, 3002, data = 1)
        assertTrue(particles.spawns.all { it.position.x != 0.5 || it.position.z != 0.5 })
        particles.counts.clear()
        sound(session, 3002, data = 9)
        assertTrue(particles.counts[minecraft("electric_spark")]!! in 18..30)
    }

    fun `3003 to 3005 face wax`() {
        val session = util.session()
        val (particles, _) = util.setup(session)
        session.camera(0.5, 64.5, 0.5)
        util.setRandom(session, Constant(0, 0.5))
        sound(session, 3003)
        assertEquals(particles.counts[minecraft("wax_on")], 18)
        assertEquals(particles.spawns[0].position, Vec3d(0.5, 63.95, 0.5))
        assertEquals(particles.spawns[3].position, Vec3d(0.5, 65.05, 0.5))
        util.assertNear(-0.050000000000000044, particles.spawns[6].position.z)
        assertEquals(particles.spawns[9].position, Vec3d(0.5, 64.5, 1.05))
        util.assertNear(-0.050000000000000044, particles.spawns[12].position.x)
        util.assertNear(64.5, particles.spawns[12].position.y)
        util.assertNear(0.5, particles.spawns[12].position.z)
        assertEquals(particles.spawns[15].position, Vec3d(1.05, 64.5, 0.5))
        assertTrue(particles.spawns.all { it.velocity == Vec3d.EMPTY })
        particles.counts.clear()
        sound(session, 3004)
        assertEquals(particles.counts[minecraft("wax_off")], 18)
        particles.counts.clear()
        sound(session, 3005)
        assertEquals(particles.counts[minecraft("scrape")], 18)
    }

    fun `3006 sculk charge`() {
        val session = util.session()
        val (particles, audio) = util.setup(session)
        session.camera(0.5, 64.5, 0.5)
        util.setRandom(session, Scripted(0.25f, 0.5f, 0.5f, 7L, 1, 0.5, 0.5, 0.5, 0.5, 0.5, 1, 0.5, 0.5, 0.5, 0.5, 0.5, 1, 0.5, 0.5, 0.5, 0.5, 0.5, 1, 0.5, 0.5, 0.5, 0.5, 0.5, 1, 0.5, 0.5, 0.5, 0.5, 0.5, 1, 0.5, 0.5, 0.5, 0.5, 0.5))
        sound(session, 3006, data = 64)
        assertEquals(audio.played.last().sound, minecraft("block.sculk.charge"))
        assertEquals(audio.played.last().volume, 0.15f + 0.02f * 0.5f)
        assertEquals(audio.played.last().pitch, 0.4f + 0.3f * 0.5f)
        assertEquals(particles.counts[minecraft("sculk_charge")], 6)
        assertEquals(particles.spawns[0].position, Vec3d(0.5, 63.85, 0.5))
        assertEquals(particles.spawns[1].position, Vec3d(0.5, 65.15, 0.5))
        particles.counts.clear(); particles.spawns.clear(); audio.played.clear()
        util.setRandom(session, Scripted(0.25f, 0.5f, 0.5f, 7L, 1, 0.5, 0.5, 0.5, 0.5, 0.5))
        sound(session, 3006, data = 65)
        assertEquals(particles.spawns.single().position, Vec3d(0.5, 64.15, 0.5))
        particles.counts.clear(); particles.spawns.clear(); audio.played.clear()
        util.setRandom(session, Scripted(0.25f, 0.5f, 0.5f, 7L, 1, 0.5, 0.5, 0.5, 0.5, 0.5))
        sound(session, 3006, data = 66)
        assertEquals(particles.spawns.single().position, Vec3d(0.5, 64.85, 0.5))
        particles.counts.clear(); particles.spawns.clear(); audio.played.clear()
        util.setRandom(session, Scripted(0.25f, 0.5f, 0.5f, 7L, 1, 0.5, 0.5, 0.5, 0.5, 0.5))
        sound(session, 3006, data = 68)
        util.assertNear(0.5, particles.spawns.single().position.x)
        util.assertNear(64.5, particles.spawns.single().position.y)
        util.assertNear(0.15000000000000002, particles.spawns.single().position.z)
        particles.counts.clear(); particles.spawns.clear(); audio.played.clear()
        session.block(BlockPosition(0, 64, 0), "stone")
        sound(session, 3006, data = 0)
        assertEquals(particles.counts[minecraft("sculk_charge_pop")], 40)
        assertEquals(audio.played.last().volume, 1.0f)
        particles.counts.clear(); particles.spawns.clear(); audio.played.clear()
        util.setRandom(session, Constant(1, 0.5))
        sound(session, 3006, data = 64)
        assertEquals(audio.played.size, 0)
        assertEquals(particles.counts[minecraft("sculk_charge")], 6)
        assertEquals(particles.spawns[0].position, Vec3d(0.5, 63.85, 0.5))
    }

    fun `3006 pop on a shulker box follows its lid`() {
        val session = util.session()
        val (particles, _) = util.setup(session)
        session.camera(0.5, 64.5, 0.5)
        val position = BlockPosition(0, 64, 0)
        session.block(position, "shulker_box")
        sound(session, 3006, data = 0)
        assertEquals(particles.counts[minecraft("sculk_charge_pop")], 40)
        particles.counts.clear()
        val entity = session.world.getBlockEntity(position) as ShulkerBoxBlockEntity
        entity.apply { setBlockActionData(1, 1); tick() }
        sound(session, 3006, data = 0)
        assertEquals(particles.counts[minecraft("sculk_charge_pop")], 20)
        particles.counts.clear()
        entity.setBlockActionData(1, 0)
        entity.tick()
        assertEquals(entity.status, ShulkerBoxBlockEntity.Status.CLOSED)
        sound(session, 3006, data = 0)
        assertEquals(particles.counts[minecraft("sculk_charge_pop")], 40)
    }

    fun `2019 uses the top of an open shulker box`() {
        val session = util.session()
        val (particles, _) = util.setup(session)
        val position = BlockPosition(0, 64, 0)
        session.camera(0.5, 64.5, 0.5)
        session.block(position, "shulker_box", BlockProperties.FACING to Directions.UP)
        val entity = session.world.getBlockEntity(position) as ShulkerBoxBlockEntity
        entity.setBlockActionData(1, 1)
        repeat(10) { entity.tick() }
        util.setRandom(session, Constant(0, 0.5))
        sound(session, 2019, data = Directions.O_UP)
        assertEquals(particles.spawns.single().position, Vec3d(0.5, 65.60000000149012, 0.5))
    }

    fun `2014 shifts destroy particles toward an open shulker lid`() {
        val session = util.session()
        val (particles, _) = util.setup(session)
        val position = BlockPosition(0, 64, 0)
        val state = util.state(session, "shulker_box", BlockProperties.FACING to Directions.DOWN)
        session.world[position] = state
        val entity = session.world.getBlockEntity(position) as ShulkerBoxBlockEntity
        entity.setBlockActionData(1, 1)
        repeat(10) { entity.tick() }
        sound(session, 2014, data = util.stateId(session, state))
        assertEquals(particles.spawns.size, 64)
        assertEquals(particles.spawns.first().position, Vec3d(0.125, 63.625, 0.125))
    }

    fun `3006 fallback spread is a single-precision product`() {
        val session = util.session()
        val (particles, _) = util.setup(session)
        session.camera(0.5, 64.5, 0.5)
        session.block(BlockPosition(0, 64, 0), "stone")
        util.setRandom(session, Scripted(7L, 0.75f, 0.75f, 0.75f))
        sound(session, 3006, data = 0)
        assertEquals(particles.spawns.first().position.x, 0.7249999940395355)
        assertEquals(particles.spawns.first().velocity.x, 0.03500000014901161)
    }

    fun `3007 shriek`() {
        val session = util.session()
        val (particles, audio) = util.setup(session)
        session.camera(0.5, 64.5, 0.5)
        sound(session, 3007)
        assertEquals(particles.counts[minecraft("shriek")], 10)
        assertEquals(audio.played.last().sound, minecraft("block.sculk_shrieker.shriek"))
        particles.counts.clear(); audio.played.clear()
        session.block(BlockPosition(0, 64, 0), "sculk_shrieker", BlockProperties.WATERLOGGED to true)
        sound(session, 3007)
        assertEquals(particles.counts[minecraft("shriek")], 10)
        assertEquals(audio.played.size, 0)
    }

    fun `3008 brush`() {
        val session = util.session()
        val (particles, audio) = util.setup(session)
        val sand = util.state(session, "suspicious_sand")
        sound(session, 3008, data = util.stateId(session, sand))
        assertEquals(audio.played.last().sound, minecraft("item.brush.brushing.sand"))
        assertTrue(particles.counts[minecraft("block")]!! > 0)
        particles.counts.clear(); audio.played.clear()
        val gravel = util.state(session, "suspicious_gravel")
        sound(session, 3008, data = util.stateId(session, gravel))
        assertEquals(audio.played.last().sound, minecraft("item.brush.brushing.gravel"))
        particles.counts.clear(); audio.played.clear()
        val stone = util.state(session, "stone")
        sound(session, 3008, data = util.stateId(session, stone))
        assertEquals(audio.played.size, 0)
        assertEquals(particles.counts[minecraft("block")], 64)
        particles.counts.clear()
        sound(session, 3008, data = 999999)
        assertEquals(particles.counts.size, 0)
        val fire = util.state(session, "fire")
        sound(session, 3008, data = util.stateId(session, fire))
        assertEquals(particles.counts.size, 0)
    }

    fun `3009 egg crack`() {
        val session = util.session()
        val (particles, _) = util.setup(session)
        session.camera(0.5, 64.5, 0.5)
        sound(session, 3009)
        assertTrue(particles.counts[minecraft("egg_crack")]!! in 18..36)
        particles.counts.clear()
        sound(session, 3009, data = 7)
        assertTrue(particles.counts[minecraft("egg_crack")]!! in 18..36)
    }

    fun `3011 3012 and 3021 trial spawn particles`() {
        val session = util.session()
        val (particles, audio) = util.setup(session)
        session.camera(0.5, 64.5, 0.5)
        sound(session, 3011, data = -1)
        assertEquals(particles.counts[minecraft("smoke")], 20)
        assertEquals(particles.counts[minecraft("flame")], 20)
        assertEquals(audio.played.size, 0)
        particles.counts.clear(); audio.played.clear()
        sound(session, 3012, data = 1)
        assertEquals(particles.counts[minecraft("smoke")], 20)
        assertEquals(particles.counts[minecraft("soul_fire_flame")], 20)
        assertEquals(audio.played.last().sound, minecraft("block.trial_spawner.spawn_mob"))
        assertEquals(audio.played.last().delay, 0)
        particles.counts.clear(); audio.played.clear()
        sound(session, 3021, data = 0)
        assertEquals(particles.counts[minecraft("smoke")], 20)
        assertEquals(particles.counts[minecraft("flame")], 20)
        assertEquals(audio.played.last().sound, minecraft("block.trial_spawner.spawn_item"))
        particles.counts.clear(); audio.played.clear()
        assertThrows(IllegalStateException::class.java) { sound(session, 3011, data = 2) }
        assertEquals(audio.played.size, 0)
        assertThrows(IllegalStateException::class.java) { sound(session, 3012, data = 2) }
        assertEquals(audio.played.single().sound, minecraft("block.trial_spawner.spawn_mob"))
        assertThrows(IllegalStateException::class.java) { sound(session, 3021, data = 2) }
        assertEquals(audio.played.last().sound, minecraft("block.trial_spawner.spawn_item"))
        assertEquals(particles.counts.size, 0)
    }

    fun `3013 and 3019 trial detection`() {
        val session = util.session()
        val (particles, audio) = util.setup(session)
        session.camera(30.5, 64.5, 0.5)
        util.setRandom(session, Scripted(0.5f, 0.5f, 7L, 0.75f, 0.25f, 0.5f))
        sound(session, 3013, data = 0)
        assertEquals(particles.counts[minecraft("trial_spawner_detection")], 30)
        assertEquals(audio.played.last().sound, minecraft("block.trial_spawner.detect_player"))
        assertEquals(audio.played.last().volume, 1.0f)
        assertEquals(audio.played.last().pitch, 1.0f)
        assertEquals(audio.played.last().position, Vec3d(0.5, 64.5, 0.5))
        assertEquals(audio.played.last().delay, 15)
        assertEquals(particles.spawns.first().position, Vec3d(0.825, 64.5, 0.175))
        assertEquals(LevelEventHandler.trialDetectionCount(5), 55)
        assertEquals(LevelEventHandler.trialDetectionCount(-5), 5)
        assertEquals(LevelEventHandler.trialDetectionCount(-6), 0)
        assertEquals(LevelEventHandler.trialDetectionCount(11), 80)
        assertEquals(LevelEventHandler.trialDetectionCount(-858993458), 36)
        assertEquals(LevelEventHandler.trialDetectionCount(-500000000), 1794967326)
        particles.counts.clear(); particles.spawns.clear()
        sound(session, 3019, data = -5)
        assertEquals(particles.counts[minecraft("trial_spawner_detection_ominous")], 5)
        assertTrue(particles.spawns.all { it.position.y in 64.1..64.9 })
    }

    fun `3014 and 3017 trial eject`() {
        val session = util.session()
        val (particles, audio) = util.setup(session)
        session.camera(0.5, 64.5, 0.5)
        sound(session, 3014)
        assertEquals(particles.counts[minecraft("small_flame")], 20)
        assertEquals(particles.counts[minecraft("smoke")], 20)
        assertTrue(particles.spawns.all { it.position.x in 0.4..0.6 && it.position.y in 64.4..64.6 })
        assertEquals(audio.played.last().sound, minecraft("block.trial_spawner.eject_item"))
        particles.counts.clear(); audio.played.clear()
        sound(session, 3017)
        assertEquals(particles.counts[minecraft("small_flame")], 20)
        assertEquals(particles.counts[minecraft("smoke")], 20)
        assertEquals(audio.played.size, 0)
    }

    fun `3015 vault`() {
        val session = util.session()
        val (particles, audio) = util.setup(session)
        session.camera(0.5, 64.5, 0.5)
        val vaultPosition = BlockPosition(0, 64, 0)
        val vaultState = LevelEventTestUtil.customState("vault", BlockProperties.FACING to Directions.NORTH)
        session.world[vaultPosition] = vaultState
        val section = session.world.chunks[vaultPosition.chunkPosition]!!.get(vaultPosition.sectionHeight)!!
        val vault = org.libreblock.data.entities.block.vault.VaultBlockEntity(session, vaultPosition, vaultState)
        section.entities[vaultPosition.inSectionPosition] = vault
        val player = session.player
        player.forceTeleport(Vec3d(3.5, 64.0, 0.5))
        session.world.entities.add(null, player.uuid, player)
        vault.shared = org.libreblock.data.entities.block.vault.VaultBlockEntity.Shared(null, linkedSetOf(player.uuid), 4.5)
        util.setRandom(session, Constant(0, 0.5))
        sound(session, 3015)
        assertEquals(particles.counts[minecraft("vault_connection")], 2)
        assertEquals(particles.counts[minecraft("smoke")], 20)
        assertEquals(particles.counts[minecraft("small_flame")], 20)
        assertEquals(audio.played.last().sound, minecraft("block.vault.activate"))
        assertEquals(particles.spawns.first().position, Vec3d(0.5, 65.75, 0.0))
        assertEquals(particles.spawns.first().velocity, Vec3d(3.0, -0.8500000238418579, 0.5))
        particles.counts.clear(); particles.spawns.clear(); audio.played.clear()
        vault.shared = org.libreblock.data.entities.block.vault.VaultBlockEntity.Shared(null, linkedSetOf(UUID.randomUUID()), 4.5)
        sound(session, 3015)
        assertEquals(particles.counts[minecraft("vault_connection")], null)
        assertEquals(particles.counts[minecraft("smoke")], 20)
        assertEquals(audio.played.last().sound, minecraft("block.vault.activate"))
        particles.counts.clear(); particles.spawns.clear(); audio.played.clear()
        player.forceTeleport(Vec3d(3.5, 63.1, 0.5))
        vault.shared = org.libreblock.data.entities.block.vault.VaultBlockEntity.Shared(null, linkedSetOf(player.uuid), 4.5)
        sound(session, 3015)
        assertEquals(particles.spawns.first().velocity.y, -1.7500000238418565)
        particles.counts.clear(); audio.played.clear()
        player.forceTeleport(Vec3d(65536.5, 64.0, 0.5))
        sound(session, 3015)
        assertEquals(particles.counts[minecraft("vault_connection")], null)
        particles.counts.clear(); audio.played.clear()
        player.forceTeleport(Vec3d(0.5, 64.5, 0.5))
        val parrot = util.parrot(session, Vec3d(1.5, 64.0, 0.5))
        vault.shared = org.libreblock.data.entities.block.vault.VaultBlockEntity.Shared(null, linkedSetOf(parrot.uuid!!), 4.5)
        sound(session, 3015)
        assertEquals(particles.counts[minecraft("vault_connection")], null)
        assertEquals(particles.counts[minecraft("smoke")], 20)
        particles.counts.clear(); audio.played.clear()
        val bare = BlockPosition(0, 64, 2)
        session.block(bare, "vault")
        section.entities[bare.inSectionPosition] = null
        sound(session, 3015, bare)
        assertEquals(particles.counts.size, 0)
        assertEquals(audio.played.size, 0)
        assertNull(session.world.getBlockEntityOrNull(bare))
        session.world[BlockPosition(0, 64, 0)] = null
        sound(session, 3015)
        assertEquals(particles.counts.size, 0)
        assertEquals(audio.played.size, 0)
    }

    fun `3016 vault deactivate`() {
        val session = util.session()
        val (particles, audio) = util.setup(session)
        session.camera(0.5, 64.5, 0.5)
        util.setRandom(session, Scripted(0.25, 0.5, 0.5, 0.0, 0.0, 0.0, 0.25, 0.5, 0.5, 0.0, 0.0, 0.0, 0.25, 0.5, 0.5, 0.0, 0.0, 0.0, 0.25, 0.5, 0.5, 0.0, 0.0, 0.0, 0.25, 0.5, 0.5, 0.0, 0.0, 0.0, 0.25, 0.5, 0.5, 0.0, 0.0, 0.0, 0.25, 0.5, 0.5, 0.0, 0.0, 0.0, 0.25, 0.5, 0.5, 0.0, 0.0, 0.0, 0.25, 0.5, 0.5, 0.0, 0.0, 0.0, 0.25, 0.5, 0.5, 0.0, 0.0, 0.0, 0.25, 0.5, 0.5, 0.0, 0.0, 0.0, 0.25, 0.5, 0.5, 0.0, 0.0, 0.0, 0.25, 0.5, 0.5, 0.0, 0.0, 0.0, 0.25, 0.5, 0.5, 0.0, 0.0, 0.0, 0.25, 0.5, 0.5, 0.0, 0.0, 0.0, 0.25, 0.5, 0.5, 0.0, 0.0, 0.0, 0.25, 0.5, 0.5, 0.0, 0.0, 0.0, 0.25, 0.5, 0.5, 0.0, 0.0, 0.0, 0.25, 0.5, 0.5, 0.0, 0.0, 0.0))
        sound(session, 3016)
        assertEquals(particles.counts[minecraft("small_flame")], 20)
        util.assertNear(0.45000000000000007, particles.spawns.first().position.x)
        assertEquals(audio.played.last().sound, minecraft("block.vault.deactivate"))
        particles.counts.clear(); particles.spawns.clear()
        util.setRandom(session, Scripted(0.25, 0.5, 0.5, 0.0, 0.0, 0.0, 0.25, 0.5, 0.5, 0.0, 0.0, 0.0, 0.25, 0.5, 0.5, 0.0, 0.0, 0.0, 0.25, 0.5, 0.5, 0.0, 0.0, 0.0, 0.25, 0.5, 0.5, 0.0, 0.0, 0.0, 0.25, 0.5, 0.5, 0.0, 0.0, 0.0, 0.25, 0.5, 0.5, 0.0, 0.0, 0.0, 0.25, 0.5, 0.5, 0.0, 0.0, 0.0, 0.25, 0.5, 0.5, 0.0, 0.0, 0.0, 0.25, 0.5, 0.5, 0.0, 0.0, 0.0, 0.25, 0.5, 0.5, 0.0, 0.0, 0.0, 0.25, 0.5, 0.5, 0.0, 0.0, 0.0, 0.25, 0.5, 0.5, 0.0, 0.0, 0.0, 0.25, 0.5, 0.5, 0.0, 0.0, 0.0))
        sound(session, 3016, data = 1)
        assertEquals(particles.counts[minecraft("soul_fire_flame")], 20)
        particles.spawns.clear()
        util.setRandom(session, Constant(0, 0.9))
        sound(session, 3016)
        assertEquals(particles.spawns.first().position, Vec3d(0.58, 64.58, 0.58))
    }

    fun `3018 poof`() {
        val session = util.session()
        val (particles, audio) = util.setup(session)
        session.camera(0.5, 64.5, 0.5)
        sound(session, 3018)
        assertEquals(particles.counts[minecraft("poof")], 10)
        assertEquals(audio.played.last().sound, minecraft("block.cobweb.place"))
        session.profiles.particle.status = ParticleStatuses.MINIMAL
        session.camera(0.5, 64.5, 100.5)
        particles.counts.clear()
        sound(session, 3018)
        assertEquals(particles.counts[minecraft("poof")], 10)
    }

    fun `3020 ominous activate`() {
        val session = util.session()
        val (particles, audio) = util.setup(session)
        session.camera(0.5, 64.5, 0.5)
        sound(session, 3020, data = 0)
        assertEquals(audio.played.last().sound, minecraft("block.trial_spawner.ominous_activate"))
        assertEquals(audio.played.last().volume, 0.3f)
        assertEquals(particles.counts[minecraft("trial_spawner_detection_ominous")], 30)
        assertEquals(particles.counts[minecraft("trial_omen")], 20)
        assertEquals(particles.counts[minecraft("soul_fire_flame")], 20)
        particles.counts.clear(); audio.played.clear()
        sound(session, 3020, data = 1)
        assertEquals(audio.played.last().volume, 1.0f)
        assertEquals(particles.counts[minecraft("trial_omen")], 20)
    }

    fun `sound ids 1015 to 1058`() {
        val session = util.session()
        val (_, audio) = util.setup(session)
        val table = mapOf(
            1015 to (minecraft("entity.ghast.warn") to (SoundCategories.HOSTILE to 10.0f)),
            1016 to (minecraft("entity.ghast.shoot") to (SoundCategories.HOSTILE to 10.0f)),
            1017 to (minecraft("entity.ender_dragon.shoot") to (SoundCategories.HOSTILE to 10.0f)),
            1018 to (minecraft("entity.blaze.shoot") to (SoundCategories.HOSTILE to 2.0f)),
            1019 to (minecraft("entity.zombie.attack_wooden_door") to (SoundCategories.HOSTILE to 2.0f)),
            1020 to (minecraft("entity.zombie.attack_iron_door") to (SoundCategories.HOSTILE to 2.0f)),
            1021 to (minecraft("entity.zombie.break_wooden_door") to (SoundCategories.HOSTILE to 2.0f)),
            1022 to (minecraft("entity.wither.break_block") to (SoundCategories.HOSTILE to 2.0f)),
            1024 to (minecraft("entity.wither.shoot") to (SoundCategories.HOSTILE to 2.0f)),
            1025 to (minecraft("entity.bat.takeoff") to (SoundCategories.NEUTRAL to 0.05f)),
            1026 to (minecraft("entity.zombie.infect") to (SoundCategories.HOSTILE to 2.0f)),
            1027 to (minecraft("entity.zombie_villager.converted") to (SoundCategories.HOSTILE to 2.0f)),
            1029 to (minecraft("block.anvil.destroy") to (SoundCategories.BLOCK to 1.0f)),
            1030 to (minecraft("block.anvil.use") to (SoundCategories.BLOCK to 1.0f)),
            1031 to (minecraft("block.anvil.land") to (SoundCategories.BLOCK to 0.3f)),
            1033 to (minecraft("block.chorus_flower.grow") to (SoundCategories.BLOCK to 1.0f)),
            1034 to (minecraft("block.chorus_flower.death") to (SoundCategories.BLOCK to 1.0f)),
            1035 to (minecraft("block.brewing_stand.brew") to (SoundCategories.BLOCK to 1.0f)),
            1039 to (minecraft("entity.phantom.bite") to (SoundCategories.HOSTILE to 0.3f)),
            1040 to (minecraft("entity.zombie.converted_to_drowned") to (SoundCategories.HOSTILE to 2.0f)),
            1041 to (minecraft("entity.husk.converted_to_zombie") to (SoundCategories.HOSTILE to 2.0f)),
            1042 to (minecraft("block.grindstone.use") to (SoundCategories.BLOCK to 1.0f)),
            1043 to (minecraft("item.book.page_turn") to (SoundCategories.BLOCK to 1.0f)),
            1044 to (minecraft("block.smithing_table.use") to (SoundCategories.BLOCK to 1.0f)),
            1045 to (minecraft("block.pointed_dripstone.land") to (SoundCategories.BLOCK to 2.0f)),
            1046 to (minecraft("block.pointed_dripstone.drip_lava_into_cauldron") to (SoundCategories.BLOCK to 2.0f)),
            1047 to (minecraft("block.pointed_dripstone.drip_water_into_cauldron") to (SoundCategories.BLOCK to 2.0f)),
            1048 to (minecraft("entity.skeleton.converted_to_stray") to (SoundCategories.HOSTILE to 2.0f)),
            1049 to (minecraft("block.crafter.craft") to (SoundCategories.BLOCK to 1.0f)),
            1050 to (minecraft("block.crafter.fail") to (SoundCategories.BLOCK to 1.0f)),
            1052 to (minecraft("block.sulfur_spike.land") to (SoundCategories.BLOCK to 2.0f)),
            1053 to (minecraft("entity.splash_potion.break") to (SoundCategories.NEUTRAL to 1.0f)),
            1054 to (minecraft("entity.splash_potion.break") to (SoundCategories.NEUTRAL to 1.0f)),
            1055 to (minecraft("block.icicle.land") to (SoundCategories.BLOCK to 2.0f)),
            1056 to (minecraft("entity.zombie.converted_to_frostbite") to (SoundCategories.HOSTILE to 2.0f)),
            1057 to (minecraft("entity.frostbite.converted_to_zombie") to (SoundCategories.HOSTILE to 2.0f)),
            1058 to (minecraft("entity.drowned.converted_to_zombie") to (SoundCategories.HOSTILE to 2.0f)),
        )
        for ((id, value) in table) {
            audio.played.clear()
            sound(session, id.toString().toInt())
            val played = audio.played.single()
            assertEquals(played.sound, value.first, "sound $id")
            assertEquals(played.category, value.second.first, "category $id")
            assertEquals(played.volume, value.second.second, "volume $id")
            assertEquals(played.position, Vec3d(0.5, 64.5, 0.5))
        }
    }

    fun `1002 is ignored`() {
        val session = util.session()
        val (particles, audio) = util.setup(session)
        sound(session, 1002)
        assertEquals(particles.counts.size, 0)
        assertEquals(audio.played.size, 0)
    }
}
