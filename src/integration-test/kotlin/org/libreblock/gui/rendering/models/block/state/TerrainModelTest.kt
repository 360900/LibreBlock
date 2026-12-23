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

package org.libreblock.gui.rendering.models.block.state

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.RGBArray
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.models.BlockModelTest
import org.libreblock.gui.rendering.models.ModelTestUtil
import org.libreblock.gui.rendering.models.ModelTestUtil.bake
import org.libreblock.gui.rendering.models.ModelTestUtil.createAssets
import org.libreblock.gui.rendering.models.block.BlockModel
import org.libreblock.gui.rendering.models.block.element.ModelElement
import org.libreblock.gui.rendering.models.baked.BakedModelTestUtil.createTextureManager
import org.libreblock.gui.rendering.models.block.element.face.FaceUV
import org.libreblock.gui.rendering.models.block.element.face.ModelFace
import org.libreblock.gui.rendering.models.block.state.apply.BlockRotation
import org.libreblock.gui.rendering.models.block.state.apply.SingleBlockStateApply
import org.libreblock.gui.rendering.models.block.state.baked.BakedModel
import org.libreblock.gui.rendering.models.block.state.builder.BuiltModel
import org.libreblock.gui.rendering.models.block.state.builder.condition.PropertyCondition
import org.libreblock.gui.rendering.models.block.state.render.BlockRender
import org.libreblock.gui.rendering.models.block.state.render.WorldRenderProps
import org.libreblock.gui.rendering.system.base.texture.TextureManager
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.textures.TextureTestUtil.png
import org.libreblock.gui.rendering.textures.TextureTestUtil.prepare
import org.libreblock.gui.rendering.textures.TextureTestUtil.upload
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.libreblock.test.IT
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.*

/** Model resolution test vectors (rendering/terrain, Test vectors) */
@Test(groups = ["models"])
class TerrainModelTest {

    private fun load(files: Map<String, String>, name: String) = ModelTestUtil.createLoader().apply { createAssets(files) }.block.loadBlock(minecraft(name))!!

    fun `stone resolves through its parents`() {
        val model = load(BlockModelTest.FILES + mapOf("block/stone" to """{"parent":"block/cube_all","textures":{"all":"block/stone"}}"""), "block/stone")
        assertTrue(model.ambientOcclusion)
        val element = model.elements!!.single()
        assertEquals(element.from, Vec3f(0.0f))
        assertEquals(element.to, Vec3f(1.0f))
        assertEquals(element.faces.keys, Directions.VALUES.toSet())
        for ((direction, face) in element.faces) {
            assertEquals(face.cull, direction)
            assertEquals(face.tintIndex, -1)
            assertEquals(face.uv ?: ModelFace.fallbackUV(direction, element.from, element.to), FaceUV(0.0f, 0.0f, 1.0f, 1.0f))
            assertEquals(model.resolve(face.texture), minecraft("block/stone").texture())
        }
    }

    fun `model with a parent loop is not used`() {
        val loader = ModelTestUtil.createLoader()
        val assets = loader.createAssets(mapOf("block/a" to """{"parent":"block/b"}""", "block/b" to """{"parent":"block/a"}"""))
        assertNull(loader.block.loadBlock(minecraft("block/a")))
        assertNull(loader.block.loadBlock(minecraft("block/b")))
        // The null result is cached: fixing the files does not re-read them or log the loop again.
        assets.push(minecraft("models/block/a.json"), """{"elements":[]}""")
        assets.push(minecraft("models/block/b.json"), """{"elements":[]}""")
        assertNull(loader.block.loadBlock(minecraft("block/a")))
        assertNull(loader.block.loadBlock(minecraft("block/b")))
    }

    fun `grass block tint indices`() {
        val files = BlockModelTest.FILES + mapOf(
            "block/grass_block" to """{"parent":"block/block","textures":{"bottom":"block/dirt","top":"block/grass_block_top","side":"block/grass_block_side","overlay":"block/grass_block_side_overlay"},"elements":[
                {"from":[0,0,0],"to":[16,16,16],"faces":{"down":{"texture":"#bottom","cullface":"down"},"up":{"texture":"#top","cullface":"up","tintindex":0},"north":{"texture":"#side","cullface":"north"},"south":{"texture":"#side","cullface":"south"},"west":{"texture":"#side","cullface":"west"},"east":{"texture":"#side","cullface":"east"}}},
                {"from":[0,0,0],"to":[16,16,16],"faces":{"north":{"texture":"#overlay","tintindex":0,"cullface":"north"},"south":{"texture":"#overlay","tintindex":0,"cullface":"south"},"west":{"texture":"#overlay","tintindex":0,"cullface":"west"},"east":{"texture":"#overlay","tintindex":0,"cullface":"east"}}}
            ]}""",
        )
        val model = load(files, "block/grass_block")
        val baked = SingleBlockStateApply(model).bake(createTextureManager("block/dirt", "block/grass_block_top", "block/grass_block_side", "block/grass_block_side_overlay"))!!

        assertEquals(baked.faces[Directions.O_UP].map { it.tintIndex }, listOf(0))
        assertEquals(baked.faces[Directions.O_DOWN].map { it.tintIndex }, listOf(-1))
        for (direction in Directions.SIDES) {
            assertEquals(baked.faces[direction.ordinal].map { it.tintIndex }, listOf(-1, 0))
        }
    }

