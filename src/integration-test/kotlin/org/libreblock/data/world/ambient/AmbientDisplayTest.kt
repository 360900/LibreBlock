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
import de.bixilon.kutil.enums.inline.enums.IntInlineEnumSet
import org.libreblock.assets.IntegratedAssets
import org.libreblock.data.SoundCategories
import org.libreblock.data.builtin.CorePackTable
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.EndGatewayBlockEntity
import org.libreblock.data.entities.block.container.storage.ShulkerBoxBlockEntity
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.biomes.BiomePrecipitation
import org.libreblock.data.registries.blocks.TestBlocks
import org.libreblock.data.registries.blocks.properties.Attachments
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.Halves
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.types.building.FenceBlock
import org.libreblock.data.registries.blocks.types.building.SlabBlock
import org.libreblock.data.registries.blocks.types.fluid.FluidBlock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.misc.event.world.LevelEventTestUtil
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.data.registries.particle.data.BlockParticleData
import org.libreblock.data.registries.particle.data.CodecParticleData
import org.libreblock.data.registries.particle.data.DustParticleData
import org.libreblock.data.registries.particle.data.ItemParticleData
import org.libreblock.data.registries.particle.data.SculkChargeParticleData
import org.libreblock.data.registries.particle.data.ShriekParticleData
import org.libreblock.data.registries.particle.data.VibrationParticleData
import org.libreblock.data.registries.particle.data.vibration.BlockSource
import org.libreblock.data.text.formatting.color.RGBColor.Companion.rgb
import org.libreblock.data.world.WorldTestUtil.initialize
import org.libreblock.data.world.audio.EntityFollowingSound
import org.libreblock.data.world.biome.source.DummyBiomeSource
import org.libreblock.data.world.environment.AmbientParticleEntry
import org.libreblock.data.world.environment.AttributeMap
import org.libreblock.data.world.environment.AttributeModifier
import org.libreblock.data.world.environment.DimensionEnvironment
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.data.world.environment.EnvironmentInput
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.weather.WorldWeather
import org.libreblock.gui.rendering.tint.TintProvider
import org.libreblock.gui.rendering.tint.TintProviderFlags
import org.libreblock.gui.rendering.tint.TintedBlock
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import com.sun.management.ThreadMXBean
import org.testng.Assert.assertEquals
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.lang.management.ManagementFactory
import java.util.*

@Test(groups = ["ambient"])
class AmbientDisplayTest {
    private val util = LevelEventTestUtil
    private val origin = BlockPosition(0, 64, 0)

    /** Fails on any draw: "no draws". */
    private object NoDraws : Random() {
        override fun next(bits: Int): Int = throw AssertionError("unexpected draw")
    }

    private class Scripted(vararg values: Any) : Random() {
        private val values = ArrayDeque(values.toList())
        var draws = 0
        private fun take(fallback: Any): Any {
            draws++
            return if (values.isEmpty()) fallback else values.removeFirst()
        }

        override fun nextInt(bound: Int): Int = take(1) as Int
        override fun nextInt(): Int = take(1) as Int
        override fun nextFloat(): Float = take(0.5f) as Float
        override fun nextDouble(): Double = take(0.5) as Double
        override fun nextBoolean(): Boolean = take(false) as Boolean
        override fun nextGaussian(): Double = take(0.0) as Double
        override fun nextLong(): Long = take(0L) as Long
    }

    private fun session(light: Boolean = false): Pair<PlaySession, LevelEventTestUtil.Recorder> {
        val session = SessionTestUtil.createSession(1, light = light)
        val (particles, _) = util.setup(session)
        for (id in PARTICLES) session.registries.particleType.add(null, ParticleType(minecraft(id)))
        session.player.forceTeleport(Vec3d(0.5, 64.0, 0.5))
        return session to particles
    }

    private fun emit(session: PlaySession, state: BlockState?, random: Random, position: BlockPosition = origin) {
        if (state != null) session.world[position] = state
        AmbientDisplay.visit(session, position, random)
    }

