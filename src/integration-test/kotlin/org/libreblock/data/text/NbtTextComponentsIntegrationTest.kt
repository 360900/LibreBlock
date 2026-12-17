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
package org.libreblock.data.text

import org.libreblock.data.container.creative.ComponentDataFormReader
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.events.hover.ItemHoverEvent
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertThrows
import org.testng.annotations.Test

@Test(groups = ["data"])
class NbtTextComponentsIntegrationTest {
    private fun book(component: String, value: Map<String, Any?>) = mapOf("minecraft:$component" to value)

    @Test
    fun `nbt float negative zero formats as positive zero`() {
        val session = createSession()
        val bytes = OutByteBuffer().apply { writeNBTTag(mapOf("translate" to "x", "fallback" to "%s", "with" to listOf(-0.0f)), true) }.toArray()
        assertEquals("0.0", PlayInByteBuffer(bytes, session).readNbtChatComponent().message)
    }
    @Test
    fun `written book data form rejects pages whose json encoding exceeds 32767 characters`() {
        val session = createSession()
        fun data(page: String) = book("written_book_content", mapOf("title" to mapOf("raw" to "T", "filtered" to null), "author" to "A", "generation" to 0, "pages" to listOf(mapOf("raw" to page, "filtered" to null)), "resolved" to false))
        assertThrows(IllegalArgumentException::class.java) { ComponentDataFormReader.patch(data("a".repeat(32766)), session.registries) }
        val pages = ComponentDataFormReader.patch(data("a".repeat(32765)), session.registries).added[ResourceLocation.of("minecraft:written_book_content")] as Map<*, *>
        assertEquals((((pages["pages"] as List<*>).single() as Map<*, *>)["raw"]), "a".repeat(32765))
    }
    @Test
    fun `show item builds a strict stack and calls that failed get null`() {
        val session = createSession()
        fun stack(vararg pairs: Pair<String, Any?>) = ItemHoverEvent(mapOf("id" to "minecraft:stone") + pairs).stack(session)
        val valid = stack("count" to 2)!!; assertEquals("stone", valid.item.identifier.path); assertEquals(2, valid.count)
        val named = stack("components" to mapOf("minecraft:custom_name" to mapOf("text" to "Renamed")))!!
        assertEquals("stone", named.item.identifier.path); assertEquals("Renamed", named.display.displayName?.message)
        assertNull(stack("count" to 100)); assertNull(stack("components" to mapOf("minecraft:max_stack_size" to "bad"))); assertNull(stack("components" to mapOf("minecraft:unknown" to 1)))
    }
    @Test
    fun `writable book data form limits pages to 100`() {
        val session = createSession(); fun data(count: Int) = book("writable_book_content", mapOf("pages" to List(count) { "page" }))
        val valid = ComponentDataFormReader.patch(data(100), session.registries)
        assertEquals(100, ((valid.added[ResourceLocation.of("minecraft:writable_book_content")] as Map<*, *>)["pages"] as List<*>).size)
        assertThrows(IllegalArgumentException::class.java) { ComponentDataFormReader.patch(data(101), session.registries) }
    }
}
