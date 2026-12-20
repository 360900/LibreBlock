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

package org.libreblock.gui.rendering.models

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.models.ModelTestUtil.bake
import org.libreblock.gui.rendering.models.ModelTestUtil.block
import org.libreblock.gui.rendering.models.ModelTestUtil.createAssets
import org.libreblock.gui.rendering.models.ModelTestUtil.createLoader
import org.libreblock.gui.rendering.models.baked.BakedModelTestUtil.assertFace
import org.libreblock.gui.rendering.models.baked.BakedModelTestUtil.createTextureManager
import org.libreblock.gui.rendering.models.block.BlockModel
import org.libreblock.gui.rendering.models.block.element.ModelElement
import org.libreblock.gui.rendering.models.block.element.face.FaceUV
import org.libreblock.gui.rendering.models.block.element.face.ModelFace
import org.libreblock.gui.rendering.models.block.element.face.ModelFace.Companion.fallbackUV
import org.libreblock.gui.rendering.models.block.state.apply.SingleBlockStateApply
import org.libreblock.gui.rendering.models.raw.display.DisplayPositions
import org.libreblock.gui.rendering.models.raw.display.ModelDisplay
import org.libreblock.gui.rendering.models.raw.light.GUILights
import org.libreblock.gui.rendering.util.vec.vec3.Vec3fUtil.rad
import org.libreblock.data.registries.dimension.CardinalLight
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.mesh.ChunkMeshesBuilder
import org.libreblock.gui.rendering.chunk.mesh.TerrainMeshBuilder
import org.libreblock.gui.rendering.chunk.mesher.light.TerrainLightAccess
import org.libreblock.gui.rendering.chunk.mesher.light.TerrainLighting
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureLoader
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureRenderData
import org.libreblock.test.IT
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.annotations.Test

@Test(groups = ["models"])
class BlockModelTest {


    private fun loadModel(json: String, files: Map<String, String> = emptyMap()): BlockModel {
        val loader = createLoader()
        val assets = loader.createAssets(files)
        assets.push(libreblock("models/block/named.json"), json)


        return loader.block.loadBlock(libreblock("block/named"))!!
    }

    fun emptyModel() {
        val json = """{}"""

        val model = loadModel(json)

        assertEquals(model, BlockModel(GUILights.SIDE, null, null, null, true))
    }

    fun basicModel() {
        val json = """{"gui_light":"front", "ambientocclusion":false}"""

        val model = loadModel(json)

        assertEquals(model, BlockModel(GUILights.FRONT, null, null, null, false))
    }

    fun cubeAll() {
        val model = loadModel(CUBE_ALL, FILES)

        assertEquals(model, CUBE_ALL_MODEL)
    }

    fun fallbackUV1() {
        val start = Vec3f(0)
        val end = Vec3f(1)

        assertEquals(fallbackUV(Directions.DOWN, start, end), FaceUV(0, 0, 16, 16))
        assertEquals(fallbackUV(Directions.UP, start, end), FaceUV(0, 0, 16, 16))
        assertEquals(fallbackUV(Directions.NORTH, start, end), FaceUV(0, 0, 16, 16))
        assertEquals(fallbackUV(Directions.SOUTH, start, end), FaceUV(0, 0, 16, 16))
        assertEquals(fallbackUV(Directions.WEST, start, end), FaceUV(0, 0, 16, 16))
        assertEquals(fallbackUV(Directions.EAST, start, end), FaceUV(0, 0, 16, 16))
    }

    fun fallbackUV2() {
        val start = Vec3f(block(1, 2, 3))
        val end = Vec3f(block(13, 14, 15))

        assertEquals(fallbackUV(Directions.DOWN, start, end), FaceUV(1, 1, 13, 13))
        assertEquals(fallbackUV(Directions.UP, start, end), FaceUV(1, 3, 13, 15))
        assertEquals(fallbackUV(Directions.NORTH, start, end), FaceUV(3, 2, 15, 14))
        assertEquals(fallbackUV(Directions.SOUTH, start, end), FaceUV(1, 2, 13, 14))
        assertEquals(fallbackUV(Directions.WEST, start, end), FaceUV(3, 2, 15, 14))
        assertEquals(fallbackUV(Directions.EAST, start, end), FaceUV(1, 2, 13, 14))
    }

    fun `fallback uv of a lower half north face`() {
        assertEquals(fallbackUV(Directions.NORTH, Vec3f(block(0, 0, 0)), Vec3f(block(16, 8, 16))), FaceUV(0, 8, 16, 16))
    }

