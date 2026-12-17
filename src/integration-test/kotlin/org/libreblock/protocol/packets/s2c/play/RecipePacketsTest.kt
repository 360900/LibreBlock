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

package org.libreblock.protocol.packets.s2c.play

import org.libreblock.advancements.AdvancementFrames
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.bytes
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.quotaComponent
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.read
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.readBytes
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.readVector
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.readVectorError
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.session
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.text
import org.libreblock.protocol.packets.s2c.play.advancement.AdvancementsS2CP
import org.libreblock.protocol.packets.s2c.play.item.CraftingRecipeS2CP
import org.libreblock.protocol.packets.s2c.play.recipes.RecipeBookAddS2CP
import org.libreblock.protocol.packets.s2c.play.recipes.RecipesS2CP
import org.libreblock.protocol.protocol.buffers.play.EmptySlotDisplay
import org.libreblock.protocol.protocol.buffers.play.ItemStackSlotDisplay
import org.libreblock.protocol.protocol.buffers.play.ShapedRecipeDisplay
import org.libreblock.protocol.protocol.buffers.play.ShapelessRecipeDisplay
import org.libreblock.protocol.protocol.buffers.play.SmithingTrimSlotDisplay
import org.libreblock.protocol.protocol.buffers.play.readSlotDisplay
import org.libreblock.protocol.protocol.buffers.play.StonecutterRecipeDisplay
import org.libreblock.protocol.protocol.buffers.play.TagSlotDisplay
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["protocol"])
class RecipePacketsTest {
    private val session = session()
    private val a = "0B 6D 69 6E 65 63 72 61 66 74 3A 61"
    private val b = "0B 6D 69 6E 65 63 72 61 66 74 3A 62"

    fun `place ghost recipe`() {
        val recipe = readVector(session, "41 01 03 04 01 05 02 05 00 00 04 01", ::CraftingRecipeS2CP)
        val display = recipe.display as StonecutterRecipeDisplay
        assertEquals((display.result as ItemStackSlotDisplay).stack.item, 2)
        assertEquals((display.result as ItemStackSlotDisplay).stack.count, 5)

        assertEquals(readVector(session, "41 00 00 00 00 00", ::CraftingRecipeS2CP).display, ShapelessRecipeDisplay(emptyList(), EmptySlotDisplay, EmptySlotDisplay))

        val trim = readVector(session, "41 01 03 08 04 01 04 01 01 05 02 05 00 00 04 01", ::CraftingRecipeS2CP)
        assertEquals(((trim.display as StonecutterRecipeDisplay).ingredient as SmithingTrimSlotDisplay).pattern.id, 0)
        readVector(session, "41 01 03 08 04 01 04 01 00 $a ${text("T")} 00 05 02 05 00 00 04 01", ::CraftingRecipeS2CP)
    }

    fun `trim pattern asset names validate and normalize`() {
        val text = text("T")
        val display = read(session, "08 00 00 00 04 62 6F 6C 74 $text 00") { it.readSlotDisplay() } as SmithingTrimSlotDisplay
        val pattern = display.pattern.value as Map<*, *>
        assertEquals(pattern["asset_name"], "minecraft:bolt")
        assertEquals(pattern["decal"], false)
        assertThrows(Throwable::class.java) { read(session, "08 00 00 00 04 42 6F 6C 74 $text 00") { it.readSlotDisplay() } }
    }

    fun `slot display registry ids`() {
        readVectorError(session, "41 01 03 04 FF FF FF FF 0F 05 02 05 00 00 04 01", ::CraftingRecipeS2CP)
        readVectorError(session, "41 01 03 04 FF FF 7F 05 02 05 00 00 04 01", ::CraftingRecipeS2CP)
        readVector(session, "41 01 03 03 00 7A 05 02 05 00 00 04 01", ::CraftingRecipeS2CP)
        readVectorError(session, "41 01 03 03 00 7B 05 02 05 00 00 04 01", ::CraftingRecipeS2CP)
        readVectorError(session, "41 01 03 08 04 01 04 01 02 05 02 05 00 00 04 01", ::CraftingRecipeS2CP)
    }

    fun `smithing trim description quota`() {
        val prefix = bytes("01 03 08 04 01 04 01 00 $a")
        val suffix = bytes("00 05 02 05 00 00 04 01")
        readBytes(session, prefix + quotaComponent(2096906) + suffix, ::CraftingRecipeS2CP)
        assertThrows(Throwable::class.java) { readBytes(session, prefix + quotaComponent(2096907) + suffix, ::CraftingRecipeS2CP) }
    }

