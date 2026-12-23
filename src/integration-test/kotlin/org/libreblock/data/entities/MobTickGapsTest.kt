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
package org.libreblock.data.entities

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.camera.target.targets.EntityTarget
import org.libreblock.data.SoundCategories
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.animal.IronGolem
import org.libreblock.data.entities.entities.animal.Panda
import org.libreblock.data.entities.entities.animal.Rabbit
import org.libreblock.data.entities.entities.animal.horse.AbstractHorse
import org.libreblock.data.entities.entities.monster.Slime
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.player.local.Abilities
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.projectile.AbstractArrow
import org.libreblock.data.physics.PhysicsTestUtil.createPlayer
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.fluid.FluidBlock
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.effects.movement.MovementEffect
import org.libreblock.data.registries.fluid.fluids.LavaFluid
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.misc.event.world.LevelEventTestUtil
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.data.registries.particle.data.BlockParticleData
import org.libreblock.data.registries.particle.data.ParticleData
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.world.WorldTestUtil.fill
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.weather.WorldWeather
import org.libreblock.input.camera.PlayerMovementInput
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.tick.Ticks.Companion.ticks
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.testng.Assert.*
import org.testng.annotations.Test
import java.util.*
import kotlin.math.sqrt

/** entity/mob-tick-gaps test vectors. */
@Test(groups = ["entities"])
class MobTickGapsTest {

    private class Draws(doubles: List<Double> = emptyList(), floats: List<Float> = emptyList(), ints: List<Int> = emptyList()) : Random() {
        private val doubles = ArrayDeque(doubles)
        private val floats = ArrayDeque(floats)
        private val ints = ArrayDeque(ints)
        var draws = 0

        override fun nextDouble(): Double {
            draws++
            return doubles.pollFirst() ?: 0.5
        }

        override fun nextFloat(): Float {
            draws++
            return floats.pollFirst() ?: 0.5f
        }

        override fun nextInt(bound: Int): Int {
            draws++
            return (ints.pollFirst() ?: 1).coerceAtMost(bound - 1)
        }

        override fun nextGaussian(): Double {
            draws++
            return 0.0
        }

        override fun nextLong(): Long {
            draws++
            return 0L
        }
    }

    private class Setup(val session: PlaySession, val particles: LevelEventTestUtil.Recorder, val audio: LevelEventTestUtil.Audio)

    private fun setup(): Setup {
        val session = createSession(1)
        session.registries.parent = CreativeTestUtil.vanilla
        val (particles, audio) = LevelEventTestUtil.setup(session)
        createPlayer(session).forceTeleport(Vec3d(0.5, 80.0, 0.5))
        for (id in listOf("bubble", "splash", "sneeze")) if (session.registries.particleType[minecraft(id)] == null) session.registries.particleType.add(null, ParticleType(minecraft(id)))
        return Setup(session, particles, audio)
    }

    private fun PlaySession.state(name: String): BlockState = registries.block[minecraft(name)]!!.states.default

    private fun PlaySession.water(): BlockState = registries.block[WaterFluid]!!.unsafeCast<FluidBlock>().states.withProperties(FluidBlock.LEVEL to 0)

    private fun <T : Entity> PlaySession.spawn(name: String, position: Vec3d, id: Int? = null): T {
        val type = registries.entityType[minecraft(name)]!!
        val entity = type.build(this, position, EntityRotation.EMPTY, EntityData(this), UUID.randomUUID())!!
        entity.init()
        world.entities.add(id, null, entity)
        return entity.unsafeCast()
    }

    /** A remote player whose player-list entry has [gamemode]. */
    private fun PlaySession.remote(position: Vec3d, gamemode: Gamemodes = Gamemodes.SURVIVAL): RemotePlayerEntity {
        val additional = PlayerAdditional("Dummy", gamemode = gamemode)
        val uuid = UUID.randomUUID()
        tabList.uuid[uuid] = additional
        return RemotePlayerEntity(this, registries.entityType[PlayerEntity]!!, EntityData(this), position, EntityRotation.EMPTY, additional).apply {
            init()
            world.entities.add(null, uuid, this)
        }
    }

    private fun PlaySession.local(position: Vec3d): LocalPlayerEntity {
        val player = createPlayer(this)
        player.forceTeleport(position)
        return player
    }

    private fun Entity.set(name: String, value: Any?) {
        var registries: Registries? = session.registries
        while (registries != null) {
            registries.entityDataIndexMap.entries.firstOrNull { name in it.key.names }?.let { return data.set(it.value, value) }
            registries = registries.parent
        }
        throw NoSuchElementException(name)
    }

    private fun assertVec(actual: Vec3d, x: Double, y: Double, z: Double, delta: Double = 1.0E-9) {
        assertEquals(actual.x, x, delta, "x of $actual")
        assertEquals(actual.y, y, delta, "y of $actual")
        assertEquals(actual.z, z, delta, "z of $actual")
    }

