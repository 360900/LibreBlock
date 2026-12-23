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

package org.libreblock.gui.rendering.camera

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertTrue
import org.testng.Assert.assertSame
import org.testng.annotations.Test

@Test(groups = ["rendering"])
class FovTargetTest {

    @Test
    fun `a spectated remote player gets the player modifier`() {
        val session = createSession()
        val player = RemotePlayerEntity(session, IT.REGISTRIES.entityType[PlayerEntity]!!, EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY, PlayerAdditional("Dummy")).apply { init() }
        player.attributes.getOrCreate(MinecraftAttributes.MOVEMENT_SPEED).base = 0.13
        assertEquals(MatrixHandler.fovTarget(player, true, 1.0f), 1.15f, 1e-5f)
        assertEquals(MatrixHandler.fovTarget(player, true, 0.5f), 1.075f, 1e-5f)
    }

    /** The smoothing starts at 0 once per client, so a camera for another world keeps it. */
    @Test
    fun `eye height and field of view smoothing survive a new world`() {
        val context = EntityRendererTestUtil.createContext()
        context.cameraTicker.tick(1.62f, 1.0f)
        val camera = Camera(context)
        assertSame(camera.ticker, context.cameraTicker)
        assertEquals(camera.ticker.eye, 0.81f, 1e-5f)
        assertEquals(camera.ticker.fov, 0.5f, 1e-5f)
    }

    @Test
    fun `panoramic field of view is 90 degrees outright`() {
        val context = EntityRendererTestUtil.createContext()
        context.panoramic = true
        context.camera.matrix.zoom = 1.0f
        context.camera.matrix.updateFov()
        assertEquals(context.camera.matrix.fov, 90.0f)
    }

    @Test
    fun `far plane changes rebuild the matrices without a camera change`() {
        val context = EntityRendererTestUtil.createContext()
        val clouds = context.environment.profiles.rendering.sky.clouds
        val shaking = context.environment.profiles.rendering.camera.shaking
        val range = clouds.range
        val walking = shaking.walking
        try {
            context::window.forceSet(DummyWindow(context).apply { size = Vec2i(1920, 1080) })
            shaking.walking = false
            clouds.range = 2
            val matrix = context.camera.matrix
            matrix.updateFov()
            matrix.init()
            val far = matrix.far
            val projection = matrix.projectionMatrix
            val viewProjection = matrix.viewProjectionMatrix
            clouds.range = 128
            matrix.draw()
            assertTrue(matrix.far > far)
            assertNotSame(matrix.projectionMatrix, projection)
            assertNotSame(matrix.viewProjectionMatrix, viewProjection)
        } finally {
            clouds.range = range
            shaking.walking = walking
        }
    }
}
