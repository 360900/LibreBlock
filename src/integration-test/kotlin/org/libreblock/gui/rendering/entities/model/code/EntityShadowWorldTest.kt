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

package org.libreblock.gui.rendering.entities.model.code

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.entities.item.FallingBlockEntity
import org.libreblock.data.entities.entities.monster.Shulker
import org.libreblock.data.physics.spec.MovementSpecUtil.set
import org.libreblock.data.physics.spec.MovementSpecUtil.state
import org.libreblock.data.physics.spec.MovementSpecUtil.world
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.renderer.item.FallingBlockEntityRenderer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.annotations.Test

/** rendering/entity-light-shadows B3 and B5 against real block states. */
@Test(groups = ["entities"])
class EntityShadowWorldTest {

    private fun floor(block: String?): AABB? {
        val session = world(null)
        session[0, 63, 0] = block?.let { session.state(it) }
        return EntityShadowPieces.floor(session.world, BlockPosition(0, 63, 0))
    }

    fun `full cubes take pieces on their top face`() {
        assertEquals(floor("stone"), AABB.BLOCK)
        assertEquals(floor("glass"), AABB.BLOCK)
        assertEquals(floor("oak_leaves"), AABB.BLOCK)
    }

    fun `invisible render shapes take no piece`() {
        assertNull(floor("barrier"))
        assertNull(floor(null))
        assertNull(floor("water"))
    }

    fun `blocks without the full flag take no piece`() {
        assertNull(floor("soul_sand"))
        assertNull(floor("mud"))
        assertNull(floor("farmland"))
        assertNull(floor("oak_slab"))
    }

    fun `missing chunk takes no piece`() {
        val session = world(null)
        assertNull(EntityShadowPieces.floor(session.world, BlockPosition(100000, 63, 100000)))
    }

    fun `cell light outside the world limit`() {
        val session = world(null)
        assertEquals(EntityShadowPieces.light(session.world, BlockPosition(30000000, 64, 0)), 15)
    }

    fun `falling block without a model still has its shadow`() {
        val renderer = EntityRendererTestUtil.create().create(FallingBlockEntity) as FallingBlockEntityRenderer
        assertEquals(renderer.shadowRadius, 0.5f)
        assertNotNull(renderer.shadow)
        assertNull(renderer.block.state)
    }

    fun `shulker and item frame have no shadow`() {
        val session = world(null)
        val shulker = session.registries.entityType[Shulker.identifier]!!.build(session, Vec3d(0.5, 64.0, 0.5), EntityRotation.EMPTY, null, null)!!.apply { init() }
        assertEquals(EntityShadows.radius(shulker), 0.0f)
        assertNull(EntityShadows.FINAL[minecraft("item_frame")])
    }
}