    private fun LevelEventTestUtil.Recorder.of(id: String) = spawns.filter { it.type == minecraft(id) }

    private fun Entity.sprinting() = set("ENTITY_FLAGS", 0x08.toByte())


    fun `A sprint particle of a remote player`() {
        val setup = setup()
        val stone = setup.session.state("stone")
        setup.session.world[BlockPosition(10, 63, 5)] = stone
        val player = setup.session.remote(Vec3d(10.3, 64.0, 5.7))
        player.setOnGround(true)
        player.sprinting()
        player.physics.velocity.put(Vec3d(0.2, -0.0784, 0.1))
        player.random = Draws(listOf(0.25, 0.75))
        player.physics.sprintParticles()
        val spawn = setup.particles.of("block").single()
        assertEquals((spawn.data as BlockParticleData).blockState, stone)
        assertVec(spawn.position, 10.149999994, 64.1, 5.850000006)
        assertVec(spawn.velocity, -0.8, 1.5, -0.4)
    }

    fun `A sprint particle in the base tick`() {
        val setup = setup()
        setup.session.world[BlockPosition(10, 63, 5)] = setup.session.state("stone")
        val player = setup.session.remote(Vec3d(10.3, 64.0, 5.7))
        player.setOnGround(true)
        player.sprinting()
        player.tick()
        assertEquals(setup.particles.of("block").size, 1)
    }

    fun `A sprint particle before the base tick's effect particles`() {
        val setup = setup()
        setup.session.world[BlockPosition(10, 63, 5)] = setup.session.state("stone")
        val player = setup.session.remote(Vec3d(10.3, 64.0, 5.7))
        player.setOnGround(true)
        player.sprinting()
        player.set("LIVING_ENTITY_EFFECT_COLOR", listOf(ParticleData(setup.session.registries.particleType[minecraft("entity_effect")]!!)))
        player.random = Draws(ints = listOf(0, 0))
        player.tick()
        assertEquals(setup.particles.spawns.map { it.type }, listOf(minecraft("block"), minecraft("entity_effect")))
    }

    fun `A sprinting projectile emits in its base tick`() {
        val setup = setup()
        setup.session.world[BlockPosition(0, 63, 0)] = setup.session.state("stone")
        val snowball = setup.session.spawn<Entity>("snowball", Vec3d(0.5, 64.0, 0.5))
        snowball.sprinting()
        snowball.tick()
        assertEquals(setup.particles.of("block").size, 1)
    }

    fun `A sprinting firework rocket emits and updates fluids in its base tick`() {
        val setup = setup()
        setup.session.world[BlockPosition(0, 63, 0)] = setup.session.state("stone")
        val rocket = setup.session.spawn<Entity>("firework_rocket", Vec3d(0.5, 64.0, 0.5))
        rocket.sprinting()
        assertTrue(rocket.physics.firstTick)
        rocket.tick()
        assertEquals(setup.particles.of("block").size, 1)
        assertFalse(rocket.physics.firstTick)
    }

    fun `A local player sprinting on the ground`() {
        val setup = setup()
        setup.session.world.fill(BlockPosition(-8, 63, -8), BlockPosition(8, 63, 8), setup.session.state("stone"))
        val player = setup.session.local(Vec3d(0.5, 64.0, 0.5))
        player.healthCondition = player.healthCondition.copy(hunger = 20)
        player.input = PlayerMovementInput(forward = true, sprint = true)
        repeat(10) { player.forceTick() }
        assertTrue(player.isSprinting)
        assertTrue(setup.particles.of("block").size >= 5)
    }

    fun `A sprint particle clamped to the block column`() {
        val setup = setup()
        setup.session.world[BlockPosition(11, 63, 5)] = setup.session.state("stone")
        val player = setup.session.remote(Vec3d(10.95, 64.0, 5.5))
        player.setOnGround(true)
        player.sprinting()
        player.random = Draws(listOf(0.5, 0.5))
        assertEquals(player.physics.getOnPosition(0.2f), BlockPosition(11, 63, 5))
        player.physics.sprintParticles()
        val spawn = setup.particles.of("block").single()
        assertEquals(spawn.position.x, 11.0)
        assertEquals(spawn.position.z, 5.5)
    }

    fun `A sprint particle on a fence`() {
        val setup = setup()
        val fence = setup.session.state("oak_fence")
        setup.session.world[BlockPosition(0, 64, 0)] = fence
        val player = setup.session.remote(Vec3d(0.5, 65.5, 0.5))
        player.sprinting()
        player.setOnGround(true)
        assertEquals(player.physics.getOnPosition(0.2f), BlockPosition(0, 64, 0))
        player.physics.sprintParticles()
        assertEquals((setup.particles.of("block").single().data as BlockParticleData).blockState, fence)

        player.setOnGround(false)
        val random = Draws()
        player.random = random
        assertEquals(player.physics.getOnPosition(0.2f), BlockPosition(0, 65, 0))
        player.physics.sprintParticles()
        assertEquals(random.draws, 0)
        assertEquals(setup.particles.of("block").size, 1)
    }

