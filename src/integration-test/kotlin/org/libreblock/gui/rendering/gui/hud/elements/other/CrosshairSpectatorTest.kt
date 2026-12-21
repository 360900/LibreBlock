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

package org.libreblock.gui.rendering.gui.hud.elements.other

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.camera.target.targets.EntityTarget
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.annotations.Test

@Test(groups = ["gui", "hud"])
class CrosshairSpectatorTest {
    fun `a spectator sees the crosshair only on entities with a menu`() {
        val session = createSession()
        fun visible(name: String): Boolean {
            val entity = session.registries.entityType[minecraft(name)]!!.build(session, Vec3d.EMPTY, EntityRotation.EMPTY, null, null)!!
            return CrosshairHUDElement.spectatorVisible(session.world, EntityTarget(Vec3d.EMPTY, 1.0, Directions.UP, entity))
        }
        for (name in listOf("chest_minecart", "hopper_minecart", "chest_boat")) assertEquals(visible(name), true, name)
        for (name in listOf("zombie", "minecart", "furnace_minecart", "command_block_minecart", "villager", "horse")) assertEquals(visible(name), false, name)
    }

    fun `a spectator sees no crosshair on plain blocks or a miss`() {
        val session = createSession(1)
        val stone = session.registries.block[minecraft("stone")]!!.states.default
        assertFalse(CrosshairHUDElement.spectatorVisible(session.world, BlockTarget(Vec3d.EMPTY, 1.0, Directions.UP, stone, null, BlockPosition(0, 0, 0))))
        assertFalse(CrosshairHUDElement.spectatorVisible(session.world, null))
    }
}