    private fun assertNear(actual: Vec3d, x: Double, y: Double, z: Double) {
        util.assertNear(x, actual.x, 1.0E-6)
        util.assertNear(y, actual.y, 1.0E-6)
        util.assertNear(z, actual.z, 1.0E-6)
    }

    private fun tags(session: PlaySession, vararg tags: Pair<String, List<BlockState>>) {
        val list = TagList(tags.associate { (name, states) -> minecraft(name) to Tag<org.libreblock.data.registries.registries.registry.RegistryItem>(states.map { it.block }.toSet()) })
        session.tags = TagManager(mapOf(MinecraftTagTypes.BLOCK to list))
    }

    fun `visit probabilities`() {
        fun probability(radius: Int, d: Int): Double {
            var count = 0
            for (a in 0 until radius) for (b in 0 until radius) if (a - b == d) count++
            return count.toDouble() / (radius * radius)
        }

        fun expected(dx: Int, dy: Int, dz: Int) = AmbientDisplay.ITERATIONS * listOf(16, 32).sumOf { probability(it, dx) * probability(it, dy) * probability(it, dz) }
        util.assertNear(6003.0 / 32768.0, expected(0, 0, 0), 1.0E-12)
        util.assertNear(22011.0 / 1048576.0, expected(15, 0, 0), 1.0E-12)
        util.assertNear(667.0 / 65536.0, expected(16, 0, 0), 1.0E-12)
        util.assertNear(667.0 / 1048576.0, expected(0, -31, 0), 1.0E-12)
        util.assertNear(0.0, expected(32, 0, 0), 1.0E-12)
    }

    fun `driver draws six shared integers per visit`() {
        val (session, _) = session()
        val bounds = mutableListOf<Int>()
        util.setRandom(session, object : Random() {
            override fun nextInt(bound: Int): Int {
                bounds += bound
                return 0
            }
        })
        session.player.forceTeleport(Vec3d(0.5, 64.0, 0.5))
        AmbientDisplay.tick(session)
        assertEquals(bounds.size, AmbientDisplay.ITERATIONS * 12)
        assertEquals(bounds.subList(0, 12), List(6) { 16 } + List(6) { 32 })
    }

    fun `a tick among blocks that show nothing allocates next to nothing`() {
        val (session, particles) = session()
        val attributes = biomeAttributes("crimson_forest")
        session.registries.biome.add(null, Biome(minecraft("crimson_forest"), temperature = 2.0f, downfall = 0.0f, attributes = attributes)) // supplies particles, but not here
        val threads = ManagementFactory.getThreadMXBean() as ThreadMXBean
        fun allocated(ticks: Int): Long {
            val before = threads.currentThreadAllocatedBytes
            repeat(ticks) { AmbientDisplay.tick(session) }
            return (threads.currentThreadAllocatedBytes - before) / ticks
        }
        allocated(50)
        val bytes = allocated(50)
        assertTrue(particles.spawns.isEmpty())
        assertTrue(bytes < 2 * AmbientDisplay.ITERATIONS * 64, "$bytes bytes per tick")
    }

    fun `display tick uses a particle random source`() {
        val (session, particles) = session()
        session.world[origin] = util.customState("end_portal")
        util.setRandom(session, object : Random() {
            override fun nextInt(bound: Int) = 0
        })
        AmbientDisplay.tick(session)
        assertTrue(particles.spawns.isNotEmpty())
        for (spawn in particles.spawns) {
            assertEquals(spawn.position.x, spawn.position.x.toFloat().toDouble())
            assertEquals(spawn.position.z, spawn.position.z.toFloat().toDouble())
        }
    }

