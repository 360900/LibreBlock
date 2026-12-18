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
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerTooltips
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.play.ItemStackTemplate
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.testng.Assert.assertEquals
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
    fun `context free components ignore lenient nbt separators and translatable fallbacks`() {
        val session = createSession()
        fun read(component: Any?) = PlayInByteBuffer(OutByteBuffer().apply { writeNBTTag(component, true) }.toArray(), session).readNbtChatComponent(512, registryAccess = false)
        assertEquals("!", read(mapOf("nbt" to "a.b", "storage" to "t:s", "separator" to 1, "extra" to listOf("!"))).message)
        assertEquals("!", read(mapOf("nbt" to "a.b", "storage" to "t:s", "separator" to mapOf("text" to "x", "color" to "bad"), "extra" to listOf("!"))).message)
        assertEquals("x.y", read(mapOf("translate" to "x.y", "fallback" to mapOf("text" to "bad", "color" to "bad"))).message)
        assertEquals("x.y", read(mapOf("translate" to "x.y", "fallback" to listOf("bad"))).message)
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
    fun `show item builds a strict stack and falls back to an empty stack`() {
        val session = createSession()
        fun stack(vararg pairs: Pair<String, Any?>) = ItemHoverEvent(mapOf("id" to "minecraft:stone") + pairs).stack(session)
        val valid = stack("count" to 2)!!; assertEquals("stone", valid.item.identifier.path); assertEquals(2, valid.count)
        val named = stack("components" to mapOf("minecraft:custom_name" to mapOf("text" to "Renamed")))!!
        assertEquals("stone", named.item.identifier.path); assertEquals("Renamed", named.display.displayName?.message)
        for (failed in listOf(
            stack("count" to 100),
            stack("components" to mapOf("minecraft:max_stack_size" to "bad")),
            stack("components" to mapOf("minecraft:unknown" to 1)),
            ItemHoverEvent(mapOf("id" to "minecraft:unknown")).stack(session),
            ItemHoverEvent(mapOf("id" to "minecraft:air")).stack(session),
        )) assertEquals("air", failed!!.item.identifier.path)
    }
    @Test
    fun `empty stack fallback keeps a valid tooltip style`() {
        val session = createSession()
        val style = ResourceLocation.of("minecraft:tooltip_style")
        fun fallback(vararg components: Pair<String, Any?>) = ItemHoverEvent(mapOf("id" to "minecraft:stone", "count" to 100, "components" to mapOf(*components))).stack(session)!!
        val styled = fallback("minecraft:tooltip_style" to "example:fancy")
        assertEquals("air", styled.item.identifier.path)
        assertEquals("example:fancy", styled.components.added[style])
        assertEquals(Pair("example:tooltip/fancy_background", "example:tooltip/fancy_frame"), ContainerTooltips.styleSprites(session, styled))
        val unknown = fallback("minecraft:tooltip_style" to "example:fancy", "minecraft:unknown" to 1)
        assertEquals("example:fancy", unknown.components.added[style])
        for (stack in listOf(fallback("minecraft:tooltip_style" to "Not Valid"), fallback("minecraft:tooltip_style" to 3), fallback())) {
            assertEquals("air", stack.item.identifier.path)
            assertEquals(null, stack.components.added[style])
        }
    }
    @Test
    fun `show item components patch fails packet decode`() {
        val session = createSession()
        val component = mapOf("text" to "x", "hover_event" to mapOf("action" to "show_item", "id" to "minecraft:stone", "components" to mapOf("minecraft:max_stack_size" to 0)))
        val bytes = OutByteBuffer().apply { writeNBTTag(component, true) }.toArray()
        assertThrows(IllegalArgumentException::class.java) { PlayInByteBuffer(bytes, session).readNbtChatComponent() }
    }
    @Test
    fun `show item components hold network values`() {
        val session = createSession()
        val components = mapOf(
            "minecraft:can_break" to mapOf("blocks" to "minecraft:stone"),
            "minecraft:use_remainder" to mapOf(
                "id" to "minecraft:stone", "count" to 2,
                "components" to mapOf("minecraft:max_stack_size" to 3),
            ),
        )
        val stack = ItemHoverEvent(mapOf("id" to "minecraft:stone", "components" to components)).stack(session)!!
        val predicates = stack.components.added[ResourceLocation.of("minecraft:can_break")] as List<*>
        val blocks = (predicates.single() as Map<*, *>)["blocks"] as Codecs.IdSet
        val stone = session.registries.block[ResourceLocation.of("minecraft:stone")]!!
        assertEquals(session.registries.block.getId(stone), blocks.ids!!.single())
        val template = stack.components.added[ResourceLocation.of("minecraft:use_remainder")] as ItemStackTemplate
        assertEquals(2, template.count)
        assertEquals(3, template.components[ResourceLocation.of("minecraft:max_stack_size")])
    }
    @Test
    fun `writable book data form limits pages to 100`() {
        val session = createSession(); fun data(count: Int) = book("writable_book_content", mapOf("pages" to List(count) { "page" }))
        val valid = ComponentDataFormReader.patch(data(100), session.registries)
        assertEquals(100, ((valid.added[ResourceLocation.of("minecraft:writable_book_content")] as Map<*, *>)["pages"] as List<*>).size)
        assertThrows(IllegalArgumentException::class.java) { ComponentDataFormReader.patch(data(101), session.registries) }
    }
}
