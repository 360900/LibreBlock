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

package org.libreblock.gui.rendering.models.item

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.gui.rendering.models.item.ItemTestUtil.json
import org.libreblock.gui.rendering.models.item.ItemTestUtil.stack
import org.libreblock.gui.rendering.models.item.special.ItemDefinitionNode
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import java.time.ZoneId
import java.time.ZonedDateTime

/** Test vectors of spec other/gaps-8 Part 5. */
class ItemComponentPredicatesTest {

    private fun condition(predicate: String, value: String) = ItemConditionProperty.parse(json("""{"property":"minecraft:component","predicate":"$predicate","value":$value}""")) as ItemConditionProperty.ComponentPredicate

    private fun matches(predicate: String, value: String, stack: ItemStack): Boolean {
        val condition = condition(predicate, value)
        return ItemComponentPredicates.matches(condition.predicate, condition.value, condition.presence, stack, null)
    }

    private fun sword(damage: Int, max: Int = 1561) = stack("diamond_sword", components = mapOf(ItemStackComponents.DAMAGE to damage, ItemStackComponents.MAX_DAMAGE to max))

    private fun enchanted(vararg levels: Pair<String, Int>) = stack("diamond_sword", components = mapOf(ItemStackComponents.ENCHANTMENTS to levels.associate { minecraft(it.first) to it.second }))

    private fun customData(data: Map<String, Any>?) = stack("stick", components = if (data == null) emptyMap() else mapOf(minecraft("custom_data") to data))

    @Test
    fun damage() {
        assertFalse(matches("minecraft:damage", """{"damage":{"min":1}}""", sword(0)))
        assertTrue(matches("minecraft:damage", """{"damage":{"min":1}}""", sword(5)))
        assertTrue(matches("minecraft:damage", """{"durability":{"max":10}}""", sword(1555)))
        assertFalse(matches("minecraft:damage", "{}", stack("apple")))
    }

    @Test
    fun enchantments() {
        val sharpness3 = """[{"enchantments":"minecraft:sharpness","levels":{"min":3}}]"""
        assertFalse(matches("minecraft:enchantments", sharpness3, enchanted("sharpness" to 2)))
        assertTrue(matches("minecraft:enchantments", sharpness3, enchanted("sharpness" to 3)))
        assertFalse(matches("minecraft:enchantments", "[{}]", enchanted()))
        assertTrue(matches("minecraft:enchantments", "[{}]", enchanted("unbreaking" to 1)))
        assertTrue(matches("minecraft:enchantments", "[]", enchanted()))
    }

    @Test
    fun `custom data partial match`() {
        assertTrue(matches("minecraft:custom_data", "\"{a:1}\"", customData(mapOf("a" to 1, "b" to 2))))
        assertFalse(matches("minecraft:custom_data", "\"{a:1}\"", customData(mapOf("a" to 1.toByte()))))
        assertTrue(matches("minecraft:custom_data", "\"{l:[1]}\"", customData(mapOf("l" to listOf(3, 2, 1)))))
        assertFalse(matches("minecraft:custom_data", "\"{l:[]}\"", customData(mapOf("l" to listOf(1)))))
        assertTrue(matches("minecraft:custom_data", "\"{}\"", customData(null)))
        assertTrue(ItemComponentPredicates.partial(listOf(1, 1), listOf(1, 2)))
        assertTrue(ItemComponentPredicates.partial(Float.NaN, Float.NaN))
        assertFalse(ItemComponentPredicates.partial(-0.0, 0.0))
        assertFalse(ItemComponentPredicates.partial(intArrayOf(1), intArrayOf(1, 2)))
    }

    @Test
    fun container() {
        val diamond = stack("diamond")
        val one = stack("shulker_box", components = mapOf(minecraft("container") to listOf(diamond)))
        assertTrue(matches("minecraft:container", """{"items":{"contains":[{"items":"minecraft:diamond"},{"items":"minecraft:diamond"}]}}""", one))
        val chest = stack("chest", components = mapOf(minecraft("container") to List(27) { if (it == 3 || it == 9) diamond else null }))
        assertTrue(matches("minecraft:container", """{"items":{"size":2}}""", chest))
        val stone = stack("shulker_box", components = mapOf(minecraft("container") to listOf(stack("stone", 64))))
        assertFalse(matches("minecraft:container", """{"items":{"count":[{"test":{"items":"minecraft:stone"},"count":{"min":2}}]}}""", stone))
    }

    @Test
    fun `potion with only custom effects`() {
        val potion = stack("potion", components = mapOf(ItemStackComponents.POTION_CONTENTS to mapOf("potion_id" to null, "custom_effects" to emptyList<Any>())))
        assertFalse(matches("minecraft:potion_contents", """{"potions":"minecraft:swiftness"}""", potion))
    }

    @Test
    fun `presence form`() {
        val elytra = stack("elytra", components = mapOf(minecraft("glider") to Unit))
        val condition = condition("minecraft:glider", "{}")
        assertTrue(condition.presence)
        assertTrue(ItemComponentPredicates.matches(condition.predicate, condition.value, true, elytra, null))
        assertFalse(condition("minecraft:damage", "{}").presence)
        assertThrows<ItemDefinitionParseException> { condition("minecraft:no_such_component", "{}") }
    }

