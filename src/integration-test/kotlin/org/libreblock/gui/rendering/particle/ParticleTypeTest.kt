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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.Axes
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.event.events.TotemParticleEvent
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.misc.event.world.LevelEventTestUtil
import org.libreblock.data.registries.particle.data.BlockParticleData
import org.libreblock.data.registries.particle.data.ItemParticleData
import org.libreblock.data.registries.particle.data.ShriekParticleData
import org.libreblock.data.registries.particle.data.VibrationParticleData
import org.libreblock.data.registries.particle.data.vibration.BlockSource
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.shapes.collision.context.ParticleCollisionContext
import org.libreblock.data.registries.shapes.collision.CollisionShape
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import org.libreblock.gui.rendering.particle.ParticleTestUtil.Scripted
import org.libreblock.gui.rendering.particle.ParticleTestUtil.create
import org.libreblock.gui.rendering.particle.ParticleTestUtil.ticks
import org.libreblock.gui.rendering.particle.types.*
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.test.testEntryGamemode
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt

/** The per-type test vectors of spec `rendering/particles`, Behavior rules 25 to 147. */
@Test(groups = ["particle"])
class ParticleTypeTest {
    private val delta = 1.0E-6

    private fun session(): Pair<PlaySession, ParticleTestUtil.Recorder> {
        val session = ParticleTestUtil.session()
        session.player.forceTeleport(Vec3d(0.0, 64.0, 0.0))
        return session to ParticleTestUtil.recorder(session)
    }

    private fun assertPosition(particle: Particle, x: Double, y: Double, z: Double, delta: Double = this.delta) {
        assertEquals(particle.x, x, delta)
        assertEquals(particle.y, y, delta)
        assertEquals(particle.z, z, delta)
    }

    private fun sprite(particle: BillboardParticle) = particle.sprite?.path

    fun `block marker`() {
        val (session, _) = session()
        val stone = LevelEventTestUtil.state(session, "stone")
        val type = ParticleTestUtil.type(session, "block_marker")
        val particle = create(session, "block_marker", 0.5, 64.5, 0.5, 0.3, 0.2, 0.1, data = BlockParticleData(stone, type)) as BlockMarkerParticle
        assertPosition(particle, 0.5, 64.5, 0.5)
        assertEquals(particle.velocity, Vec3d(0.0, 0.0, 0.0))
        assertEquals(particle.lifetime, 80)
        assertEquals(particle.gravity, 0.0f)
        assertEquals(particle.quadSize, 0.5f)
        assertFalse(particle.physics)
        assertEquals(particle.layer, ParticleLayers.BY_SPRITE)
        particle.ticks(79)
        assertEquals(particle.age, 79); assertFalse(particle.removed); assertPosition(particle, 0.5, 64.5, 0.5)
        particle.ticks(1)
        assertEquals(particle.age, 80); assertFalse(particle.removed); assertPosition(particle, 0.5, 64.5, 0.5)
        particle.ticks(1)
        assertTrue(particle.removed)
    }

    fun `dust plume adds lift to velocity and decays gravity and friction before moving`() {
        val (session, _) = session()
        val speedDraw = ((sqrt(2.0) * 0.05 / 0.06 - 1.0) / 2.0).toFloat()
        val random = Scripted(0.0f, 0.75f, 0.5f, 0.25f, speedDraw, speedDraw, 0.0f, 0.0f, 0.0f, 0.0f)
        val plume = create(session, "dust_plume", 2.0, 64.0, 3.0, own = random) as DustPlumeParticle
        assertPosition(plume, 2.0, 64.0, 3.0)
        assertEquals(plume.velocityX, 0.035, delta)
        assertEquals(plume.velocityY, 0.21, delta)
        assertEquals(plume.velocityZ, -0.035, delta)

        plume.tick()
        assertEquals(plume.gravity, 0.44f, 1e-6f)
        assertEquals(plume.friction, 0.8832f, 1e-6f)
        assertPosition(plume, 2.035, 64.1924, 2.965)
        assertEquals(plume.velocityX, 0.030912, delta)
        assertEquals(plume.velocityY, 0.16992768, delta)
        assertEquals(plume.velocityZ, -0.030912, delta)

        plume.tick()
        assertEquals(plume.gravity, 0.3872f, 1e-6f)
        assertEquals(plume.friction, 0.812544f, 1e-6f)
        assertEquals(plume.y - plume.previousY, 0.15443968, delta)
    }

    fun explosion() {
        val (session, _) = session()
        val particle = create(session, "explosion", 0.0, 64.0, 0.0, own = Scripted(0.0f, 0.5f, 0.5f, 0.75f, 0.0f, 0.0f, 0.0f, 0, 0.5f)) as ExplosionParticle
        assertPosition(particle, 0.0, 64.0, 0.0)
        assertEquals(particle.lifetime, 6)
        assertEquals(particle.red, 0.7f, 1.0E-6f); assertEquals(particle.green, 0.7f, 1.0E-6f); assertEquals(particle.blue, 0.7f, 1.0E-6f)
        assertEquals(particle.quadSize, 2.0f)
        assertEquals(particle.light(0.0f), ParticleLight.FULL_BRIGHT)
        assertEquals(sprite(particle), "explosion_0"); assertEquals(particle.age, 0)
        particle.ticks(3)
        assertEquals(particle.age, 3); assertFalse(particle.removed); assertPosition(particle, 0.0, 64.0, 0.0); assertEquals(sprite(particle), "explosion_7")
        particle.ticks(3)
        assertEquals(particle.age, 6); assertFalse(particle.removed); assertPosition(particle, 0.0, 64.0, 0.0); assertEquals(sprite(particle), "explosion_15")
        particle.ticks(1)
        assertTrue(particle.removed)
    }