    fun `ghost recipe item tags`() {
        val planks = "10 6D 69 6E 65 63 72 61 66 74 3A 70 6C 61 6E 6B 73"
        val missing = "11 6D 69 6E 65 63 72 61 66 74 3A 6D 69 73 73 69 6E 67"

        val display = readVector(session, "41 00 03 06 00 $planks 00 00", ::CraftingRecipeS2CP).display as StonecutterRecipeDisplay
        assertEquals((display.ingredient as TagSlotDisplay).tag.tag, "minecraft:planks")
        readVectorError(session, "41 00 03 06 00 $missing 00 00", ::CraftingRecipeS2CP)
        val empty = readVector(session, "41 00 03 06 01 00 00", ::CraftingRecipeS2CP).display as StonecutterRecipeDisplay
        assertEquals((empty.ingredient as TagSlotDisplay).tag.ids!!.size, 0)
    }

    fun `recipe book add`() {
        val packet = readVector(session, "4C 01 00 03 04 01 05 02 05 00 00 04 01 06 00 00 00 00", ::RecipeBookAddS2CP)
        val recipe = packet.recipes.single()
        assertEquals(recipe.groupId, 5)
        assertNull(recipe.ingredients)
        assertEquals(packet.replace, false)

        assertEquals(readVector(session, "4C 01 01 00 00 00 00 00 00 00 00 00", ::RecipeBookAddS2CP).recipes.single().groupId, null)
        assertEquals(readVector(session, "4C 01 01 00 00 00 00 06 00 00 00 00", ::RecipeBookAddS2CP).recipes.single().groupId, 5)
        assertEquals(readVector(session, "4C 01 01 00 00 00 00 05 00 00 00 00", ::RecipeBookAddS2CP).recipes.single().groupId, 4)

        val shaped = readVector(session, "4C 01 01 01 01 01 01 00 00 00 00 00 00 02 01", ::RecipeBookAddS2CP)
        assertEquals(shaped.recipes.single().flags, 2)
        assertTrue(shaped.replace)
        assertEquals((shaped.recipes.single().display as ShapedRecipeDisplay).ingredients.size, 1)

        val wrapped = readVector(session, "4C 01 01 01 80 80 04 80 80 04 00 00 00 00 00 00 00 00", ::RecipeBookAddS2CP)
        assertEquals((wrapped.recipes.single().display as ShapedRecipeDisplay).width, 65536)
        readVectorError(session, "4C 01 01 01 80 80 04 80 80 02 00 00 00 00 00 00 00 00", ::RecipeBookAddS2CP)
    }

    fun `update recipes`() {
        assertEquals(readVector(session, "89 01 01 $a 01 01 01 00 $b 05 02 05 00 00", ::RecipesS2CP).stonecutterRecipes.size, 1)
        readVector(session, "89 01 01 $a 01 01 01 03 01 02 05 02 05 00 00", ::RecipesS2CP)
        readVectorError(session, "89 01 01 $a 01 01 01 00 0C 6D 69 6E 65 63 72 61 66 74 3A 7A 7A 05 02 05 00 00", ::RecipesS2CP)
        readVectorError(session, "89 01 01 $a 01 01 01 01 05 02 05 00 00", ::RecipesS2CP)
        readVectorError(session, "89 01 01 $a 01 01 01 02 00 05 02 05 00 00", ::RecipesS2CP)

        val tagDisplay = readVector(session, "89 01 00 01 02 01 06 01", ::RecipesS2CP).stonecutterRecipes.single().result as TagSlotDisplay
        assertEquals(tagDisplay.tag.ids!!.size, 0)
        readVector(session, "89 01 00 01 02 01 06 02 00", ::RecipesS2CP)
    }

    fun `update recipes property sets`() {
        assertEquals(readVector(session, "89 01 00 00", ::RecipesS2CP).propertySets, emptyMap<String, Set<Int>>())

        val single = readVector(session, "89 01 01 $a 01 01 01 02 01 00", ::RecipesS2CP)
        assertEquals(single.propertySets, mapOf(ResourceLocation("minecraft", "a") to setOf(1)))
        assertEquals(single.stonecutterRecipes.size, 1)

        assertEquals(readVector(session, "89 01 01 $a 02 01 01 00", ::RecipesS2CP).propertySets.values.single(), setOf(1))
        assertEquals(readVector(session, "89 01 02 $a 01 01 $a 01 02 00", ::RecipesS2CP).propertySets.values.single(), setOf(2))
        readVectorError(session, "89 01 FF FF FF FF 0F", ::RecipesS2CP)
        readVectorError(session, "89 01 01 $a 01 FF FF FF FF 0F 00", ::RecipesS2CP)
        readVectorError(session, "89 01 01 $a 01 01 FF FF FF FF 0F 00", ::RecipesS2CP)
        readVectorError(session, "89 01 01 $a 01 FF FF 7F 00", ::RecipesS2CP)
    }