    fun `A no sprint particle while crouching, in water, spectating or flying`() {
        val setup = setup()
        val session = setup.session
        session.world.fill(BlockPosition(-8, 63, -8), BlockPosition(8, 63, 8), session.state("stone"))
        val crouching = session.remote(Vec3d(0.5, 64.0, 0.5))
        crouching.sprinting()
        assertTrue(crouching.canSprintParticle())
        crouching.set("ENTITY_POSE", Poses.SNEAKING)

        session.world[BlockPosition(4, 64, 4)] = session.water()
        val swimming = session.remote(Vec3d(4.5, 64.0, 4.5))
        swimming.sprinting()
        swimming.physics.submersion.tick()

        val spectator = session.remote(Vec3d(-3.5, 64.0, 0.5), Gamemodes.SPECTATOR)
        spectator.sprinting()

        val flying = session.local(Vec3d(-3.5, 64.0, -3.5))
        flying.isSprinting = true
        assertTrue(flying.canSprintParticle())
        flying.abilities = Abilities(flying = true)

        for (entity in listOf(crouching, swimming, spectator, flying)) {
            entity.setOnGround(true)
            val random = Draws()
            entity.random = random
            assertFalse(entity.canSprintParticle(), entity.toString())
            entity.physics.sprintParticles()
            assertEquals(random.draws, 0)
        }
        assertEquals(setup.particles.of("block").size, 0)
    }

    fun `A iron golem sprint particles`() {
        val setup = setup()
        setup.session.world.fill(BlockPosition(-2, 63, -2), BlockPosition(2, 63, 2), setup.session.state("stone"))
        val golem = setup.session.spawn<IronGolem>("iron_golem", Vec3d(0.5, 64.0, 0.5))
        golem.setOnGround(true)
        val random = Draws(ints = listOf(0))
        golem.random = random
        golem.physics.velocity.put(Vec3d(0.0005, 0.0, 0.0))
        golem.physics.sprintParticles()
        assertEquals(random.draws, 0)

        val edge = Draws()
        golem.random = edge
        golem.physics.velocity.put(Vec3d(sqrt(2.50000029E-7), 0.0, 0.0))
        assertFalse(golem.canSprintParticle())
        assertEquals(edge.draws, 1)
        golem.random = random

        golem.physics.velocity.put(Vec3d(0.01, 0.0, 0.0))
        golem.physics.sprintParticles()
        assertEquals(random.draws, 3)
        assertEquals(setup.particles.of("block").size, 1)
    }

    fun `A rabbit event 1 emits`() {
        val setup = setup()
        val grass = setup.session.state("grass_block")
        setup.session.world[BlockPosition(0, 63, 0)] = grass
        val rabbit = setup.session.spawn<Rabbit>("rabbit", Vec3d(0.5, 64.0, 0.5))
        rabbit.setOnGround(true)
        assertFalse(rabbit.canSprintParticle())
        val random = Draws()
        rabbit.random = random
        rabbit.handleEvent(1)
        assertEquals(random.draws, 2)
        assertEquals((setup.particles.of("block").single().data as BlockParticleData).blockState, grass)
        assertEquals(rabbit.jumpDuration, 15)
    }

    fun `B local player enters water`() {
        val setup = setup()
        setup.session.world[BlockPosition(3, 62, 7)] = setup.session.water()
        val player = setup.session.local(Vec3d(3.5, 62.5, 7.5))
        player.physics.velocity.put(Vec3d(0.0, -0.5, 0.0))
        player.physics.firstTick = false
        player.random = Draws(floats = listOf(0.75f, 0.25f))
        player.physics.submersion.tick()

        val sound = setup.audio.played.single()
        assertEquals(sound.sound, minecraft("entity.player.splash"))
        assertEquals(sound.category, SoundCategories.PLAYER)
        assertEquals(sound.volume, 0.1f)
        assertEquals(sound.pitch.toDouble(), 1.2000000476837158)
        assertEquals(sound.delay, 0)
        val particles = setup.particles.spawns.filter { it.type == minecraft("bubble") || it.type == minecraft("splash") }
        assertEquals(particles.map { it.type }, List(13) { minecraft("bubble") } + List(13) { minecraft("splash") })
        for (particle in particles) assertEquals(particle.position.y, 62.888889312744140625)
    }

    private fun PlaySession.waterTag(vararg fluids: String) {
        tags = TagManager(mapOf(MinecraftTagTypes.FLUID to TagList(mapOf(minecraft("water") to Tag<RegistryItem>(fluids.map { registries.fluid[minecraft(it)]!! }.toSet())))))
    }