    fun shriek() {
        val (session, _) = session()
        val type = ParticleTestUtil.type(session, "shriek")
        val particle = create(session, "shriek", 1.5, 64.5, 2.5, data = ShriekParticleData(10, type), own = Scripted(0.0f, 0.75f, 0.5f, 0.5f)) as ShriekParticle
        assertPosition(particle, 1.5, 64.5, 2.5)
        assertEquals(particle.age, 0); assertEquals(particle.delay, 10); assertEquals(particle.lifetime, 30)
        assertEquals(particle.quadSize, 0.85f); assertEquals(particle.velocityY, 0.1)
        assertFalse(particle.visible())
        particle.ticks(10)
        assertEquals(particle.delay, 0); assertEquals(particle.age, 0); assertPosition(particle, 1.5, 64.5, 2.5)
        assertEquals(particle.drawAlpha(0.0f), 1.0f); assertEquals(particle.quadSize(0.0f), 0.0f)
        particle.ticks(1)
        assertEquals(particle.age, 1); assertEquals(particle.y, 64.6, delta); assertEquals(particle.velocityY, 0.098, delta)
        assertEquals(particle.drawAlpha(0.0f), 0.9666667f, 1.0E-6f)
        assertEquals(particle.quadSize(0.0f), 0.02125f, 1.0E-6f)
    }

    fun trail() {
        val (session, _) = session()
        val data = ParticleTestUtil.data(session, "trail", mapOf("target_x" to 2.0, "target_y" to 65.0, "target_z" to 0.0, "color" to 0xFF0000, "duration" to 4))
        val particle = create(session, "trail", 0.0, 64.0, 0.0, data = data, own = Scripted(0.0f, 0.75f, 0.5f, 0.5f, 0.0f, 0.0f, 0.0f, 0.5f, 0.5f, 0.5f)) as TrailParticle
        assertPosition(particle, 0.0, 64.0, 0.0)
        assertEquals(particle.red, 1.0f); assertEquals(particle.green, 0.0f); assertEquals(particle.blue, 0.0f)
        assertEquals(particle.quadSize, 0.26f); assertEquals(particle.lifetime, 4)
        assertEquals(particle.light(0.0f), ParticleLight.FULL_BRIGHT)
        assertEquals(sprite(particle), "generic_0")
        particle.ticks(1)
        assertPosition(particle, 2.0 / 3.0, 64.0 + 1.0 / 3.0, 0.0)
        assertEquals(particle.age, 1)
        particle.ticks(1)
        assertPosition(particle, 2.0 / 3.0 + (2.0 - 2.0 / 3.0) / 2.0, 64.0 + 1.0 / 3.0 + (2.0 / 3.0) / 2.0, 0.0)
        particle.ticks(1)
        assertPosition(particle, 2.0, 65.0, 0.0); assertEquals(particle.age, 3)
        particle.ticks(1)
        assertFalse(particle.removed); assertEquals(particle.age, 4)
        particle.ticks(1)
        assertTrue(particle.removed)
    }

    fun vibration() {
        val (session, _) = session()
        val type = ParticleTestUtil.type(session, "vibration")
        val particle = create(session, "vibration", 0.0, 64.0, 0.0, data = VibrationParticleData(BlockSource(BlockPosition(10, 64, 0)), 4, type), own = Scripted(0.0f, 0.75f, 0.5f, 0.5f)) as VibrationParticle
        assertEquals(particle.resolve(), Vec3d(10.5, 64.5, 0.5))
        assertPosition(particle, 0.0, 64.0, 0.0)
        assertEquals(particle.lifetime, 4); assertEquals(particle.quadSize, 0.3f)
        assertEquals(particle.yaw.toDouble(), atan2(-10.5, -0.5), 1.0E-5)
        assertEquals(particle.pitch.toDouble(), atan2(-0.5, sqrt(110.5)), 1.0E-5)
        assertEquals(particle.layer, ParticleLayers.TRANSLUCENT)
        assertEquals(particle.light(0.0f) and 0xFFFF, 240)
        val yaw = particle.yaw
        particle.ticks(1)
        assertPosition(particle, 3.5, 64.1666667, 0.1666667, 1.0E-6)
        assertEquals(particle.age, 1); assertEquals(particle.yaw, yaw, 1.0E-6f)
        assertEquals(particle.pitch.toDouble(), atan2(-0.5, sqrt(110.5)), 1.0E-5)
        particle.ticks(2)
        assertPosition(particle, 10.5, 64.5, 0.5); assertEquals(particle.age, 3)
        particle.ticks(1)
        assertFalse(particle.removed); assertEquals(particle.age, 4)
        particle.ticks(1)
        assertTrue(particle.removed)
    }

    fun `vibration rotation order`() {
        val offset = VibrationParticle.rotate(de.bixilon.kmath.vec.vec3.f.Vec3f(1.0f, 0.0f, 0.0f), (Math.PI / 2).toFloat(), -(Math.PI / 2).toFloat(), 0.0f)
        assertEquals(offset.x, 0.0f, 1.0E-6f); assertEquals(offset.y, -1.0f, 1.0E-6f); assertEquals(offset.z, 0.0f, 1.0E-6f)
    }

