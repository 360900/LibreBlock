/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package org.libreblock.protocol.protocol.buffers.codec

import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.TagManager
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertThrows
import org.testng.annotations.Test

/** Codec NBT data forms read from the wire with the session's registries (protocol/item-components, Hash and Data and identifiers). */
@Test(groups = ["protocol"])
class ItemComponentWireFormsTest {
    private val session: PlaySession by lazy {
        SessionTestUtil.createSession().apply {
            registries.putSynced(minecraft("enchantment"), listOf(minecraft("sharpness") to null))
            registries.putSynced(minecraft("dispense_behavior"), listOf(minecraft("default") to null))
            registries.putSynced(minecraft("block_transformer"), listOf(minecraft("axe") to null))
        }
    }

    private fun read(type: String, value: Any): Any? {
        val bytes = OutByteBuffer().apply { writeNBTTag(value, true) }.toArray()
        return ItemComponentCodecs[type].read(PlayInByteBuffer(bytes, session))
    }

    private fun fails(type: String, value: Any) {
        assertThrows(IllegalArgumentException::class.java) { read(type, value) }
    }

    private fun template(id: Any, components: Any? = null) = mapOf("components" to mapOf("minecraft:use_remainder" to if (components == null) mapOf("id" to id) else mapOf("id" to id, "components" to components)))

    private fun predicate(type: String, value: Any) = mapOf("predicates" to mapOf(type to value))

    fun `enum names are bare on the wire`() {
        val add = predicate("minecraft:attribute_modifiers", mapOf("modifiers" to mapOf("contains" to listOf(mapOf("operation" to "add_value", "slot" to "mainhand")))))
        read("minecraft:lock", add)
        fails("minecraft:lock", predicate("minecraft:attribute_modifiers", mapOf("modifiers" to mapOf("contains" to listOf(mapOf("operation" to "minecraft:add_value"))))))
        fails("minecraft:lock", predicate("minecraft:attribute_modifiers", mapOf("modifiers" to mapOf("contains" to listOf(mapOf("slot" to "minecraft:mainhand"))))))
        read("minecraft:lock", mapOf("components" to mapOf("minecraft:rarity" to "rare")))
        fails("minecraft:lock", mapOf("components" to mapOf("minecraft:rarity" to "minecraft:rare")))
        read("minecraft:lock", template("minecraft:stone", mapOf("minecraft:base_color" to "red")))
        fails("minecraft:lock", template("minecraft:stone", mapOf("minecraft:base_color" to "minecraft:red")))
    }

    fun `template components are a map of known component types`() {
        read("minecraft:lock", template("minecraft:stone", mapOf("!minecraft:rarity" to emptyMap<String, Any>())))
        fails("minecraft:lock", template("minecraft:stone", "x"))
        fails("minecraft:lock", template("minecraft:stone", listOf("minecraft:rarity")))
        fails("minecraft:lock", template("minecraft:stone", mapOf("!minecraft:nope" to emptyMap<String, Any>())))
        fails("minecraft:lock", template("minecraft:stone", mapOf("minecraft:nope" to emptyMap<String, Any>())))
    }

    fun `unknown references fail on both data form paths`() {
        read("minecraft:lock", mapOf("items" to "minecraft:stone"))
        fails("minecraft:lock", mapOf("items" to listOf("minecraft:stone", "minecraft:missing")))
        read("minecraft:lock", template("minecraft:stone"))
        fails("minecraft:lock", template("minecraft:missing"))
        read("minecraft:lock", predicate("minecraft:enchantments", listOf(mapOf("enchantments" to "minecraft:sharpness"))))
        fails("minecraft:lock", predicate("minecraft:enchantments", listOf(mapOf("enchantments" to "minecraft:unbreaking"))))
        fun effect(id: String) = predicate("minecraft:potion_contents", mapOf("effects" to mapOf("contains" to listOf(mapOf(id to emptyMap<String, Any>())))))
        read("minecraft:lock", effect("minecraft:speed"))
        fails("minecraft:lock", effect("minecraft:missing"))
        read("minecraft:lock", template("minecraft:stone", mapOf("minecraft:enchantments" to mapOf("minecraft:sharpness" to 1))))
        fails("minecraft:lock", template("minecraft:stone", mapOf("minecraft:enchantments" to mapOf("minecraft:unbreaking" to 1))))
        fails("minecraft:lock", template("minecraft:stone", mapOf("minecraft:potion_contents" to mapOf("custom_effects" to listOf(mapOf("id" to "minecraft:missing"))))))
    }

