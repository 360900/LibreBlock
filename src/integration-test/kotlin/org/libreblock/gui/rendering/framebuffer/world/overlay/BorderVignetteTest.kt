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

package org.libreblock.gui.rendering.framebuffer.world.overlay

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.physics.PhysicsTestUtil.createPlayer
import org.libreblock.gui.rendering.camera.view.person.FirstPersonView
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.framebuffer.world.overlay.overlays.simple.VignetteOverlay
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.tick.TickTimerTestUtil.withResidual
import org.testng.Assert.assertEquals
import org.testng.annotations.Test
import kotlin.math.floor

@Test(groups = ["entities"])
class BorderVignetteTest {

    fun `warning distance is measured from the camera entity's current position`() {
        val player = createPlayer()
        player.session.world.border.setSize(100.0)
        player.forceTeleport(Vec3d(47.0, 0.0, 0.0))
        player.forceTeleport(Vec3d(48.0, 0.0, 0.0))
        assertEquals(VignetteOverlay.borderStrength(player.session), 0.6f, 1.0e-6f)
    }

    fun `the interpolated camera eye between two ticks does not move the warning`() {
        val context = EntityRendererTestUtil.createContext(createSession(light = false))
        val player = createPlayer(context.requireSession())
        val session = player.session
        val border = session.world.border
        border.setSize(100.0)
        player.forceTeleport(Vec3d(48.0, 0.0, 0.0))
        player.physics.setOld(Vec3d(47.0, 0.0, 0.0), player.physics.rotation)

        player.age = 1
        player.renderInfo.sync()
        session.ticker.timer.withResidual(0.5f) { player.renderInfo.draw() }
        val view = context.camera.view.view as FirstPersonView
        view.draw()

        assertEquals(view.eyePosition.x, 47.5, 1.0e-9)
        assertEquals(HudSpec.borderStrength(border.getDistanceTo(view.eyePosition), border.warningDistance()), 0.5f, 1.0e-6f)
        assertEquals(VignetteOverlay.borderStrength(session), 0.6f, 1.0e-6f)
    }

    fun `the vignette samples light at the camera entity's eye`() {
        val player = createPlayer()
        val session = player.session
        player.forceTeleport(Vec3d(0.5, 70.0, 0.5))
        val zombie = session.registries.entityType[minecraft("zombie")]!!.build(session, Vec3d(10.3, 64.0, -5.7), EntityRotation.EMPTY, null, null)!!
        zombie.init()
        session.camera::entity.forceSet(DataObserver<Entity>(zombie))
        assertEquals(VignetteOverlay.eye(session), BlockPosition(10, floor(zombie.physics.eyeY).toInt(), -6))
    }
}