    fun item() {
        val (session, _) = session()
        val type = ParticleTestUtil.type(session, "item")
        val apple = session.registries.item[minecraft("apple")]!!
        val data = ItemParticleData(ItemStackTemplate(session.registries.item.getId(apple), 1, ItemComponents.EMPTY), ItemStack(apple), type)
        val particle = create(session, "item", 0.5, 64.5, 0.5, 0.3, 0.3, 0.3, data = data, own = Scripted(0.0f, 0.75f, 0.5f, 0.5f, 0.0f, 0.0f, 0.5f, 1.0f / 3.0f, 2.0f / 3.0f)) as ItemPieceParticle
        assertEquals(particle.gravity, 1.0f)
        assertEquals(particle.quadSize, 0.075f, 1.0E-6f)
        assertEquals(particle.velocityX, 0.006 + 0.3, 1.0E-6)
        assertEquals(particle.velocityY, 0.01 + 0.3, 1.0E-6)
        assertEquals(particle.velocityZ, 0.3, 1.0E-6)
        assertEquals(particle.u0, 0.5f, 1.0E-6f); assertEquals(particle.u1, 0.25f, 1.0E-6f)
        assertEquals(particle.v0, 0.5f, 1.0E-6f); assertEquals(particle.v1, 0.75f, 1.0E-6f)
        assertEquals(particle.layer, ParticleLayers.BY_SPRITE)
    }

    fun `item slime, cobweb and sulfur goo ignore the spawn velocity`() {
        val (session, _) = session()
        for (id in listOf("item_slime", "item_cobweb", "sulfur_cube_goo")) {
            val engine = Scripted()
            val particle = create(session, id, 0.5, 64.5, 0.5, 5.0, 5.0, 5.0, own = Scripted(0.0f, 0.75f, 0.5f, 0.5f, 0.0f, 0.0f, 0.5f), engine = engine) as ItemPieceParticle
            assertEquals(particle.velocityX, 0.06, 1.0E-6, id)
            assertEquals(particle.velocityY, 0.1, 1.0E-6, id)
            assertEquals(particle.velocityZ, 0.0, 1.0E-6, id)
            assertEquals(particle.gravity, 1.0f)
            assertEquals(particle.quadSize, 0.075f, 1.0E-6f)
            if (id == "sulfur_cube_goo") {
                assertEquals(sprite(particle), "sulfur_cube_goo")
                assertEquals(engine.draws, 0)
            }
        }
    }

    fun `geyser emissions`() {
        val (session, renderer) = session()
        val geyser = GeyserParticle(session, 0.5, 65.0, 0.5, Scripted(), 3, Vec3d.EMPTY)
        fun counts() = Triple(renderer.count("geyser_base"), renderer.count("geyser_plume"), renderer.count("geyser_poof"))
        geyser.ticks(1)
        assertEquals(counts(), Triple(0, 5, 0))
        for (request in renderer.requests) {
            val plume = request.particle as GeyserPlumeParticle
            assertTrue(plume.x in (0.5 - 0.1f)..(0.5 + 0.1f) && plume.z in (0.5 - 0.1f)..(0.5 + 0.1f) && plume.startY in 65.0..66.0, "${plume.position}")
        }
        geyser.ticks(1)
        assertEquals(counts(), Triple(2, 10, 0))
        geyser.ticks(18)
        assertEquals(counts(), Triple(20, 100, 40)); assertFalse(geyser.removed); assertEquals(geyser.age, 20)
        geyser.ticks(1)
        assertEquals(counts(), Triple(20, 105, 40)); assertTrue(geyser.removed)
        assertTrue(renderer.requests.all { it.position == Vec3d(0.5, 65.0, 0.5) && it.velocity == Vec3d(0.0, 0.0, 0.0) })
    }

    fun `gust emitters`() {
        val (session, renderer) = session()
        val large = create(session, "gust_emitter_large", 0.0, 64.0, 0.0)!!
        large.ticks(8)
        assertTrue(large.removed); assertEquals(renderer.count("gust"), 24)
        val small = create(session, "gust_emitter_small", 0.0, 64.0, 0.0)!!
        small.ticks(4)
        assertTrue(small.removed); assertEquals(renderer.count("gust"), 30)
    }

    fun portal() {
        val (session, _) = session()
        val particle = create(session, "portal", 0.5, 64.5, 0.5, 0.2, 0.0, 0.1, own = Scripted(0.0f, 0.0f, 0.5f, 0.5f, 0.0f), engine = Scripted(5)) as PortalParticle
        assertEquals(sprite(particle), "generic_5")
        assertEquals(particle.quadSize, 0.06f, 1.0E-6f)
        assertEquals(particle.red, 0.63f, 1.0E-6f); assertEquals(particle.green, 0.21f, 1.0E-6f); assertEquals(particle.blue, 0.7f, 1.0E-6f)
        assertEquals(particle.lifetime, 40)
        assertEquals(particle.layer, ParticleLayers.OPAQUE)
        particle.ticks(20)
        assertFalse(particle.removed); assertEquals(particle.age, 20); assertEquals(sprite(particle), "generic_5")
    }

    fun `falling dust over air`() {
        val (session, _) = session()
        val type = ParticleTestUtil.type(session, "falling_dust")
        val particle = create(session, "falling_dust", 0.5, 64.5, 0.5, data = BlockParticleData(null, type)) as FallingDustParticle
        assertEquals(particle.red, 0.0f); assertEquals(particle.green, 0.0f); assertEquals(particle.blue, 0.0f)
        assertEquals(sprite(particle), "generic_7")
    }

    fun `falling dust interpolates its first roll from 0`() {
        val (session, _) = session()
        val particle = FallingDustParticle(session, 0.5, 70.5, 0.5, Scripted(0.0f, 0.0f, 0.0f, 1.0f, 0.25f), 0.0f, 0.0f, 0.0f)
        assertEquals(particle.roll, PI.toFloat() / 2.0f, 1.0E-6f)
        assertEquals(particle.previousRoll, 0.0f)
    }