    fun `update recipes item holder sets`() {
        val planks = "10 6D 69 6E 65 63 72 61 66 74 3A 70 6C 61 6E 6B 73"

        readVectorError(session, "89 01 00 01 01 00", ::RecipesS2CP)
        readVectorError(session, "89 01 00 01 02 00 00", ::RecipesS2CP)
        assertEquals(readVector(session, "89 01 00 01 00 $planks 00", ::RecipesS2CP).stonecutterRecipes.single().ingredients.tag, "minecraft:planks")
        readVectorError(session, "89 01 00 01 FF FF FF FF 0F 00", ::RecipesS2CP)
    }

    fun `shaped recipe displays`() {
        readVectorError(session, "41 01 01 02 01 01 04 01 05 02 05 00 00 04 01", ::CraftingRecipeS2CP)
        readVector(session, "41 01 01 FF FF FF FF 0F FF FF FF FF 0F 01 04 01 05 02 05 00 00 04 01", ::CraftingRecipeS2CP)
        val wrapped = readVector(session, "41 01 01 80 80 04 80 80 04 00 05 02 05 00 00 04 01", ::CraftingRecipeS2CP)
        val display = wrapped.display as ShapedRecipeDisplay
        assertEquals(display.width, 65536)
        assertEquals(display.width * display.height, 0)
    }

    fun `update advancements`() {
        val reset = readVector(session, "86 01 01 01 $a 00 00 01 01 01 78 01 3F C0 00 00 C0 00 00 00 00 00 01", ::AdvancementsS2CP)
        val advancement = reset.advancements.single().second
        assertNull(advancement.display)
        assertEquals(advancement.requirements, listOf(listOf("x")))

        val display = readVector(session, "86 01 01 01 $a 00 01 ${text("T")} ${text("D")} 01 03 00 00 01 00 00 00 03 $b 01 01 01 78 01 3F C0 00 00 C0 00 00 00 00 00 01", ::AdvancementsS2CP)
            .advancements.single().second.display
        assertNotNull(display)
        assertEquals(display!!.icon.item, 1)
        assertEquals(display.icon.count, 3)
        assertEquals(display.frame, AdvancementFrames.CHALLENGE)
        assertEquals(display.background.toString(), "minecraft:b")
        assertEquals(display.position.x, 1.5f)
        assertEquals(display.position.y, -2.0f)

        val progress = readVector(session, "86 01 00 00 00 01 $a 02 01 78 01 00 00 00 00 00 00 03 E8 01 79 00 00", ::AdvancementsS2CP)
        assertEquals(progress.progress[ResourceLocation("minecraft", "a")], mapOf("x" to 1000L, "y" to null))

        val specDisplay = readVector(session, "86 01 00 01 $a 00 01 ${text("T")} ${text("D")} 01 01 00 00 01 00 00 00 03 $b 00 00 00 00 00 00 00 00 00 00 00 00 01", ::AdvancementsS2CP)
            .advancements.single().second.display!!
        assertEquals(specDisplay.icon.item, 1)
        assertEquals(specDisplay.icon.count, 1)
        assertEquals(specDisplay.frame, AdvancementFrames.CHALLENGE)
        assertEquals(specDisplay.background.toString(), "minecraft:b")

        readVectorError(session, "86 01 01 01 $a 00 01 ${text("T")} ${text("D")} 01 00 00 00 01 00 00 00 03 $b 01 01 01 78 01 3F C0 00 00 C0 00 00 00 00 00 01", ::AdvancementsS2CP)

        val replaced = readVector(session, "86 01 00 00 00 02 $a 01 01 78 01 00 00 00 00 00 00 03 E8 $a 01 01 79 00 00", ::AdvancementsS2CP)
        assertEquals(replaced.progress[ResourceLocation("minecraft", "a")], mapOf("y" to null))

        val criterion = readVector(session, "86 01 00 00 00 01 $a 02 01 78 01 00 00 00 00 00 00 03 E8 01 78 00 00", ::AdvancementsS2CP)
        assertEquals(criterion.progress[ResourceLocation("minecraft", "a")], mapOf("x" to null))
    }
}