    fun `text tries each implicit content and keeps an explicit one, in the text codec and in a lock`() {
        val implicit = mapOf("selector" to 5, "nbt" to "a", "entity" to "@s")
        val text = read("minecraft:item_name", implicit) as Map<*, *>
        assertEquals(text["nbt"], "a")
        assertFalse("selector" in text)
        fails("minecraft:item_name", implicit + ("type" to "selector"))

        fun pages(page: Any) = predicate("minecraft:written_book_content", mapOf("pages" to mapOf("contains" to listOf(page))))
        assertEquals(read("minecraft:lock", pages(implicit)), mapOf("predicates" to mapOf("minecraft:written_book_content" to mapOf("pages" to mapOf("contains" to listOf(text))))))
        fails("minecraft:lock", pages(implicit + ("type" to "selector")))
        assertEquals(read("minecraft:lock", mapOf("components" to mapOf("minecraft:item_name" to implicit))), mapOf("components" to mapOf("minecraft:item_name" to text)))
        fails("minecraft:lock", mapOf("components" to mapOf("minecraft:item_name" to implicit + ("type" to "selector"))))
    }

    private fun <T> withTags(action: () -> T): T {
        val previous = session.tags
        session.tags = previous.with(emptyMap(), mapOf(MinecraftTagTypes.ITEM to mapOf(minecraft("empty") to IntArray(0)), MinecraftTagTypes.BLOCK to mapOf(minecraft("empty") to IntArray(0))))
        try {
            return action()
        } finally {
            session.tags = previous
        }
    }

    private fun readPartialPredicate(type: String, value: Any): Any? {
        val bytes = OutByteBuffer().apply { writeBoolean(true); writeVarInt(DataFormCodec.PREDICATE_TYPES.indexOf(type)); writeNBTTag(value, true) }.toArray()
        return ItemComponentCodecs.PARTIAL_PREDICATE.read(PlayInByteBuffer(bytes, session))
    }

    fun `codec NBT names only tags the session has`() {
        withTags { readTags() }
    }

    private fun readTags() {
        fun canBreak(blocks: String) = mapOf("components" to mapOf("minecraft:can_break" to mapOf("blocks" to blocks)))
        fun repairable(items: String) = mapOf("minecraft:repairable" to mapOf("items" to items))
        fun hover(items: String) = mapOf("text" to "x", "hover_event" to mapOf("action" to "show_item", "id" to "minecraft:stone", "components" to repairable(items)))
        read("minecraft:lock", mapOf("items" to "#minecraft:empty"))
        fails("minecraft:lock", mapOf("items" to "#minecraft:missing"))
        read("minecraft:lock", canBreak("#minecraft:empty"))
        fails("minecraft:lock", canBreak("#minecraft:missing"))
        read("minecraft:lock", template("minecraft:stone", repairable("#minecraft:empty")))
        fails("minecraft:lock", template("minecraft:stone", repairable("#minecraft:missing")))
        read("minecraft:item_name", hover("#minecraft:empty"))
        fails("minecraft:item_name", hover("#minecraft:missing"))
        val items = mapOf("items" to mapOf("contains" to listOf(mapOf("items" to "#minecraft:empty"))))
        readPartialPredicate("minecraft:container", items)
        assertThrows(IllegalArgumentException::class.java) { readPartialPredicate("minecraft:container", mapOf("items" to mapOf("contains" to listOf(mapOf("items" to "#minecraft:missing"))))) }
    }

    fun `dispense behavior names the session's entries`() {
        fun transform(transformer: String) = listOf(mapOf("type" to "minecraft:transform_block", "transformer" to transformer))
        read("minecraft:dispense_behavior", "minecraft:default")
        fails("minecraft:dispense_behavior", "minecraft:missing")
        read("minecraft:dispense_behavior", transform("minecraft:axe"))
        fails("minecraft:dispense_behavior", transform("minecraft:missing"))
    }
}