    fun `the texture of an element that leaves the block is not stretched`() {
        val model = load(mapOf("block/wide" to """{"textures":{"all":"block/dirt"},"elements":[{"from":[-10,0,0],"to":[26,16,16],"faces":{"south":{"texture":"#all"}}}]}"""), "block/wide")
        val faces = SingleBlockStateApply(model).bake(createTextureManager("block/dirt"))!!.faces[Directions.O_SOUTH]
        assertEquals(faces.minOf { face -> (0 until 4).minOf { face.positions[it * 3] } }, -0.625f)
        assertEquals(faces.maxOf { face -> (0 until 4).maxOf { face.positions[it * 3] } }, 1.625f)
        for (face in faces) {
            for (index in 0 until 4) assertEquals(face.uv.raw[index * 2], face.positions[index * 3].coerceIn(0.0f, 1.0f), 0.0001f)
        }
    }

    private fun stairs(json: String, properties: Map<String, String>): SingleBlockStateApply {
        val block = IT.REGISTRIES.block[minecraft("oak_stairs")]!!
        val loader = ModelTestUtil.createLoader()
        val assets = loader.createAssets(mapOf("block/oak_stairs" to "{}"))
        assets.push(minecraft("blockstates/oak_stairs.json"), json)
        val model = DirectBlockModel.deserialize(loader.block, block, assets.getOrNull(minecraft("blockstates/oak_stairs.json"))!!.readJsonObject())
        val parsed = properties.entries.associate { (key, value) -> PropertyCondition.property(block, key).let { it to PropertyCondition.parse(it, value) } }
        val state = block.states.first { state -> parsed.all { (property, value) -> state.properties[property] == value } }
        return model.choose(state.properties).unsafeCast()
    }

    fun `stairs variants`() {
        val json = """{"variants":{"facing=north,half=top,shape=straight":{"model":"block/oak_stairs","x":180,"y":270,"uvlock":true},"facing=east,half=bottom,shape=straight":{"model":"block/oak_stairs"}}}"""
        val top = stairs(json, mapOf("facing" to "north", "half" to "top", "shape" to "straight", "waterlogged" to "false"))
        assertEquals(top.rotation, BlockRotation(2, 3, 0))
        assertTrue(top.uvLock)
        val bottom = stairs(json, mapOf("facing" to "east", "half" to "bottom", "shape" to "straight", "waterlogged" to "false"))
        assertTrue(bottom.rotation.identity)
        assertFalse(bottom.uvLock)
    }

    private class Part(val draws: MutableList<Int>) : BlockRender {
        override fun render(props: WorldRenderProps, position: BlockPosition, state: BlockState, entity: BlockEntity?, tints: RGBArray?) = false
        override fun render(consumer: BlockVertexConsumer, state: BlockState, tints: RGBArray?, offset: Vec3f?, light: ByteArray?) = Unit
        override fun render(offset: Vec3f, consumer: BlockVertexConsumer, stack: ItemStack, tints: RGBArray?) = Unit
        override fun render(consumer: BlockVertexConsumer, state: BlockState, tints: RGBArray?, offset: Vec3f?, light: ByteArray?, random: Random?) {
            draws += random!!.nextInt(4)
        }
    }

    fun `multipart parts reseed with one 64-bit draw`() {
        val draws: MutableList<Int> = mutableListOf()
        val model = BuiltModel(arrayOf(Part(draws), Part(draws), Part(draws)))
        val seed = BlockPosition(12, 64, -7).hash
        model.render(object : BlockVertexConsumer {
            override fun addQuad(offset: Vec3f, positions: FloatArray, uv: PackedUVArray, texture: ShaderTexture, light: Int, tint: RGBColor, ao: IntArray) = Unit
        }, IT.REGISTRIES.block[minecraft("oak_fence")]!!.states.default, null, null, null, Random(seed))

        val v = Random(seed).nextLong()
        val expected = Random(v).nextInt(4)
        assertEquals(draws, listOf(expected, expected, expected))
    }

    private fun bake(to: Vec3f, faces: Map<Directions, String>): Pair<BakedModel, TextureManager> {
        val context = EntityRendererTestUtil.createContext()
        context.prepare(mapOf(minecraft("textures/block/stone.png") to png(16, 16, -1), minecraft("textures/item/stick.png") to png(16, 16, -1)), mutableMapOf())
        val model = BlockModel(
            elements = listOf(ModelElement(Vec3f.EMPTY, to, faces.mapValues { (direction, _) -> ModelFace("#${direction.name.lowercase()}", null, 0) })),
            textures = faces.entries.associate { (direction, texture) -> direction.name.lowercase() to minecraft(texture) },
        )
        val apply = SingleBlockStateApply(model)
        apply.load(context.textures)
        context.upload()
        return Pair(apply.bake()!!, context.textures)
    }

    private fun bakeNorthFace(texture: String) = bake(Vec3f(1.0f, 1.0f, 0.5f), mapOf(Directions.NORTH to texture))

    fun `unknown texture keeps the geometry with the missing sprite`() {
        val (baked, textures) = bakeNorthFace("textures/entity/pig/pig.png")
        assertEquals(baked.faces.sumOf { it.size }, 1)
        assertTrue(baked.faces.flatten().single().texture === textures.debugTexture)
    }

    fun `model using an items atlas texture becomes the missing model`() {
        val (baked, textures) = bakeNorthFace("item/stick")
        assertEquals(baked.faces.sumOf { it.size }, 6)
        assertTrue(baked.faces.flatten().all { it.texture === textures.debugTexture })
    }

    fun `items atlas texture on a face a flat element never bakes keeps the model`() {
        val (baked, textures) = bake(Vec3f(1.0f, 1.0f, 0.0f), mapOf(Directions.NORTH to "block/stone", Directions.EAST to "item/stick"))
        assertEquals(baked.faces.sumOf { it.size }, 1)
        val face = baked.faces.flatten().single()
        assertEquals(face.direction, Directions.NORTH)
        assertTrue(face.texture !== textures.debugTexture)
    }

}