    fun `torches`() {
        val (session, particles) = session()
        emit(session, util.customState("torch"), NoDraws)
        assertEquals(particles.spawns.map { it.type }, listOf(minecraft("smoke"), minecraft("flame")))
        for (spawn in particles.spawns) assertNear(spawn.position, 0.5, 64.7, 0.5)

        particles.spawns.clear()
        emit(session, util.customState("wall_torch", BlockProperties.FACING_HORIZONTAL to Directions.NORTH), NoDraws)
        assertEquals(particles.spawns.map { it.type }, listOf(minecraft("smoke"), minecraft("flame")))
        for (spawn in particles.spawns) assertNear(spawn.position, 0.5, 64.92, 0.77)

        particles.spawns.clear()
        emit(session, util.customState("copper_wall_torch", BlockProperties.FACING_HORIZONTAL to Directions.EAST), NoDraws)
        assertEquals(particles.spawns.map { it.type }, listOf(minecraft("smoke"), minecraft("copper_fire_flame")))
        for (spawn in particles.spawns) assertNear(spawn.position, 0.23, 64.92, 0.5)
    }

    fun `lever`() {
        val (session, particles) = session()
        val lever = util.customState("lever", BlockProperties.FACE to Attachments.FLOOR, BlockProperties.FACING_HORIZONTAL to Directions.NORTH, BlockProperties.POWERED to true)
        emit(session, lever, Scripted(0.1f))
        val spawn = particles.spawns.single()
        assertEquals(spawn.type, minecraft("dust"))
        val data = spawn.data as DustParticleData
        assertEquals(data.color.rgb, 0xFF0000)
        assertEquals(data.scale, 0.5f)
        assertNear(spawn.position, 0.5, 64.3, 0.6)
    }

    fun `redstone wire colours`() {
        assertEquals(BlockEmitters.wireColor(15), 0xFFFF3200.toInt())
        assertEquals(BlockEmitters.wireColor(1), 0xFF700000.toInt())
        val (session, particles) = session()
        emit(session, util.customState("redstone_wire", BlockProperties.REDSTONE_POWER to 0), NoDraws)
        assertTrue(particles.spawns.isEmpty())

        emit(session, util.customState("redstone_wire", BlockProperties.REDSTONE_POWER to 15), Scripted(0.0f, 0.5f))
        assertEquals((particles.spawns.first().data as DustParticleData).color.rgb, 0xFF3200)
    }

    fun `redstone wire line reuses one float draw`() {
        val (session, particles) = session()
        val random = Scripted(0.05f, 0.75f)
        emit(session, util.customState("redstone_wire", BlockProperties.REDSTONE_POWER to 15), random)
        val spawn = particles.spawns.single()
        assertEquals(spawn.type, minecraft("dust"))
        assertNear(spawn.position, 0.5, 64.0625, 0.485)
        assertEquals(random.draws, 4)
    }

    fun `end gateway display tick creates its missing block entity`() {
        val (session, particles) = session()
        val gateway = util.customState("end_gateway")
        session.world[origin] = gateway
        val section = session.world.chunks[origin.chunkPosition]!![origin.sectionHeight]!!
        section.entities[origin.inSectionPosition] = null
        BlockEmitters.emit(AmbientEmit(session, origin, gateway, Scripted()))
        assertEquals(particles.spawns.size, 6)
        assertTrue(particles.spawns.all { it.type == minecraft("portal") })
        assertEquals((session.world.getBlockEntityOrNull(origin) as EndGatewayBlockEntity).age, 0L)
    }

    fun `ambient particles stay around a player far above the world`() {
        val (session, particles) = session()
        val ash: AttributeMap = mapOf(EnvironmentAttributes.AMBIENT_PARTICLES to AttributeModifier.Override(listOf(AmbientParticleEntry(minecraft("white_ash"), 1.0f))))
        val biome = Biome(minecraft("plains"), 0.5f, 0.5f, attributes = ash)
        session.registries.biome.clear()
        session.registries.biome.add(0, biome)
        session.world.environment.reset()
        session.world.initialize(2) { DummyBiomeSource(biome) }
        for (y in doubleArrayOf(300.0, 2040.0, 3000.0, -2300.0)) {
            particles.spawns.clear()
            session.player.forceTeleport(Vec3d(0.5, y, 0.5))
            AmbientDisplay.tick(session)
            assertTrue(particles.spawns.size > AmbientDisplay.ITERATIONS, "${particles.spawns.size} at $y") // those too far away are left out
            assertTrue(particles.spawns.all { it.position.y >= y - 31.0 && it.position.y < y + 32.0 }, "at $y")
        }
    }

