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

package org.libreblock.gui.rendering.particle

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.biomes.BiomePrecipitation
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.misc.event.world.LevelEventHandler
import org.libreblock.data.registries.misc.event.world.LevelEventTestUtil
import org.libreblock.data.world.ambient.AmbientDisplay
import org.libreblock.data.world.environment.AmbientParticleEntry
import org.libreblock.data.world.environment.AttributeMap
import org.libreblock.data.world.environment.AttributeModifier
import org.libreblock.data.world.environment.DimensionEnvironment
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.data.world.environment.EnvironmentInput
import org.libreblock.data.world.particle.AbstractParticleRenderer
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.particle.ParticleTestUtil.Scripted
import org.libreblock.gui.rendering.particle.ParticleTestUtil.ticks
import org.libreblock.gui.rendering.particle.types.BillboardParticle
import org.libreblock.gui.rendering.particle.types.FireworkParticles
import org.libreblock.gui.rendering.particle.types.FireworkStarterParticle
import org.libreblock.gui.rendering.particle.types.Particle
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.data.registries.particle.data.ParticleData
import org.libreblock.gui.rendering.particle.types.SuspendedParticle
import org.libreblock.gui.rendering.particle.types.TrackingEmitter
import org.libreblock.protocol.packets.c2s.common.SettingsC2SP.ParticleStatuses
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil
import org.libreblock.protocol.packets.s2c.play.world.ParticleS2CP
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.nio.ByteBuffer

/** Rules 1 to 8 and 148 of spec `rendering/particles`: the insertion paths, the setting and distance rules and render-group admission. */
@Test(groups = ["particle"])
class ParticleInsertionTest {

    private fun setup(status: ParticleStatuses = ParticleStatuses.ALL, camera: Vec3d = Vec3d(0.0, 64.0, 0.0)): Pair<org.libreblock.protocol.network.session.play.PlaySession, ParticleTestUtil.Recorder> {
        val session = ParticleTestUtil.session()
        session.profiles.particle.status = status
        session.player.forceTeleport(camera)
        return session to ParticleTestUtil.recorder(session)
    }

    fun `always-visible form ignores the type override`() {
        val (session, renderer) = setup(camera = Vec3d(33.0, 64.0, 0.0))
        val explosion = ParticleTestUtil.type(session, "explosion")
        assertTrue(explosion.overrideLimiter)
        assertNull(renderer.insert(session, explosion, Vec3d(0.0, 64.0, 0.0), alwaysVisible = true))
        assertEquals(renderer.requests.size, 0)
        assertNotNull(renderer.insert(session, explosion, Vec3d(0.0, 64.0, 0.0)))
    }

    fun `ordinary types are dropped beyond 32 blocks and on minimal`() {
        val (session, renderer) = setup(camera = Vec3d(32.0, 64.0, 0.0))
        val smoke = ParticleTestUtil.type(session, "smoke")
        assertNotNull(renderer.insert(session, smoke, Vec3d(0.0, 64.0, 0.0)))
        assertNull(renderer.insert(session, smoke, Vec3d(-0.5, 64.0, 0.0)))
        session.profiles.particle.status = ParticleStatuses.MINIMAL
        assertNull(renderer.insert(session, smoke, Vec3d(31.0, 64.0, 0.0)))
        assertNotNull(renderer.insert(session, smoke, Vec3d(31.0, 64.0, 0.0), override = true))
    }

    fun `setting draws`() {
        val (session, _) = setup(ParticleStatuses.MINIMAL)
        val smoke = ParticleTestUtil.type(session, "smoke")
        val level = Scripted(0, 1)
        ParticleTestUtil.level(session, level)
        assertTrue(AbstractParticleRenderer.admit(session, smoke, Vec3d(0.0, 64.0, 0.0), alwaysVisible = true))
        assertEquals(level.draws, 2)
        val minimal = Scripted(0, 0)
        ParticleTestUtil.level(session, minimal)
        assertFalse(AbstractParticleRenderer.admit(session, smoke, Vec3d(0.0, 64.0, 0.0), alwaysVisible = true))
        assertEquals(minimal.draws, 2)
        val none = Scripted()
        ParticleTestUtil.level(session, none)
        assertFalse(AbstractParticleRenderer.admit(session, smoke, Vec3d(0.0, 64.0, 0.0)))
        assertEquals(none.draws, 0)
    }

