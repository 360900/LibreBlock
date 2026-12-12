/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.input.interaction

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.survival.BlockSurvival.with
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPositionUtil.center
import org.libreblock.input.interaction.InteractionSpecUtil.create
import org.libreblock.input.interaction.InteractionSpecUtil.item
import org.libreblock.input.interaction.InteractionSpecUtil.packets
import org.libreblock.protocol.packets.c2s.C2SPacket
import org.libreblock.protocol.packets.c2s.play.block.BlockInteractC2SP
import org.libreblock.protocol.packets.c2s.play.item.UseItemC2SP
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.annotations.Test

/** block/reactions-containers results with nothing local: survival, not sneaking, block at (0, 64, 0) used on its top face. */
@Test(groups = ["interaction"])
class BlockContainerReactionsIT {
    private val at = BlockPosition(0, 64, 0)
    private val above = BlockPosition(0, 65, 0)

    private inner class Level {
        val player = create().apply {
            session.registries.parent = CreativeTestUtil.vanilla
            forceTeleport(Vec3d(0.5, 64.0, 3.5))
        }
        val session = player.session

        init {
            session.packets()
        }

        fun place(name: String, vararg properties: Pair<String, Any>): BlockState = properties.fold(session.registries.block[minecraft(name)]!!.states.default) { state, (key, value) -> state.with(key, value)!! }.also { session.world[at] = it }

        fun hold(name: String, count: Int = 5) {
            player.items.inventory[EquipmentSlots.MAIN_HAND] = ItemStack(item(session, name), count)
        }

        fun use(): List<C2SPacket> {
            session.camera.target::result.forceSet(BlockTarget(at.center + Vec3d(0.0, 0.5, 0.0), 1.0, Directions.UP, session.world[at]!!, null, at))
            session.camera.interactions.use.start()
            return session.packets()
        }

        val swung get() = player.swing.active?.hand
        val count get() = player.items.inventory[EquipmentSlots.MAIN_HAND]?.count
    }

    private fun List<C2SPacket>.uses() = filterIsInstance<BlockInteractC2SP>().map { it.hand to it.sequence }

    private fun Level.unchanged(state: BlockState, name: String) {
        assertEquals(session.world[at], state, name)
        assertNull(session.world[above], name)
        assertEquals(count, 5, name)
    }

    fun `containers and workstations take any main hand stack`() {
        for (name in listOf("chest", "barrel", "white_shulker_box", "furnace", "blast_furnace", "brewing_stand", "crafting_table", "smithing_table", "loom", "stonecutter", "enchanting_table", "anvil", "damaged_anvil")) {
            val level = Level()
            val state = level.place(name)
            level.hold("stone")
            val packets = level.use()
            assertEquals(packets.uses(), listOf(Hands.MAIN to 1), name)
            assertEquals(packets.filterIsInstance<UseItemC2SP>(), emptyList<UseItemC2SP>(), name)
            assertEquals(level.swung, Hands.MAIN, name)
            level.unchanged(state, name)
        }
    }

    fun `beds give server success`() {
        val level = Level()
        val state = level.place("red_bed", "part" to "foot", "facing" to "north")
        level.hold("stone")
        assertEquals(level.use().uses(), listOf(Hands.MAIN to 1))
        assertNull(level.swung)
        level.unchanged(state, "red_bed")
    }

    fun `decorated pot and dragon egg succeed`() {
        for (name in listOf("decorated_pot", "dragon_egg")) {
            val level = Level()
            val state = level.place(name)
            level.hold("stone")
            assertEquals(level.use().uses(), listOf(Hands.MAIN to 1), name)
            assertEquals(level.swung, Hands.MAIN, name)
            level.unchanged(state, name)
        }
    }

    fun `sweet berry bush`() {
        for (age in 2..3) {
            val level = Level()
            val state = level.place("sweet_berry_bush", "age" to age)
            level.hold("stone")
            assertEquals(level.use().uses(), listOf(Hands.MAIN to 1), "age $age")
            assertEquals(level.swung, Hands.MAIN, "age $age")
            level.unchanged(state, "age $age")
        }
        val level = Level()
        level.place("sweet_berry_bush", "age" to 1)
        assertEquals(level.use().uses(), listOf(Hands.MAIN to 1, Hands.OFF to 2))
        assertNull(level.swung)
    }

    fun `bone meal on a ripe sweet berry bush`() {
        val level = Level()
        val state = level.place("sweet_berry_bush", "age" to 3)
        level.hold("bone_meal")
        assertEquals(level.use().uses(), listOf(Hands.MAIN to 1))
        assertEquals(level.swung, Hands.MAIN)
        level.unchanged(state, "bone_meal")
    }
}
