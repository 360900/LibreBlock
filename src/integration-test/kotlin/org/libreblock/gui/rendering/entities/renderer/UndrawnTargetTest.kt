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

package org.libreblock.gui.rendering.entities.renderer

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.animal.Pig
import org.libreblock.data.entities.entities.boss.enderdragon.EnderDragon
import org.libreblock.data.entities.entities.boss.enderdragon.EndCrystal
import org.libreblock.data.entities.entities.monster.Guardian
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.projectile.FishingBobber
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.createEntity
import org.libreblock.gui.rendering.entities.feature.beam.BeamFeature
import org.libreblock.gui.rendering.entities.renderer.boss.EnderDragonRenderer
import org.libreblock.gui.rendering.entities.renderer.decoration.FishingBobberRenderer
import org.libreblock.gui.rendering.entities.renderer.living.monster.GuardianRenderer
import org.libreblock.protocol.network.session.play.tick.TickTimerTestUtil.withResidual
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.math.sqrt
import kotlin.time.Duration
import kotlin.time.TimeSource

/** Beams and lines end at the interpolated position of the other entity, also while it is out of view and never drawn. */
@Test(groups = ["entities", "rendering"])
class UndrawnTargetTest {

    /** Ticked once from [from] to [to], never drawn. */
    private fun Entity.move(from: Vec3d, to: Vec3d) {
        forceTeleport(from)
        physics.storeOld()
        renderInfo.reset()
        age = 1
        forceTeleport(to)
        renderInfo.tick()
    }

    private fun Entity.stand(position: Vec3d) = move(position, position)

    private fun EntitiesRenderer.half(beam: () -> List<BeamFeature.Vertex>): List<BeamFeature.Vertex> {
        var vertices: List<BeamFeature.Vertex> = emptyList()
        session.ticker.timer.withResidual(0.5f) { vertices = beam() }
        return vertices
    }

    fun `fishing line starts at the undrawn owner`() {
        val renderer = EntityRendererTestUtil.create()
        val bobber = renderer.session.registries.entityType[minecraft("fishing_bobber")]!!.build(renderer.session, Vec3d(1.0, 64.0, 0.0), EntityRotation.EMPTY, null, null) as FishingBobber
        bobber.init()
        val owner = renderer.createEntity(RemotePlayerEntity) as RemotePlayerEntity
        bobber.owner = owner
        val line = FishingBobberRenderer(renderer, bobber)
        fun hand(): Vec3d {
            renderer.session.ticker.timer.withResidual(0.5f) { line.update(TimeSource.Monotonic.markNow(), Duration.ZERO) }
            return line.features.filterIsInstance<FishingBobberRenderer.LineFeature>().single().points!!.last()
        }
        owner.stand(Vec3d(0.0, 64.0, 0.0))
        val before = hand()
        owner.move(Vec3d(4.0, 64.0, 0.0), Vec3d(6.0, 66.0, 0.0))
        val after = hand()
        assertEquals(after.x - before.x, 5.0, 1.0E-4)
        assertEquals(after.y - before.y, 1.0, 1.0E-4)
        assertEquals(after.z - before.z, 0.0, 1.0E-4)
    }

    fun `guardian beam ends at the undrawn target`() {
        val renderer = EntityRendererTestUtil.create()
        val guardian = renderer.createEntity(Guardian)
        guardian.stand(Vec3d(0.0, 64.0, 0.0))
        val target = renderer.createEntity(Pig)
        target.move(Vec3d(4.0, 64.0, 0.0), Vec3d(8.0, 64.0, 0.0))
        val beams = GuardianRenderer(renderer, guardian, GuardianRenderer.GUARDIAN_MODEL)
        val beam = renderer.half { beams.beam(target, 0.5f) }
        val height = target.dimensions.y * 0.5 - guardian.eyeHeight
        // the beam is one block longer than the way to the target at x = 6
        assertEquals((beam[0].position.x + beam[3].position.x) / 2.0, 6.0 + 6.0 / sqrt(36.0 + height * height), 1.0E-3)
        assertEquals((beam[0].position.z + beam[3].position.z) / 2.0, 0.0, 1.0E-3)
    }

    fun `dragon healing beam ends at the undrawn crystal`() {
        val renderer = EntityRendererTestUtil.create()
        val dragon = renderer.createEntity(EnderDragon)
        dragon.stand(Vec3d(0.0, 64.0, 0.0))
        val crystal = renderer.createEntity(EndCrystal)
        val beams = EnderDragonRenderer(renderer, dragon)
        crystal.stand(Vec3d(0.0, 64.0, 8.0))
        val standing = renderer.half { beams.healingBeam(MMat4f(), crystal) }
        crystal.move(Vec3d(0.0, 64.0, 7.0), Vec3d(0.0, 64.0, 9.0))
        val moved = renderer.half { beams.healingBeam(MMat4f(), crystal) }
        assertTrue(standing.isNotEmpty())
        for ((a, b) in moved zip standing) assertEquals(a.position.z, b.position.z, 1.0E-3f)
    }
}
