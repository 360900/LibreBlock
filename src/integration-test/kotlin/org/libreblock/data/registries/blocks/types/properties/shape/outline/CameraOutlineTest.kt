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

package org.libreblock.data.registries.blocks.types.properties.shape.outline

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.monster.Zombie
import org.libreblock.data.registries.shapes.shape.Shape
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.interaction.InteractionSpecUtil.create
import org.libreblock.input.interaction.InteractionSpecUtil.hold
import org.libreblock.input.interaction.InteractionSpecUtil.item
import org.libreblock.input.interaction.InteractionSpecUtil.spawn
import org.libreblock.input.interaction.InteractionSpecUtil.state
import org.libreblock.test.testGamemode
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.annotations.Test

/** The cursor outline uses the camera entity's context. */
@Test(groups = ["block"])
class CameraOutlineTest {
    private val position = BlockPosition(3, 64, 3)

    private fun outline(name: String, player: String?, camera: String?): Shape? {
        val local = create()
        val session = local.session
        local.testGamemode(Gamemodes.SPECTATOR)
        local.hold(player)
        val zombie = session.spawn(Zombie, Vec3d(5.5, 64.0, 5.5))
        zombie.equipment[EquipmentSlots.MAIN_HAND] = camera?.let { ItemStack(item(session, it)) }
        session.camera.set(zombie)
        val state = state(session, name)
        return (state.block as OutlinedBlock).getOutlineShape(session, position, state)
    }

    fun `light outline follows the spectated entity's held item`() {
        assertNotNull(outline("light", null, "light"))
        assertNull(outline("light", "light", null))
    }

    fun `scaffolding outline follows the spectated entity's held item`() {
        assertEquals(outline("scaffolding", null, "scaffolding"), Shape.FULL)
        assertNotEquals(outline("scaffolding", "scaffolding", null), Shape.FULL)
    }
}
