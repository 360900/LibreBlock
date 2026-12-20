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

package org.libreblock.gui.rendering.tint.item

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.Item
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.tint.tints.grass.GrassTintCalculator
import kotlin.test.assertEquals

class ItemTintSourceTest {

    private fun stack(vararg components: Pair<String, Any?>) = ItemStack(
        object : Item(minecraft("test")) {},
        components = ItemComponents(components.associate { minecraft(it.first) to it.second }),
    )

    private fun effect(type: Int, amplifier: Int, visible: Boolean) = mapOf("type_id" to type, "details" to mapOf("amplifier" to amplifier, "show_particles" to visible))

    @Test
    fun `constant forces alpha`() {
        assertEquals(0xFF123456.toInt(), ItemTintSource.parse(mapOf("type" to "minecraft:constant", "value" to 0x00123456)).evaluate(stack()))
    }

    @Test
    fun `dye is opaque when dyed and the default unchanged otherwise`() {
        val tint = ItemTintSource.parse(mapOf("type" to "minecraft:dye", "default" to 0xFFA06540.toInt()))
        assertEquals(0xFF112233.toInt(), tint.evaluate(stack("dyed_color" to 0x00112233)))
        assertEquals(0xFFA06540.toInt(), tint.evaluate(stack()))
        assertEquals(0x00A06540, ItemTintSource.Dye(0x00A06540).evaluate(stack()))
    }

    @Test
    fun `equipment layer colors`() {
        assertEquals(0xFF000000.toInt(), EquipmentLayerTint.color(stack("dyed_color" to 0x000000), true, 0xA06540))
        assertEquals(0xFFA06540.toInt(), EquipmentLayerTint.color(stack(), true, 0xA06540))
        assertEquals(0, EquipmentLayerTint.color(stack(), true, null))
        assertEquals(-1, EquipmentLayerTint.color(stack("dyed_color" to 0x123456), false, null))
    }

    @Test
    fun `firework averages colors`() {
        val tint = ItemTintSource.parse(mapOf("type" to "minecraft:firework", "default" to 0xFF8A8A8A.toInt()))
        fun colors(vararg colors: Int) = stack("firework_explosion" to mapOf("colors" to colors.toList()))
        assertEquals(0xFF8A8A8A.toInt(), tint.evaluate(stack()))
        assertEquals(0xFF8A8A8A.toInt(), tint.evaluate(colors()))
        assertEquals(0xFF123456.toInt(), tint.evaluate(colors(0x123456)))
        assertEquals(0xFF010203.toInt(), tint.evaluate(colors(0x010203, 0x020304)))
        assertEquals(0xFF555555.toInt(), tint.evaluate(colors(0xFF0000, 0x00FF00, 0x0000FF)))
        assertEquals(0x008A8A8A, ItemTintSource.Firework(0x008A8A8A).evaluate(stack()))
    }

    @Test
    fun `potion weights visible effects`() {
        val tint = ItemTintSource.parse(mapOf("type" to "minecraft:potion", "default" to 0xFF385DC6.toInt()))
        val context = ItemTintContext(effectColor = { mapOf(1 to 0xFF0000, 2 to 0x0000FF, 3 to 0x00FF00)[it] })
        val effects = listOf(effect(1, 0, true), effect(2, 1, true), effect(3, 0, false))
        assertEquals(0xFF5500AA.toInt(), tint.evaluate(stack("potion_contents" to mapOf("custom_effects" to effects)), context))
        assertEquals(0xFFABCDEF.toInt(), tint.evaluate(stack("potion_contents" to mapOf("custom_color" to 0x00ABCDEF, "custom_effects" to effects)), context))
        assertEquals(0xFF385DC6.toInt(), tint.evaluate(stack("potion_contents" to mapOf("custom_effects" to listOf(effect(3, 0, false)))), context))
        assertEquals(0xFF385DC6.toInt(), tint.evaluate(stack(), context))
    }

