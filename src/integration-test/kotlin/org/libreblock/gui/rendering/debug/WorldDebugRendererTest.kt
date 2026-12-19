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

package org.libreblock.gui.rendering.debug

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.direction.Directions
import org.libreblock.data.physics.PhysicsTestUtil.createPlayer
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.manager.PropertyStateManager
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.annotations.Test

/** Solid faces and supporting block visualizers. */
@Test(groups = ["gui"])
class WorldDebugRendererTest {

    private fun s(name: String, vararg properties: Pair<String, String>): BlockState {
        var state = CreativeTestUtil.vanilla.block[minecraft(name)]!!.states.default
        for ((key, value) in properties) {
            val property = state.properties.keys.first { it.name == key }
            state = state.withProperties(property to (state.block.states as PropertyStateManager).value(property, value)!!)
        }
        return state
    }

    fun `solid faces are the full sturdy faces only`() {
        assertEquals(WorldDebugRenderer.solidFaces(s("stone")), Directions.VALUES.toList())
        assertEquals(WorldDebugRenderer.solidFaces(s("oak_slab", "type" to "bottom")), listOf(Directions.DOWN))
        assertEquals(WorldDebugRenderer.solidFaces(s("oak_fence")), emptyList<Directions>())
    }

    fun `supporting block is the player's support with its collision shape`() {
        val session = createSession(1)
        session.registries.parent = CreativeTestUtil.vanilla
        val player = createPlayer(session)
        val slab = s("oak_slab", "type" to "bottom")
        session.world[BlockPosition(0, 63, 0)] = s("stone")
        session.world[BlockPosition(1, 64, 0)] = slab
        assertNull(WorldDebugRenderer.supportShape(session.world, player))
        player.physics::supportingBlock.forceSet(BlockPosition(1, 64, 0))
        val (position, shape) = WorldDebugRenderer.supportShape(session.world, player)!!
        assertEquals(position, BlockPosition(1, 64, 0))
        assertEquals(shape, WorldDebugRenderer.collisionShape(slab))
    }
}
