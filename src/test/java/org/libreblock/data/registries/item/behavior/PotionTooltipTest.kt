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

package org.libreblock.data.registries.item.behavior

import org.junit.jupiter.api.Test
import org.libreblock.assets.IntegratedAssets
import org.libreblock.data.builtin.ItemDefaultsTable
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.effects.potion.Potions
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.behavior.ItemTooltipGenerator.TooltipContext
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import kotlin.test.assertEquals

/** Item name and tooltip rules and test vectors of spec `data/potion-effects`. */
class PotionTooltipTest {
    private val gray = ChatColors.GRAY
    private val blue = ChatColors.BLUE
    private val red = ChatColors.RED
    private val purple = ChatColors.DARK_PURPLE

    /** The four items with the defaults of data/item-defaults: empty contents, and the duration scale of rule 13. */
    private class PotionItem(id: String, scale: Float?) : Item(minecraft(id)) {
        init {
            defaults = listOfNotNull(
                "minecraft:item_name" to mapOf("translate" to "item.minecraft.$id"),
                "minecraft:potion_contents" to contents(null),
                scale?.let { "minecraft:potion_duration_scale" to it },
            ).toMap()
        }
    }

    private val potion = PotionItem("potion", null)
    private val splash = PotionItem("splash_potion", null)
    private val lingering = PotionItem("lingering_potion", 0.25f)
    private val arrow = PotionItem("tipped_arrow", 0.125f)

    private fun custom(effect: String, amplifier: Int = 0, duration: Int = 200) = mapOf(
        "id" to "minecraft:$effect",
        "details" to mapOf("amplifier" to amplifier, "duration" to duration, "ambient" to false, "show_particles" to true, "show_icon" to true),
    )

    private fun stack(item: Item, potion: String?, vararg custom: Any, name: String? = null, scale: Float? = null) = ItemStack(
        item,
        components = ItemComponents(added = listOfNotNull(minecraft("potion_contents") to contents(potion, custom.toList(), name), scale?.let { minecraft("potion_duration_scale") to it }).toMap()),
    )

    private fun firstText(c: ChatComponent): TextComponent = when (c) {
        is TextComponent -> c
        is BaseComponent -> firstText(c.parts.first())
        else -> error("Unexpected component $c")
    }

    /** The lines after the name, each with its colour. */
    private fun lines(stack: ItemStack, tickRate: Float = 20.0f): List<Pair<String, RGBAColor?>> =
        ItemTooltipGenerator.generate(stack, TooltipContext(tickRate = tickRate)).drop(1).map { it.message to if (it.message.isEmpty()) null else firstText(it).color }

    private fun name(stack: ItemStack) = ItemTooltipGenerator.hoverName(stack, TooltipContext()).message

    private fun duration(stack: ItemStack, tickRate: Float = 20.0f) = lines(stack, tickRate).first().first.substringAfterLast(", ").removeSuffix(")")

    private fun timed(effect: String, time: String) = "potion.withDuration($effect, $time)"
    private fun level(effect: String, amplifier: Int) = "potion.withAmplifier($effect, potion.potency.$amplifier)"

    @Test
    fun `item name`() {
        assertEquals("item.minecraft.potion.effect.swiftness", name(stack(potion, "minecraft:long_swiftness")))
        assertEquals("item.minecraft.tipped_arrow.effect.poison", name(stack(arrow, "minecraft:strong_poison")))
        assertEquals("item.minecraft.splash_potion.effect.empty", name(stack(splash, null, custom("speed"))))
        assertEquals("item.minecraft.lingering_potion.effect.x", name(stack(lingering, "minecraft:healing", name = "x")))
        assertEquals("item.minecraft.potion.effect.empty", name(stack(potion, null)))
        assertEquals("item.minecraft.potion.effect.empty", name(ItemStack(potion)))
        assertEquals("item.minecraft.potion.effect.turtle_master", name(ItemStack(potion, components = ItemComponents(added = mapOf(minecraft("potion_contents") to mapOf("potion_id" to 21))))))
        for (item in listOf(potion, splash, lingering, arrow)) {
            val names = listOf("swiftness", "long_swiftness", "strong_swiftness").map { name(stack(item, "minecraft:$it")) }
            assertEquals(listOf("item.minecraft.${item.identifier.path}.effect.swiftness"), names.distinct())
        }
        assertEquals("Brew", name(ItemStack(potion, components = ItemComponents(added = mapOf(minecraft("potion_contents") to contents("minecraft:luck"), minecraft("custom_name") to "Brew")))))
    }

    @Test
    fun `every potion is named by its base name`() {
        for (entry in Potions.ENTRIES) assertEquals("item.minecraft.potion.effect.${entry.baseName}", name(stack(potion, entry.identifier.toString())), entry.identifier.toString())
    }

    @Test
    fun `without the component`() {
        val removed = ItemStack(potion, components = ItemComponents(removed = setOf(minecraft("potion_contents"))))
        assertEquals("item.minecraft.potion", name(removed))
        assertEquals(emptyList(), lines(removed))
    }