    fun fallbackUV3() {
        val start = Vec3f(block(5, 3, 1))
        val end = Vec3f(block(15, 13, 11))

        assertEquals(fallbackUV(Directions.DOWN, start, end), FaceUV(5, 5, 15, 15))
        assertEquals(fallbackUV(Directions.UP, start, end), FaceUV(5, 1, 15, 11))
        assertEquals(fallbackUV(Directions.NORTH, start, end), FaceUV(1, 3, 11, 13))
        assertEquals(fallbackUV(Directions.SOUTH, start, end), FaceUV(5, 3, 15, 13))
        assertEquals(fallbackUV(Directions.WEST, start, end), FaceUV(1, 3, 11, 13))
        assertEquals(fallbackUV(Directions.EAST, start, end), FaceUV(5, 3, 15, 13))
    }

    fun spriteTexture() {
        val model = loadModel("""{"textures":{"particle":{"sprite":"block/stone"}}}""")

        assertEquals(minecraft("textures/block/stone.png"), model.textures?.get("particle"))
    }

    fun `elements have no shade key, directional shade always applies`() {
        val model = loadModel("""{"textures":{"test":"block/test"},"elements":[{"from":[0,0,0],"to":[16,16,16],"shade":false,"faces":{"north":{"texture":"#test"}}}]}""")
        val baked = SingleBlockStateApply(model).bake(createTextureManager("block/test"))!!

        baked.assertFace(Directions.NORTH, shade = 0.8f)

        // the emitted terrain quad: flat light, open on every side, north directional shade 0.8 × 255 = 204 at every corner
        val face = baked.faces[Directions.NORTH.ordinal].single()
        face.texture.apply { this::loader.forceSet(DummyTextureLoader); load(RenderContext::class.java.allocate()); renderData = DummyTextureRenderData; transparency = TextureTransparencies.OPAQUE }
        val stone = IT.REGISTRIES.block[minecraft("stone")]!!.states.default
        val lighting = TerrainLighting(object : TerrainLightAccess {
            override fun state(x: Int, y: Int, z: Int) = if (x == 0 && y == 0 && z == 0) stone else null
            override fun light(x: Int, y: Int, z: Int) = if (state(x, y, z) == null) 0xF0 else 0x00
        }, CardinalLight.DEFAULT)
        lighting.begin(stone, BlockPosition(0, 0, 0), false)
        val mesh = ChunkMeshesBuilder::class.java.allocate()
        mesh::opaque.forceSet(TerrainMeshBuilder(RenderContext::class.java.allocate(), SectionPosition(0, 0, 0)))
        face.render(Vec3f.EMPTY, mesh, null, lighting, TextureTransparencies.OPAQUE, IntArray(4), IntArray(4))
        assertEquals(mesh.opaque.face(0)[2], 204 or (204 shl 8) or (204 shl 16) or (204 shl 24))
    }

    fun `texture references are followed after the child slots are merged`() {
        val model = loadModel("""{"parent":"block/chain","textures":{"all":"block/dirt","side":"block/stone"}}""", mapOf("block/chain" to """{"textures":{"all":"block/sand","side":"#all","down":"#side","up":"#all"}}"""))

        assertEquals(model.resolve("#down"), minecraft("textures/block/stone.png"))
        assertEquals(model.resolve("#up"), minecraft("textures/block/dirt.png"))
    }

    fun unknownDisplayPosition() {
        val model = loadModel("""{"display":{"on_shelf":{},"future_position":{}}}""")

        assertEquals(setOf(DisplayPositions.ON_SHELF), model.display?.keys)
    }

    fun fallbackUV4() {
        val model = loadModel("""{"textures":{"a":"a:b"},"elements":[{"from":[2,3,4],"to":[15,14,13],"faces":{"down": {"texture":"#a"},"up":{"texture":"#a"},"north":{"texture":"#a"},"south":{"texture":"#a"},"west": {"texture":"#a"},"east": {"texture":"#a"}}}]}""")

        val faces = model.elements?.firstOrNull()?.faces ?: throw NullPointerException("no models?")
        //  assertEquals(faces[Directions.DOWN]?.uv, FaceUV(5, 5, 15, 15))
        //   assertEquals(faces[Directions.UP]?.uv, FaceUV(4, 13, 15, 2))
        //    assertEquals(faces[Directions.NORTH]?.uv, FaceUV(1, 3, 11, 13))
        //    assertEquals(faces[Directions.SOUTH]?.uv, FaceUV(5, 3, 15, 13))
        //    assertEquals(faces[Directions.WEST]?.uv, FaceUV(1, 3, 11, 13))
        //    assertEquals(faces[Directions.EAST]?.uv, FaceUV(5, 3, 15, 13))
    }

