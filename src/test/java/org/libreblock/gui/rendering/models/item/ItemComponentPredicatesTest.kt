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
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.libreblock.assets.IntegratedAssets
import org.libreblock.data.container.creative.ComponentDataFormReader
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.effects.movement.MovementEffect
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.datafixer.DataFixer
import org.libreblock.protocol.protocol.buffers.codec.ComponentDataForm
import org.libreblock.protocol.protocol.buffers.codec.DataFormCodec
import org.libreblock.protocol.protocol.buffers.codec.HashNode
import org.libreblock.protocol.versions.Versions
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
    companion object {
        @JvmStatic
        @BeforeAll
        fun assets() {
            if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
            DataFixer.load()
        }
    }

    private fun condition(predicate: String, value: String) = ItemConditionProperty.parse(json("""{"property":"minecraft:component","predicate":"$predicate","value":$value}""")) as ItemConditionProperty.ComponentPredicate

    private fun matches(predicate: String, value: String, stack: ItemStack): Boolean {
        val condition = condition(predicate, value)
        return ItemComponentPredicates.matches(condition.predicate, condition.value, condition.presence, stack, null)
    }

    private fun context(stack: ItemStack, registries: Registries, level: ItemLevelView = TestLevel()): ItemResolveContext {
        val env = TestEnvironment().apply { this.registries = registries }
        return ItemResolveContext(stack, DisplayContext.GUI, level, TestOwner(), 0, env)
    }

    private fun conditionTest(predicate: String, value: String, stack: ItemStack): Boolean {
        return condition(predicate, value).test(context(stack, Registries(false, Versions.AUTOMATIC)))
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
        assertTrue(matches("minecraft:custom_data", "\"{a:0x10,b:1_000,}\"", customData(mapOf("a" to 16, "b" to 1000))))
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
    fun `attribute filter resolves numeric attribute ids`() {
        val registries = Registries(false, Versions.AUTOMATIC).apply { attribute.addItem(minecraft("attack_damage"), 3) }
        val modifier = mapOf("attribute" to 3, "id" to "minecraft:test", "amount" to 1.0, "operation" to 0, "slot" to 0)
        val sword = stack("diamond_sword", components = mapOf(minecraft("attribute_modifiers") to listOf(modifier)))
        val condition = condition("minecraft:attribute_modifiers", """{"modifiers":{"contains":[{"attribute":"minecraft:attack_damage"}]}}""")
        assertTrue(ItemComponentPredicates.matches(condition.predicate, condition.value, false, sword, registries))
        val other = condition("minecraft:attribute_modifiers", """{"modifiers":{"contains":[{"attribute":"minecraft:armor"}]}}""")
        assertFalse(ItemComponentPredicates.matches(other.predicate, other.value, false, sword, registries))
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
    fun `item component predicates read non-empty data forms`() {
        val cases = listOf(
            Triple("minecraft:container", listOf(mapOf("slot" to 0, "item" to mapOf("id" to "minecraft:diamond"))),
                """{"items":{"contains":[{"components":{"minecraft:container":[{"slot":0,"item":{"id":"minecraft:diamond"}}]}}]}}"""),
            Triple("minecraft:writable_book_content", mapOf("pages" to listOf(mapOf("raw" to "hi"))),
                """{"items":{"contains":[{"components":{"minecraft:writable_book_content":{"pages":["hi"]}}}]}}"""),
            Triple("minecraft:fireworks", mapOf("flight_duration" to 2, "explosions" to listOf(mapOf("shape" to "star"))),
                """{"items":{"contains":[{"components":{"minecraft:fireworks":{"explosions":[{"shape":"star"}],"flight_duration":2}}}]}}"""),
            Triple("minecraft:custom_model_data", mapOf("floats" to listOf(1.0)),
                """{"items":{"contains":[{"components":{"minecraft:custom_model_data":{"floats":[1.0]}}}]}}"""),
        )
        for ((type, value, predicate) in cases) {
            val inner = stack("stick", components = ComponentDataFormReader.patch(mapOf(type to value), null).added)
            val outer = stack("chest", components = mapOf(minecraft("container") to listOf(inner)))
            assertTrue(matches("minecraft:container", predicate, outer), predicate)
        }
    }

    @Test
    fun `condition predicates re-decode per level and keep the original on failure`() {
        val modifier = mapOf("attribute" to minecraft("attack_damage"), "id" to "minecraft:test", "amount" to 1.0, "operation" to 0, "slot" to 0)
        val sword = stack("diamond_sword", components = mapOf(minecraft("attribute_modifiers") to listOf(modifier)))
        assertTrue(conditionTest("minecraft:attribute_modifiers", """{"modifiers":{"contains":[{"operation":"minecraft:add_value"}]}}""", sword))
        assertTrue(conditionTest("minecraft:attribute_modifiers", """{"modifiers":{"contains":[{"operation":"add_value"}]}}""", sword))
        assertFalse(conditionTest("minecraft:attribute_modifiers", """{"modifiers":{"contains":[{"operation":"add_multiplied_base"}]}}""", sword))
        val book = stack("written_book", components = mapOf(minecraft("writable_book_content") to mapOf("pages" to listOf(mapOf("raw" to "a", "filtered" to null)))))
        val predicate = ItemConditionProperty.ComponentPredicate(minecraft("writable_book_content"), mapOf("pages" to "not a collection"), false)
        assertTrue(predicate.test(context(book, Registries(false, Versions.AUTOMATIC))))
        assertEquals(mapOf("pages" to "not a collection"), predicate.value)
    }

    @Test
    fun `a value that does not decode drops the definition`() {
        assertThrows<ItemDefinitionParseException> { condition("minecraft:damage", "5") }
        assertThrows<ItemDefinitionParseException> { condition("minecraft:writable_book_content", """{"pages":"not a collection"}""") }
        assertThrows<ItemDefinitionParseException> { condition("minecraft:glider", "1") }
        condition("minecraft:damage", """{"damage":{"min":1}}""")
    }

    @Test
    fun `condition predicates re-decode after a registries revision change`() {
        val registries = Registries(false, Versions.AUTOMATIC).apply {
            putSynced(minecraft("enchantment"), listOf(minecraft("sharpness") to null))
        }
        val sword = stack("diamond_sword", components = mapOf(ItemStackComponents.ENCHANTMENTS to mapOf(0 to 2)))
        registries.item.add(0, sword.item)
        val chest = stack("chest", components = mapOf(minecraft("container") to listOf(sword)))
        val predicate = condition("minecraft:container", """{"items":{"contains":[{"items":"minecraft:diamond_sword","components":{"minecraft:enchantments":{"minecraft:sharpness":2}}}]}}""")
        val ctx = context(chest, registries)
        assertTrue(predicate.test(ctx))
        registries.putSynced(minecraft("enchantment"), listOf(minecraft("unbreaking") to null))
        assertFalse(predicate.test(ctx))
    }

    @Test
    fun `partial predicate shapes match their predicates and select case decoding`() {
        val registries = Registries(false, Versions.AUTOMATIC).apply {
            putSynced(minecraft("enchantment"), listOf(minecraft("sharpness") to null))
            potion.addItem(minecraft("swiftness"), 0)
            statusEffect.add(1, MovementEffect.Speed)
        }
        val enchantmentPredicate = DataFormCodec.partialPredicate("enchantments", listOf(mapOf("enchantments" to "minecraft:sharpness", "levels" to mapOf("min" to 3))), registries)
        assertTrue(enchantmentPredicate is List<*>)
        assertTrue(ItemComponentPredicates.matches(minecraft("enchantments"), enchantmentPredicate, false, enchanted("sharpness" to 3), registries))
        assertFalse(ItemComponentPredicates.matches(minecraft("enchantments"), enchantmentPredicate, false, enchanted("sharpness" to 2), registries))

        val effects = mapOf("contains" to listOf(mapOf("minecraft:speed" to mapOf("amplifier" to 0, "duration" to 3600))))
        val potionPredicate = DataFormCodec.partialPredicate("potion_contents", mapOf("potions" to "minecraft:swiftness", "effects" to effects), registries)
        assertTrue(potionPredicate is Map<*, *>)
        val potion = stack("potion", components = mapOf(ItemStackComponents.POTION_CONTENTS to mapOf("potion_id" to minecraft("swiftness"), "custom_effects" to emptyList<Any>())))
        assertTrue(ItemComponentPredicates.matches(minecraft("potion_contents"), potionPredicate, false, potion, registries))

        val enchantments = DataFormCodec.patch(mapOf("minecraft:enchantments" to mapOf("minecraft:sharpness" to 2)), registries)["minecraft:enchantments"]
        assertEquals(HashNode.of(enchantments), ComponentDataForm.of(minecraft("enchantments"), mapOf(0 to 2), registries))

        val potionContents = DataFormCodec.patch(mapOf("minecraft:potion_contents" to mapOf("potion" to "minecraft:swiftness")), registries)["minecraft:potion_contents"]
        val potionStack = mapOf("potion_id" to 0, "custom_color" to null, "custom_effects" to emptyList<Any>(), "custom_name" to null)
        assertEquals(HashNode.of(potionContents), ComponentDataForm.of(minecraft("potion_contents"), potionStack, registries))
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