    fun `B splash surface without water in the water tag`() {
        for ((y, surface) in listOf(62.5 to 62.0f + 8.0f / 9.0f, 61.5 to 61.0f)) {
            for (local in listOf(true, false)) {
                val setup = setup()
                val session = setup.session
                session.world[BlockPosition(3, 62, 7)] = session.water()
                session.waterTag()
                val player = if (local) session.local(Vec3d(3.5, y, 7.5)) else session.remote(Vec3d(3.5, y, 7.5))
                player.physics.firstTick = false
                player.physics.submersion.tick()
                val particles = setup.particles.of("bubble") + setup.particles.of("splash")
                assertEquals(particles.size, 26)
                for (particle in particles) assertEquals(particle.position.y, surface.toDouble())
            }
        }
    }

    fun `B splash surface with water in the water tag`() {
        val setup = setup()
        setup.session.world[BlockPosition(3, 62, 7)] = setup.session.water()
        setup.session.waterTag("water")
        val player = setup.session.remote(Vec3d(3.5, 61.5, 7.5))
        player.physics.firstTick = false
        player.physics.submersion.tick()
        assertEquals(setup.particles.of("splash").map { it.position.y }.toSet(), setOf(62.888889312744140625))
    }

    fun `B slime size splash surface without water in the water tag`() {
        val setup = setup()
        val session = setup.session
        session.world[BlockPosition(0, 62, 0)] = session.water()
        session.waterTag()
        val slime = session.spawn<Slime>("slime", Vec3d(0.5, 61.9, 0.5))
        slime.physics.submersion.tick()
        slime.random = Draws(ints = listOf(0))
        slime.set("SLIME_SIZE", 2)
        assertEquals(setup.particles.of("splash").map { it.position.y }.toSet(), setOf(61.0))
    }

    fun `B splash speeds`() {
        val setup = setup()
        val player = setup.session.local(Vec3d(0.5, 70.0, 0.5))
        assertEquals(Entity.splashSpeed(Vec3d(0.0, -0.5, 0.0), false), 0.1f)
        assertEquals(Entity.splashSpeed(Vec3d(0.0, -1.5, 0.0), false).toDouble(), 0.30000001192092896)
        assertEquals(Entity.splashSpeed(Vec3d(1.0, 0.0, 0.0), false), 0.08944272f, 1.0E-7f)
        assertEquals(Entity.splashSpeed(Vec3d(0.0, -10.0, 0.0), false), 1.0f)
        assertEquals(Entity.splashSpeed(Vec3d(0.0, -0.3, 0.0), true), 0.27f, 1.0E-7f)
        for (velocity in listOf(Vec3d(0.0, -1.5, 0.0), Vec3d(1.0, 0.0, 0.0), Vec3d(0.0, -10.0, 0.0))) player.waterSplash(velocity, 62.0)
        assertEquals(setup.audio.played.map { it.sound.path }, listOf("entity.player.splash.high_speed", "entity.player.splash", "entity.player.splash.high_speed"))
        assertEquals(setup.audio.played.last().volume, 1.0f)
    }

    fun `B remote player enters water`() {
        val setup = setup()
        setup.session.world[BlockPosition(3, 62, 7)] = setup.session.water()
        val player = setup.session.remote(Vec3d(3.5, 62.5, 7.5))
        player.physics.firstTick = false
        val random = Draws()
        player.random = random
        val seeds = Draws()
        setup.session.world::soundSeeds.forceSet(seeds)
        player.physics.submersion.tick()
        assertEquals(random.draws, 2 + 13 * 3 + 13 * 2)
        assertEquals(seeds.draws, 1)
        assertTrue(setup.audio.played.isEmpty())
        assertEquals(setup.particles.of("bubble").size, 13)
        assertEquals(setup.particles.of("splash").size, 13)

        player.set("ENTITY_SILENT", true)
        player.waterSplash(Vec3d(0.0, -0.5, 0.0), 62.0)
        assertEquals(seeds.draws, 1)
        assertTrue(setup.audio.played.isEmpty())
    }

    fun `B remote eye is only in counted water`() {
        val setup = setup()
        for (y in 60..62) setup.session.world[BlockPosition(3, y, 7)] = setup.session.water()
        val player = setup.session.remote(Vec3d(3.5, 60.0, 7.5))
        player.physics.submersion.tick()
        assertTrue(player.physics.submersion.eye is WaterFluid)

        val section = setup.session.world.chunks[ChunkPosition(0, 0)]!!.sections[3]!!
        section.blocks.overrideCounts(section.blocks.count, 0)
        player.physics.submersion.tick()
        assertNull(player.physics.submersion.eye)
    }

    fun `B body in water counts even when the eye is above the surface`() {
        val setup = setup()
        val session = setup.session
        session.world[BlockPosition(4, 62, 4)] = session.water()
        val zombie = session.spawn<LivingEntity>("zombie", Vec3d(4.5, 62.0, 4.5))
        zombie.physics.submersion.tick()
        assertTrue(zombie.physics.submersion[WaterFluid] > 0.0)
        assertNull(zombie.physics.submersion.eye)
        assertTrue(zombie.physics.inWater)
    }

