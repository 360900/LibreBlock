/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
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

package org.libreblock.commands.arguments

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/** other/gaps-6 statement 10: registry references inside component values see the filtered view, item stack template ids the full one. */
class ComponentReferencesTest {
    private val full = mapOf(
        CommandRegistryView.ITEM_REGISTRY to listOf("apple", "stone"),
        CommandRegistryView.BLOCK_REGISTRY to listOf("dirt", "stone"),
        CommandRegistryView.ENTITY_TYPE_REGISTRY to listOf("pig", "zombie"),
        minecraft("potion") to listOf("healing", "swiftness"),
        minecraft("mob_effect") to listOf("regeneration", "speed"),
        minecraft("enchantment") to listOf("sharpness", "smite"),
        minecraft("attribute") to listOf("armor"),
        minecraft("trim_material") to listOf("gold"),
        minecraft("trim_pattern") to listOf("coast"),
        minecraft("jukebox_song") to listOf("cat"),
        minecraft("villager_type") to listOf("plains"),
        CommandRegistryView.DATA_COMPONENT_PREDICATE_TYPE_REGISTRY to listOf("potion_contents", "container", "enchantments", "stored_enchantments", "attribute_modifiers", "trim", "jukebox_playable", "villager/variant"),
    ).mapValues { (_, ids) -> ids.map { minecraft(it) } }
    private val hidden = setOf("stone", "zombie", "swiftness", "speed", "smite").map { minecraft(it) }

    private val registries = object : CommandRegistryView {
        override fun hasLookupRegistry(registry: ResourceLocation) = registry in full
        override fun fullElementIds(registry: ResourceLocation) = full[registry] ?: emptyList()
        override fun elementIds(registry: ResourceLocation) = fullElementIds(registry).filter { it !in hidden }
        override fun tagIds(registry: ResourceLocation) = if (registry == minecraft("enchantment")) listOf(minecraft("curse")) else emptyList()
    }

    private val context = CommandParseContext.normal(playerPermissionLevel = { 2 }, registries = registries)

    private fun stack(components: String) = ItemStackArgumentType.parse(BrigadierReader("minecraft:apple[$components]"), context)

    private fun malformed(components: String): String {
        val error = assertThrows<CommandSyntaxError> { stack(components) }
        assertEquals("arguments.item.component.malformed", error.key)
        return error.args[1] as String
    }

    private fun predicate(text: String) = ItemPredicateArgumentType.parse(BrigadierReader("minecraft:apple[$text]"), context)

    @Test
    fun `hidden elements in component values are unknown`() {
        assertEquals("Unknown registry key in minecraft:item: minecraft:stone", malformed("minecraft:repairable={items:\"minecraft:stone\"}"))
        assertEquals("Unknown registry key in minecraft:block: minecraft:stone", malformed("minecraft:can_break={blocks:[\"minecraft:dirt\",\"minecraft:stone\"]}"))
        assertEquals("Unknown registry key in minecraft:block: minecraft:stone", malformed("minecraft:tool={rules:[{blocks:\"minecraft:stone\"}]}"))
        assertEquals("Unknown registry key in minecraft:entity_type: minecraft:zombie", malformed("minecraft:equippable={slot:\"head\",allowed_entities:\"minecraft:zombie\"}"))
        assertEquals("Unknown registry key in minecraft:potion: minecraft:swiftness", malformed("minecraft:potion_contents=\"minecraft:swiftness\""))
        assertEquals("Unknown registry key in minecraft:mob_effect: minecraft:speed", malformed("minecraft:suspicious_stew_effects=[{id:\"minecraft:speed\"}]"))
        assertEquals("Unknown registry key in minecraft:mob_effect: minecraft:speed", malformed("minecraft:consumable={on_consume_effects:[{type:\"minecraft:remove_effects\",effects:\"minecraft:speed\"}]}"))
        assertEquals("Unknown registry key in minecraft:enchantment: minecraft:smite", malformed("minecraft:enchantments={\"minecraft:smite\":1}"))
        assertEquals("Unknown registry key in minecraft:enchantment: minecraft:smite", malformed("minecraft:stored_enchantments={\"minecraft:smite\":1}"))
        assertEquals("Unknown registry key in minecraft:entity_type: minecraft:zombie", malformed("minecraft:entity_data={id:\"minecraft:zombie\"}"))
        assertEquals("Unknown registry key in minecraft:block: minecraft:stone", malformed("minecraft:debug_stick_state={\"minecraft:stone\":\"axis\"}"))
        assertEquals("Unknown registry key in minecraft:item: minecraft:stone", malformed("minecraft:lock={items:\"minecraft:stone\"}"))
    }

