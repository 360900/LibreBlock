/*
 * LibreBlock
 * Copyright (C) 2020-2024 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.registries.item.items.tool.pickaxe

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.blocks.MinecraftBlocks
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.tool.ToolItem
import org.libreblock.data.registries.item.items.tool.ToolLevels
import org.libreblock.data.registries.item.items.tool.materials.DiamondTool
import org.libreblock.data.registries.item.items.tool.materials.IronTool
import org.libreblock.data.registries.item.items.tool.materials.StoneTool
import org.libreblock.data.registries.item.items.tool.materials.WoodenTool
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.libreblock.test.IT
import org.testng.Assert.*
import org.testng.annotations.Test

@Test(groups = ["digging", "item"])
class PickaxeTagsTest {


    protected fun mine(session: PlaySession, item: Identified, block: ResourceLocation): Pair<Boolean, Float?> {
        val item: ToolItem = IT.REGISTRIES.item[item]!!.unsafeCast()
        val block = IT.REGISTRIES.block[block]!!.states.default

        val suitable = item.isSuitableFor(session, block, ItemStack(item))
        val speed = item.getMiningSpeed(session, block, ItemStack(item))

        return Pair(suitable, speed)
    }

    fun notMineable() {
        val session = createSession()
        session.tags = TagManager(mapOf(MinecraftTagTypes.BLOCK to TagList(mapOf(PickaxeItem.TAG to Tag(setOf(session.registries.block[MinecraftBlocks.BEACON]!!))))))
        val (suitable, speed) = mine(session, WoodenTool.WoodenPickaxe, MinecraftBlocks.BONE_BLOCK)
        assertFalse(suitable)
        assertEquals(speed, 1.0f)
    }

    fun mineable() {
        val session = createSession()
        session.tags = TagManager(mapOf(MinecraftTagTypes.BLOCK to TagList(mapOf(PickaxeItem.TAG to Tag(setOf(session.registries.block[MinecraftBlocks.BEACON]!!))))))
        val (suitable, speed) = mine(session, WoodenTool.WoodenPickaxe, MinecraftBlocks.BEACON)
        assertTrue(suitable)
        assertEquals(speed, 2.0f)
    }

    fun stone() {
        val session = createSession()
        val tag: Tag<RegistryItem> = Tag(setOf(session.registries.block[MinecraftBlocks.BEACON]!!))
        session.tags = TagManager(mapOf(MinecraftTagTypes.BLOCK to TagList(mapOf(PickaxeItem.TAG to tag, ToolLevels.STONE.tag!! to tag))))
        val (suitable, speed) = mine(session, WoodenTool.WoodenPickaxe, MinecraftBlocks.BEACON)
        assertFalse(suitable)
        assertEquals(speed, 2.0f)
    }

    fun stoneStone() {
        val session = createSession()
        val tag: Tag<RegistryItem> = Tag(setOf(session.registries.block[MinecraftBlocks.BEACON]!!))
        session.tags = TagManager(mapOf(MinecraftTagTypes.BLOCK to TagList(mapOf(PickaxeItem.TAG to tag, ToolLevels.STONE.tag!! to tag))))
        val (suitable, speed) = mine(session, StoneTool.StonePickaxe, MinecraftBlocks.BEACON)
        assertTrue(suitable)
        assertEquals(speed, 4.0f)
    }

    fun iron() {
        val session = createSession()
        val tag: Tag<RegistryItem> = Tag(setOf(session.registries.block[MinecraftBlocks.BEACON]!!))
        session.tags = TagManager(mapOf(MinecraftTagTypes.BLOCK to TagList(mapOf(PickaxeItem.TAG to tag, ToolLevels.IRON.tag!! to tag))))
        val (suitable, speed) = mine(session, StoneTool.StonePickaxe, MinecraftBlocks.BEACON)
        assertFalse(suitable)
        assertEquals(speed, 4.0f)
    }

    fun ironIron() {
        val session = createSession()
        val tag: Tag<RegistryItem> = Tag(setOf(session.registries.block[MinecraftBlocks.BEACON]!!))
        session.tags = TagManager(mapOf(MinecraftTagTypes.BLOCK to TagList(mapOf(PickaxeItem.TAG to tag, ToolLevels.IRON.tag!! to tag))))
        val (suitable, speed) = mine(session, IronTool.IronPickaxe, MinecraftBlocks.BEACON)
        assertTrue(suitable)
        assertEquals(speed, 6.0f)
    }

    fun ironStone() {
        val session = createSession()
        val tag: Tag<RegistryItem> = Tag(setOf(session.registries.block[MinecraftBlocks.BEACON]!!))
        session.tags = TagManager(mapOf(MinecraftTagTypes.BLOCK to TagList(mapOf(PickaxeItem.TAG to tag, ToolLevels.STONE.tag!! to tag))))
        val (suitable, speed) = mine(session, IronTool.IronPickaxe, MinecraftBlocks.BEACON)
        assertTrue(suitable)
        assertEquals(speed, 6.0f)
    }


    fun diamond() {
        val session = createSession()
        val tag: Tag<RegistryItem> = Tag(setOf(session.registries.block[MinecraftBlocks.BEACON]!!))
        session.tags = TagManager(mapOf(MinecraftTagTypes.BLOCK to TagList(mapOf(PickaxeItem.TAG to tag, ToolLevels.DIAMOND.tag!! to tag))))
        val (suitable, speed) = mine(session, IronTool.IronPickaxe, MinecraftBlocks.BEACON)
        assertFalse(suitable)
        assertEquals(speed, 6.0f)
    }

    fun diamondDiamond() {
        val session = createSession()
        val tag: Tag<RegistryItem> = Tag(setOf(session.registries.block[MinecraftBlocks.BEACON]!!))
        session.tags = TagManager(mapOf(MinecraftTagTypes.BLOCK to TagList(mapOf(PickaxeItem.TAG to tag, ToolLevels.DIAMOND.tag!! to tag))))
        val (suitable, speed) = mine(session, DiamondTool.DiamondPickaxe, MinecraftBlocks.BEACON)
        assertTrue(suitable)
        assertEquals(speed, 8.0f)
    }

    fun diamondIron() {
        val session = createSession()
        val tag: Tag<RegistryItem> = Tag(setOf(session.registries.block[MinecraftBlocks.BEACON]!!))
        session.tags = TagManager(mapOf(MinecraftTagTypes.BLOCK to TagList(mapOf(PickaxeItem.TAG to tag, ToolLevels.IRON.tag!! to tag))))
        val (suitable, speed) = mine(session, DiamondTool.DiamondPickaxe, MinecraftBlocks.BEACON)
        assertTrue(suitable)
        assertEquals(speed, 8.0f)
    }
}