    fun `leaves drip at single precision 0_2 rain`() {
        val (session, _) = session(light = true)
        val rainy = Biome(minecraft("rainy"), temperature = 0.8f, downfall = 0.4f, precipitation = BiomePrecipitation.RAIN)
        session.world.initialize(2) { DummyBiomeSource(rainy) }
        val leaves = util.customState("spruce_leaves")
        session.world[origin] = leaves
        session.world.weather = WorldWeather.SUNNY.withRain(0.2f)
        val raining = Scripted(0)
        BlockEmitters.emit(AmbientEmit(session, origin, leaves, raining))
        assertEquals(raining.draws, 1)

        session.world.weather = WorldWeather.SUNNY.withRain(Math.nextDown(0.2f))
        val dry = Scripted(0)
        BlockEmitters.emit(AmbientEmit(session, origin, leaves, dry))
        assertEquals(dry.draws, 0)
    }

    fun `falling leaves use the blended block tint`() {
        val (session, particles) = session()
        val provider = object : TintProvider {
            override val flags = IntInlineEnumSet<TintProviderFlags>()
            override fun getBlockTint(state: BlockState, biome: Biome?, position: BlockPosition, tintIndex: Int) = (if (position.x >= 0) 0xFF0000 else 0x000000).rgb()
        }
        val block = object : TestBlocks.TestBlock(minecraft("oak_leaves")), TintedBlock {
            override val tintProvider = provider
        }
        val leaves = BlockState(block, emptyMap(), BlockStateFlags.of(block))
        session.world[origin] = leaves
        val blending = session.profiles.rendering.biome.blending
        val previous = blending.enabled to blending.radius
        try {
            blending.enabled = true
            blending.radius = 2
            BlockEmitters.emit(AmbientEmit(session, origin, leaves, Scripted(0.0f)))
        } finally {
            blending.enabled = previous.first
            blending.radius = previous.second
        }
        val spawn = particles.spawns.single()
        assertEquals(spawn.type, minecraft("tinted_leaves"))
        assertEquals((spawn.data as CodecParticleData).values["color"] as Int and 0xFFFFFF, 0x990000)
    }

    fun `lightning rod thunder threshold boundary`() {
        val (session, particles) = session(light = true)
        val rod = util.customState("lightning_rod", BlockProperties.FACING to Directions.UP)
        session.world[origin] = rod

        session.world.weather = WorldWeather.SUNNY.withRain(1.0f).withThunder(0.9f)
        val quiet = Scripted(0, 0, 0.5, 0.5, 0.5, 0.5)
        util.setRandom(session, quiet)
        BlockEmitters.emit(AmbientEmit(session, origin, rod, NoDraws))
        assertTrue(particles.spawns.isEmpty())
        assertEquals(quiet.draws, 0)

        session.world.weather = WorldWeather.SUNNY.withRain(1.0f).withThunder(0.90000004f)
        val active = Scripted(0, 0, 0.5, 0.5, 0.5, 0.5)
        util.setRandom(session, active)
        BlockEmitters.emit(AmbientEmit(session, origin, rod, NoDraws))
        assertEquals(particles.spawns.single().type, minecraft("electric_spark"))
        assertEquals(active.draws, 6)
    }