    fun `falling dust roll on the ground`() {
        val (session, _) = session()
        val particle = FallingDustParticle(session, 0.5, 70.5, 0.5, Scripted(0.0f, 0.0f, 0.0f, 1.0f, 0.0f), 0.0f, 0.0f, 0.0f)
        assertEquals(particle.rotationSpeed, 0.05f, 1.0E-7f)
        particle.roll = 1.0f
        particle.ticks(1)
        assertEquals(particle.previousRoll, 1.0f); assertEquals(particle.roll, 1.3141593f, 1.0E-6f)
        particle.roll = 1.0f
        particle.onGround = true
        particle.ticks(1)
        assertEquals(particle.roll, 0.0f); assertEquals(particle.previousRoll, 0.0f)
    }

    fun `flame position jitter`() {
        val (session, _) = session()
        val particle = create(session, "flame", 0.0, 64.0, 0.0, own = Scripted(0.0f, 0.75f, 0.5f, 0.5f, 0.0f, 0.0f, 0.0f, 0.6f, 0.0f, 0.4f, 0.0f, 0.0f, 0.2f)) as FlameParticle
        assertEquals(particle.previousX, 0.0); assertEquals(particle.previousY, 64.0); assertEquals(particle.previousZ, 0.0)
        assertPosition(particle, 0.03, 64.02, -0.01, 1.0E-6)
        assertEquals((particle.minX + particle.maxX) / 2.0, 0.0, 1.0E-9); assertEquals((particle.minZ + particle.maxZ) / 2.0, 0.0, 1.0E-9); assertEquals(particle.minY, 64.0)
        val velocity = particle.velocity
        particle.ticks(1)
        assertPosition(particle.apply { }, velocity.x, 64.0 + velocity.y, velocity.z, 1.0E-9)
        assertEquals(particle.previousX, 0.03, 1.0E-6); assertEquals(particle.previousY, 64.02, 1.0E-6); assertEquals(particle.previousZ, -0.01, 1.0E-6)
    }

    fun `growth formulas`() {
        val (session, _) = session()
        val breath = DragonBreathParticle(session, 0.0, 64.0, 0.0, 0.0, 0.0, 0.0, Scripted())
        breath.lifetime = 20
        breath.quadSize = 1.0f
        assertEquals(breath.quadSize(0.3125f), 0.5f, 1.0E-6f)
        breath.age = 1
        assertEquals(breath.quadSize(0.0f), 1.0f)
        val cloud = CloudParticle(session, 0.0, 64.0, 0.0, Vec3d.EMPTY, Scripted(0.0f, 0.75f, 0.5f, 0.5f))
        cloud.lifetime = 16
        cloud.quadSize = 1.0f
        assertEquals(cloud.quadSize(0.25f), 0.5f, 1.0E-6f)
    }

    fun `fishing sprites`() {
        val (session, _) = session()
        val particle = create(session, "fishing", 0.0, 70.0, 0.0) as WakeParticle
        particle.lifetime = 22
        val sprites = mutableListOf<String?>()
        val sizes = mutableListOf<Float>()
        repeat(4) {
            particle.ticks(1)
            sprites += sprite(particle)
            sizes += particle.width
        }
        assertEquals(sprites, listOf("splash_1", "splash_2", "splash_0", "splash_0"))
        for ((index, size) in sizes.withIndex()) assertEquals(size, (38 + index) * 0.001f, 1.0E-7f)
    }

    fun `spore blossom`() {
        val (session, _) = session()
        val particle = create(session, "spore_blossom_air", 0.5, 64.5, 0.5, own = Scripted(0.0f, 0.5f, 0.5f, 0.5f, 0.0f, 0.0f), engine = Scripted(0, 0)) as SuspendedParticle
        assertPosition(particle, 0.5, 64.375, 0.5)
        assertEquals(particle.velocityX, 0.0, 1.0E-9); assertEquals(particle.velocityY, 0.04, 1.0E-6); assertEquals(particle.velocityZ, 0.0, 1.0E-9)
        assertEquals(particle.lifetime, 500); assertEquals(particle.gravity, 0.01f); assertEquals(particle.friction, 1.0f)
        assertEquals(particle.red, 0.32f); assertEquals(particle.green, 0.5f); assertEquals(particle.blue, 0.22f)
        particle.ticks(1)
        assertEquals(particle.velocityY, 0.0396, 1.0E-6); assertPosition(particle, 0.5, 64.4146, 0.5)
        particle.ticks(1)
        assertEquals(particle.velocityY, 0.0392, 1.0E-6); assertPosition(particle, 0.5, 64.4538, 0.5)
        val second = create(session, "spore_blossom_air", 0.5, 64.5, 0.5, own = Scripted(0.0f, 0.75f, 0.5f, 0.5f, 0.5f, 0.5f), engine = Scripted(0, 0)) as SuspendedParticle
        assertEquals(second.velocityX, 0.029104, 1.0E-6); assertEquals(second.velocityY, -0.016417, 1.0E-6); assertEquals(second.velocityZ, 0.0, 1.0E-9)
    }

