/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.entities.renderer.decoration

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.projectile.FishingBobber
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.createEntity
import org.libreblock.protocol.network.session.play.tick.TickTimerTestUtil.withResidual
import org.testng.Assert.assertEquals
import org.testng.annotations.Test
import kotlin.time.Duration
import kotlin.time.TimeSource

/** The third-person fishing line hand uses the owner's interpolated body yaw. */
@Test(groups = ["entities", "rendering"])
class FishingLineBodyYawTest {

    fun `third person line hand follows only the owner sneaking pose`() {
        val renderer = EntityRendererTestUtil.create()
        fun line(pose: Poses, sneaking: Boolean): Vec3d {
            val bobber = renderer.session.registries.entityType[minecraft("fishing_bobber")]!!.build(renderer.session, Vec3d(1.0, 64.0, 0.0), EntityRotation.EMPTY, null, null) as FishingBobber
            bobber.init()
            val lineRenderer = FishingBobberRenderer(renderer, bobber)
            val owner = renderer.createEntity(RemotePlayerEntity) as RemotePlayerEntity
            owner.forceTeleport(Vec3d(0.0, 64.0, 0.0))
            owner.data[Entity.POSE_DATA] = pose
            owner.data[Entity.FLAGS_DATA] = if (sneaking) 0x02 else 0x00
            owner.renderInfo.reset()
            bobber.owner = owner
            renderer.session.ticker.timer.withResidual(0.0f) { lineRenderer.update(TimeSource.Monotonic.markNow(), Duration.ZERO) }
            return lineRenderer.features.filterIsInstance<FishingBobberRenderer.LineFeature>().single().points!!.last()
        }
        assertEquals(line(Poses.SNEAKING, sneaking = false).y, 64.0 + 1.27 - 0.1875 - 0.45, 1.0E-5)
        assertEquals(line(Poses.STANDING, sneaking = true).y, 64.0 + 1.62 - 0.45, 1.0E-5)
    }

    fun `third person line hand uses interpolated body yaw not render yaw`() {
        val renderer = EntityRendererTestUtil.create()
        val bobber = renderer.session.registries.entityType[minecraft("fishing_bobber")]!!.build(renderer.session, Vec3d(1.0, 64.0, 0.0), EntityRotation.EMPTY, null, null) as FishingBobber
        bobber.init()
        val lineRenderer = FishingBobberRenderer(renderer, bobber)
        val owner = renderer.createEntity(RemotePlayerEntity) as RemotePlayerEntity
        owner.forceTeleport(Vec3d(0.0, 64.0, 0.0))
        owner.physics.oldRotation = EntityRotation(0.0f, 0.0f)
        owner.physics.forceSetRotation(EntityRotation(0.0f, 0.0f))
        owner.oldBodyYaw = 60.0f
        owner.bodyYaw = 120.0f
        owner.age = 1
        owner.renderInfo.reset()
        renderer.session.ticker.timer.withResidual(0.5f) { owner.renderInfo.draw() }
        assertEquals(owner.renderInfo.partial, 0.5f, 1.0E-5f)

        bobber.owner = owner
        renderer.session.ticker.timer.withResidual(0.5f) { lineRenderer.update(TimeSource.Monotonic.markNow(), Duration.ZERO) }
        val points = lineRenderer.features.filterIsInstance<FishingBobberRenderer.LineFeature>().single().points!!
        val actual = points.last()
        assertEquals(actual.x, -0.8, 1.0E-5)
        assertEquals(actual.y, 65.17, 1.0E-5)
        assertEquals(actual.z, 0.35, 1.0E-5)
    }
}