    fun `sand idle requires exact air above`() {
        val (session, _) = session()
        val sand = util.customState("sand")
        fun draws(position: BlockPosition = origin) = Scripted(1, 1).also {
            BlockEmitters.emit(AmbientEmit(session, position, sand, it))
        }.draws

        assertEquals(draws(), 2)
        session.world[origin.plusY(1)] = util.customState("air")
        assertEquals(draws(), 2)
        session.world[origin.plusY(1)] = util.customState("cave_air")
        assertEquals(draws(), 1)
        session.world[origin.plusY(1)] = util.customState("void_air")
        assertEquals(draws(), 1)
        session.world[origin.plusY(1)] = null
        assertEquals(draws(), 2)
        assertEquals(draws(BlockPosition(48, 64, 0)), 1, "unloaded chunk")
        assertEquals(draws(BlockPosition(0, session.world.dimension.maxY, 0)), 1, "out of world")
    }

    fun `dry grass ambient follows the local player`() {
        val (session, _) = session()
        val audio = session.world.audio as LevelEventTestUtil.Audio
        val sand = util.customState("sand")
        tags(session, "triggers_ambient_desert_dry_vegetation_block_sounds" to listOf(sand))
        session.world[origin.plusY(-1)] = sand
        session.world[origin.plusY(-2)] = sand
        BlockEmitters.emit(AmbientEmit(session, origin, util.customState("short_dry_grass"), Scripted(0)))
        assertTrue(audio.played.isEmpty())
        val sound = audio.started.single() as EntityFollowingSound
        assertEquals(sound.sound, minecraft("block.dry_grass.ambient"))
        assertEquals(sound.category, SoundCategories.AMBIENT)
        assertSame(sound.entity, session.player)
    }

    fun `three lit candles without smoke`() {
        val (session, particles) = session()
        val audio = session.world.audio as LevelEventTestUtil.Audio
        emit(session, util.customState("candle", BlockProperties.CANDLES to 3, BlockProperties.LIT to true), Scripted(0.3f, 0.5f, 0.9f))
        assertEquals(particles.spawns.map { it.type }, List(3) { minecraft("small_flame") })
        assertNear(particles.spawns[0].position, 0.5, 64.3125, 0.625)
        assertNear(particles.spawns[1].position, 0.375, 64.4375, 0.5)
        assertNear(particles.spawns[2].position, 0.5625, 64.5, 0.4375)
        assertTrue(audio.played.isEmpty())
    }

    private fun water(level: Int = 0) = util.customState("water", FluidBlock.LEVEL to level)

    fun `lava under stone emits nothing but still runs the drip check`() {
        val (session, particles) = session()
        session.world[origin.plusY(1)] = util.customState("stone")
        val shared = Scripted(1)
        util.setRandom(session, shared)
        emit(session, util.customState("lava", FluidBlock.LEVEL to 0), NoDraws)
        assertTrue(particles.spawns.isEmpty())
        assertEquals(shared.draws, 1)
    }

    fun `water drips below stone`() {
        val (session, particles) = session()
        session.world[origin.plusY(-1)] = util.customState("stone")
        util.setRandom(session, Scripted(0, 0.25, 0.75))
        emit(session, water(), Scripted(1, 1))
        val spawn = particles.spawns.single()
        assertEquals(spawn.type, minecraft("dripping_water"))
        assertNear(spawn.position, 0.25, 62.95, 0.75)
    }

    fun `water above air or glass does not drip`() {
        val (session, particles) = session()
        util.setRandom(session, Scripted(0))
        emit(session, water(), Scripted(1, 1))
        assertTrue(particles.spawns.isEmpty())

        val glass = util.customState("glass")
        tags(session, "impermeable" to listOf(glass))
        session.world[origin.plusY(-1)] = glass
        util.setRandom(session, Scripted(0))
        emit(session, water(), Scripted(1, 1))
        assertTrue(particles.spawns.isEmpty())
    }

    fun `water drips below a top slab`() {
        val (session, particles) = session()
        session.world[origin.plusY(-1)] = util.customState("smooth_stone_slab", SlabBlock.TYPE to Halves.UPPER)
        util.setRandom(session, Scripted(0, 0.25, 0.75))
        emit(session, water(), Scripted(1, 1))
        assertNear(particles.spawns.single().position, 0.25, 63.45, 0.75)
    }