    companion object {
        const val BLOCK = """{"gui_light":"side","display":{"gui":{"rotation":[30,225,0],"translation":[0,0,0],"scale":[0.625,0.625,0.625]},"ground":{"rotation":[0,0,0],"translation":[0,3,0],"scale":[0.25,0.25,0.25]},"fixed":{"rotation":[0,0,0],"translation":[0,0,0],"scale":[0.5,0.5,0.5]},"thirdperson_righthand":{"rotation":[75,45,0],"translation":[0,2.5,0],"scale":[0.375,0.375,0.375]},"firstperson_righthand":{"rotation":[0,45,0],"translation":[0,0,0],"scale":[0.4,0.4,0.4]},"firstperson_lefthand":{"rotation":[0,225,0],"translation":[0,0,0],"scale":[0.4,0.4,0.4]}}}"""
        const val CUBE = """{"parent":"block/block","elements":[{"from":[0,0,0],"to":[16,16,16],"faces":{"down":{"texture":"#down","cullface":"down"},"up":{"texture":"#up","cullface":"up"},"north":{"texture":"#north","cullface":"north"},"south":{"texture":"#south","cullface":"south"},"west":{"texture":"#west","cullface":"west"},"east":{"texture":"#east","cullface":"east"}}}]}"""
        const val CUBE_ALL = """{"parent":"block/cube","textures":{"particle":"#all","down":"#all","up":"#all","north":"#all","east":"#all","south":"#all","west":"#all"}}"""

        val FILES = mapOf(
            "block/cube_all" to CUBE_ALL,
            "block/cube" to CUBE,
            "block/block" to BLOCK,
        )

        val CUBE_ALL_MODEL: BlockModel by lazy {
            BlockModel(
                GUILights.SIDE,
                display = mapOf(
                    DisplayPositions.GUI to ModelDisplay(
                        rotation = Vec3f(30, 225, 0).rad,
                        translation = Vec3f(0, 0, 0),
                        scale = Vec3f(0.625f, 0.625f, 0.625f),
                    ),
                    DisplayPositions.GROUND to ModelDisplay(
                        rotation = Vec3f(0, 0, 0),
                        translation = Vec3f(0f, 3f / 16.0f, 0f),
                        scale = Vec3f(0.25f, 0.25f, 0.25f),
                    ),
                    DisplayPositions.FIXED to ModelDisplay(
                        rotation = Vec3f(0, 0, 0),
                        translation = Vec3f(0, 0, 0),
                        scale = Vec3f(0.5f, 0.5f, 0.5f),
                    ),
                    DisplayPositions.THIRD_PERSON_RIGHT_HAND to ModelDisplay(
                        rotation = Vec3f(75, 45, 0).rad,
                        translation = Vec3f(0f, 2.5f / 16.0f, 0f),
                        scale = Vec3f(0.375f, 0.375f, 0.375f),
                    ),
                    DisplayPositions.THIRD_PERSON_LEFT_HAND to ModelDisplay(
                        rotation = Vec3f(75, 45, 0).rad,
                        translation = Vec3f(0f, 2.5f / 16.0f, 0f),
                        scale = Vec3f(0.375f, 0.375f, 0.375f),
                    ),
                    DisplayPositions.FIRST_PERSON_RIGHT_HAND to ModelDisplay(
                        rotation = Vec3f(0, 45, 0).rad,
                        translation = Vec3f(0, 0, 0),
                        scale = Vec3f(0.40f, 0.40f, 0.40f),
                    ),
                    DisplayPositions.FIRST_PERSON_LEFT_HAND to ModelDisplay(
                        rotation = Vec3f(0, 225, 0).rad,
                        translation = Vec3f(0, 0, 0),
                        scale = Vec3f(0.40f, 0.40f, 0.40f),
                    )
                ),
                elements = listOf(ModelElement(
                    from = Vec3f(0, 0, 0),
                    to = Vec3f(1, 1, 1),
                    faces = mapOf(
                        Directions.DOWN to ModelFace("#down", null, 0, -1, Directions.DOWN),
                        Directions.UP to ModelFace("#up", null, 0, -1, Directions.UP),
                        Directions.NORTH to ModelFace("#north", null, 0, -1, Directions.NORTH),
                        Directions.SOUTH to ModelFace("#south", null, 0, -1, Directions.SOUTH),
                        Directions.WEST to ModelFace("#west", null, 0, -1, Directions.WEST),
                        Directions.EAST to ModelFace("#east", null, 0, -1, Directions.EAST),
                    ),
                    rotation = null,
                )),
                textures = mapOf(
                    "particle" to "all",
                    "down" to "all",
                    "up" to "all",
                    "north" to "all",
                    "east" to "all",
                    "south" to "all",
                    "west" to "all"
                ),
                ambientOcclusion = true,
                slots = mapOf(
                    "particle" to BlockModel.Slot("all", false),
                    "down" to BlockModel.Slot("all", false),
                    "up" to BlockModel.Slot("all", false),
                    "north" to BlockModel.Slot("all", false),
                    "east" to BlockModel.Slot("all", false),
                    "south" to BlockModel.Slot("all", false),
                    "west" to BlockModel.Slot("all", false),
                ),
            )
        }
    }
}