    fun `B controlled horse uses the rider velocity`() {
        val setup = setup()
        val session = setup.session
        val horse = session.spawn<AbstractHorse>("horse", Vec3d(0.5, 64.0, 0.5))
        horse.equipment[EquipmentSlots.SADDLE] = ItemStack(session.registries.item[minecraft("saddle")]!!)
        val player = session.remote(Vec3d(0.5, 65.0, 0.5))
        player.attachment.vehicle = horse
        assertSame(horse.primaryPassenger, player)
        player.physics.velocity.put(Vec3d(0.0, -0.3, 0.0))
        horse.waterSplash(Vec3d(0.0, -1.0, 0.0), 64.5)
        assertTrue(setup.audio.played.isEmpty())
        val width = horse.dimensions.x
        for (spawn in setup.particles.of("splash")) {
            assertVec(spawn.velocity, 0.0, -0.3, 0.0)
            assertTrue(spawn.position.x in 0.5 - width..0.5 + width)
        }
        assertEquals(setup.particles.of("splash").size, Entity.splashCount(width))
    }

    fun `B spider jockey uses the skeleton velocity`() {
        val setup = setup()
        val session = setup.session
        val spider = session.spawn<Entity>("spider", Vec3d(0.5, 64.0, 0.5))
        val skeleton = session.spawn<Entity>("skeleton", Vec3d(0.5, 65.0, 0.5))
        skeleton.attachment.vehicle = spider
        assertSame(spider.controllingPassenger, skeleton)
        skeleton.physics.velocity.put(Vec3d(0.0, -0.3, 0.0))
        spider.waterSplash(Vec3d(0.0, -1.0, 0.0), 64.5)
        for (spawn in setup.particles.of("splash")) assertVec(spawn.velocity, 0.0, -0.3, 0.0)
        assertEquals(setup.particles.of("splash").size, Entity.splashCount(spider.dimensions.x))
    }

    fun `B projectiles splash after their first tick`() {
        for (name in listOf("snowball", "arrow")) {
            val setup = setup()
            val session = setup.session
            session.world.fill(BlockPosition(-3, 60, -3), BlockPosition(3, 62, 3), session.water())
            val projectile = session.spawn<Entity>(name, Vec3d(0.5, 70.0, 0.5))
            projectile.tick()
            assertTrue(setup.particles.of("splash").isEmpty(), name)
            projectile.physics.forceTeleport(Vec3d(0.5, 61.0, 0.5))
            projectile.tick()
            assertEquals(setup.particles.of("splash").size, Entity.splashCount(projectile.dimensions.x), name)
        }
    }

    fun `arrows in ground skip the fluid update`() {
        for (name in listOf("arrow", "trident")) {
            val setup = setup()
            val session = setup.session
            session.world.fill(BlockPosition(-3, 60, -3), BlockPosition(3, 62, 3), session.water())
            val arrow = session.spawn<AbstractArrow>(name, Vec3d(0.5, 70.0, 0.5))
            arrow.tick()
            arrow.physics.forceTeleport(Vec3d(0.5, 61.0, 0.5))
            arrow.inGround = true
            arrow.tick()
            assertEquals(arrow.inGroundTime, 1, name)
            assertTrue(setup.particles.of("splash").isEmpty(), name)
            assertTrue(arrow.physics.submersion.heights.isEmpty(), name)
            arrow.inGround = false
            arrow.tick()
            assertEquals(setup.particles.of("splash").size, Entity.splashCount(arrow.dimensions.x), name)
        }
    }

    fun `B splash counts`() {
        assertEquals(Entity.splashCount(0.25f), 6)
        assertEquals(Entity.splashCount(0.52f), 12)
        assertEquals(Entity.splashCount(2.08f), 43)
        assertEquals(Entity.splashCount(0.0f), 1)
        assertEquals(Entity.splashCount(0.6f), 13)
    }

    fun `B bubble velocity`() {
        val setup = setup()
        val player = setup.session.remote(Vec3d(0.5, 64.0, 0.5))
        player.random = Draws(List(3) { 0.5 })
        player.waterSplash(Vec3d(0.1, -0.4, 0.0), 64.0)
        assertVec(setup.particles.of("bubble").first().velocity, 0.1, -0.5000000014901161, 0.0, 0.0)
    }

    fun `B slime size in water`() {
        val setup = setup()
        val session = setup.session
        session.world.fill(BlockPosition(-3, 60, -3), BlockPosition(3, 66, 3), session.water())
        val slime = session.spawn<Slime>("slime", Vec3d(0.5, 62.0, 0.5))
        val random = Draws(ints = listOf(0))
        slime.random = random
        slime.set("SLIME_SIZE", 2)
        assertEquals(random.draws, 0)
        slime.physics.submersion.tick()
        slime.set("SLIME_SIZE", 2)
        assertEquals(slime.dimensions.x, 1.04f)
        assertEquals(setup.particles.of("bubble").size, 22)
        assertEquals(setup.particles.of("splash").size, 22)

        val dry = session.spawn<Slime>("slime", Vec3d(0.5, 80.0, 0.5))
        val dryRandom = Draws(ints = listOf(0))
        dry.random = dryRandom
        dry.physics.submersion.tick()
        dry.set("SLIME_SIZE", 2)
        assertEquals(dryRandom.draws, 0)
    }

