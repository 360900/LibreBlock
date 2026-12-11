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

package org.libreblock.data.registries.item.items.map

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.input.interaction.InteractionResults
import org.libreblock.input.interaction.InteractionSpecUtil
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.libreblock.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["interaction"], dependsOnGroups = ["item", "block"])
class MapItemsTest {

    fun `registry builds map items`() {
        assertTrue(IT.REGISTRIES.item[minecraft("map")] is EmptyMapItem)
        assertTrue(IT.REGISTRIES.item[minecraft("filled_map")] is MapItem)
        assertEquals(MapItem.FACTORIES.size, 17)
    }

    fun `empty map use succeeds without local change`() {
        val session = InteractionSpecUtil.create().session
        val stack = ItemStack(EmptyMapItem())
        assertEquals(EmptyMapItem().useItem(session.player, Hands.MAIN, stack), InteractionResults.SUCCESS)
        assertEquals(stack.item.identifier, minecraft("map"))
    }

    fun `map item on banner succeeds and on other blocks uses the default`() {
        val session = InteractionSpecUtil.create().session
        val item = MapItem(minecraft("filled_map"))
        val stack = ItemStack(item)
        val banner = BlockTarget(Vec3d.EMPTY, 1.0, Directions.UP, IT.BLOCK_1, null, BlockPosition.EMPTY)
        val other = BlockTarget(Vec3d.EMPTY, 1.0, Directions.UP, IT.BLOCK_2, null, BlockPosition.EMPTY)
        assertEquals(item.interactBlock(session.player, banner, Hands.MAIN, stack), InteractionResults.IGNORED)

        session.tags = TagManager(mapOf(MinecraftTagTypes.BLOCK to TagList(mapOf(MapItem.BANNERS to Tag(setOf(IT.BLOCK_1.block))))))
        assertEquals(item.interactBlock(session.player, banner, Hands.MAIN, stack), InteractionResults.SUCCESS)
        assertEquals(item.interactBlock(session.player, other, Hands.MAIN, stack), InteractionResults.IGNORED)
    }
}
