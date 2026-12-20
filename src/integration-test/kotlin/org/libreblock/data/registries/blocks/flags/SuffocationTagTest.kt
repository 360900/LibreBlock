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

package org.libreblock.data.registries.blocks.flags

import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** Full-block suffocation and view blocking follow the block tag `minecraft:causes_suffocation` once a server binds it. */
@Test(groups = ["block"])
class SuffocationTagTest {
    private val registries get() = CreativeTestUtil.vanilla
    private fun state(name: String, type: String? = null): BlockState {
        val block = registries.block[minecraft(name)]!!
        return if (type == null) block.states.default else block.states.first { state -> state.properties.entries.any { it.key.name == "type" && it.value.toString().lowercase() == type } }
    }

    private fun tags(vararg names: String) = TagManager().with(mapOf(MinecraftTagTypes.BLOCK to TagList(mapOf(minecraft("causes_suffocation") to Tag(names.map { registries.block[minecraft(it)]!! }.toSet())))))

    private fun suffocates(state: BlockState, tags: TagManager?) = state.stateFlags!!.suffocates(tags, state.block)
    private fun blocksView(state: BlockState, tags: TagManager?) = state.stateFlags!!.blocksView(AABB(0.4, 0.4, 0.4, 0.6, 0.6, 0.6), tags = tags, block = state.block)

    fun `suffocation and view blocking follow the tag`() {
        val tags = tags("dirt")
        assertEquals(suffocates(state("dirt"), tags), true)
        assertEquals(suffocates(state("stone"), tags), false)
        assertEquals(blocksView(state("stone"), tags), false)
        assertEquals(blocksView(state("dirt"), tags), true)
        assertEquals(suffocates(state("stone_slab", "double"), tags), false)
        assertEquals(suffocates(state("stone_slab", "double"), tags("stone_slab")), true)
        assertEquals(suffocates(state("stone"), TagManager()), false)
        assertEquals(blocksView(state("stone"), TagManager()), false)
        assertEquals(suffocates(state("soul_sand"), TagManager()), true)
    }
}