    fun `breaking start terrain particle`() {
        val (session, _) = setup(ParticleStatuses.MINIMAL, Vec3d(40.0, 64.0, 0.0))
        var before: DoubleArray? = null
        val renderer = object : ParticleTestUtil.Recorder() {
            override fun spawn(session: org.libreblock.protocol.network.session.play.PlaySession, type: ParticleType, position: Vec3d, velocity: MVec3d, data: ParticleData, configure: ((Particle) -> Unit)?): Particle? {
                return super.spawn(session, type, position, velocity, data) {
                    val particle = it as BillboardParticle
                    before = doubleArrayOf(particle.quadSize.toDouble(), particle.velocityX, particle.velocityY, particle.velocityZ)
                    configure?.invoke(it)
                }
            }
        }
        session.world.particle = renderer
        val stone = LevelEventTestUtil.state(session, "stone")
        session.world[BlockPosition(0, 64, 0)] = stone
        ParticleTestUtil.level(session, Scripted(0.0, 0.0, 0.0))
        LevelEventHandler.terrainFace(session, BlockPosition(0, 64, 0), stone, Directions.UP)
        assertEquals(renderer.requests.size, 1)
        val request = renderer.requests[0]
        assertEquals(request.type, "block")
        assertEquals(request.position, Vec3d(0.10000000149011612, 65.10000000149011612, 0.10000000149011612))
        assertEquals(request.velocity, Vec3d(0.0, 0.0, 0.0))
        val particle = request.particle as BillboardParticle
        assertEquals(particle.width, 0.12000000476837158f)
        assertEquals(particle.height, 0.12000000476837158f)
        val (quad, vx, vy, vz) = before!!.toList()
        assertEquals(particle.quadSize, quad.toFloat() * 0.6f)
        assertEquals(particle.velocityX, vx * 0.2f)
        assertEquals(particle.velocityY, (vy - 0.1f) * 0.2f + 0.1f)
        assertEquals(particle.velocityZ, vz * 0.2f)
        assertEquals(renderer.added, listOf(particle))
    }

    fun `tracking emitter`() {
        val (session, renderer) = setup()
        val entity = session.player
        entity.forceTeleport(Vec3d(0.0, 64.0, 0.0))
        val draws = MutableList<Any>(6) { 0.0f } + listOf(0.5f, 0.5f, 0.5f) + List(3 * 16 * 3) { 0.99f }
        val emitter = TrackingEmitter(session, entity, minecraft("crit"), random = Scripted(*draws.toTypedArray()))
        assertEquals(emitter.life, 1)
        assertEquals(renderer.count("crit"), 1)
        val request = renderer.requests[0]
        assertEquals(request.position.x, 0.0)
        assertEquals(request.position.y, 64.0 + 1.8f * 0.5f, 1.0E-6)
        assertEquals(request.position.z, 0.0)
        assertEquals(request.velocity, Vec3d(0.0, 0.2, 0.0))
        renderer += emitter
        renderer.engine.tick()
        assertEquals(emitter.life, 2)
        assertFalse(emitter.removed)
        renderer.engine.tick()
        assertEquals(emitter.life, 3)
        assertTrue(emitter.removed)
        assertEquals(renderer.count("crit"), 1)
        assertTrue(renderer.engine.emitters.isEmpty())
    }

    fun `campfire bursts are always-visible cosy or signal smoke`() {
        for (signal in listOf(false, true)) {
            val (session, renderer) = setup(camera = Vec3d(100.0, 64.0, 0.0))
            val state = LevelEventTestUtil.state(session, "campfire", BlockProperties.LIT to true, BlockProperties.CAMPFIRE_SIGNAL_FIRE to signal)
            val campfire = org.libreblock.data.entities.block.CampfireBlockEntity(session, BlockPosition(10, 64, 20), state)
            ParticleTestUtil.level(session, Scripted(0.05f, 0, 0.6, true, 0.2, 0.3, 0.9, false, 0, 0.6, true, 0.2, 0.3, 0.9, false, 0))
            campfire.tick()
            assertEquals(renderer.requests.map { it.type }, List(2) { if (signal) "campfire_signal_smoke" else "campfire_cosy_smoke" })
            assertEquals(renderer.requests[0].position.x, 10.7, 1.0E-9); assertEquals(renderer.requests[0].position.y, 64.5, 1.0E-9); assertEquals(renderer.requests[0].position.z, 20.2, 1.0E-9)
            assertEquals(renderer.requests[0].velocity, Vec3d(0.0, 0.07, 0.0))
        }
    }