    fun `waterlogged bottom slab drips into air`() {
        val (session, particles) = session()
        util.setRandom(session, Scripted(0, 0.25, 0.75))
        emit(session, util.customState("smooth_stone_slab", SlabBlock.TYPE to Halves.LOWER, BlockProperties.WATERLOGGED to true), Scripted(1, 1))
        val spawn = particles.spawns.single()
        assertEquals(spawn.type, minecraft("dripping_water"))
        assertNear(spawn.position, 0.25, 63.95, 0.75)
    }

    fun `nether portal along x`() {
        val (session, particles) = session()
        val portal = util.customState("nether_portal")
        session.world[origin + Directions.EAST] = portal
        session.world[origin + Directions.WEST] = portal
        emit(session, portal, Scripted(1, 0.5, 0.5, 0.5, 0.5f, 0.5f, 0.5f, 1, 0.25f, 0.5, 0.5, 0.5, 0.5f, 0.5f, 0.5f, 0, 0.25f))
        assertEquals(particles.spawns.size, 4)
        for (spawn in particles.spawns) {
            assertEquals(spawn.type, minecraft("portal"))
            assertTrue(spawn.position.z == 0.25 || spawn.position.z == 0.75)
            assertEquals(Math.abs(spawn.velocity.z), 2.0 * (if (spawn === particles.spawns[0] || spawn === particles.spawns[1]) 0.25 else 0.5), 1.0E-6)
            assertEquals(spawn.position.x, 0.5, 1.0E-9)
        }
        assertEquals(particles.spawns[0].position.z, 0.75)
        assertEquals(particles.spawns[1].position.z, 0.25)
    }

    fun `enchanting table glyphs pass plain air`() {
        val (session, particles) = session()
        val table = util.customState("enchanting_table")
        val shelf = util.customState("bookshelf")
        tags(session, "enchantment_power_provider" to listOf(shelf), "enchantment_power_transmitter" to listOf(util.state(session, "air")))
        BlockEmitters.emit(AmbientEmit(session, origin, table, Scripted(0)))
        assertTrue(particles.spawns.isEmpty(), "no shelf")

        session.world[BlockPosition(-2, 64, -2)] = shelf
        BlockEmitters.emit(AmbientEmit(session, origin, table, Scripted(0, 0.25f, 0.5f, 0.75f)))
        val spawn = particles.spawns.single()
        assertEquals(spawn.type, minecraft("enchant"))
        assertNear(spawn.position, 0.5, 66.0, 0.5)
        assertNear(spawn.velocity, -2.25, -1.5, -1.75)

        particles.spawns.clear()
        session.world[BlockPosition(-1, 64, -1)] = util.customState("stone")
        BlockEmitters.emit(AmbientEmit(session, origin, table, Scripted(0)))
        assertTrue(particles.spawns.isEmpty(), "blocked")
    }

    fun `spore blossom`() {
        val (session, particles) = session()
        val random = Scripted()
        emit(session, util.customState("spore_blossom"), random)
        assertEquals(particles.spawns.first().type, minecraft("falling_spore_blossom"))
        assertNear(particles.spawns.first().position, 0.5, 64.7, 0.5)
        assertEquals(particles.spawns.size, 1 + 14)
        assertEquals(random.draws, 2 + 14 * 6)
    }

    fun `lit furnace facing south`() {
        val (session, particles) = session()
        emit(session, util.customState("furnace", BlockProperties.FACING_HORIZONTAL to Directions.SOUTH, BlockProperties.LIT to true), Scripted(0.5, 0.0, 0.5))
        assertEquals(particles.spawns.map { it.type }, listOf(minecraft("smoke"), minecraft("flame")))
        for (spawn in particles.spawns) assertNear(spawn.position, 0.2, 64.1875, 1.02)
    }