    fun `sulfur bubbles`() {
        val (session, _) = session()
        val water = LevelEventTestUtil.state(session, "water")
        for (x in -1..1) for (y in 63..68) for (z in -1..1) session.world[BlockPosition(x, y, z)] = water
        val particle = create(session, "sulfur_bubbles", 0.5, 64.5, 0.5, 0.1, 0.5, 0.3, own = Scripted(0.0f, 0.0f, 0.5f, 0.5f, 0.5f, 0.0f, false, 0.0f, false)) as SulfurBubbleParticle
        assertEquals(particle.velocityX, 0.02, 1.0E-6); assertEquals(particle.velocityY, 0.0); assertEquals(particle.velocityZ, 0.1, 1.0E-6)
        assertEquals(particle.sizeStart, 0.03f); assertEquals(particle.quadSize, 0.03f)
        assertEquals(particle.startY, 64.5); assertEquals(particle.endY, 67.5); assertEquals(particle.lifetime, Int.MAX_VALUE)
        particle.ticks(1)
        assertFalse(particle.removed)
        assertEquals(particle.velocityX, 0.017, 1.0E-6); assertEquals(particle.velocityY, 0.00136, 1.0E-6); assertEquals(particle.velocityZ, 0.085, 1.0E-6)
        assertPosition(particle, 0.537, 64.5016, 0.685, 1.0E-6)
        assertEquals(particle.quadSize, 0.030064f, 1.0E-6f)
    }

    fun dolphin() {
        val (session, _) = session()
        val particle = create(session, "dolphin", 0.0, 64.0, 0.0, own = Scripted(0.0f, 0.75f, 0.5f, 0.5f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.5f), engine = Scripted(0, 0.5f)) as SuspendedTownParticle
        assertEquals(particle.lifetime, 16)
        assertEquals(particle.alpha, 0.65f, 1.0E-6f)
        assertEquals(particle.red, 0.3f); assertEquals(particle.green, 0.5f); assertEquals(particle.blue, 1.0f)
        particle.ticks(16)
        assertFalse(particle.removed); assertEquals(particle.lifetime, 0)
        particle.ticks(1)
        assertTrue(particle.removed)
    }

    fun composter() {
        val (session, _) = session()
        ParticleTestUtil.level(session, Scripted(0))
        val particle = create(session, "composter", 0.0, 64.0, 0.0, own = Scripted(0.0f, 0.75f, 0.5f, 0.5f)) as SuspendedTownParticle
        assertEquals(particle.lifetime, 3)
        particle.ticks(3)
        assertFalse(particle.removed)
        particle.ticks(1)
        assertTrue(particle.removed)
    }

    fun firefly() {
        val (session, _) = session()
        val engine = Scripted(0.25, false, 0.75, 0, 50)
        val particle = create(session, "firefly", 0.0, 64.0, 0.0, 0.0, 0.1, 0.0, own = Scripted(0.0f, 0.5f, 0.5f, 0.5f, 0.0f, 0.0f), engine = engine) as FireflyParticle
        assertEquals(engine.draws, 5)
        assertEquals(particle.lifetime, 250)
        assertEquals(particle.alpha, 0.0f)
        assertEquals(sprite(particle), "firefly")
        val length = sqrt(0.25 * 0.25 + 0.1 * 0.1 + 0.25 * 0.25)
        assertEquals(particle.velocityX, 0.25 / length * 0.06 * 0.8, 1.0E-6)
        assertEquals(particle.velocityY, (-0.1 / length * 0.06 + 0.1) * 0.8, 1.0E-6)
        assertEquals(particle.velocityZ, -0.25 / length * 0.06 * 0.8, 1.0E-6)
    }

    fun `falling honey lands`() {
        val (session, renderer) = session()
        val audio = LevelEventTestUtil.Audio()
        session.world.audio = audio
        session.world[BlockPosition(0, 63, 0)] = LevelEventTestUtil.state(session, "stone")
        val particle = create(session, "falling_honey", 0.5, 64.001, 0.5, own = Scripted(0.0f, 0.0f, 0.0f, 0.5f)) as FallingDripParticle
        particle.ticks(1)
        assertTrue(particle.removed)
        val landing = renderer.requests.single()
        assertEquals(landing.type, "landing_honey")
        assertEquals(landing.position, particle.position)
        assertEquals(landing.velocity, Vec3d(0.0, 0.0, 0.0))
        val played = audio.played.single()
        assertEquals(played.sound, minecraft("block.beehive.drip"))
        assertEquals(played.category, org.libreblock.data.SoundCategories.BLOCK)
        assertEquals(played.volume, 0.65f, 1.0E-6f); assertEquals(played.pitch, 1.0f); assertEquals(played.delay, 0)
    }

    fun `landing honey lifetime`() {
        val (session, _) = session()
        val own = Scripted()
        val particle = create(session, "landing_honey", 0.0, 64.0, 0.0, own = own, engine = Scripted(0, 0.5f)) as LandedDripParticle
        assertEquals(particle.lifetime, 213)
        assertEquals(own.draws, 3)
    }

    fun `reset mob growth`() {
        val (session, _) = session()
        val particle = create(session, "reset_mob_growth", 0.0, 64.0, 0.0, 0.1, 0.0, 0.0, own = Scripted(0.0f, 0.75f, 0.5f, 0.5f)) as MobGrowthParticle
        assertEquals(particle.velocity, Vec3d(0.1, 0.03, 0.0))
        particle.ticks(1)
        assertPosition(particle, 0.1, 64.03, 0.0)
        assertEquals(particle.velocityX, 0.098, 1.0E-6); assertEquals(particle.velocityY, 0.0294, 1.0E-6); assertEquals(particle.velocityZ, 0.0)
    }

