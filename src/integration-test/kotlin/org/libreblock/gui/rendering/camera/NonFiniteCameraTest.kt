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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.client.DialogFlowHarness
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.testng.annotations.Test

/** Frames keep coming while the camera player or an entity in the world is at a position that is no number or infinite. */
@Test(groups = ["rendering"])
class NonFiniteCameraTest {
    private val values = doubleArrayOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 2.0E15)

    private fun positions() = values.flatMap { value -> listOf(Vec3d(value, 64.0, 0.0), Vec3d(0.0, value, 0.0), Vec3d(0.0, 64.0, value)) }

    @Test(timeOut = 120_000)
    fun `frames are drawn from extreme positions`() = DialogFlowHarness.withPlay { context, _, play ->
        for (position in positions()) {
            context.rendering.runOnRenderThread {
                play.player.forceTeleport(position)
                play.player.physics.resetOld()
                play.player.renderInfo.reset()
            }
            DialogFlowHarness.awaitFrames(context, 3)
        }
        context.rendering.runOnRenderThread { play.player.forceTeleport(Vec3d(0.0, 64.0, 0.0)) }
        DialogFlowHarness.awaitFrames(context, 3)
    }

    @Test(timeOut = 120_000)
    fun `entities at extreme positions are drawn`() = DialogFlowHarness.withPlay { context, _, play ->
        for ((index, position) in positions().withIndex()) {
            val entity = play.registries.entityType[minecraft("pig")]!!.build(play, position, EntityRotation.EMPTY, EntityData(play), null)!!
            entity.init()
            play.world.entities.add(1000 + index, null, entity)
            DialogFlowHarness.awaitFrames(context, 3)
        }
    }
}