    @Test
    fun `not a number amount matches any bounds`() {
        val modifier = mapOf("attribute" to minecraft("attack_damage"), "id" to "minecraft:test", "amount" to Double.NaN, "operation" to 0, "slot" to 0)
        val stack = stack("diamond_sword", components = mapOf(minecraft("attribute_modifiers") to listOf(modifier)))
        assertTrue(matches("minecraft:attribute_modifiers", """{"modifiers":{"contains":[{"amount":{"min":5}}]}}""", stack))
    }

    @Test
    fun `written book title is the raw title`() {
        val book = mapOf("title" to mapOf("raw" to "A", "filtered" to "B"), "author" to "x", "generation" to 0, "pages" to emptyList<Any>(), "resolved" to false)
        assertTrue(matches("minecraft:written_book_content", """{"title":"A"}""", stack("written_book", components = mapOf(minecraft("written_book_content") to book))))
    }

    @Test
    fun `tags hold their elements`() {
        val sword = stack("diamond_sword")
        val tags = TagManager(mapOf(minecraft("item") to TagList<RegistryItem>(mapOf(minecraft("swords") to Tag<RegistryItem>(listOf(sword.item))))))
        val chest = stack("chest", components = mapOf(minecraft("container") to listOf(sword)))
        val condition = condition("minecraft:container", """{"items":{"contains":[{"items":"#minecraft:swords"}]}}""")
        assertTrue(ItemComponentPredicates.matches(condition.predicate, condition.value, false, chest, null, tags))
        assertFalse(ItemComponentPredicates.matches(condition.predicate, condition.value, false, chest, null, TagManager()))
    }

    @Test
    fun `potion effects include the potion's own effects`() {
        val potion = stack("potion", components = mapOf(ItemStackComponents.POTION_CONTENTS to mapOf("potion_id" to minecraft("swiftness"), "custom_effects" to emptyList<Any>())))
        assertTrue(matches("minecraft:potion_contents", """{"potions":"minecraft:swiftness","effects":{"contains":[{"minecraft:speed":{"amplifier":0,"duration":3600}}]}}""", potion))
        assertFalse(matches("minecraft:potion_contents", """{"effects":{"contains":[{"minecraft:speed":{"amplifier":1}}]}}""", potion))
    }

    @Test
    fun `item components compare in data form`() {
        val chest = stack("chest", components = mapOf(minecraft("container") to listOf(stack("diamond_sword", components = mapOf(minecraft("unbreakable") to Unit)))))
        assertTrue(matches("minecraft:container", """{"items":{"contains":[{"components":{"minecraft:unbreakable":{}}}]}}""", chest))
        assertFalse(matches("minecraft:container", """{"items":{"contains":[{"components":{"minecraft:max_stack_size":16}}]}}""", chest))
    }

    @Test
    fun `written book pages compare structurally`() {
        val book = mapOf("title" to mapOf("raw" to "A", "filtered" to null), "author" to "x", "generation" to 0, "pages" to listOf(mapOf("raw" to "a", "filtered" to null)), "resolved" to false)
        val stack = stack("written_book", components = mapOf(minecraft("written_book_content") to book))
        assertTrue(matches("minecraft:written_book_content", """{"pages":{"contains":[{"text":"a"}]}}""", stack))
        assertFalse(matches("minecraft:written_book_content", """{"pages":{"contains":[{"text":"a","insertion":"b"}]}}""", stack))
    }

    private fun chest(path: String, fallback: String, month: Int, day: Int): Any? {
        val definition = json("""{"type":"minecraft:select","property":"minecraft:local_time","pattern":"MM-dd","cases":[{"when":["12-24","12-25","12-26"],"model":{"type":"minecraft:special","model":{"type":"minecraft:chest","texture":"minecraft:christmas"}}}],"fallback":{"type":"minecraft:special","model":{"type":"minecraft:chest","texture":"minecraft:$fallback"}}}""")
        val wall = ZonedDateTime.of(2026, month, day, 12, 0, 0, 0, ZoneId.systemDefault()).toInstant().toEpochMilli()
        return ItemDefinitionNode.parse(definition, { wall }, { 1L }).resolve(stack(path)).single().data["texture"]
    }

    @Test
    fun `local time selects the chest texture`() {
        assertEquals("minecraft:christmas", chest("chest", "normal", 12, 24))
        assertEquals("minecraft:trapped", chest("trapped_chest", "trapped", 3, 1))
        assertEquals("minecraft:christmas", chest("chest", "normal", 12, 26))
        assertEquals("minecraft:christmas", chest("trapped_chest", "trapped", 12, 26))
        assertEquals("minecraft:normal", chest("chest", "normal", 12, 27))
        assertEquals("03-01", ItemSelectProperty.LocalTime("MM-dd").getAt(1, ZonedDateTime.of(2026, 3, 1, 12, 0, 0, 0, ZoneId.systemDefault()).toInstant().toEpochMilli()))
    }

    @Test
    fun `unknown time zone drops the definition`() {
        assertThrows<ItemDefinitionParseException> { ItemDefinitionNode.parse(json("""{"type":"minecraft:select","property":"minecraft:local_time","pattern":"MM-dd","time_zone":"Nowhere/Invalid","cases":[],"fallback":{"type":"minecraft:empty"}}""")) }
    }
}
