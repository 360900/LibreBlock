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

package org.libreblock.gui.rendering.camera.view.person

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.registries.entities.DefaultEntityFactories
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.camera.CameraTicker
import org.libreblock.gui.rendering.camera.shaking.CameraShaking
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.load.WorldLoadReasons
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.tick.TickTimer
import org.libreblock.protocol.network.session.play.tick.TickTimerTestUtil.withResidual
import org.libreblock.test.testEntryGamemode
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.UUID

/** Field of view, damage tilt and bobbing of a camera entity frozen by the tick rate take partial tick 1. */
@Test(groups = ["entities"])
class CameraPartialTickTest {
    private val residual = 0.2f

    private fun zombie(session: PlaySession): LivingEntity {
        val identifier = minecraft("zombie")
        val type = session.registries.entityType[identifier] ?: EntityType(identifier, null, 0.6f, 1.8f, factory = DefaultEntityFactories[identifier]!!)
        val zombie = type.build(session, Vec3d(0.0, 64.0, 0.0), EntityRotation.EMPTY, null, UUID.randomUUID())!! as LivingEntity
        zombie.init()
        session.world.entities.add(null, zombie.uuid, zombie)
        zombie.hurtDuration = 10
        zombie.hurtTime = 8
        zombie.hurtDirection = 30.0f
        return zombie
    }

    /** Freezes the world as the session ticker does, for the duration of [block]. */
    private fun frozen(session: PlaySession, block: () -> Unit) {
        session.world.ticks.state(20.0f, true)
        session.world.ticks.tick()
        val previous = TickTimer.GAME.frozen
        TickTimer.GAME.frozen = true
        try {
            block()
        } finally {
            TickTimer.GAME.frozen = previous
        }
    }

    private fun shake(entity: LivingEntity) = MMat4f().apply { CameraShaking.shake(this, entity, 1.0f, true) }.unsafe

    private fun tilt(hurt: Float) = MMat4f().apply { CameraShaking.damageTilt(this, hurt, 10, 30.0f, null, 1.0f) }.unsafe

    private fun assertMatrix(actual: Mat4f, expected: Mat4f) {
        for (row in 0 until 4) for (column in 0 until 4) assertEquals(actual[row, column], expected[row, column], 1.0E-6f, "[$row, $column]")
    }

    private fun differs(a: Mat4f, b: Mat4f) = (0 until 4).any { row -> (0 until 4).any { column -> kotlin.math.abs(a[row, column] - b[row, column]) > 1.0E-4f } }

    fun `damage tilt of a frozen camera entity`() {
        val session = createSession()
        val zombie = zombie(session)
        TickTimer.GAME.withResidual(residual) {
            assertFalse(zombie.isFrozen)
            val moving = shake(zombie)
            assertMatrix(moving, tilt(8.0f - residual))

            frozen(session) {
                assertTrue(zombie.isFrozen)
                val still = shake(zombie)
                assertMatrix(still, tilt(7.0f))
                assertTrue(differs(still, moving))
            }
        }
    }

    fun `bobbing of a player camera keeps its partial tick in a frozen world`() {
        val session = createSession()
        val player = session.player
        val physics = player.physics()
        physics::walkDistance.forceSet(0.5f)
        physics::walkDistance0.forceSet(0.25f)
        physics::bob.forceSet(0.1f)
        physics::bob0.forceSet(0.05f)
        val expected = MMat4f().apply { CameraShaking.bob(this, 0.5f, 0.25f, 0.1f, 0.05f, residual) }.unsafe

        TickTimer.GAME.withResidual(residual) {
            frozen(session) {
                assertFalse(player.isFrozen)
                assertMatrix(shake(player), expected)
                val atOne = MMat4f().apply { CameraShaking.bob(this, 0.5f, 0.25f, 0.1f, 0.05f, 1.0f) }.unsafe
                assertTrue(differs(expected, atOne))
            }
        }
    }