    fun `B lava entered`() {
        val setup = setup()
        setup.session.world[BlockPosition(3, 62, 7)] = setup.session.registries.block[LavaFluid]!!.states.default
        val player = setup.session.remote(Vec3d(3.5, 62.5, 7.5))
        player.physics.firstTick = false
        val random = Draws()
        player.random = random
        player.physics.submersion.tick()
        assertTrue(player.physics.submersion[LavaFluid] > 0.0)
        assertEquals(random.draws, 0)
        assertTrue(setup.particles.spawns.isEmpty())
    }

    fun `B minecart splashes from its second tick`() {
        val setup = setup()
        val session = setup.session
        session.world.fill(BlockPosition(-3, 60, -3), BlockPosition(3, 62, 3), session.water())
        val cart = session.spawn<Entity>("minecart", Vec3d(0.5, 70.0, 0.5))
        cart.tick()
        assertTrue(setup.particles.of("bubble").isEmpty())
        cart.physics.forceTeleport(Vec3d(0.5, 61.0, 0.5))
        cart.tick()
        assertEquals(setup.particles.of("bubble").size, 21)
        assertEquals(setup.particles.of("splash").size, 21)
        assertTrue(setup.audio.played.isEmpty())
    }

    fun `B minecart created in water`() {
        val setup = setup()
        val session = setup.session
        session.world.fill(BlockPosition(-3, 60, -3), BlockPosition(3, 62, 3), session.water())
        val cart = session.spawn<Entity>("minecart", Vec3d(0.5, 61.0, 0.5))
        assertFalse(cart.hasBaseTick)
        cart.tick()
        assertTrue(cart.physics.submersion[WaterFluid] > 0.0)
        assertTrue(cart.physics.inWater)
        assertFalse(cart.physics.firstTick)
        cart.tick()
        assertTrue(setup.particles.of("bubble").isEmpty())
    }

    fun `B text display in water runs no fluid update`() {
        val setup = setup()
        val session = setup.session
        session.world.fill(BlockPosition(-3, 60, -3), BlockPosition(3, 62, 3), session.water())
        val display = session.spawn<Entity>("text_display", Vec3d(0.5, 61.5, 0.5))
        assertFalse(display.hasBaseTick)
        display.tick()
        display.tick()
        assertTrue(display.physics.submersion.heights.isEmpty())
        assertFalse(display.physics.inWater)
        assertTrue(display.physics.firstTick)
        assertTrue(setup.particles.of("bubble").isEmpty())

        display.physics.submersion.tick()
        assertTrue(display.physics.inWater)
    }

    fun `B primed tnt never splashes`() {
        val setup = setup()
        val session = setup.session
        session.world.fill(BlockPosition(-3, 60, -3), BlockPosition(3, 62, 3), session.water())
        val tnt = session.spawn<Entity>("tnt", Vec3d(0.5, 70.0, 0.5))
        tnt.tick()
        tnt.physics.forceTeleport(Vec3d(0.5, 61.0, 0.5))
        tnt.tick()
        tnt.tick()
        assertTrue(setup.particles.of("bubble").isEmpty())
    }

    private fun Setup.panda(position: Vec3d = Vec3d(3.5, 64.0, 0.5)): Panda {
        session.world.fill(BlockPosition(-8, 63, -8), BlockPosition(8, 63, 8), session.state("stone"))
        val panda = session.spawn<Panda>("panda", position)
        panda.setOnGround(true)
        panda.physics.velocity.put(Vec3d(0.0, -0.0784, 0.0))
        return panda
    }

    private fun Setup.sneeze() {
        val sneezer = session.spawn<Panda>("panda", Vec3d(0.5, 70.0, 0.5))
        sneezer.set("PANDA_FLAGS", 0x02.toByte())
        sneezer.set("PANDA_SNEEZE_TIMER", 20)
        val before = particles.of("sneeze").size
        sneezer.tick()
        assertEquals(particles.of("sneeze").size, before + 1)
    }

    fun `C sneeze jump velocity in a water splash`() {
        val setup = setup()
        val panda = setup.panda()
        panda.physics.velocity.put(Vec3d(0.0, 0.41999998688697815, 0.0))
        setup.session.world.fill(BlockPosition(2, 64, -1), BlockPosition(4, 65, 1), setup.session.water())
        panda.physics.firstTick = false
        panda.random = Draws()
        panda.physics.submersion.tick()
        assertEquals(setup.particles.of("bubble").size, Entity.splashCount(panda.dimensions.x))
        for ((index, spawn) in setup.particles.of("bubble").withIndex()) assertEquals(spawn.velocity.y, 0.41999998688697815 - 0.5 * 0.2f, 1.0E-12, "$index")
        for (spawn in setup.particles.of("splash")) assertEquals(spawn.velocity.y, 0.41999998688697815)
    }

