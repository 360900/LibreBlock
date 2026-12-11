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

import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.Item
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.packets.c2s.PlayC2SPacket
import org.libreblock.protocol.packets.registry.DefaultPackets
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.protocol.buffers.play.EmptySlotDisplay
import org.libreblock.protocol.protocol.buffers.play.PlayOutByteBuffer
import org.libreblock.protocol.protocol.buffers.play.RecipeDisplay
import org.libreblock.protocol.protocol.buffers.play.ShapelessRecipeDisplay
import org.libreblock.protocol.versions.Versions

object RecipeBookTestUtil {
    private val VERSION by lazy { Versions["26.4"]!! }
    private val NAMES = mapOf(
        "CraftingRecipeC2SP" to "place_recipe",
        "RecipeBookC2SP" to "recipe_book_change_settings",
        "DisplayedRecipeC2SP" to "recipe_book_seen_recipe",
    )

    val SHAPELESS = ShapelessRecipeDisplay(emptyList(), EmptySlotDisplay, EmptySlotDisplay)

    fun entry(id: Int, category: RecipeBookCategories = RecipeBookCategories.CRAFTING_BUILDING_BLOCKS, group: Int? = null, display: RecipeDisplay = SHAPELESS, requirements: List<Set<Item>>? = emptyList()) = RecipeBookEntry(id, display, group, category, requirements)

    fun ClientRecipeBook.ids(category: RecipeBookCategories) = collections[category]?.map { collection -> collection.entries.map { it.id } } ?: emptyList()

    fun PlaySession.item(name: String) = registries.item[minecraft(name)]!!

    fun PlaySession.stack(name: String, count: Int = 1) = ItemStack(item(name), count)

    /** The 26.4 wire bytes (packet id and body) of every packet the session sent, in order. */
    fun PlaySession.sent(): List<String> {
        val network = connection as TestNetwork
        val packets = ArrayList<String>()
        while (true) {
            val packet = network.take() as PlayC2SPacket? ?: break
            val type = DefaultPackets.C2S[ProtocolStates.PLAY]!![NAMES[packet::class.java.simpleName]!!]!!
            val buffer = PlayOutByteBuffer(this)
            buffer.writeVarInt(VERSION.c2s[ProtocolStates.PLAY, type])
            packet.write(buffer)
            packets += buffer.toArray().joinToString(" ") { "%02X".format(it) }
        }
        return packets
    }
}
