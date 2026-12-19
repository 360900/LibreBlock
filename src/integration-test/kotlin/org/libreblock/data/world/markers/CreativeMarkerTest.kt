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

package org.libreblock.data.world.markers

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.misc.event.world.LevelEventTestUtil
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.data.registries.particle.data.BlockParticleData
import org.libreblock.data.world.ambient.AmbientDisplay
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.test.testGamemode
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.*

/** Creative-mode invisible block markers of spec `rendering/block-breaking-outline`, rule 23. */
@Test(groups = ["world"])
class CreativeMarkerTest {

    private fun spawns(gamemode: Gamemodes, held: String?, block: String = "barrier", entry: Gamemodes = gamemode): List<LevelEventTestUtil.Spawn> {
        val session = LevelEventTestUtil.session()
        val (particles, _) = LevelEventTestUtil.setup(session)
        session.registries.particleType.add(null, ParticleType(minecraft("block_marker")))
        session.player.testGamemode(entry)
        session.player.localGamemode = gamemode
        session.player.equipment[EquipmentSlots.MAIN_HAND] = held?.let { ItemStack(session.registries.item[minecraft(it)]!!) }
        val position = BlockPosition(5, 64, -3)
        session.world[position] = session.registries.block[minecraft(block)]!!.states.default
        AmbientDisplay.visit(session, position, Random(0))
        return particles.spawns.filter { it.type == minecraft("block_marker") }
    }

    fun `barrier marker particle`() {
        val spawn = spawns(Gamemodes.CREATIVE, "barrier").single()
        assertEquals(spawn.position, Vec3d(5.5, 64.5, -2.5))
        assertEquals(spawn.velocity, Vec3d(0.0, 0.0, 0.0))
        assertEquals((spawn.data as BlockParticleData).blockState?.block?.identifier, minecraft("barrier"))
    }

    fun `light marker particle`() {
        assertEquals((spawns(Gamemodes.CREATIVE, "light", "light").single().data as BlockParticleData).blockState?.block?.identifier, minecraft("light"))
    }

    fun `no marker outside creative or without a marker item`() {
        assertTrue(spawns(Gamemodes.SURVIVAL, "barrier").isEmpty())
        assertTrue(spawns(Gamemodes.CREATIVE, "stone").isEmpty())
        assertTrue(spawns(Gamemodes.CREATIVE, null).isEmpty())
        assertTrue(spawns(Gamemodes.CREATIVE, "light").isEmpty())
    }

    fun `the marker game mode is the local one, not the list entry`() {
        assertEquals(spawns(Gamemodes.CREATIVE, "barrier", entry = Gamemodes.SURVIVAL).size, 1)
        assertTrue(spawns(Gamemodes.SURVIVAL, "barrier", entry = Gamemodes.CREATIVE).isEmpty())
    }
}
