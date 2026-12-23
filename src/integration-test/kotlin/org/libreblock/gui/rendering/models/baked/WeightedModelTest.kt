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

package org.libreblock.gui.rendering.models.baked

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.models.baked.BakedModelTestUtil.createFaces
import org.libreblock.gui.rendering.models.baked.BakedModelTestUtil.createTextureManager
import org.libreblock.gui.rendering.models.block.BlockModel
import org.libreblock.gui.rendering.models.block.element.ModelElement
import org.libreblock.gui.rendering.models.block.state.apply.SingleBlockStateApply
import org.libreblock.gui.rendering.models.block.state.apply.WeightedBlockStateApply
import org.libreblock.gui.rendering.models.block.state.baked.BakedModel
import org.libreblock.gui.rendering.models.block.state.baked.cull.side.FaceProperties
import org.libreblock.gui.rendering.models.block.state.baked.cull.side.SideProperties
import org.libreblock.gui.rendering.models.block.state.render.WeightedBlockRender
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureRenderData
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.testng.Assert.assertEquals
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.*

@Test(groups = ["models"])
class WeightedModelTest {

    fun `evenly distributed weight`() {
        val model = WeightedBlockStateApply(listOf(
            WeightedBlockStateApply.WeightedApply(1, A),
            WeightedBlockStateApply.WeightedApply(1, B),
            WeightedBlockStateApply.WeightedApply(1, C),
            WeightedBlockStateApply.WeightedApply(1, D),
        ))

        val baked = model.loadAndBake()

        // rendering/terrain rules 8 to 10: one bounded draw below 4 (power of two: top 2 bits of a 31-bit draw) from the position seed
        baked.assert(BlockPosition(29, -61, 12), 1)
        baked.assert(BlockPosition(29, -61, 13), 3)
        baked.assert(BlockPosition(29, -61, 14), 3)
        baked.assert(BlockPosition(29, -61, 15), 2)
        baked.assert(BlockPosition(29, -61, 16), 4)
        baked.assert(BlockPosition(29, -61, 17), 4)

        baked.assert(BlockPosition(30, -61, 12), 4)
        baked.assert(BlockPosition(30, -61, 13), 2)
        baked.assert(BlockPosition(30, -61, 14), 2)
        baked.assert(BlockPosition(30, -61, 15), 4)
        baked.assert(BlockPosition(30, -61, 16), 1)
        baked.assert(BlockPosition(30, -61, 17), 3)

        baked.assert(BlockPosition(31, -61, 12), 3)
        baked.assert(BlockPosition(31, -61, 13), 2)
        baked.assert(BlockPosition(31, -61, 14), 4)
        baked.assert(BlockPosition(31, -61, 15), 3)
        baked.assert(BlockPosition(31, -61, 16), 3)
        baked.assert(BlockPosition(31, -61, 17), 2)

        baked.assert(BlockPosition(32, -61, 12), 4)
        baked.assert(BlockPosition(32, -61, 13), 3)
        baked.assert(BlockPosition(32, -61, 14), 1)
        baked.assert(BlockPosition(32, -61, 15), 2)
        baked.assert(BlockPosition(32, -61, 16), 3)
        baked.assert(BlockPosition(32, -61, 17), 2)

        baked.assert(BlockPosition(33, -61, 12), 4)
        baked.assert(BlockPosition(33, -61, 13), 1)
        baked.assert(BlockPosition(33, -61, 14), 3)
        baked.assert(BlockPosition(33, -61, 15), 4)
        baked.assert(BlockPosition(33, -61, 16), 3)
        baked.assert(BlockPosition(33, -61, 17), 1)
    }