    @Test
    fun `tooltip lines`() {
        assertEquals(
            listOf(timed("effect.minecraft.speed", "03:00") to blue, "" to null, "potion.whenDrank" to purple, "attribute.modifier.plus.2(20, attribute.name.movement_speed)" to blue),
            lines(stack(potion, "minecraft:swiftness")),
        )
        assertEquals(
            listOf(timed(level("effect.minecraft.strength", 1), "01:30") to blue, "" to null, "potion.whenDrank" to purple, "attribute.modifier.plus.0(6, attribute.name.attack_damage)" to blue),
            lines(stack(splash, "minecraft:strong_strength")),
        )
        assertEquals(listOf(timed("effect.minecraft.poison", "00:22") to red), lines(stack(lingering, "minecraft:long_poison")))
        assertEquals(listOf(timed("effect.minecraft.poison", "00:05") to red), lines(stack(arrow, "minecraft:poison")))
        assertEquals(
            listOf(
                timed(level("effect.minecraft.slowness", 5), "00:02") to red,
                timed(level("effect.minecraft.resistance", 3), "00:02") to blue,
                "" to null,
                "potion.whenDrank" to purple,
                "attribute.modifier.take.2(90, attribute.name.movement_speed)" to red,
            ),
            lines(stack(arrow, "minecraft:strong_turtle_master")),
        )
        assertEquals(listOf(level("effect.minecraft.instant_health", 1) to blue), lines(stack(potion, "minecraft:strong_healing")))
        assertEquals(
            listOf(timed("effect.minecraft.invisibility", "08:00") to blue, "" to null, "potion.whenDrank" to purple, "attribute.modifier.take.2(100, attribute.name.waypoint_transmit_range)" to red),
            lines(stack(potion, "minecraft:long_invisibility")),
        )
        assertEquals(
            listOf(timed("effect.minecraft.weakness", "01:30") to red, "" to null, "potion.whenDrank" to purple, "attribute.modifier.take.0(4, attribute.name.attack_damage)" to red),
            lines(stack(potion, "minecraft:weakness")),
        )
        assertEquals(
            listOf(timed(level("effect.minecraft.jump_boost", 1), "01:30") to blue, "" to null, "potion.whenDrank" to purple, "attribute.modifier.plus.0(2, attribute.name.safe_fall_distance)" to blue),
            lines(stack(potion, "minecraft:strong_leaping")),
        )
        assertEquals(
            listOf(timed("effect.minecraft.luck", "05:00") to blue, "" to null, "potion.whenDrank" to purple, "attribute.modifier.plus.0(1, attribute.name.luck)" to blue),
            lines(stack(potion, "minecraft:luck")),
        )
    }

    @Test
    fun `no effects`() {
        for (item in listOf(potion, splash, lingering, arrow)) {
            for (name in listOf("water", "mundane", "thick", "awkward")) assertEquals(listOf("effect.none" to gray), lines(stack(item, "minecraft:$name")), name)
            assertEquals(listOf("effect.none" to gray), lines(stack(item, null)))
            assertEquals(listOf("effect.none" to gray), lines(stack(item, "minecraft:water", scale = 0.0f)))
        }
        assertEquals(listOf("effect.none" to gray), lines(ItemStack(potion)))
        assertEquals("item.minecraft.potion.effect.empty", name(ItemStack(potion)))
    }

    @Test
    fun `modifier lines`() {
        val slowness = ItemTooltipGenerator.defaultEffectAttributes(minecraft("slowness"), 3).single()
        assertEquals(-0.15000000596046448 * 4, slowness.amount)
        assertEquals(-0.6000000238418579, slowness.amount)
        fun modifiers(potion: String) = lines(stack(this.potion, "minecraft:$potion")).dropWhile { it.first != "potion.whenDrank" }.drop(1)
        assertEquals(listOf("attribute.modifier.take.2(60, attribute.name.movement_speed)" to red), modifiers("strong_slowness"))
        assertEquals(listOf("attribute.modifier.take.2(15, attribute.name.movement_speed)" to red), modifiers("long_slowness"))
        assertEquals(listOf("attribute.modifier.take.2(60, attribute.name.movement_speed)" to red), modifiers("turtle_master"))
        assertEquals(listOf("attribute.modifier.plus.2(40, attribute.name.movement_speed)" to blue), modifiers("strong_swiftness"))
        assertEquals(listOf("attribute.modifier.plus.0(3, attribute.name.attack_damage)" to blue), modifiers("long_strength"))
        assertEquals(listOf("attribute.modifier.plus.0(1, attribute.name.safe_fall_distance)" to blue), modifiers("leaping"))

        val none = listOf(
            "night_vision", "fire_resistance", "water_breathing", "healing", "harming", "poison", "regeneration", "slow_falling", "wind_charged", "weaving", "oozing", "infested", "freezing",
        )
        for (name in none) assertEquals(1, lines(stack(potion, "minecraft:$name")).size, name)

        // rule 20: modifiers do not depend on the duration line or the scale; rule 4: custom effects follow the potion's
        val instant = lines(stack(arrow, "minecraft:strength", custom("slowness", 0, 1), custom("speed", 1, 20)))
        assertEquals(
            listOf(
                timed("effect.minecraft.strength", "00:22") to blue,
                "effect.minecraft.slowness" to red,
                level("effect.minecraft.speed", 1) to blue,
                "" to null,
                "potion.whenDrank" to purple,
                "attribute.modifier.plus.0(3, attribute.name.attack_damage)" to blue,
                "attribute.modifier.take.2(15, attribute.name.movement_speed)" to red,
                "attribute.modifier.plus.2(40, attribute.name.movement_speed)" to blue,
            ),
            instant,
        )
    }