    fun `C sprinting panda sprint particle`() {
        val setup = setup()
        val panda = setup.panda()
        panda.sprinting()
        panda.physics.velocity.put(Vec3d(0.0, 0.41999998688697815, 0.2))
        panda.physics.sprintParticles()
        assertVec(setup.particles.of("block").single().velocity, 0.0, 1.5, -0.8)
    }

    fun `C panda jumps at a sneeze`() {
        val setup = setup()
        val panda = setup.panda()
        val position = panda.physics.position
        setup.sneeze()
        assertEquals(panda.physics.velocity.y, 0.41999998688697815)
        assertEquals(panda.physics.position, position)
    }

    fun `C panda jumps on honey`() {
        val setup = setup()
        val panda = setup.panda()
        setup.session.world[BlockPosition(3, 63, 0)] = setup.session.state("honey_block")
        setup.sneeze()
        assertEquals(panda.physics.velocity.y, 0.20999999344348907)
    }

    fun `C panda jumps with jump boost`() {
        val setup = setup()
        val panda = setup.panda()
        panda.effects += StatusEffectInstance(MovementEffect.JumpBoost, 0, 100.ticks)
        setup.sneeze()
        assertEquals(panda.physics.velocity.y, 0.5199999809265137)
    }

    fun `C panda keeps a higher velocity`() {
        val setup = setup()
        val panda = setup.panda()
        panda.physics.velocity.put(Vec3d(0.0, 0.5, 0.0))
        setup.sneeze()
        assertEquals(panda.physics.velocity.y, 0.5)
    }

    fun `C sprinting panda jumps forwards`() {
        val setup = setup()
        val panda = setup.panda()
        panda.sprinting()
        setup.sneeze()
        assertEquals(panda.physics.velocity.y, 0.41999998688697815)
        assertEquals(panda.physics.velocity.z, 0.2f.toDouble())
    }

    fun `C worried panda in thunder`() {
        val setup = setup()
        val panda = setup.panda()
        panda.set("PANDA_MAIN_GENE", 2.toByte())
        setup.session.world.dimension = DimensionProperties(skyLight = true)
        setup.session.world.weather = WorldWeather(rain = 1.0f, thunder = 1.0f)
        assertTrue(setup.session.world.thundering)
        setup.sneeze()
        assertEquals(panda.physics.velocity.y, -0.0784)

        setup.session.world.weather = WorldWeather(rain = 1.0f, thunder = 0.9f)
        assertFalse(setup.session.world.thundering)
        setup.sneeze()
        assertEquals(panda.physics.velocity.y, 0.41999998688697815)
    }

    fun `C hidden gene variant`() {
        val setup = setup()
        val panda = setup.panda()
        panda.set("PANDA_MAIN_GENE", 4.toByte())
        panda.set("PANDA_HIDDEN_GENE", 5.toByte())
        setup.session.world.weather = WorldWeather(rain = 1.0f, thunder = 1.0f)
        assertFalse(panda.isWorried)
        assertTrue(panda.canPerformActions)
    }

    fun `C pandas that do not jump`() {
        val cases: List<Pair<String, (Setup, Panda) -> Unit>> = listOf(
            "baby" to { _, panda -> panda.set("AGEABLE_IS_BABY", true) },
            "sitting" to { _, panda -> panda.set("PANDA_FLAGS", 0x08.toByte()) },
            "eating" to { _, panda -> panda.set("PANDA_EAT_TIMER", 3) },
            "rolling" to { _, panda -> panda.set("PANDA_FLAGS", 0x04.toByte()) },
            "on back" to { _, panda -> panda.set("PANDA_FLAGS", 0x10.toByte()) },
            "in water" to { setup, panda -> setup.session.world[BlockPosition(3, 64, 0)] = setup.session.water(); panda.physics.submersion.tick() },
            "in the air" to { _, panda -> panda.setOnGround(false) },
        )
        for ((name, configure) in cases) {
            val setup = setup()
            val panda = setup.panda()
            configure(setup, panda)
            panda.physics.velocity.put(Vec3d(0.0, -0.0784, 0.0))
            setup.sneeze()
            assertEquals(panda.physics.velocity.y, -0.0784, name)
        }
    }

    private fun Setup.horse(name: String = "horse", id: Int = 10): AbstractHorse {
        session.world.fill(BlockPosition(-8, 63, -8), BlockPosition(8, 63, 8), session.state("stone"))
        val horse = session.spawn<AbstractHorse>(name, Vec3d(0.5, 64.0, 0.5), id)
        horse._id = id
        horse.setOnGround(true)
        return horse
    }

    fun `D mouth flag from data`() {
        val horse = setup().horse()
        horse.data[AbstractHorse.FLAGS_DATA] = 0x40.toByte()
        assertEquals(horse.mouth, 0.0f)
        horse.tick()
        assertEquals(horse.mouth, 0.75f, 1.0E-6f)
        horse.tick()
        assertEquals(horse.mouth, 0.975f, 1.0E-6f)
        horse.tick()
        assertEquals(horse.mouth, 1.0f)
        assertEquals(horse.mouthCounter, 0)
        assertTrue(horse.isMouthOpen)
    }