    fun `firefly bush outside the world bounds`() {
        val (session, particles) = session()
        val bush = util.customState("firefly_bush")
        BlockEmitters.emit(AmbientEmit(session, BlockPosition(30000000, 64, 0), bush, Scripted(1, 0.5)))
        assertTrue(particles.spawns.isEmpty())
        assertEquals(BlockEmitters.fireflyLight(AmbientEmit(session, BlockPosition(30000000, 64, 0), bush, NoDraws)), 15)

        session.player.forceTeleport(Vec3d(-30000000.0, 64.0, 0.0))
        BlockEmitters.emit(AmbientEmit(session, BlockPosition(-30000000, 64, 0), bush, Scripted(1, 0.5)))
        assertEquals(particles.spawns.single().type, minecraft("firefly"))
    }

    private fun biomeAttributes(name: String): AttributeMap {
        if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
        val data = CorePackTable[minecraft("worldgen/biome"), minecraft(name)] as Map<String, Any>
        return Biome.deserialize(null, minecraft(name), data).attributes
    }

    private fun input(session: PlaySession, biome: String): EnvironmentInput {
        val nether = DimensionEnvironment.SHIPPED[DimensionEnvironment.NETHER]!!
        val attributes = biomeAttributes(biome)
        return EnvironmentInput(nether, nether.identifier, false, { _, _, _ -> attributes }, attributes.keys, 6000L)
    }

    fun `ambient particles skip full collision blocks`() {
        val (session, particles) = session()
        session.world[origin] = util.customState("stone")
        util.setRandom(session, NoDraws)
        AmbientDisplay.visit(session, origin, NoDraws, input(session, "basalt_deltas"))
        assertTrue(particles.spawns.isEmpty())
    }

    fun `ambient particles keep their options`() {
        val (session, particles) = session()
        fun entry(type: String, vararg options: Pair<String, Any>) =
            mapOf("particle" to (mapOf("type" to "minecraft:$type") + options), "probability" to 0.5)

        val entries = listOf(
            entry("dust", "color" to listOf(1.0, 0.0, 0.0), "scale" to 2.0),
            entry("block", "block_state" to mapOf("id" to "minecraft:oak_fence", "properties" to mapOf("north" to "true"))),
            entry("trail", "target" to listOf(2.0, 65.0, 0.0), "color" to 0xFF0000, "duration" to 4),
            entry("item", "item" to mapOf("id" to "minecraft:apple", "count" to 3, "components" to mapOf("minecraft:max_stack_size" to 5))),
            entry("vibration", "destination" to mapOf("type" to "minecraft:block", "pos" to intArrayOf(1, 2, 3)), "arrival_in_ticks" to 20),
            entry("sculk_charge", "roll" to 0.5),
            entry("shriek", "delay" to 10),
            entry("effect"),
        )
        val attributes = AttributeModifier.parseMap(mapOf("minecraft:visual/ambient_particles" to entries))
        val nether = DimensionEnvironment.SHIPPED[DimensionEnvironment.NETHER]!!
        val input = EnvironmentInput(nether, nether.identifier, false, { _, _, _ -> attributes }, attributes.keys, 6000L)
        val shared = Scripted(*List(entries.size) { listOf<Any>(0.5f, 0.25, 0.5, 0.75) }.flatten().toTypedArray())
        util.setRandom(session, shared)
        AmbientDisplay.visit(session, origin, NoDraws, input)
        assertEquals(
            particles.spawns.map { it.type },
            listOf("dust", "block", "trail", "item", "vibration", "sculk_charge", "shriek", "effect").map { minecraft(it) },
        )
        assertEquals(shared.draws, entries.size * 4)
        for (spawn in particles.spawns) {
            assertEquals(spawn.position, Vec3d(0.25, 64.5, 0.75))
            assertEquals(spawn.velocity, Vec3d(0.0, 0.0, 0.0))
        }
        val dust = particles.spawns[0].data as DustParticleData
        assertEquals(dust.color.rgb, 0xFF0000)
        assertEquals(dust.scale, 2.0f)
        val state = (particles.spawns[1].data as BlockParticleData).blockState!!
        assertEquals(state.block.identifier, minecraft("oak_fence"))
        assertEquals(state[FenceBlock.NORTH], true)
        val trail = (particles.spawns[2].data as CodecParticleData).values
        assertEquals(trail["target_x"], 2.0)
        assertEquals(trail["target_y"], 65.0)
        assertEquals(trail["target_z"], 0.0)
        assertEquals(trail["color"], 0xFF0000)
        assertEquals(trail["duration"], 4)
        val item = particles.spawns[3].data as ItemParticleData
        assertEquals(item.template.count, 3)
        assertEquals(item.template.components.added[minecraft("max_stack_size")], 5)
        assertEquals(item.stack?.item?.identifier, minecraft("apple"))
        val vibration = particles.spawns[4].data as VibrationParticleData
        assertEquals((vibration.source as BlockSource).position, BlockPosition(1, 2, 3))
        assertEquals(vibration.arrival, 20)
        assertEquals((particles.spawns[5].data as SculkChargeParticleData).roll, 0.5f)
        assertEquals((particles.spawns[6].data as ShriekParticleData).delay, 10)
        val effect = (particles.spawns[7].data as CodecParticleData).values
        assertEquals(effect["color"], -1)
        assertEquals(effect["power"], 1.0f)
    }