    @Test
    fun `tags, visible elements and template item ids are accepted`() {
        stack("minecraft:repairable={items:\"#minecraft:logs\"},minecraft:can_break={blocks:\"minecraft:dirt\"},minecraft:potion_contents={potion:\"minecraft:healing\",custom_effects:[{id:\"minecraft:regeneration\"}]}")
        stack("minecraft:enchantments={\"minecraft:sharpness\":5},minecraft:stored_enchantments={\"minecraft:sharpness\":1}")
        stack("minecraft:use_remainder={id:\"minecraft:stone\"},minecraft:bundle_contents=[\"minecraft:stone\"]")
        assertEquals("Unknown registry key in minecraft:item: minecraft:stone", malformed("minecraft:container=[{slot:0,item:{id:\"minecraft:stone\",components:{\"minecraft:repairable\":{items:\"minecraft:stone\"}}}}]"))
    }

    @Test
    fun `holder sets of partial predicates resolve through the command lookups`() {
        fun unknown(text: String, message: String) {
            val error = assertThrows<CommandSyntaxError>(text) { predicate(text) }
            assertEquals("arguments.item.predicate.malformed", error.key, text)
            assertEquals(message, error.args[1], text)
        }
        for (type in listOf("enchantments", "stored_enchantments")) {
            predicate("$type~[{enchantments:\"minecraft:sharpness\",levels:2},{enchantments:[\"sharpness\"]},{enchantments:\"#minecraft:curse\"},{levels:1}]")
            unknown("$type~[{enchantments:\"minecraft:missing\"}]", "Unknown registry key in minecraft:enchantment: minecraft:missing")
            unknown("$type~[{levels:1},{enchantments:[\"sharpness\",\"smite\"]}]", "Unknown registry key in minecraft:enchantment: minecraft:smite")
            unknown("$type~[{enchantments:\"#minecraft:missing\"}]", "Unknown tag in minecraft:enchantment: minecraft:missing")
        }
        predicate("attribute_modifiers~{modifiers:{contains:[{attribute:\"armor\"}]}},trim~{material:\"gold\",pattern:\"coast\"},jukebox_playable~{song:\"cat\"},villager/variant~\"plains\"")
        unknown("attribute_modifiers~{modifiers:{contains:[{attribute:\"missing\"}]}}", "Unknown registry key in minecraft:attribute: minecraft:missing")
        unknown("trim~{material:\"missing\"}", "Unknown registry key in minecraft:trim_material: minecraft:missing")
        unknown("trim~{pattern:\"missing\"}", "Unknown registry key in minecraft:trim_pattern: minecraft:missing")
        unknown("jukebox_playable~{song:\"missing\"}", "Unknown registry key in minecraft:jukebox_song: minecraft:missing")
        unknown("villager/variant~\"missing\"", "Unknown registry key in minecraft:villager_type: minecraft:missing")
        unknown("container~{items:{contains:[{predicates:{enchantments:[{enchantments:\"missing\"}]}}]}}", "Unknown registry key in minecraft:enchantment: minecraft:missing")
    }

    @Test
    fun `partial predicates see the filtered view`() {
        predicate("minecraft:potion_contents~{potions:\"minecraft:healing\"}")
        val error = assertThrows<CommandSyntaxError> { predicate("minecraft:potion_contents~{potions:\"minecraft:swiftness\"}") }
        assertEquals("arguments.item.predicate.malformed", error.key)
        assertThrows<CommandSyntaxError> { predicate("minecraft:container~{items:{contains:[{items:\"minecraft:stone\"}]}}") }
        assertThrows<CommandSyntaxError> { predicate("minecraft:potion_contents~{effects:{contains:[{\"minecraft:speed\":{}}]}}") }
    }

    @Test
    fun `a component value of the wrong type is described without the names of java classes`() {
        assertEquals("Not a number", malformed("minecraft:damage=x"))
        assertEquals("Not a number", malformed("minecraft:enchantments={\"minecraft:sharpness\":x}"))
        for (id in registries.nonTransientComponentTypes()) {
            for (value in listOf("x", "5", "[x]", "[1]", "[]", "[{}]", "{}", "{a:x}", "[I;1]", "{custom_effects:x}", "{pages:[1]}", "{explosions:x}", "{modifiers:[{}]}", "{rules:x}", "{hidden_components:x}", "{text:1}", "{properties:[{}]}")) {
                val error = try {
                    stack("$id=$value")
                    continue
                } catch (error: CommandSyntaxError) {
                    error
                }
                val text = error.args.last().toString()
                assertFalse(listOf("java", "kotlin", "class ", "Exception", "null cannot", "For input").any { it in text }, "$id=$value: $text")
            }
        }
    }
}
