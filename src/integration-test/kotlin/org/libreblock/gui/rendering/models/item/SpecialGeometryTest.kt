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

import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.Item
import org.libreblock.gui.rendering.chunk.entities.model.SpecialModel
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.textures.TextureTestUtil.png
import org.libreblock.gui.rendering.textures.TextureTestUtil.prepare
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["rendering"])
class SpecialGeometryTest {
    private val bell = minecraft("textures/entity/bell/bell_body.png")
    private val stack = ItemStack(object : Item(minecraft("bell")) {})

    /** A model whose texture is not there yet has no geometry: it must not be kept past the upload. */
    fun `the geometry follows the textures and the model`() {
        val context = EntityRendererTestUtil.createContext()
        context.prepare(mapOf(bell to png(16, 16, -1)), emptyMap())
        val models = context.models.item.models
        fun extents(model: SpecialModel, type: String = "bell") = models.specialExtents(minecraft(type), emptyMap(), stack, model)
        val before = extents(SpecialModel.Bell)
        assertSame(extents(SpecialModel.Bell), before)
        assertEquals(before.size, 0)

        context.textures.static.create(bell)
        context.textures.static.uploadLate()
        val after = extents(SpecialModel.Bell)
        assertTrue(after.isNotEmpty())
        assertSame(extents(SpecialModel.Bell), after)
        assertEquals(after, ItemStackDrawer.specialExtents(context, minecraft("bell"), emptyMap(), stack, SpecialModel.Bell))

        val half = SpecialModel.Book(0.5f, 0.0f, 0.0f)
        val open = SpecialModel.Book(1.0f, 0.0f, 0.0f)
        assertNotSame(extents(half, "book"), extents(open, "book"))
    }
}
