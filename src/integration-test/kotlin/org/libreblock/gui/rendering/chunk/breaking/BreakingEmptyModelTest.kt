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

package org.libreblock.gui.rendering.chunk.breaking

import de.bixilon.kutil.enums.inline.IntInlineSet
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.models.block.state.baked.BakedFace
import org.libreblock.gui.rendering.models.block.state.baked.BakedModel
import org.libreblock.gui.rendering.models.block.state.baked.Shades
import org.libreblock.gui.rendering.models.block.state.render.BlockRender
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.util.mesh.uv.array.UnpackedUVArray
import org.libreblock.test.IT
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

/** Chests, banners and skulls draw their cracks on the block entity model; their block model has no quads. */
@Test(groups = ["rendering"])
class BreakingEmptyModelTest {

    private fun parts(render: BlockRender?): Int {
        val renderer = BlockBreakRenderer::class.java.allocate()
        BlockBreakRenderer::class.java.getDeclaredField("context").apply { isAccessible = true }.set(renderer, EntityRendererTestUtil.createContext())
        val state = BlockState(IT.REGISTRIES.block[minecraft("chest")]!!, emptyMap(), IntInlineSet()).apply { model = render }
        val build = BlockBreakRenderer::class.java.declaredMethods.single { it.name.startsWith("build") && it.parameterCount == 7 }.apply { isAccessible = true }
        val position = BlockPosition(1, 2, 3).raw
        val instance = build.invoke(renderer, position, state, Unit, true, emptyList<Any>(), position, false)
        return (instance.javaClass.getDeclaredField("parts").apply { isAccessible = true }.get(instance) as List<*>).size
    }

    private fun model(faces: Int) = BakedModel(
        Array(Directions.SIZE) { side -> Array(faces) { BakedFace(FloatArray(12), UnpackedUVArray(FloatArray(8)), Shades.UP, -1, Directions[side], Texture::class.java.allocate(), transparency = TextureTransparencies.OPAQUE) } },
        arrayOfNulls(Directions.SIZE), null, null,
    )

    fun `a model without quads bakes no mesh`() {
        assertEquals(parts(model(0)), 0)
    }

    fun `a missing model bakes no mesh`() {
        assertEquals(parts(null), 0)
    }

    fun `a model with quads bakes one mesh`() {
        assertEquals(parts(model(1)), 1)
    }
}