    fun `firework with no explosions inserts poofs`() {
        val (session, renderer) = setup(ParticleStatuses.MINIMAL, Vec3d(100.0, 64.0, 0.0))
        val level = Scripted(1, 1.0, -2.0, 1, 0.0, 0.4, 0)
        ParticleTestUtil.level(session, level)
        FireworkParticles.explode(session, 0.0, 64.0, 0.0, 0.0, 0.0, 0.0, emptyList(), true)
        assertEquals(renderer.requests.map { it.type }, listOf("poof", "poof"))
        assertTrue(renderer.requests.all { it.position == Vec3d(0.0, 64.0, 0.0) })
        assertTrue(renderer.added.none { it is FireworkStarterParticle })
        assertEquals(renderer.requests[0].velocity, Vec3d(0.05, 0.005, -0.1))
        assertEquals(renderer.requests[1].velocity, Vec3d(0.0, 0.005, 0.4 * 0.05))
        assertEquals(level.draws, 7)
    }

    fun `firework poofs on decreased`() {
        val (session, renderer) = setup(ParticleStatuses.DECREASED, Vec3d(100.0, 64.0, 0.0))
        val level = Scripted(1, 1.0, -2.0, 0, 1, 0.0, 0.4, 0, 0)
        ParticleTestUtil.level(session, level)
        FireworkParticles.explode(session, 0.0, 64.0, 0.0, 0.0, 0.0, 0.0, emptyList(), true)
        assertEquals(renderer.count("poof"), 2)
        assertEquals(renderer.requests[0].velocity, Vec3d(0.05, 0.005, -0.1))
        assertEquals(renderer.requests[1].velocity, Vec3d(0.0, 0.005, 0.4 * 0.05))
        assertEquals(level.draws, 9)
    }

    private fun packet(session: org.libreblock.protocol.network.session.play.PlaySession, count: Int, randomization: Int, distance: Float, speed: Float, type: String = "explosion", override: Boolean = false): ParticleS2CP {
        val buffer = ByteBuffer.allocate(64)
        buffer.put(session.registries.particleType.getId(ParticleTestUtil.type(session, type)).toByte())
        buffer.put(if (override) 1 else 0).put(0)
        buffer.putDouble(1.0).putDouble(64.0).putDouble(2.0)
        repeat(3) { buffer.putFloat(distance) }
        repeat(3) { buffer.putFloat(speed) }
        buffer.put(count.toByte()).put(randomization.toByte())
        return ParticleS2CP(PlayInByteBuffer(buffer.array().copyOf(buffer.position()), session))
    }

    private fun packetSession(): Pair<org.libreblock.protocol.network.session.play.PlaySession, ParticleTestUtil.Recorder> {
        val session = PlayPacketTestUtil.session()
        session.profiles.particle.status = ParticleStatuses.ALL
        session.player.forceTeleport(Vec3d(0.0, 64.0, 0.0))
        return session to ParticleTestUtil.recorder(session)
    }

    fun `packet count 0`() {
        val (session, renderer) = packetSession()
        packet(session, 0, 0, 2.0f, 0.5f).handle(session)
        assertEquals(renderer.requests.size, 1)
        assertEquals(renderer.requests[0].position, Vec3d(1.0, 64.0, 2.0))
        assertEquals(renderer.requests[0].velocity, Vec3d(1.0, 1.0, 1.0))
    }

    fun `packet count 1 scatters`() {
        val (session, renderer) = packetSession()
        packet(session, 1, 0, 0.0f, 1.0f).handle(session)
        assertEquals(renderer.requests.size, 1)
        assertEquals(renderer.requests[0].position, Vec3d(1.0, 64.0, 2.0))
        assertTrue(renderer.requests[0].velocity != Vec3d(0.0, 0.0, 0.0))
    }

    private fun draws(draw: ParticleRandom.() -> Unit): Double {
        val random = ParticleRandom(5L)
        random.draw()
        return random.nextDouble()
    }