    fun `empty model keeps its weight`() {
        for (scale in intArrayOf(1, 10)) {
            val model = WeightedBlockStateApply(listOf(
                WeightedBlockStateApply.WeightedApply(1 * scale, A),
                WeightedBlockStateApply.WeightedApply(2 * scale, EMPTY),
                WeightedBlockStateApply.WeightedApply(1 * scale, C),
            ))

            val baked = model.loadAndBake()
            assertEquals(baked.totalWeight, 4 * scale)

            for (x in 0 until 64) {
                val seed = BlockPosition(x, -61, 12).hash
                val expected = when (Random(seed).nextInt(4 * scale) / scale) {
                    0 -> 1
                    3 -> 3
                    else -> null
                }
                assertEquals(baked.getModel(Random(seed)).faces[0].firstOrNull()?.positions?.get(0)?.toInt(), expected, "at $x")
            }
        }
    }

    fun `only empty models`() {
        val model = WeightedBlockStateApply(listOf(WeightedBlockStateApply.WeightedApply(1, EMPTY), WeightedBlockStateApply.WeightedApply(1, EMPTY)))
        val textures = createTextureManager()
        model.load(textures)
        val baked = model.bake()!!
        for (x in 0 until 8) {
            val entry = baked.getModel(Random(BlockPosition(x, -61, 12).hash))
            assertTrue(entry.faces.all { it.isEmpty() })
            assertSame(entry.particle, textures.debugTexture)
        }
    }

    fun `side is only full if all entries have it`() {
        val full = SideProperties(arrayOf(FaceProperties(Vec2f(0.0f), Vec2f(1.0f), TextureTransparencies.OPAQUE)), TextureTransparencies.OPAQUE)

        assertSides(null, EMPTY, FULL)
        assertSides(null, FULL, EMPTY)
        assertSides(null, EMPTY, FULL, FULL)
        assertSides(null, FULL, EMPTY, FULL)
        assertSides(null, A, FULL)
        assertSides(full, FULL, FULL)
    }

    private fun assertSides(expected: SideProperties?, vararg models: SingleBlockStateApply) {
        val baked = WeightedBlockStateApply(models.map { WeightedBlockStateApply.WeightedApply(1, it) }).loadAndBake()
        for (direction in Directions) {
            assertEquals(baked.getProperties(direction), expected, "$direction of ${models.map { it.model.elements?.first()?.from }}")
        }
    }

    /**
     * Nothing is loaded or uploaded here, so the textures have neither render data (needed to transform the uv) nor a transparency, and no face could be baked.
     * Both are set to what an uploaded opaque texture has; they do not influence which entry is drawn.
     */
    private fun WeightedBlockStateApply.loadAndBake(): WeightedBlockRender {
        load(createTextureManager("block/test"))
        for (texture in models.flatMap { it.apply.model.loadedTextures.values }) {
            texture.renderData = DummyTextureRenderData
            texture.transparency = TextureTransparencies.OPAQUE
        }
        return bake()!!
    }

    private fun WeightedBlockRender.assert(position: BlockPosition, entry: Int) {
        val model = getModel(Random(position.hash))
        assertEquals(model.faces[0][0].positions[0].toInt(), entry)
    }


    private val EMPTY = SingleBlockStateApply(BlockModel(elements = null, textures = null))
    private val FULL = SingleBlockStateApply(BlockModel(elements = listOf(ModelElement(Vec3f(0.0f), Vec3f(1.0f), faces = createFaces())), textures = mapOf("test" to minecraft("block/test").texture())))
    private val A = SingleBlockStateApply(BlockModel(elements = listOf(ModelElement(Vec3f(1), Vec3f(10), faces = createFaces())), textures = mapOf("test" to minecraft("block/test").texture())))
    private val B = SingleBlockStateApply(BlockModel(elements = listOf(ModelElement(Vec3f(2), Vec3f(10), faces = createFaces())), textures = mapOf("test" to minecraft("block/test").texture())))
    private val C = SingleBlockStateApply(BlockModel(elements = listOf(ModelElement(Vec3f(3), Vec3f(10), faces = createFaces())), textures = mapOf("test" to minecraft("block/test").texture())))
    private val D = SingleBlockStateApply(BlockModel(elements = listOf(ModelElement(Vec3f(4), Vec3f(10), faces = createFaces())), textures = mapOf("test" to minecraft("block/test").texture())))

}