    fun `D rider rearing counter`() {
        val setup = setup()
        val horse = setup.horse()
        horse.equipment[EquipmentSlots.SADDLE] = ItemStack(setup.session.registries.item[minecraft("saddle")]!!)
        val player = setup.session.local(Vec3d(0.5, 65.0, 0.5))
        player.attachment.vehicle = horse
        assertTrue(horse.clientControlled)
        horse.isEating = true
        horse.onPlayerJump(50)
        assertTrue(horse.isRearing)
        assertFalse(horse.isEating)
        assertEquals(horse.standCounter, 20)
        for (tick in 1..19) {
            horse.tick()
            assertEquals(horse.standCounter, 20 - tick)
            assertTrue(horse.isRearing)
            if (tick == 1) assertEquals(horse.stand, 0.45f, 1.0E-6f)
        }
        val stand = horse.stand
        horse.tick()
        assertEquals(horse.standCounter, 0)
        assertFalse(horse.isRearing)
        assertTrue(horse.stand < stand)
    }

    fun `D llama and camel never rear`() {
        for (name in listOf("llama", "camel")) {
            val setup = setup()
            val mount = setup.horse(name)
            mount.equipment[EquipmentSlots.SADDLE] = ItemStack(setup.session.registries.item[minecraft("saddle")]!!)
            setup.session.local(Vec3d(0.5, 65.0, 0.5)).attachment.vehicle = mount
            mount.onPlayerJump(50)
            assertFalse(mount.isRearing, name)
            assertEquals(mount.standCounter, 0, name)
        }
    }

    fun `D rearing from data stays`() {
        val horse = setup().horse()
        horse.data[AbstractHorse.FLAGS_DATA] = 0x20.toByte()
        repeat(40) { horse.tick() }
        assertTrue(horse.isRearing)
        assertEquals(horse.standCounter, 0)
    }

    fun `D riding step resets rearing`() {
        val setup = setup()
        val horse = setup.horse()
        val player = setup.session.local(Vec3d(0.5, 64.0, 2.5))
        horse.data[AbstractHorse.FLAGS_DATA] = 0x30.toByte()
        horse.standCounter = 12
        val target = EntityTarget(Vec3d(0.5, 65.0, 0.5), 2.0, Directions.SOUTH, horse)
        setup.session.camera.interactions.use.interact(target, Hands.MAIN, null)
        assertFalse(horse.isRearing)
        assertFalse(horse.isEating)
        assertEquals(horse.standCounter, 0)
        assertNull(player.attachment.vehicle)
    }

    fun `D riding step conditions`() {
        val setup = setup()
        val player = setup.session.local(Vec3d(0.5, 64.0, 2.5))
        val horse = setup.horse()
        assertTrue(horse.reachesRidingStep(player))
        horse.set("ABSTRACT_HORSE_FLAGS", 0x02.toByte())
        player.input = PlayerMovementInput(sneak = true)
        assertFalse(horse.reachesRidingStep(player))
        player.input = PlayerMovementInput()
        horse.set("AGEABLE_IS_BABY", true)
        assertFalse(horse.reachesRidingStep(player))

        val skeleton = setup.horse("skeleton_horse", 11)
        assertFalse(skeleton.reachesRidingStep(player))
        skeleton.set("ABSTRACT_HORSE_FLAGS", 0x02.toByte())
        assertTrue(skeleton.reachesRidingStep(player))

        val camel = setup.horse("camel", 12)
        assertTrue(camel.reachesRidingStep(player))
        setup.session.remote(Vec3d(0.5, 65.0, 0.5)).attachment.vehicle = camel
        assertTrue(camel.reachesRidingStep(player))
        setup.session.remote(Vec3d(0.5, 65.0, 0.5)).attachment.vehicle = camel
        assertFalse(camel.reachesRidingStep(player))
    }

    fun `D rider input while rearing`() {
        val setup = setup()
        val horse = setup.horse()
        horse.equipment[EquipmentSlots.SADDLE] = ItemStack(setup.session.registries.item[minecraft("saddle")]!!)
        val player = setup.session.local(Vec3d(0.5, 65.0, 0.5))
        player.attachment.vehicle = horse
        player.physics().input.forwards = 1.0f
        horse.physics().onGround = true
        horse.data[AbstractHorse.FLAGS_DATA] = 0x20.toByte()
        assertEquals(horse.physics().computeRiddenInput(player).forwards, 0.0f)
        horse.data[AbstractHorse.FLAGS_DATA] = 0x00.toByte()
        horse.onPlayerJump(50)
        assertTrue(horse.isRearing)
        assertEquals(horse.physics().computeRiddenInput(player).forwards, 1.0f)
    }
}
