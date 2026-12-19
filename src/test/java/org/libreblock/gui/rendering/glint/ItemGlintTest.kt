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

package org.libreblock.gui.rendering.glint

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.junit.jupiter.api.Test
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.gui.rendering.models.item.ItemStackDrawer
import org.libreblock.gui.rendering.models.raw.display.DisplayPositions
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.Tag
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ItemGlintTest {

    private fun stack(name: String, vararg components: Pair<String, Any?>, removed: Set<String> = emptySet()) = ItemStack(
        object : Item(minecraft(name)) {},
        components = ItemComponents(components.associate { minecraft(it.first) to it.second }, removed.map { minecraft(it) }.toSet()),
    )

    private fun assertUV(u: Float, v: Float, actual: Vec2f, delta: Float = 1.0E-5f) {
        assertEquals(u, actual.x, delta)
        assertEquals(v, actual.y, delta)
    }

    @Test
    fun `glint override wins over enchantments`() {
        assertFalse(ItemGlint.hasFoil(stack("diamond_sword", "enchantments" to mapOf(1 to 1), "enchantment_glint_override" to false)))
        assertTrue(ItemGlint.hasFoil(stack("stick", "enchantment_glint_override" to true)))
    }

    @Test
    fun `enchantments and lodestone compass`() {
        assertTrue(ItemGlint.hasFoil(stack("diamond_sword", "enchantments" to mapOf(1 to 1))))
        assertFalse(ItemGlint.hasFoil(stack("diamond_sword", "enchantments" to emptyMap<Int, Int>())))
        assertTrue(ItemGlint.hasFoil(stack("compass", "lodestone_tracker" to mapOf<String, Any?>())))
        assertFalse(ItemGlint.hasFoil(stack("recovery_compass", "lodestone_tracker" to mapOf<String, Any?>())))
        assertFalse(ItemGlint.hasFoil(stack("compass")))
    }

    @Test
    fun `default glint items`() {
        for (name in listOf("enchanted_golden_apple", "experience_bottle", "written_book", "nether_star", "enchanted_book", "debug_stick", "end_crystal")) {
            assertTrue(ItemGlint.hasFoil(stack(name)), name)
        }
        assertFalse(ItemGlint.hasFoil(stack("nether_star", removed = setOf("enchantment_glint_override"))))
        assertFalse(ItemGlint.hasFoil(stack("nether_star", "enchantment_glint_override" to false)))
    }

    @Test
    fun `special foil for the compasses tag and clock`() {
        val compass = stack("compass").item
        val custom = stack("diamond_sword").item
        val tags = TagManager(mapOf(MinecraftTagTypes.ITEM to TagList(mapOf(minecraft("compasses") to Tag(setOf<RegistryItem>(custom))))))
        assertEquals(ItemGlint.SPECIAL, ItemGlint.cuboidMode(custom, tags))
        assertEquals(ItemGlint.STANDARD, ItemGlint.cuboidMode(compass, tags))
        assertEquals(ItemGlint.STANDARD, ItemGlint.cuboidMode(compass, null))
        assertEquals(ItemGlint.SPECIAL, ItemGlint.cuboidMode(stack("clock").item, null))
        assertEquals(0, ItemGlint.mode(stack("diamond_sword"), tags))
    }

    @Test
    fun `glint matrix at item scale`() {
        val matrix = ItemGlint.matrix(10000L, 0.5, ItemGlint.ITEM_SCALE)
        assertUV(0.36363637f, 0.33333334f, ItemGlint.offsets(10000L, 0.5), 0.0f)
        assertUV(-0.36363637f, 0.33333334f, ItemGlint.transform(matrix, 0.0f, 0.0f))
        assertUV(7.514826f, 1.722519f, ItemGlint.transform(matrix, 1.0f, 0.0f))
    }

    @Test
    fun `glint matrix at entity and armor scale`() {
        assertUV(0.1287675f, 0.4201574f, ItemGlint.transform(ItemGlint.matrix(10000L, 0.5, ItemGlint.ENTITY_SCALE), 1.0f, 0.0f))
        assertUV(-0.2060671f, 0.3611171f, ItemGlint.transform(ItemGlint.matrix(10000L, 0.5, ItemGlint.ARMOR_SCALE), 1.0f, 0.0f))
    }

    @Test
    fun `zero speed freezes the glint`() {
        assertUV(0.0f, 0.0f, ItemGlint.offsets(99999L, 0.0), 0.0f)
        assertUV(7.878462f, 1.389185f, ItemGlint.transform(ItemGlint.matrix(99999L, 0.0, ItemGlint.ITEM_SCALE), 1.0f, 0.0f))
    }

    @Test
    fun `special foil uv by display context`() {
        val direction = ItemGlint.nearest(0.0f, 0.0f, 1.0f)
        assertEquals(Directions.SOUTH, direction)
        assertUV(0.015625f, -0.015625f, ItemGlint.specialUV(1.0f, 1.0f, 0.0f, direction, ItemGlint.poseFactor(DisplayPositions.GUI)))
        assertUV(0.01041667f, -0.01041667f, ItemGlint.specialUV(1.0f, 1.0f, 0.0f, direction, ItemGlint.poseFactor(DisplayPositions.FIRST_PERSON_RIGHT_HAND)))
        assertUV(0.0078125f, -0.0078125f, ItemGlint.specialUV(1.0f, 1.0f, 0.0f, direction, ItemGlint.poseFactor(DisplayPositions.GROUND)))
    }

    @Test
    fun `nearest direction keeps the earlier one on ties`() {
        assertEquals(Directions.DOWN, ItemGlint.nearest(0.0f, 0.0f, 0.0f))
        assertEquals(Directions.UP, ItemGlint.nearest(1.0f, 1.0f, 0.0f))
        assertEquals(Directions.NORTH, ItemGlint.nearest(-0.5f, 0.0f, -0.5f))
    }

    @Test
    fun `inline glint compositing`() {
        val result = ItemGlint.inline(floatArrayOf(0.4f, 0.4f, 0.4f, 0.2f), floatArrayOf(0.5f, 0.25f, 0.8f), 0.75f)
        assertEquals(0.540625f, result[0], 1.0E-6f)
        assertEquals(0.43515625f, result[1], 1.0E-6f)
        assertEquals(0.76f, result[2], 1.0E-6f)
        assertEquals(0.75f, result[3])
    }

    @Test
    fun `special foil uv for all six directions`() {
        val factor = 1.0f
        val s = 1.0f / 128.0f
        assertUV(1.0f * s, -3.0f * s, ItemGlint.specialUV(1.0f, 2.0f, 3.0f, Directions.DOWN, factor))
        assertUV(1.0f * s, 3.0f * s, ItemGlint.specialUV(1.0f, 2.0f, 3.0f, Directions.UP, factor))
        assertUV(-1.0f * s, -2.0f * s, ItemGlint.specialUV(1.0f, 2.0f, 3.0f, Directions.NORTH, factor))
        assertUV(1.0f * s, -2.0f * s, ItemGlint.specialUV(1.0f, 2.0f, 3.0f, Directions.SOUTH, factor))
        assertUV(-3.0f * s, -2.0f * s, ItemGlint.specialUV(1.0f, 2.0f, 3.0f, Directions.WEST, factor))
        assertUV(3.0f * s, -2.0f * s, ItemGlint.specialUV(1.0f, 2.0f, 3.0f, Directions.EAST, factor))
    }

    @Test
    fun `equipment and thrown trident glint modes`() {
        assertEquals(0, ItemGlint.equipmentMode(stack("diamond_chestplate")))
        assertEquals(ItemGlint.STANDARD or ItemGlint.ARMOR, ItemGlint.equipmentMode(stack("diamond_chestplate", "enchantments" to mapOf(1 to 1))))
        assertEquals(ItemGlint.STANDARD or ItemGlint.ARMOR or ItemGlint.OVERLAY, ItemGlint.equipmentMode(stack("diamond_chestplate", "enchantments" to mapOf(1 to 1), "trim" to mapOf<String, Any?>())))
        assertEquals(ItemGlint.STANDARD or ItemGlint.ARMOR, ItemGlint.equipmentMode(stack("diamond_chestplate", "enchantments" to mapOf(1 to 1), "trim" to mapOf<String, Any?>()), baby = true))
        assertEquals(0, ItemGlint.thrownTridentMode(false))
        assertEquals(ItemGlint.STANDARD or ItemGlint.ENTITY, ItemGlint.thrownTridentMode(true))

        val enchanted = stack("shield", "enchantments" to mapOf(1 to 1))
        assertEquals(ItemGlint.STANDARD or ItemGlint.ENTITY, ItemGlint.specialMode(listOf("shield"), enchanted))
        assertEquals(
            ItemGlint.STANDARD or ItemGlint.ENTITY or ItemGlint.OVERLAY,
            ItemGlint.specialMode(listOf("shield"), stack("shield", "enchantments" to mapOf(1 to 1), "base_color" to 14)),
        )
        assertEquals(
            ItemGlint.STANDARD or ItemGlint.ENTITY or ItemGlint.OVERLAY,
            ItemGlint.specialMode(listOf("shield"), stack("shield", "enchantments" to mapOf(1 to 1), "banner_patterns" to listOf(mapOf("color" to 1)))),
        )
        assertEquals(ItemGlint.STANDARD or ItemGlint.ENTITY, ItemGlint.specialMode(listOf("trident"), stack("trident", "enchantments" to mapOf(1 to 1))))
        assertEquals(0, ItemGlint.specialMode(listOf("chest", "banner", "head"), stack("chest", "enchantments" to mapOf(1 to 1))))
    }

    @Test
    fun `separate glint pass blending`() {
        val result = ItemGlint.overlay(floatArrayOf(0.4f, 0.4f, 0.4f), floatArrayOf(0.5f, 0.25f, 0.8f), 0.75f, 0.2f)
        assertEquals(0.49f, result[0], 1.0E-6f)
        assertEquals(0.4225f, result[1], 1.0E-6f)
        assertEquals(0.6304f, result[2], 1.0E-6f)
    }

    @Test
    fun `standard glint source is the atlas uv of a sprite and the own uv of a texture`() {
        val still = ItemGlint.matrix(0L, 0.5, ItemGlint.ITEM_SCALE)
        val sprite = ItemGlint.source(0.4375f, 0.1875f, 0.5625f, 0.3125f, Vec2f(1.0f, 1.0f))
        val atlas = ItemGlint.source(sprite, 0.5f, 0.5f)
        assertEquals(0.5f, atlas.x, 1.0E-6f)
        assertEquals(0.25f, atlas.y, 1.0E-6f)
        val uv = ItemGlint.transform(still, atlas.x, atlas.y)
        assertEquals(3.5919347f, uv.x, 1.0E-5f)
        assertEquals(2.6642082f, uv.y, 1.0E-5f)

        val small = ItemGlint.source(ItemGlint.source(0.4375f, 0.1875f, 0.5625f, 0.3125f, Vec2f(0.5f, 0.25f)), 0.25f, 0.125f)
        assertEquals(0.5f, small.x, 1.0E-6f)
        assertEquals(0.25f, small.y, 1.0E-6f)

        val armor = ItemGlint.source(ItemGlint.source(0.0f, 0.0f, 1.0f, 1.0f, Vec2f(1.0f, 0.5f)), 1.0f, 0.0f)
        assertEquals(Vec2f(1.0f, 0.0f), armor)
        val scaled = ItemGlint.transform(ItemGlint.matrix(0L, 0.5, ItemGlint.ARMOR_SCALE), armor.x, armor.y)
        assertEquals(0.157569f, scaled.x, 1.0E-6f)
        assertEquals(0.027784f, scaled.y, 1.0E-6f)
        assertEquals(Vec2f(1.0f, 1.0f), ItemGlint.source(ItemGlint.source(0.0f, 0.0f, 1.0f, 1.0f, Vec2f(1.0f, 0.5f)), 1.0f, 0.5f))
    }

    @Test
    fun `patterned shield layers take the glint uv of the shield base sprite`() {
        assertTrue(ItemGlint.shieldLayer(minecraft("entity/shield/shield_base")))
        assertTrue(ItemGlint.shieldLayer(minecraft("entity/shield/base")))
        assertTrue(ItemGlint.shieldLayer(minecraft("entity/shield/stripe_bottom")))
        assertFalse(ItemGlint.shieldLayer(minecraft("entity/shield/shield_base_nopattern")))
        assertFalse(ItemGlint.shieldLayer(minecraft("entity/banner/base")))
        assertUV(0.492404f, 0.086824f, ItemGlint.transform(ItemGlint.matrix(0L, 0.5, ItemGlint.ENTITY_SCALE), 1.0f, 0.0f))
        val base = ItemGlint.source(0.25f, 0.5f, 0.5f, 1.0f, Vec2f(1.0f, 1.0f))
        assertEquals(Vec2f(0.375f, 0.75f), ItemGlint.source(base, 0.5f, 0.5f))
        assertEquals(Vec2f(0.375f, 0.75f), ItemGlint.source(ItemGlint.source(0.25f, 0.5f, 0.5f, 1.0f, Vec2f(0.5f, 0.5f)), 0.25f, 0.25f))
    }

    @Test
    fun `patterned shields draw a separate final glint pass`() {
        assertTrue(ItemStackDrawer.shieldGlintPass("shield", ItemGlint.STANDARD or ItemGlint.ENTITY or ItemGlint.OVERLAY))
        assertFalse(ItemStackDrawer.shieldGlintPass("shield", ItemGlint.STANDARD or ItemGlint.ENTITY))
        assertFalse(ItemStackDrawer.shieldGlintPass("chest", ItemGlint.STANDARD or ItemGlint.ENTITY or ItemGlint.OVERLAY))
    }
}