    fun `placement of a camera entity on the frame the tick rate freezes it`() {
        val session = createSession()
        val context = EntityRendererTestUtil.createContext(session)
        val zombie = zombie(session)
        session.player.testEntryGamemode(Gamemodes.SPECTATOR)
        session.camera.entity = zombie
        assertSame(session.camera.entity, zombie)
        val view = FirstPersonView(context.camera)
        fun frame(): Pair<Vec3d, EntityRotation> {
            zombie.renderInfo.draw()
            return view.place(false)
        }
        zombie.age = 1
        zombie.physics.resetOld()
        zombie.forceTeleport(Vec3d(1.0, 64.0, 0.0))
        zombie.physics.forceSetRotation(EntityRotation(0.0f, 40.0f))
        zombie.renderInfo.sync()
        TickTimer.GAME.withResidual(0.25f) {
            val (position, rotation) = frame()
            assertEquals(position.x, 0.25, 1.0E-5)
            assertEquals(rotation.pitch, 10.0f, 1.0E-4f)

            session.world.ticks.state(20.0f, true)
            session.world.ticks.tick()
            assertFalse(TickTimer.GAME.frozen)
            val (frozenPosition, frozenRotation) = frame()
            assertEquals(zombie.renderInfo.position.x, 0.25, 1.0E-5)
            assertEquals(frozenPosition.x, 1.0)
            assertEquals(frozenRotation.pitch, 40.0f)
        }
    }

    fun `the drawn camera of a loading player is at its eyes at once`() {
        val session = createSession()
        val context = EntityRendererTestUtil.createContext(session)
        val player = session.player
        player.init()
        session.camera.entity = player
        val camera = context.camera
        val view = FirstPersonView(camera)
        fun drawn(): Double {
            player._draw()
            view.draw()
            return view.eyePosition.y - player.renderInfo.position.y
        }
        val height = player.eyeHeight.toDouble()
        TickTimer.GAME.withResidual(residual) {
            session.load.start(WorldLoadReasons.OTHER)
            assertEquals(drawn(), height, 1.0E-6)
            player.forceTeleport(Vec3d(5.0, 70.0, 5.0))
            assertEquals(drawn(), height, 1.0E-6)
            assertEquals(view.eyePosition.y, 70.0 + height, 1.0E-6)
            camera.ticker.tick(player.eyeHeight, 1.0f)
            assertEquals(drawn(), height, 1.0E-6)

            session.load.stop()
            assertEquals(drawn(), height * 0.5 * residual, 1.0E-6)
            repeat(64) { camera.ticker.tick(player.eyeHeight, 1.0f) }
            camera.ticker.tick(player.eyeHeight - 0.4f, 1.0f)
            assertEquals(drawn(), height - 0.2 * residual, 1.0E-5)
        }
    }

    fun `mouse motion turns the local player while spectating a mob`() {
        val session = createSession()
        val context = EntityRendererTestUtil.createContext(session)
        session.player.init()
        session.player.testEntryGamemode(Gamemodes.SPECTATOR)
        session.camera.entity = zombie(session)
        val physics = session.player.physics
        physics.forceSetRotation(EntityRotation.EMPTY)
        physics.resetOld()
        val view = FirstPersonView(context.camera)
        view.onAttach(null)
        val mobView = view.rotation

        view.onMouse(Vec2f(100.0f, 0.0f))

        assertEquals(physics.rotation.yaw, 15.0f, 0.0001f)
        assertEquals(physics.oldRotation.yaw, 15.0f, 0.0001f)
        assertEquals(view.rotation, mobView)
    }

    fun `field of view of a frozen camera entity`() {
        val session = createSession()
        val zombie = zombie(session)
        val ticker = CameraTicker()
        ticker.tick(1.62f, 1.0f)
        ticker.tick(1.62f, 1.15f)
        assertNotEquals(ticker.fov0, ticker.fov)

        val moving = ticker.fov(zombie)
        assertTrue(moving >= ticker.fov0 && moving <= ticker.fov)

        frozen(session) {
            assertTrue(zombie.isFrozen)
            assertEquals(ticker.fov(zombie), ticker.fov)
            assertFalse(session.player.isFrozen)
        }
    }
}