    fun `packet draws for every attempt also when it is dropped`() {
        val (session, renderer) = setup(camera = Vec3d(34.0, 64.0, 2.0))
        for ((randomization, expected) in listOf(draws { repeat(30) { nextGaussian() } }, draws { repeat(15) { nextDouble() } }, draws { repeat(30) { nextDouble() } }).withIndex()) {
            for (override in listOf(false, true)) {
                renderer.requests.clear()
                ParticleS2CP.RANDOM.setSeed(5L)
                packet(session, 5, randomization, 0.0f, 0.0f, "flame", override).handle(session)
                assertEquals(renderer.requests.size, if (override) 5 else 0)
                assertEquals(ParticleS2CP.RANDOM.nextDouble(), expected)
            }
        }
    }

    fun `packet with a negative count spawns nothing`() {
        val (session, renderer) = packetSession()
        val buffer = ByteBuffer.allocate(96)
        buffer.put(session.registries.particleType.getId(ParticleTestUtil.type(session, "explosion")).toByte())
        buffer.put(1).put(0).putDouble(0.0).putDouble(64.0).putDouble(0.0)
        repeat(6) { buffer.putFloat(0.0f) }
        repeat(4) { buffer.put(-1) }
        buffer.put(0x0F).put(0)
        val packet = ParticleS2CP(PlayInByteBuffer(buffer.array().copyOf(buffer.position()), session))
        assertEquals(packet.count, -1)
        packet.handle(session)
        assertEquals(renderer.requests.size, 0)
    }

    fun `packet alternative randomization copies the speeds`() {
        val (session, renderer) = packetSession()
        packet(session, 3, 1, 0.0f, 0.25f).handle(session)
        assertEquals(renderer.requests.size, 3)
        for (request in renderer.requests) {
            assertEquals(request.position, Vec3d(1.0, 64.0, 2.0))
            assertEquals(request.velocity, Vec3d(0.25, 0.25, 0.25))
        }
    }

    fun `packet alternative with speed scales the speeds`() {
        val (session, renderer) = packetSession()
        packet(session, 4, 2, 1.0f, 0.5f).handle(session)
        assertEquals(renderer.requests.size, 4)
        for (request in renderer.requests) {
            assertTrue(request.position.x in 1.0..2.0 && request.position.y in 64.0..65.0 && request.position.z in 2.0..3.0, "${request.position}")
            assertTrue(request.velocity.x in 0.0..0.5 && request.velocity.y in 0.0..0.5 && request.velocity.z in 0.0..0.5, "${request.velocity}")
        }
    }

    fun `render group cap`() {
        val engine = ParticleEngine(Scripted())
        val session = ParticleTestUtil.session()
        val group = ArrayList<org.libreblock.gui.rendering.particle.types.Particle>()
        repeat(ParticleEngine.RESERVOIR_START) { assertTrue(engine.admit(group)); group += org.libreblock.gui.rendering.particle.types.ElderGuardianParticle(session, 0.0, 0.0, 0.0, Scripted()) }
        assertEquals(group.size, 12288)
        assertTrue(ParticleEngine(Scripted(0.99f)).admit(group))
        while (group.size < 16383) group += group[0]
        assertFalse(ParticleEngine(Scripted(Math.scalb(1.0f, -24))).admit(group))
        assertTrue(ParticleEngine(Scripted(Math.scalb(1.0f, -25))).admit(group))
        assertTrue(ParticleEngine(Scripted(0.0f)).admit(group))
        group += group[0]
        assertFalse(ParticleEngine(Scripted(0.0f)).admit(group))
        assertEquals(engine.random.let { (it as Scripted).draws }, 0)
    }

    fun `groups are capped separately`() {
        val session = ParticleTestUtil.session()
        val engine = ParticleEngine(Scripted())
        engine.groups[ParticleGroups.BILLBOARD]!!.addAll(List(16384) { org.libreblock.gui.rendering.particle.types.ElderGuardianParticle(session, 0.0, 0.0, 0.0, Scripted()) })
        val guardian = org.libreblock.gui.rendering.particle.types.ElderGuardianParticle(session, 0.0, 0.0, 0.0, Scripted())
        engine.add(guardian)
        engine.tick()
        assertEquals(engine[ParticleGroups.ELDER_GUARDIAN], listOf(guardian))
    }

