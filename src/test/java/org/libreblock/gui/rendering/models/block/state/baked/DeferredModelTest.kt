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

package org.libreblock.gui.rendering.models.block.state.baked

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.libreblock.data.direction.Directions
import org.libreblock.gui.rendering.models.block.state.apply.BlockStateApply
import org.libreblock.gui.rendering.models.block.state.builder.BuilderApply
import org.libreblock.gui.rendering.models.block.state.builder.BuiltModel
import org.libreblock.gui.rendering.models.block.state.render.BlockRender
import org.libreblock.gui.rendering.models.block.state.render.WeightedBlockRender
import org.libreblock.gui.rendering.system.base.texture.TextureManager

class DeferredModelTest {
    private var baked = 0
    private val geometry = BakedModel.Geometry(Array(Directions.SIZE) { emptyArray() }, arrayOfNulls(Directions.SIZE), BakedModel.group(emptyArray()))
    private fun deferred() = BakedModel(null, null, true) { baked++; geometry }

    private class Apply(private val render: BlockRender) : BlockStateApply {
        override fun load(textures: TextureManager) = Unit
        override fun bake() = render
    }

    @Test
    fun `a large model is baked when its faces are needed`() {
        val model = deferred()
        assertEquals(0, baked)
        assertSame(geometry.faces, model.faces)
        assertSame(geometry.culled, model.culled)
        assertFalse(model.translucent)
        assertEquals(1, baked)
    }

    @Test
    fun `what combines large models does not bake them either`() {
        val weighted = WeightedBlockRender(arrayOf(WeightedBlockRender.WeightedEntry(1, deferred()), WeightedBlockRender.WeightedEntry(2, deferred())), 3)
        val parts = BuilderApply(listOf(Apply(deferred()), Apply(deferred()))).bake() as BakedModel
        val built = BuiltModel(arrayOf(weighted, parts))
        assertEquals(0, baked)
        assertTrue(parts.deferred)
        assertEquals(2 * BakedModel.GROUPS, parts.culled.size)
        assertEquals(2, baked)
        assertFalse(built.translucent)
        assertEquals(4, baked)
    }
}
