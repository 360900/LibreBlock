/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.entities.entities.player

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.gui.rendering.entities.model.code.LivingRenderState
import org.libreblock.physics.entities.living.player.PlayerPhysics
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["entities"])
class RemotePlayerEntityTest {

    private fun create(): RemotePlayerEntity {
        val session = createSession()
        return RemotePlayerEntity(session, IT.REGISTRIES.entityType[PlayerEntity]!!, EntityData(session), Vec3d.EMPTY, EntityRotation.EMPTY, PlayerAdditional("Dummy")).apply { init() }
    }

    fun `check correct physics`() {
        val player = create()
        assertTrue(player.physics is PlayerPhysics)
        assertTrue(player.noPhysics)
        player.forceTick()
        assertFalse(player.noPhysics)
    }

    fun `the body lies down in the swimming pose and in the gliding pose without its flag`() {
        for (pose in listOf(Poses.SWIMMING, Poses.ELYTRA_FLYING)) {
            val player = create()
            player.data[Entity.POSE_DATA] = pose
            for (tick in 1..12) {
                player.forceTick()
                assertEquals(player.swimAmount, minOf(0.09f * tick, 1.0f), 1.0E-5f, "$pose after tick $tick")
            }
            val state = LivingRenderState()
            state.extract(player, 1.0f, 0.0f, 0.0f, false)
            assertTrue(state.swimming)
            assertFalse(state.fallFlying)
        }
        val gliding = create()
        gliding.data[Entity.POSE_DATA] = Poses.ELYTRA_FLYING
        gliding.isFlyingWithElytra = true
        gliding.forceTick()
        assertEquals(gliding.swimAmount, 0.0f)
    }
}