    fun `spore blossom count limit`() {
        val (session, renderer) = setup()
        val spores = List(1001) { ParticleTestUtil.create(session, "spore_blossom_air", 0.5, 64.5, 0.5) as SuspendedParticle }
        for (spore in spores) renderer.add(spore)
        assertEquals(renderer.engine.spores, 1000)
        assertEquals(renderer.engine.queue.size, 1000)
        spores[0].remove()
        assertEquals(renderer.engine.spores, 999)
        renderer.add(spores[1000])
        assertEquals(renderer.engine.spores, 1000)
    }

    fun `weather count and seed`() {
        assertEquals(ParticleWeather.count(10, 1.0f, ParticleStatuses.ALL), 99)
        assertEquals(ParticleWeather.count(10, 1.0f, ParticleStatuses.DECREASED), 49)
        assertEquals(ParticleWeather.count(10, 0.5f, ParticleStatuses.ALL), 24)
        assertEquals(ParticleWeather.count(10, 0.5f, ParticleStatuses.DECREASED), 12)
        assertEquals(ParticleWeather.seed(2L), 625974462L)
    }

    fun `weather without rain draws nothing`() {
        val (session, renderer) = setup()
        session.world.environment.splashes.tick(Vec3d(0.5, 64.0, 0.5), 0.0f, 10, ParticleStatuses.ALL)
        assertEquals(renderer.requests.size, 0)
    }

    fun `weather point height`() {
        val (session, renderer) = setup()
        val stone = LevelEventTestUtil.state(session, "stone")
        session.world[BlockPosition(0, 63, 0)] = stone
        assertEquals(ParticleWeather.height(stone, BlockPosition(0, 63, 0), 1.0, 0.5), 0.0)
        assertEquals(ParticleWeather.height(stone, BlockPosition(0, 63, 0), 1.0 - Math.scalb(1.0, -24), 0.5), 1.0)
        assertEquals(ParticleWeather.height(null, BlockPosition(0, 63, 0), 0.5, 0.5), 0.0)
        ParticleWeather.point(session, renderer, 0, 64, 0, 1.0, 0.5)
        ParticleWeather.point(session, renderer, 0, 64, 0, 1.0 - Math.scalb(1.0, -24), 0.5)
        assertEquals(renderer.requests.map { it.type }, listOf("rain", "rain"))
        assertEquals(renderer.requests[0].position, Vec3d(1.0, 63.0, 0.5))
        assertEquals(renderer.requests[1].position, Vec3d(1.0 - Math.scalb(1.0, -24), 64.0, 0.5))
    }

    fun `weather point swaps x and z on asymmetric collision shape`() {
        val (session, renderer) = setup()
        val stairs = LevelEventTestUtil.state(session, "oak_stairs", BlockProperties.FACING_HORIZONTAL to Directions.EAST)
        session.world[BlockPosition(0, 63, 0)] = stairs
        assertEquals(ParticleWeather.height(stairs, BlockPosition(0, 63, 0), 0.75, 0.25), 0.5)
        assertEquals(ParticleWeather.height(stairs, BlockPosition(0, 63, 0), 0.25, 0.75), 1.0)
        ParticleWeather.point(session, renderer, 0, 64, 0, 0.75, 0.25)
        ParticleWeather.point(session, renderer, 0, 64, 0, 0.25, 0.75)
        assertEquals(renderer.requests[0].position, Vec3d(0.75, 63.5, 0.25))
        assertEquals(renderer.requests[1].position, Vec3d(0.25, 64.0, 0.75))
    }

    fun `weather point height applies position offsets`() {
        val (session, renderer) = setup()
        val bamboo = LevelEventTestUtil.state(session, "bamboo")
        val position = BlockPosition(0, 63, 0)
        session.world[position] = bamboo
        assertEquals(ParticleWeather.height(bamboo, position, 0.25, 0.25), 1.0)
        assertEquals(ParticleWeather.height(bamboo, position, 0.5, 0.5), 0.0)
        ParticleWeather.point(session, renderer, 0, 64, 0, 0.25, 0.25)
        assertEquals(renderer.requests.single().position, Vec3d(0.25, 64.0, 0.25))
    }