    /** Colour vectors of spec `data/potion-effects`: the named potion's effects come first. */
    @Test
    fun `potion mixes the built-in effects`() {
        val tint = ItemTintSource.parse(mapOf("type" to "minecraft:potion", "default" to 0xFF385DC6.toInt()))
        val context = ItemTintContext(effectColor = { mapOf(0 to 0x33EBFF, 18 to 0x87A363)[it] })
        fun color(potion: Int?, vararg custom: Any, color: Int? = null) = tint.evaluate(stack("potion_contents" to mapOf("potion_id" to potion, "custom_color" to color, "custom_effects" to custom.toList())), context)

        assertEquals(-3997850, color(4))
        assertEquals(0xFFA9656A.toInt(), color(27))
        assertEquals(0xFF8D82E6.toInt(), color(19))
        assertEquals(0xFF8D85E6.toInt(), color(21))
        assertEquals(0xFF385DC6.toInt(), color(3))
        assertEquals(0xFF385DC6.toInt(), color(null))
        assertEquals(0xFF33EBFF.toInt(), color(3, effect(0, 0, true)))
        assertEquals(0xFF33EBFF.toInt(), color(13, effect(18, 0, false)))
        assertEquals(0xFF5DC7B1.toInt(), color(13, effect(18, 0, true)))
        assertEquals(0xFF123456.toInt(), color(28, color = 0x00123456))
    }

    @Test
    fun `team color of the owner`() {
        val tint = ItemTintSource.parse(mapOf("type" to "minecraft:team", "default" to 0xFFFFFFFF.toInt()))
        assertEquals(0xFFFFAA00.toInt(), tint.evaluate(stack(), ItemTintContext(team = ChatColors.GOLD.rgb)))
        assertEquals(0xFFFFFFFF.toInt(), tint.evaluate(stack()))
    }

    @Test
    fun `custom model data color by index`() {
        val tint = ItemTintSource.parse(mapOf("type" to "minecraft:custom_model_data", "index" to 1, "default" to 0xFF111111.toInt()))
        assertEquals(0xFF334455.toInt(), tint.evaluate(stack("custom_model_data" to mapOf("colors" to listOf(0x222222, 0x334455)))))
        assertEquals(0xFF111111.toInt(), tint.evaluate(stack("custom_model_data" to mapOf("colors" to listOf(0x222222)))))
    }

    @Test
    fun `grass reads the colormap and rejects out of range values`() {
        val tint = ItemTintSource.parse(mapOf("type" to "minecraft:grass", "temperature" to 0.5f, "downfall" to 1.0f))
        assertEquals(0xFF91BD59.toInt(), tint.evaluate(stack(), ItemTintContext(grass = { t, d -> if (t == 0.5 && d == 1.0) 0xFF91BD59.toInt() else 0 })))
        assertThrows<IllegalArgumentException> { ItemTintSource.parse(mapOf("type" to "minecraft:grass", "temperature" to 1.5f, "downfall" to 0.5f)) }
    }

    @Test
    fun `grass tint keeps the RGB of a transparent colormap pixel`() {
        val grass = GrassTintCalculator().apply { pixels = intArrayOf(0x0091BD59) }
        val tint = ItemTintSource.Grass(temperature = 1.0f, downfall = 1.0f)
        assertEquals(0xFF91BD59.toInt(), tint.evaluate(stack(), ItemTintContext(grass = grass::lookup)))
    }

    @Test
    fun `float colors and the removed map color`() {
        assertEquals(0xFFFF007F.toInt(), ItemTintSource.parse(mapOf("type" to "minecraft:constant", "value" to listOf(1.0, 0.0, 0.5))).evaluate(stack()))
        assertThrows<IllegalArgumentException> { ItemTintSource.parse(mapOf("type" to "minecraft:map_color", "default" to 0x46402E)) }
    }

    @Test
    fun `tints of an item definition`() {
        val definition = mapOf("type" to "minecraft:model", "model" to "minecraft:item/leather_helmet", "tints" to listOf(mapOf("type" to "minecraft:dye", "default" to -6265536)))
        assertEquals(listOf<ItemTintSource>(ItemTintSource.Dye(-6265536)), ItemTintSource.ofDefinition(definition))
        assertEquals(listOf<ItemTintSource>(ItemTintSource.Dye(-6265536)), ItemTintSource.ofDefinition(mapOf("type" to "minecraft:condition", "on_false" to definition)))
    }
}
