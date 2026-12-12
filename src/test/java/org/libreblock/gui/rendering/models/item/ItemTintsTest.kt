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
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.gui.rendering.models.item.ItemTestUtil.json
import org.libreblock.gui.rendering.models.item.ItemTestUtil.stack

class ItemTintsTest {
    private val env = TestEnvironment()

    private fun tint(text: String) = ItemTintSource.parse(json(text))

    private fun ctx(stack: ItemStack, owner: ItemOwnerView? = TestOwner()) = ItemResolveContext(stack, DisplayContext.GUI, TestLevel(), owner, 0, env)

    @Test
    fun `vector 5 firework star`() {
        env.define("firework_star", """{"model":{"type":"minecraft:model","model":"minecraft:item/firework_star","tints":[{"type":"minecraft:constant","value":-1},{"type":"minecraft:firework","default":-7697782}]}}""")
        val stack = stack("firework_star", components = mapOf(ItemStackComponents.FIREWORK_EXPLOSION to mapOf("colors" to listOf(0xFF0000, 0x0000FF))))
        val layer = env.resolve(stack).layers.single()
        assertEquals(0xFFFFFFFF.toInt(), layer.tint(0))
        assertEquals(0xFF7F007F.toInt(), layer.tint(1))
        assertEquals(-1, layer.tint(2))
        assertEquals(-1, layer.tint(-1))
    }

    @Test
    fun `firework colors`() {
        val firework = tint("""{"type":"minecraft:firework","default":305419896}""")
        assertEquals(305419896, firework.calculate(ctx(stack("star"))))
        assertEquals(305419896, firework.calculate(ctx(stack("star", components = mapOf(ItemStackComponents.FIREWORK_EXPLOSION to mapOf("colors" to emptyList<Int>()))))))
        assertEquals(0xFF123456.toInt(), firework.calculate(ctx(stack("star", components = mapOf(ItemStackComponents.FIREWORK_EXPLOSION to mapOf("colors" to listOf(0x123456)))))))
    }

    @Test
    fun `constant and dye`() {
        assertEquals(0xFF123456.toInt(), tint("""{"type":"minecraft:constant","value":1193046}""").calculate(ctx(stack("a"))))
        val dye = tint("""{"type":"minecraft:dye","default":1193046}""")
        assertEquals(0x00123456, dye.calculate(ctx(stack("a"))))
        assertEquals(0xFF654321.toInt(), dye.calculate(ctx(stack("a", components = mapOf(ItemStackComponents.DYED_COLOR to 0x654321)))))
    }

    @Test
    fun `color arrays`() {
        assertEquals(0xFFFF7F00.toInt(), tint("""{"type":"minecraft:constant","value":[1.0,0.5,0.0]}""").calculate(ctx(stack("a"))))
        assertEquals(0xFFFE0000.toInt(), ItemTintSource.parseColor(listOf(2.0, 0.0, 0.0), "value"))
    }

    @Test
    fun `required fields`() {
        assertThrows<ItemDefinitionParseException> { tint("""{"type":"minecraft:constant"}""") }
        assertThrows<ItemDefinitionParseException> { tint("""{"type":"minecraft:dye"}""") }
        assertThrows<ItemDefinitionParseException> { tint("""{"type":"minecraft:grass","temperature":0.5}""") }
        assertThrows<ItemDefinitionParseException> { tint("""{"type":"minecraft:potion"}""") }
        assertThrows<ItemDefinitionParseException> { tint("""{"type":"minecraft:team"}""") }
        assertThrows<ItemDefinitionParseException> { tint("""{"type":"minecraft:custom_model_data"}""") }
        assertThrows<ItemDefinitionParseException> { tint("""{"type":"minecraft:unknown","default":0}""") }
    }

    @Test
    fun `grass falls back without a colormap`() {
        assertEquals(0xFFFF00FF.toInt(), tint("""{"type":"minecraft:grass","temperature":0.5,"downfall":1.0}""").calculate(ctx(stack("a"))))
    }

    @Test
    fun `potion colors`() {
        val potion = tint("""{"type":"minecraft:potion","default":-13083194}""")
        assertEquals(0xFF385DC6.toInt(), potion.calculate(ctx(stack("potion"))))
        assertEquals(0xFFABCDEF.toInt(), potion.calculate(ctx(stack("potion", components = mapOf(ItemStackComponents.POTION_CONTENTS to mapOf("custom_color" to 0x00ABCDEF, "custom_effects" to emptyList<Any>()))))))
        assertEquals(0xFF385DC6.toInt(), potion.calculate(ctx(stack("potion", components = mapOf(ItemStackComponents.POTION_CONTENTS to mapOf("custom_effects" to emptyList<Any>()))))))
        assertEquals(0xFF5500AA.toInt(), ItemTintSource.mix(listOf(0xFF0000 to 0, 0x0000FF to 1)))
        assertEquals(null, ItemTintSource.mix(emptyList()))
    }

    /** Colour vectors of spec `data/potion-effects`. */
    @Test
    fun `built-in potion colors`() {
        val tint = tint("""{"type":"minecraft:potion","default":-13083194}""")
        fun custom(effect: String, particles: Boolean) = mapOf("id" to "minecraft:$effect", "details" to mapOf("amplifier" to 0, "duration" to 200, "show_particles" to particles))
        fun color(potion: String?, vararg custom: Any, color: Int? = null) =
            tint.calculate(ctx(stack("potion", components = mapOf(ItemStackComponents.POTION_CONTENTS to mapOf("potion" to potion, "custom_color" to color, "custom_effects" to custom.toList())))))

        assertEquals(-3997850, color("minecraft:night_vision"))
        assertEquals(0xFFA9656A.toInt(), color("minecraft:strong_harming"))
        assertEquals(0xFF8D82E6.toInt(), color("minecraft:turtle_master"))
        assertEquals(0xFF8D85E6.toInt(), color("minecraft:strong_turtle_master"))
        assertEquals(0xFF385DC6.toInt(), color("minecraft:awkward"))
        assertEquals(0xFF385DC6.toInt(), color(null))
        assertEquals(0xFF33EBFF.toInt(), color("minecraft:awkward", custom("speed", true)))
        assertEquals(0xFF33EBFF.toInt(), color("minecraft:swiftness", custom("poison", false)))
        assertEquals(0xFF123456.toInt(), color("minecraft:poison", color = 0x00123456))
        assertEquals(0xFF8D82E6.toInt(), tint.calculate(ctx(stack("potion", components = mapOf(ItemStackComponents.POTION_CONTENTS to mapOf("potion_id" to 19))))))
    }

    @Test
    fun `team and custom model data`() {
        val team = tint("""{"type":"minecraft:team","default":1193046}""")
        assertEquals(0xFF123456.toInt(), team.calculate(ctx(stack("a"), owner = null)))
        assertEquals(0xFFFF5555.toInt(), team.calculate(ctx(stack("a"), TestOwner(teamColor = 0xFF5555))))
        assertEquals(0xFF123456.toInt(), team.calculate(ctx(stack("a"), TestOwner(teamColor = 0xFF5555, living = false))))
        val cmd = tint("""{"type":"minecraft:custom_model_data","index":1,"default":1193046}""")
        assertEquals(0xFF000001.toInt(), cmd.calculate(ctx(stack("a", components = mapOf(ItemStackComponents.CUSTOM_MODEL_DATA to mapOf("colors" to listOf(0, 1)))))))
        assertEquals(0xFF123456.toInt(), cmd.calculate(ctx(stack("a"))))
    }
}