    fun `ambient particles follow rule 6`() {
        val (session, renderer) = setup()
        val nether = DimensionEnvironment.SHIPPED[DimensionEnvironment.NETHER]!!
        val attributes: AttributeMap = mapOf(EnvironmentAttributes.AMBIENT_PARTICLES to AttributeModifier.Override(listOf(AmbientParticleEntry(minecraft("crimson_spore"), 0.5f))))
        val input = EnvironmentInput(nether, nether.identifier, false, { _, _, _ -> attributes }, attributes.keys)
        val pos = BlockPosition(0, 64, 0)
        ParticleTestUtil.level(session, Scripted(0.5f, 0.25, 0.5, 0.75))
        AmbientDisplay.visit(session, pos, Scripted(), input)
        assertEquals(renderer.requests.size, 1)
        assertEquals(renderer.requests[0].type, "crimson_spore")
        assertEquals(renderer.requests[0].position, Vec3d(0.25, 64.5, 0.75))
        assertEquals(renderer.requests[0].velocity, Vec3d(0.0, 0.0, 0.0))
        // Full collision block skips ambient particles
        session.world[pos] = LevelEventTestUtil.state(session, "stone")
        AmbientDisplay.visit(session, pos, Scripted(), input)
        assertEquals(renderer.requests.size, 1)
    }

    fun `item pickup animation`() {
        val (session, renderer) = setup()
        val target = session.player
        target.forceTeleport(Vec3d(4.0, 64.0, 0.0))
        val item = org.libreblock.data.entities.entities.item.ItemEntity(session, session.registries.entityType[minecraft("item")]!!, org.libreblock.data.entities.data.EntityData(session), Vec3d(0.0, 64.0, 0.0), org.libreblock.data.entities.EntityRotation.EMPTY).apply { init() }
        val pickup = org.libreblock.gui.rendering.particle.types.ItemPickupParticle(session, item, target)
        renderer.add(pickup)
        renderer.engine.tick()
        assertEquals(renderer.engine[ParticleGroups.ITEM_PICKUP], listOf(pickup))
        assertEquals(pickup.interpolatedPosition(0.0f), Vec3d(0.0, 64.0, 0.0))
        pickup.ticks(1)
        val t1 = (1.0 / 3.0) * (1.0 / 3.0)
        val p1 = pickup.interpolatedPosition(0.0f)
        assertEquals(p1.x, 4.0 * t1, 1.0E-6)
        assertEquals(p1.y, 64.0 + (target.eyeHeight * 0.5) * t1, 1.0E-6)
        pickup.ticks(2)
        assertTrue(pickup.removed)
    }

    fun `item pickups are readable while the engine is locked`() {
        val (session, renderer) = setup()
        val item = org.libreblock.data.entities.entities.item.ItemEntity(session, session.registries.entityType[minecraft("item")]!!, org.libreblock.data.entities.data.EntityData(session), Vec3d(0.0, 64.0, 0.0), org.libreblock.data.entities.EntityRotation.EMPTY).apply { init() }
        val pickup = org.libreblock.gui.rendering.particle.types.ItemPickupParticle(session, item, session.player)
        val engine = renderer.engine
        engine.add(pickup)
        assertEquals(engine.pickups, emptyList<Particle>())
        engine.tick()
        assertEquals(engine.pickups, engine[ParticleGroups.ITEM_PICKUP])
        engine.lock.lock()
        try {
            assertEquals(java.util.concurrent.CompletableFuture.supplyAsync { engine.pickups }.get(), listOf(pickup))
        } finally {
            engine.lock.unlock()
        }
        repeat(3) { engine.tick() }
        assertEquals(engine.pickups, emptyList<Particle>())
        engine.add(org.libreblock.gui.rendering.particle.types.ItemPickupParticle(session, item, session.player))
        engine.tick()
        engine.clear()
        assertEquals(engine.pickups, emptyList<Particle>())
    }

    fun `biome precipitation from has_precipitation`() {
        fun precipitation(temperature: Float, has: Any) = Biome.deserialize(null, minecraft("test"), mapOf("temperature" to temperature, "downfall" to 0.4f, "has_precipitation" to has)).precipitation
        assertEquals(precipitation(0.8f, true), BiomePrecipitation.RAIN)
        assertEquals(precipitation(0.15f, 1.toByte()), BiomePrecipitation.RAIN)
        assertEquals(precipitation(0.0f, true), BiomePrecipitation.SNOW)
        assertNull(precipitation(2.0f, false))
    }
}