    fun `ambient sturdy face uses an open shulker lid`() {
        val (session, particles) = session()
        val box = origin + Directions.EAST
        session.world[box] = util.state(session, "shulker_box", BlockProperties.FACING to Directions.UP)
        val sponge = util.state(session, "wet_sponge")
        emit(session, sponge, Scripted(Directions.O_EAST))
        assertTrue(particles.spawns.isEmpty())

        val entity = session.world.getBlockEntity(box) as ShulkerBoxBlockEntity
        entity.setBlockActionData(1, 1)
        repeat(10) { entity.tick() }
        emit(session, sponge, Scripted(Directions.O_EAST, 0.5, 0.25))
        val spawn = particles.spawns.single()
        assertEquals(spawn.type, minecraft("dripping_water"))
        assertNear(spawn.position, 1.1, 64.4, 0.25)

        session.world[box] = util.state(session, "shulker_box", BlockProperties.FACING to Directions.EAST)
        val east = session.world.getBlockEntity(box) as ShulkerBoxBlockEntity
        east.setBlockActionData(1, 1)
        repeat(10) { east.tick() }
        emit(session, sponge, Scripted(Directions.O_EAST))
        assertEquals(particles.spawns.size, 1)
    }

    fun `ambient particles in crimson forest`() {
        val (session, particles) = session()
        val shared = Scripted(0.025f, 0.25, 0.5, 0.75)
        util.setRandom(session, shared)
        AmbientDisplay.visit(session, origin, NoDraws, input(session, "crimson_forest"))
        assertEquals(particles.spawns.single().type, minecraft("crimson_spore"))
        assertNear(particles.spawns.single().position, 0.25, 64.5, 0.75)

        particles.spawns.clear()
        val above = Scripted(0.026f)
        util.setRandom(session, above)
        AmbientDisplay.visit(session, origin, NoDraws, input(session, "crimson_forest"))
        assertTrue(particles.spawns.isEmpty())
        assertEquals(above.draws, 1)
    }

    private companion object {
        val PARTICLES = listOf(
            "copper_fire_flame", "dust", "dripping_water", "dripping_lava", "lava", "underwater", "falling_spore_blossom", "spore_blossom_air",
            "firefly", "crimson_spore", "white_ash", "block_marker", "falling_dust", "tinted_leaves", "enchant", "block", "trail",
            "item", "vibration", "sculk_charge", "shriek", "effect",
        )
    }
}