    private fun wholeBox(session: PlaySession, particle: Particle, x: Double, y: Double, z: Double): Vec3d {
        val box = particle.aabb
        val shape = CollisionShape(session.world, ParticleCollisionContext(particle, box), box, Vec3d(x, y, z), null)
        val dy = shape.calculateMaxDistance(box, Vec3d(0.0, 0.0, 0.0), y, Axes.Y)
        val zFirst = abs(x) < abs(z)
        val dx: Double
        val dz: Double
        if (zFirst) {
            dz = shape.calculateMaxDistance(box, Vec3d(0.0, dy, 0.0), z, Axes.Z)
            dx = shape.calculateMaxDistance(box, Vec3d(0.0, dy, dz), x, Axes.X)
        } else {
            dx = shape.calculateMaxDistance(box, Vec3d(0.0, dy, 0.0), x, Axes.X)
            dz = shape.calculateMaxDistance(box, Vec3d(dx, dy, 0.0), z, Axes.Z)
        }
        shape.free()
        return Vec3d(dx, dy, dz)
    }

    fun `long moves stop where the whole box stops them`() {
        val (session, _) = session()
        val random = Random(6L)
        val states = listOf("stone", "oak_fence", "oak_slab", "snow", "oak_stairs").map { session.registries.block[minecraft(it)]!!.states.default }
        for (i in 0 until 1500) session.world[BlockPosition(random.nextInt(48) - 16, random.nextInt(40) + 50, random.nextInt(48) - 16)] = states[random.nextInt(states.size)]
        var blocked = 0
        for (i in 0 until 400) {
            val x = random.nextDouble() * 40 - 12; val y = random.nextDouble() * 34 + 53; val z = random.nextDouble() * 40 - 12
            val particle = create(session, "smoke", x, y, z)!!
            val move = Vec3d(random.nextGaussian() * 12, random.nextGaussian() * 12, random.nextGaussian() * 12)
            val expected = wholeBox(session, particle, move.x, move.y, move.z)
            val from = Vec3d(particle.x, particle.y, particle.z)
            particle.move(move.x, move.y, move.z)
            assertPosition(particle, from.x + expected.x, from.y + expected.y, from.z + expected.z, 1.0E-9)
            if (expected != move) blocked++
        }
        assertTrue(blocked in 100..399, "$blocked")
    }

    fun `long moves only look at the blocks on their way`() {
        val (session, _) = session()
        val particle = create(session, "smoke", 0.0, 64.0, 0.0)!!
        val start = System.nanoTime()
        for (i in 0 until 1000) {
            particle.move(57.0, 57.0, 57.0)
            particle.move(-57.0, -57.0, -57.0)
        }
        val spent = (System.nanoTime() - start) / 1000000
        assertTrue(spent < 1000, "$spent ms")
    }

    fun smoke() {
        val (session, _) = session()
        for (id in listOf("smoke", "large_smoke", "white_smoke")) {
            val particle = create(session, id, 0.0, 64.0, 0.0, 0.0, 0.05, 0.0, own = Scripted(0.0f, 0.75f, 0.5f, 0.5f, 0.0f, 0.0f)) as SmokeParticle
            assertEquals(particle.velocityX, 0.006, 1.0E-6, id); assertEquals(particle.velocityY, 0.06, 1.0E-6, id); assertEquals(particle.velocityZ, 0.0, 1.0E-9, id)
        }
        val particle = create(session, "smoke", 0.0, 64.0, 0.0, 0.0, 0.05, 0.0, own = Scripted(0.0f, 0.75f, 0.5f, 0.5f, 0.0f, 0.0f)) as SmokeParticle
        particle.ticks(1)
        assertPosition(particle, 0.006, 64.064, 0.0, 1.0E-6)
        assertEquals(particle.velocityX, 0.00576, 1.0E-6); assertEquals(particle.velocityY, 0.06144, 1.0E-6); assertEquals(particle.velocityZ, 0.0, 1.0E-9)
    }

    fun `falling drips and fluids`() {
        val (session, _) = session()
        val flowing = LevelEventTestUtil.state(session, "water", BlockProperties.FLUID_LEVEL to 4)
        assertTrue(ParticleWorld.height(ParticleWorld.fluid(flowing)) > 0.4f)
        session.world[BlockPosition(0, 64, 0)] = flowing
        fun tick(id: String) = (create(session, id, 0.5, 64.3, 0.5) as FallingDripParticle).ticks(1).removed
        assertTrue(tick("falling_water"))
        assertFalse(tick("falling_lava"))
        assertFalse(tick("falling_honey"))
        assertFalse(tick("falling_obsidian_tear"))
        session.world[BlockPosition(0, 64, 0)] = LevelEventTestUtil.state(session, "lava")
        assertTrue(tick("falling_lava"))
        assertFalse(tick("falling_water"))
        assertFalse(tick("falling_honey"))
        assertFalse(tick("falling_obsidian_tear"))
    }

    fun `water drop uses position offset for shape top`() {
        val (session, _) = session()
        session.world[BlockPosition(0, 63, 0)] = LevelEventTestUtil.state(session, "bamboo")
        fun drop(x: Double, z: Double): WaterDropParticle {
            val particle = create(session, "rain", x, 63.8, z) as WaterDropParticle
            particle.physics = false
            particle.setVelocity(0.0, 0.1, 0.0)
            return particle
        }
        val shifted = drop(0.25, 0.25)
        shifted.tick()
        assertTrue(shifted.removed)
        val unshifted = drop(0.5, 0.5)
        unshifted.tick()
        assertFalse(unshifted.removed)
    }

    fun `bubble lives in water and leaves air`() {
        val (session, _) = session()
        val water = LevelEventTestUtil.state(session, "water")
        for (y in 63..65) session.world[BlockPosition(0, y, 0)] = water
        val bubble = create(session, "bubble", 0.5, 64.5, 0.5, 0.0, 0.02, 0.0) as BubbleParticle
        bubble.ticks(1)
        assertFalse(bubble.removed)
        assertTrue(bubble.lifetime >= 7)
        val dry = create(session, "bubble", 0.5, 70.5, 0.5) as BubbleParticle
        dry.ticks(1)
        assertTrue(dry.removed)
    }

