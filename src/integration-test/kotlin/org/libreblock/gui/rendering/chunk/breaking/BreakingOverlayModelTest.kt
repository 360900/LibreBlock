/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.chunk.breaking

import de.bixilon.kutil.enums.inline.IntInlineSet
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.models.block.state.baked.BakedFace
import org.libreblock.gui.rendering.models.block.state.baked.BakedModel
import org.libreblock.gui.rendering.models.block.state.baked.Shades
import org.libreblock.gui.rendering.models.block.state.render.WeightedBlockRender
import org.libreblock.gui.rendering.models.block.state.render.WeightedBlockRender.WeightedEntry
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.util.mesh.uv.array.UnpackedUVArray
import org.libreblock.test.IT
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

/** The model translucency flag covers every weighted entry, not just the rendered one. */
@Test(groups = ["rendering"])
class BreakingOverlayModelTest {

    private fun model(transparency: TextureTransparencies) = BakedModel(
        Array(Directions.SIZE) { side ->
            arrayOf(BakedFace(FloatArray(12), UnpackedUVArray(FloatArray(8)), Shades.UP, -1, Directions[side], Texture::class.java.allocate(), transparency = transparency))
        },
        arrayOfNulls(Directions.SIZE), null, null,
    )

    private fun state(render: WeightedBlockRender): BlockState {
        val block = IT.REGISTRIES.block[minecraft("stone")]!!
        return BlockState(block, emptyMap(), IntInlineSet()).apply { model = render }
    }

    fun `weighted model is translucent when any entry is translucent`() {
        val opaque = model(TextureTransparencies.OPAQUE)
        val translucent = model(TextureTransparencies.TRANSLUCENT)
        val mixed = WeightedBlockRender(arrayOf(WeightedEntry(3, opaque), WeightedEntry(1, translucent)), 4)
        val onlyOpaque = WeightedBlockRender(arrayOf(WeightedEntry(1, opaque)), 1)

        assertTrue(BreakingOverlayLogic.translucent(state(mixed)))
        assertFalse(BreakingOverlayLogic.translucent(state(onlyOpaque)))
    }

    fun `model is translucent from its directional faces even when culled groups are empty`() {
        val opaque = BakedFace(FloatArray(12), UnpackedUVArray(FloatArray(8)), Shades.UP, -1, Directions.UP, Texture::class.java.allocate(), transparency = TextureTransparencies.OPAQUE)
        val translucent = BakedFace(FloatArray(12), UnpackedUVArray(FloatArray(8)), Shades.UP, -1, Directions.UP, Texture::class.java.allocate(), transparency = TextureTransparencies.TRANSLUCENT)
        val faces = Array(Directions.SIZE) { side -> if (side == Directions.UP.ordinal) arrayOf(translucent) else arrayOf(opaque) }
        val baked = BakedModel(faces, arrayOfNulls(Directions.SIZE), null, null, quads = emptyArray())

        assertTrue(baked.translucent)
    }
}
