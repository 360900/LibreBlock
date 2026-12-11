/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.recipes.book

import org.libreblock.data.colors.DyeColors
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.play.CompositeSlotDisplay
import org.libreblock.protocol.protocol.buffers.play.DyedSlotDisplay
import org.libreblock.protocol.protocol.buffers.play.EmptySlotDisplay
import org.libreblock.protocol.protocol.buffers.play.ItemSlotDisplay
import org.libreblock.protocol.protocol.buffers.play.ItemStackSlotDisplay
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import org.libreblock.protocol.protocol.buffers.play.TagSlotDisplay
import org.libreblock.protocol.protocol.buffers.play.WithRemainderSlotDisplay
import org.libreblock.recipes.book.RecipeBookTestUtil.item
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["recipe_book"])
class SlotDisplayResolverTest {
    private val session by lazy { createSession() }
    private val resolver by lazy { SlotDisplayResolver(session) }

    private fun id(name: String) = session.registries.item.getId(session.item(name))
    private fun item(name: String) = ItemSlotDisplay(id(name))

    fun `items, stacks and air`() {
        assertEquals(resolver.resolve(item("stick")).map { it!!.item to it.count }, listOf(session.item("stick") to 1))
        assertEquals(resolver.resolve(ItemStackSlotDisplay(ItemStackTemplate(id("stick"), 5, ItemComponents.EMPTY))).single()!!.count, 5)
        assertEquals(resolver.resolve(ItemSlotDisplay(0)), listOf(null))
        assertEquals(resolver.resolve(EmptySlotDisplay), emptyList<Any>())
    }

    fun `sets, composites and remainders keep order`() {
        val set = TagSlotDisplay(Codecs.IdSet(null, intArrayOf(id("stone"), id("stick"))))
        assertEquals(resolver.resolve(set).map { it!!.item }, listOf(session.item("stone"), session.item("stick")))
        val composite = CompositeSlotDisplay(listOf(item("apple"), set, WithRemainderSlotDisplay(item("bucket"), item("stick"))))
        assertEquals(resolver.resolve(composite).map { it!!.item.identifier.path }, listOf("apple", "stone", "stick", "bucket"))
    }

    fun `dyed order and limit`() {
        val targets = CompositeSlotDisplay(listOf(item("leather_helmet"), item("leather_boots")))
        val dyes = CompositeSlotDisplay(listOf(item("red_dye"), item("blue_dye")))
        val dyed = resolver.resolve(DyedSlotDisplay(dyes, targets))
        assertEquals(dyed.map { it!!.item.identifier.path }, listOf("leather_helmet", "leather_boots", "leather_helmet", "leather_boots"))
        assertEquals(dyed.map { it!!.components[minecraft("dyed_color")] }, listOf(DyeColors.RED, DyeColors.RED, DyeColors.BLUE, DyeColors.BLUE).map { it.rgb.rgb })
        val many = CompositeSlotDisplay(List(5) { item("leather_helmet") })
        val four = CompositeSlotDisplay(List(4) { item("red_dye") })
        assertEquals(resolver.resolve(DyedSlotDisplay(four, many)).size, SlotDisplayResolver.LIMIT)
        assertEquals(resolver.resolve(DyedSlotDisplay(item("stick"), item("leather_helmet"))).single()!!.components[minecraft("dyed_color")], DyeColors.WHITE.rgb.rgb)
    }
}
