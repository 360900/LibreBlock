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

package org.libreblock.data.registries.sound

import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.manager.PropertyStateManager
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.registries.Registries
import org.libreblock.test.IT
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** Block sound sets: block/properties, Sound sets, resolved through data/synced-registries 5.16. */
@Test(groups = ["registries"])
class BlockSoundSetTest {
    private val synced = Registries(version = IT.VERSION).apply {
        syncedData[minecraft("block_sound_set")] = listOf("stone", "wood", "fire", "decorated_pot", "decorated_pot_cracked").associate { minecraft(it) to mapOf("hit_sound" to "minecraft:block.$it.hit", "break_sound" to "minecraft:block.$it.break") }
    }

    private fun state(block: String, vararg properties: Pair<String, Any>): BlockState {
        val states = CreativeTestUtil.vanilla.block[minecraft(block)]!!.states
        if (properties.isEmpty()) return states.default
        val manager = states as PropertyStateManager
        return states.default.withProperties(properties.associate { (name, value) -> manager.properties.keys.first { it.name == name } to value })
    }

    private fun hit(state: BlockState) = BlockSoundSet.of(synced, state).hit()?.sound?.path

    fun `the block gives the set`() {
        assertEquals(hit(state("stone")), "block.stone.hit")
        assertEquals(hit(state("oak_planks")), "block.wood.hit")
        assertEquals(hit(state("fire")), "block.fire.hit")
        assertEquals(hit(state("soul_fire")), "block.fire.hit")
    }

    fun `blocks that never set a sound use stone`() {
        assertEquals(hit(state("redstone_wire")), "block.stone.hit")
        assertEquals(hit(state("barrier")), "block.stone.hit")
    }

    fun `decorated pot depends on cracked`() {
        assertEquals(hit(state("decorated_pot", "cracked" to false)), "block.decorated_pot.hit")
        assertEquals(hit(state("decorated_pot", "cracked" to true)), "block.decorated_pot_cracked.hit")
    }

    fun `liquids have no set`() {
        for (block in listOf("water", "lava", "bubble_column")) assertEquals(BlockSoundSet.of(synced, state(block)), BlockSoundSet.EMPTY)
    }

    fun `a set missing from the registry is silent`() {
        assertEquals(BlockSoundSet.of(synced, state("white_wool")), BlockSoundSet.EMPTY)
    }

    fun `volumes and pitches`() {
        val destroy = BlockSoundSet.of(synced, state("stone")).destroy()!!
        assertEquals(destroy.volume, 1.0f)
        assertEquals(destroy.pitch, 0.8f)
        assertEquals(BlockSoundSet.of(synced, state("stone")).hit()!!.volume, 0.25f)
    }
}
