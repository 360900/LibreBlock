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

import de.bixilon.kutil.unsafe.UnsafeUtil
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.camera.arm.ArmRenderer

class ItemSwapSpecTest {
    private fun blankContext(): RenderContext = UnsafeUtil.UNSAFE.allocateInstance(RenderContext::class.java) as RenderContext

    @Test
    fun `hand animation on swap reads the definition property`() {
        val models = ItemModels(blankContext())
        val definitions = ItemModels::class.java.getDeclaredField("definitions").apply { isAccessible = true }.get(models) as MutableMap<ResourceLocation, ItemDefinition>
        definitions[minecraft("instant")] = ItemDefinition(ItemModelNode.Empty, handAnimationOnSwap = false)
        definitions[minecraft("animated")] = ItemDefinition(ItemModelNode.Empty)
        val instant = ItemTestUtil.stack("instant", components = mapOf(ItemStackComponents.ITEM_MODEL to "minecraft:instant"))
        val animated = ItemTestUtil.stack("animated", components = mapOf(ItemStackComponents.ITEM_MODEL to "minecraft:animated"))
        assertFalse(models.handAnimationOnSwap(instant))
        assertTrue(models.handAnimationOnSwap(animated))
        assertTrue(models.handAnimationOnSwap(null))
    }

    @Test
    fun `swap animation scale comes from the resolved item model`() {
        val models = ItemModels(blankContext())
        val definitions = ItemModels::class.java.getDeclaredField("definitions").apply { isAccessible = true }.get(models) as MutableMap<ResourceLocation, ItemDefinition>
        definitions[minecraft("scaled")] = ItemDefinition(ItemModelNode.Empty, swapAnimationScale = 2.0f)
        val scaled = ItemTestUtil.stack("scaled", components = mapOf(ItemStackComponents.ITEM_MODEL to "minecraft:scaled"))
        assertEquals(2.0f, models.swapAnimationScale(scaled))
        assertEquals(2.0f, ArmRenderer.swapScale(models, scaled))
        val spear = ItemStack(ItemTestUtil.item("wooden_spear"))
        assertEquals(1.95f, ArmRenderer.swapScale(null, spear))
        assertEquals(1.0f, ArmRenderer.swapScale(null, ItemStack(ItemTestUtil.item("stick"))))
    }
}