    @Test
    fun `line colour follows the category`() {
        val harmful = setOf("slowness", "instant_damage", "poison", "weakness", "wind_charged", "weaving", "oozing", "infested", "freezing")
        for (entry in Potions.ENTRIES) {
            val lines = lines(stack(potion, entry.identifier.toString()))
            for ((index, effect) in entry.effects.withIndex()) assertEquals(if (effect.effect.path in harmful) red else blue, lines[index].second, entry.identifier.toString())
        }
        assertEquals(blue, lines(stack(potion, null, custom("glowing"))).single().second)
        assertEquals(blue, lines(stack(potion, null, custom("bad_omen"))).single().second)
    }

    @Test
    fun `duration text`() {
        assertEquals("06:00", duration(stack(potion, "minecraft:swiftness"), tickRate = 10.0f))
        assertEquals("effect.duration.infinite", duration(stack(potion, null, custom("night_vision", duration = -1))))
        assertEquals("effect.duration.infinite", duration(stack(arrow, null, custom("night_vision", duration = -1), scale = 0.0f)))
        assertEquals("00:00", duration(stack(arrow, null, custom("night_vision", duration = 21))))
        assertEquals(listOf("effect.minecraft.night_vision" to blue), lines(stack(potion, null, custom("night_vision", duration = 20))))
        assertEquals(listOf("effect.minecraft.night_vision" to blue), lines(stack(potion, null, custom("night_vision", duration = 0))))
        assertEquals(listOf("effect.minecraft.night_vision" to blue), lines(stack(potion, null, custom("night_vision", duration = -5))))
        assertEquals("01:00:00", duration(stack(potion, null, custom("night_vision", duration = 72000), scale = 1.0f)))
        assertEquals("08:00", duration(stack(lingering, "minecraft:long_strength", scale = 1.0f)))
        assertEquals("02:00", duration(stack(lingering, "minecraft:long_strength")))
        assertEquals("00:00", duration(stack(potion, "minecraft:swiftness", scale = 0.0f)))
        assertEquals(level("effect.minecraft.speed", 6), lines(stack(potion, null, custom("speed", 6, 1))).first().first)
    }

    /** Data and identifiers: the duration text of every built-in duration at 20 ticks per second. */
    @Test
    fun `duration table`() {
        val table = mapOf(
            400 to listOf("00:20", "00:05", "00:02"),
            432 to listOf("00:21", "00:05", "00:02"),
            450 to listOf("00:22", "00:05", "00:02"),
            800 to listOf("00:40", "00:10", "00:05"),
            900 to listOf("00:45", "00:11", "00:05"),
            1800 to listOf("01:30", "00:22", "00:11"),
            3600 to listOf("03:00", "00:45", "00:22"),
            4800 to listOf("04:00", "01:00", "00:30"),
            6000 to listOf("05:00", "01:15", "00:37"),
            9600 to listOf("08:00", "02:00", "01:00"),
        )
        assertEquals(table.keys, Potions.ENTRIES.flatMap { it.effects }.map { it.duration }.filter { it > 1 }.toSet())
        for ((ticks, texts) in table) {
            assertEquals(texts, listOf(potion, lingering, arrow).map { duration(stack(it, null, custom("night_vision", duration = ticks))) }, "$ticks")
            assertEquals(texts[0], duration(stack(splash, null, custom("night_vision", duration = ticks))), "$ticks")
        }
    }

    /** Rule 13: the item defaults the stacks of this test mirror. */
    @Test
    fun `item defaults`() {
        if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
        for (item in listOf(potion, splash, lingering, arrow)) {
            val components = ItemDefaultsTable[item.identifier]!!.components
            assertEquals(item.defaults["minecraft:potion_duration_scale"], (components["minecraft:potion_duration_scale"] as Number?)?.toFloat(), item.identifier.toString())
            assertEquals(emptyMap<String, Any?>(), components["minecraft:potion_contents"], item.identifier.toString())
        }
    }

    companion object {
        private fun contents(potion: String?, custom: List<Any> = emptyList(), name: String? = null) = mapOf("potion" to potion, "custom_color" to null, "custom_effects" to custom, "custom_name" to name)
    }
}
