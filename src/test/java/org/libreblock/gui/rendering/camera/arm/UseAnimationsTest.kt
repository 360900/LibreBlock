/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */


package org.libreblock.gui.rendering.camera.arm

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.Item

/** Spec rendering/camera rules 42 and 57. */
class UseAnimationsTest {
    private fun item(name: String) = object : Item(minecraft(name)) {}
    private fun stack(name: String, components: Map<String, Any?> = emptyMap()) = ItemStack(item(name), components = ItemComponents(components.mapKeys { minecraft(it.key) }))

    private val bow = stack("bow")
    private val crossbow = stack("crossbow")
    private val charged = stack("crossbow", mapOf("charged_projectiles" to listOf(mapOf("item" to 1))))
    private val sword = stack("iron_sword")

    @Test
    fun `fixed items`() {
        assertEquals(Pair(UseAnimations.BOW, 72000), UseAnimations.of(bow))
        assertEquals(Pair(UseAnimations.CROSSBOW, 72000), UseAnimations.of(crossbow))
        assertEquals(Pair(UseAnimations.TRIDENT, 72000), UseAnimations.of(stack("trident")))
        assertEquals(Pair(UseAnimations.SPYGLASS, 1200), UseAnimations.of(stack("spyglass")))
        assertEquals(Pair(UseAnimations.TOOT_HORN, 0), UseAnimations.of(stack("goat_horn")))
        assertEquals(Pair(UseAnimations.TOOT_HORN, 140), UseAnimations.of(stack("goat_horn", mapOf("instrument" to mapOf("use_duration" to 7.0f, "range" to 256.0f)))))
        assertEquals(Pair(UseAnimations.TOOT_HORN, 70), UseAnimations.of(stack("goat_horn", mapOf("instrument" to mapOf("use_duration" to 3.5f, "range" to 64.0f)))))
        assertEquals(Pair(UseAnimations.BRUSH, 200), UseAnimations.of(stack("brush")))
        assertEquals(Pair(UseAnimations.BUNDLE, 200), UseAnimations.of(stack("red_bundle")))
    }

    @Test
    fun components() {
        assertEquals(Pair(UseAnimations.DRINK, 40), UseAnimations.of(stack("stick", mapOf("consumable" to mapOf("consume_seconds" to 2.0f, "animation" to 2)))))
        assertEquals(Pair(UseAnimations.BLOCK, 72000), UseAnimations.of(stack("stick", mapOf("blocks_attacks" to emptyMap<String, Any>()))))
        assertEquals(Pair(UseAnimations.SPEAR, 72000), UseAnimations.of(stack("stick", mapOf("kinetic_weapon" to emptyMap<String, Any>()))))
        assertEquals(Pair(UseAnimations.NONE, 0), UseAnimations.of(sword))
        assertEquals(Pair(UseAnimations.EAT, 0), UseAnimations.of(stack("ender_eye", mapOf("consumable" to mapOf("consume_seconds" to 1.6f, "animation" to 1)))))
        assertEquals(Pair(UseAnimations.BOW, 72000), UseAnimations.of(stack("bow", mapOf("consumable" to mapOf("consume_seconds" to 1.6f, "animation" to 1)))))
    }

    @Test
    fun `item defaults`() {
        fun defaulted(name: String, defaults: Map<String, Any?>) = ItemStack(item(name).apply { this.defaults = defaults })
        val potion = defaulted("potion", mapOf("minecraft:consumable" to mapOf("consume_seconds" to 1.6f, "animation" to "drink")))
        assertEquals(Pair(UseAnimations.DRINK, 32), UseAnimations.of(potion))
        assertEquals(Pair(UseAnimations.EAT, 16), UseAnimations.of(defaulted("dried_kelp", mapOf("minecraft:consumable" to mapOf("consume_seconds" to 0.8f)))))
        assertEquals(Pair(UseAnimations.BLOCK, 72000), UseAnimations.of(defaulted("shield", mapOf("minecraft:blocks_attacks" to emptyMap<String, Any>()))))
        assertEquals(Pair(UseAnimations.SPEAR, 72000), UseAnimations.of(defaulted("wooden_spear", mapOf("minecraft:kinetic_weapon" to emptyMap<String, Any>()))))
        assertEquals(Pair(UseAnimations.NONE, 0), UseAnimations.of(potion.copy(components = ItemComponents(removed = setOf(minecraft("consumable"))))))
        assertEquals(Pair(UseAnimations.NONE, 0), UseAnimations.of(stack("not_an_item")))
    }

    @Test
    fun hands() {
        val both = setOf(Hands.MAIN, Hands.OFF)
        assertEquals(both, UseAnimations.hands(sword, sword, null))
        assertEquals(both, UseAnimations.hands(crossbow, sword, null))
        assertEquals(setOf(Hands.MAIN), UseAnimations.hands(charged, sword, null))
        assertEquals(setOf(Hands.MAIN), UseAnimations.hands(sword, charged, Hands.MAIN))
        assertEquals(setOf(Hands.OFF), UseAnimations.hands(sword, charged, Hands.OFF))
        assertEquals(both, UseAnimations.hands(sword, stack("apple"), Hands.OFF))
        assertEquals(setOf(Hands.OFF), UseAnimations.hands(sword, bow, Hands.OFF))
        assertEquals(setOf(Hands.MAIN), UseAnimations.hands(bow, sword, Hands.MAIN))
    }

    @Test
    fun charged() {
        assertEquals(true, UseAnimations.isChargedCrossbow(charged))
        assertEquals(false, UseAnimations.isChargedCrossbow(crossbow))
        assertEquals(false, UseAnimations.isChargedCrossbow(stack("crossbow", mapOf("charged_projectiles" to emptyList<Any>()))))
    }
}