    fun `geyser plume`() {
        val (session, _) = session()
        ParticleTestUtil.level(session, Scripted(0.75f, 0.75f))
        val data = ParticleTestUtil.data(session, "geyser_plume", mapOf("water_blocks" to 1))
        val particle = create(session, "geyser_plume", 0.0, 64.0, 0.0, data = data, engine = Scripted(0.5f, 0.5f, 0.5f)) as GeyserPlumeParticle
        assertEquals(particle.y, 64.5); assertEquals(particle.startY, 64.5); assertEquals(particle.topY, 68.5)
        assertEquals(particle.lifetime, 25)
        assertEquals(particle.propulsion, 10.875f, 1.0E-5f); assertEquals(particle.gravity, -10.875f, 1.0E-5f)
        particle.setPosition(particle.x, 66.5, particle.z)
        particle.velocityY = 0.5
        particle.update()
        assertEquals(particle.gravity, 0.163125f, 1.0E-5f)
        assertEquals(particle.velocityX, (0.5f * particle.sprayX).toDouble(), 1.0E-9)
        assertEquals(particle.sprayX, 0.05f, 1.0E-7f)
    }

    fun `cloud pulls toward a player below`() {
        val (session, _) = session()
        val cloud = CloudParticle(session, 0.0, 65.0, 0.0, Vec3d.EMPTY, Scripted(0.0f, 0.75f, 0.5f, 0.5f))
        cloud.setVelocity(0.0, 0.0, 0.0)
        session.player.forceTeleport(Vec3d(0.0, 64.0, 0.0))
        cloud.ticks(1)
        assertEquals(cloud.y, 64.8, 1.0E-9)
        val far = CloudParticle(session, 0.0, 66.0, 0.0, Vec3d.EMPTY, Scripted(0.0f, 0.75f, 0.5f, 0.5f))
        far.setVelocity(0.0, 0.0, 0.0)
        far.ticks(1)
        assertEquals(far.y, 66.0)
    }

    fun `cloud skips spectators`() {
        val (session, _) = session()
        session.player.testEntryGamemode(org.libreblock.data.abilities.Gamemodes.SPECTATOR)
        session.player.forceTeleport(Vec3d(0.0, 64.5, 0.0))
        val cloud = CloudParticle(session, 0.0, 65.0, 0.0, Vec3d.EMPTY, Scripted(0.0f, 0.75f, 0.5f, 0.5f))
        cloud.setVelocity(0.0, 0.0, 0.0)
        cloud.ticks(1)
        assertEquals(cloud.y, 65.0)
        val survival = RemotePlayerEntity(session, session.registries.entityType["player"]!!, EntityData(session, Int2ObjectOpenHashMap()), additional = PlayerAdditional("survival")).apply { init() }
        survival.testEntryGamemode(org.libreblock.data.abilities.Gamemodes.SURVIVAL)
        session.world.entities.add(1, null, survival)
        survival.forceTeleport(Vec3d(0.0, 64.0, 0.0))
        val second = CloudParticle(session, 0.0, 65.0, 0.0, Vec3d.EMPTY, Scripted(0.0f, 0.75f, 0.5f, 0.5f))
        second.setVelocity(0.0, 0.0, 0.0)
        second.ticks(1)
        assertEquals(second.y, 64.8, 1.0E-9)
    }

    fun `cherry leaves`() {
        val (session, _) = session()
        val a = create(session, "cherry_leaves", 0.0, 64.0, 0.0, own = Scripted(0.0f, 0.0f, true, true, true)) as LeafParticle
        assertEquals(a.rotationSpeed, -0.5235988f, 1.0E-7f); assertEquals(a.spinAcceleration, -0.08726646f, 1.0E-7f)
        assertEquals(a.quadSize, 0.05f); assertEquals(a.width, 0.05f)
        val b = create(session, "cherry_leaves", 0.0, 64.0, 0.0, own = Scripted(0.0f, 0.0f, false, false, false)) as LeafParticle
        assertEquals(b.rotationSpeed, 0.5235988f, 1.0E-7f); assertEquals(b.spinAcceleration, 0.08726646f, 1.0E-7f)
        assertEquals(b.quadSize, 0.075f); assertEquals(b.width, 0.075f)
    }

    fun `ominous spawning colours`() {
        val (session, _) = session()
        val particle = create(session, "ominous_spawning", 0.0, 64.0, 0.0, own = Scripted(0.0f, 0.0f, 0.0f, 0.0f)) as OminousSpawningParticle
        assertEquals(particle.red, 1.0f); assertEquals(particle.green, 1.0f); assertEquals(particle.blue, 1.0f); assertEquals(particle.alpha, 1.0f)
        particle.ticks(1)
        val t = 1.0f / particle.lifetime
        assertEquals(particle.red, (69 + kotlin.math.floor(t * 186).toInt()) / 255.0f)
        assertEquals(particle.green, (174 + kotlin.math.floor(t * 81).toInt()) / 255.0f)
        assertEquals(particle.blue, (254 + kotlin.math.floor(t * 1).toInt()) / 255.0f)
        assertEquals(particle.alpha, 1.0f)
    }

    fun `elder guardian`() {
        val (session, _) = session()
        val own = Scripted()
        val particle = create(session, "elder_guardian", 0.0, 64.0, 0.0, own = own) as ElderGuardianParticle
        assertEquals(own.draws, 1)
        assertEquals(particle.lifetime, 30); assertEquals(particle.group, ParticleGroups.ELDER_GUARDIAN)
        assertEquals(ElderGuardianParticle.alpha(particle.progress(0.0f)), 0.05f, 1.0E-6f)
        particle.ticks(30)
        assertFalse(particle.removed)
        particle.ticks(1)
        assertTrue(particle.removed)
    }

