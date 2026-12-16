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

package org.libreblock.data.physics.spec

import de.bixilon.kutil.enums.AliasableEnum
import org.libreblock.data.physics.spec.MovementSpecUtil.state
import org.libreblock.data.physics.spec.MovementSpecUtil.set
import org.libreblock.data.physics.spec.MovementSpecUtil.world
import org.libreblock.data.physics.spec.MovementSpecUtil.spawn
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** Eye-in-fluid camera height vectors. */
@Test(groups = ["physics"])
class FluidCameraSpecIT {

    private fun state(session: PlaySession, id: String, vararg properties: Pair<String, String>): BlockState {
        val states = session.registries.block[minecraft(id)]!!.states
        val default = states.default
        return states.filter { state ->
            properties.all { (name, value) ->
                state.properties.entries.any { (key, current) -> key.name == name && current.matches(value) }
            }
        }.minBy { state -> state.properties.count { (key, value) -> default.properties[key] != value } }
    }

    private fun Any.matches(value: String) = toString().equals(value, ignoreCase = true) || (this is AliasableEnum && names.any { it.equals(value, ignoreCase = true) })

    private fun eyeInWater(level: Int = 0, above: (PlaySession) -> BlockState? = { null }): Boolean {
        val session = world()
        session[0, 65, 0] = state(session, "water", "level" to level.toString())
        above(session)?.let { session[0, 66, 0] = it }
        val player = session.spawn(y = 64.33) // eye y = 65.95, above the ordinary 8/9 surface (65.8889) but below 66
        player.physics().submersion.tick()
        return player.physics().eyeInWater
    }

    fun `ordinary source surface stops below its own height`() {
        assertFalse(eyeInWater())
        assertTrue(eyeInWater(above = { it.state("water") }))
    }

    fun `source beneath a downward sturdy face has camera height one`() {
        assertTrue(eyeInWater(above = { it.state("stone") }))
        assertTrue(eyeInWater(above = { state(it, "oak_slab", "type" to "bottom") }))
        assertFalse(eyeInWater(above = { it.state("oak_leaves") }))
    }

    fun `falling water is not a source`() {
        assertFalse(eyeInWater(level = 8, above = { it.state("stone") }))
    }

    fun `camera height helper agrees with the local player rule`() {
        val session = world()
        val water = state(session, "water", "level" to "0")
        val fluid = session.registries.fluid.water!!
        val slab = state(session, "oak_slab", "type" to "bottom")
        val leaves = session.state("oak_leaves")
        val falling = state(session, "water", "level" to "8")
        assertEquals(fluid.cameraHeight(water, slab), 1.0f)
        assertEquals(fluid.cameraHeight(water, session.state("stone")), 1.0f)
        assertEquals(fluid.cameraHeight(water, leaves), ORDINARY_HEIGHT, 1.0e-6f)
        assertEquals(fluid.cameraHeight(water, water), 1.0f)
        assertEquals(fluid.cameraHeight(falling, session.state("stone")), ORDINARY_HEIGHT, 1.0e-6f)
    }

    private companion object {
        const val ORDINARY_HEIGHT = 8.0f / 9.0f
    }
}