    fun `block declines`() {
        val (session, _) = session()
        val type = ParticleTestUtil.type(session, "block")
        assertNull(create(session, "block", 0.0, 64.0, 0.0, data = BlockParticleData(null, type)))
        assertNull(create(session, "block", 0.0, 64.0, 0.0, data = BlockParticleData(LevelEventTestUtil.state(session, "barrier"), type)))
        assertNull(create(session, "block", 0.0, 64.0, 0.0, data = BlockParticleData(LevelEventTestUtil.state(session, "structure_void"), type)))
        assertTrue(create(session, "block", 0.0, 64.0, 0.0, data = BlockParticleData(LevelEventTestUtil.state(session, "light"), type)) is TerrainParticle)
        assertTrue(create(session, "block", 0.0, 64.0, 0.0, data = BlockParticleData(LevelEventTestUtil.state(session, "stone"), type)) is TerrainParticle)
    }

    fun `noxious gas cloud reachability`() {
        val (session, _) = session()
        val water = LevelEventTestUtil.state(session, "water")
        val stone = LevelEventTestUtil.state(session, "stone")
        val cloud = create(session, "noxious_gas_cloud", 0.5, 64.5, 0.5) as NoxiousGasCloudParticle
        val source = BlockPosition(0, 64, 0)
        session.world[BlockPosition(1, 63, 0)] = water
        assertTrue(cloud.reachable(source, 1.5, 64.25, 0.5))
        // Blocking block on line from (0.5, 63.5, 0.5) to (1.5, 63.25, 0.5)
        session.world[BlockPosition(0, 63, 0)] = stone
        assertFalse(cloud.reachable(source, 1.5, 64.25, 0.5))
        // Without water source at lowered block
        session.world[BlockPosition(0, 63, 0)] = null
        session.world[BlockPosition(1, 63, 0)] = null
        assertFalse(cloud.reachable(source, 1.5, 64.25, 0.5))
    }

    fun `noxious gas cloud passability uses an entity collision context`() {
        val (session, _) = session()
        val water = LevelEventTestUtil.state(session, "water")
        val scaffolding = LevelEventTestUtil.state(session, "scaffolding")
        val cloud = create(session, "noxious_gas_cloud", 0.5, 64.5, 0.5) as NoxiousGasCloudParticle
        val source = BlockPosition(0, 64, 0)
        session.world[BlockPosition(1, 63, 0)] = water
        session.world[BlockPosition(1, 64, 0)] = scaffolding
        assertTrue(cloud.reachable(source, 1.5, 64.25, 0.5))
    }

    fun `noxious gas cloud is not passable inside waterlogged blocks`() {
        val (session, recorder) = session()
        val water = LevelEventTestUtil.state(session, "water")
        val slab = LevelEventTestUtil.state(session, "smooth_stone_slab", BlockProperties.WATERLOGGED to true)
        val cloud = create(session, "noxious_gas_cloud", 0.5, 64.5, 0.5) as NoxiousGasCloudParticle
        val target = BlockPosition(1, 64, 0)
        session.world[BlockPosition(1, 63, 0)] = water
        session.world[target] = water
        ParticleTestUtil.level(session, Scripted(0.75f, 0.5f, 0.25f, 0.75f, 0.5f, 0.25f))
        cloud.ticks(2)
        assertEquals(recorder.requests.single().position, Vec3d(1.25, 64.25, 0.5))
        session.world[target] = slab
        cloud.ticks(2)
        assertEquals(recorder.count("noxious_gas"), 1)
    }

    fun `underwater ignores spawn velocity`() {
        val (session, _) = session()
        val particle = create(session, "underwater", 0.5, 64.5, 0.5, 1.0, 2.0, 3.0) as SuspendedParticle
        assertEquals(particle.velocity, Vec3d(0.0, 0.0, 0.0))
        assertPosition(particle, 0.5, 64.375, 0.5)
    }

    fun `suspended particles start lowered`() {
        val (session, _) = session()
        val particle = create(session, "mycelium", 0.5, 64.5, 0.5) as BillboardParticle
        val spore = create(session, "crimson_spore", 0.5, 64.5, 0.5) as SuspendedParticle
        assertEquals(spore.previousY, 64.375)
        assertEquals(particle.previousY, particle.y)
    }

    fun `falling dust uses the map color of an untinted block`() {
        val (session, _) = session()
        val type = ParticleTestUtil.type(session, "falling_dust")
        val sand = LevelEventTestUtil.state(session, "sand")
        val particle = create(session, "falling_dust", 0.5, 64.5, 0.5, data = BlockParticleData(sand, type)) as FallingDustParticle
        assertEquals(particle.red, 0xF7 / 255.0f); assertEquals(particle.green, 0xE9 / 255.0f); assertEquals(particle.blue, 0xA3 / 255.0f)
    }

    fun `totem entity event starts a 30 tick tracking emitter`() {
        val (session, renderer) = session()
        session.player.forceTeleport(Vec3d(0.0, 64.0, 0.0))
        TotemParticleEvent.handle(session.player)
        val emitter = renderer.engine.emitters.single()
        assertEquals(emitter.type, minecraft("totem_of_undying"))
        assertEquals(emitter.lifetime, 30)
        assertEquals(emitter.life, 1)
        emitter.ticks(29)
        assertTrue(emitter.removed)
    }
}
