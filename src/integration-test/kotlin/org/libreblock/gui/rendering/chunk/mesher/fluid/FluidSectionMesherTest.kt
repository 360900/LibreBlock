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

package org.libreblock.gui.rendering.chunk.mesher.fluid

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.exception.Broken
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.settings.BlockSettings
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.blocks.types.fluid.FluidHolder
import org.libreblock.data.registries.fluid.Fluid
import org.libreblock.data.registries.fluid.FluidStates.fluidContent
import org.libreblock.data.registries.fluid.fluids.PixLyzerFluid
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.Colors
import org.libreblock.data.text.formatting.color.RGBArray
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.chunk.ChunkSection
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.camera.Camera
import org.libreblock.gui.rendering.chunk.entities.renderer.sign.SignBlockEntityRenderer
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.chunk.mesh.ChunkMeshesBuilder
import org.libreblock.gui.rendering.chunk.mesh.cache.ChunkMeshCache
import org.libreblock.gui.rendering.chunk.mesh.details.ChunkMeshDetails
import org.libreblock.gui.rendering.chunk.mesher.SolidSectionMesher
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtilTest.Companion.STONE
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtilTest.Companion.WATER
import org.libreblock.gui.rendering.chunk.mesher.fluid.FluidCornerHeightUtilTest.Companion.water
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.models.baked.BakedModelTestUtil
import org.libreblock.gui.rendering.models.block.state.render.BlockRender
import org.libreblock.gui.rendering.models.block.state.render.WorldRenderProps
import org.libreblock.gui.rendering.models.fluid.FluidModel
import org.libreblock.gui.rendering.models.fluid.fluids.MissingFluidModel
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureLoader
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureRenderData
import org.libreblock.gui.rendering.textures.TextureTestUtil.prepare
import org.libreblock.gui.rendering.textures.TextureTestUtil.upload
import org.libreblock.gui.rendering.tint.TintManager
import org.libreblock.gui.rendering.tint.TintProvider
import org.libreblock.gui.rendering.tint.tints.fluid.WaterTintProvider
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.libreblock.modding.event.master.EventMaster
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.protocol.versions.TestVersions
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertThrows
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.concurrent.Executors

/** Section fluid meshing (fluid/client-rendering rules 3 to 23) from the mesher threads, which share one mesher. */
@Test(groups = ["mesher"], dependsOnGroups = ["block", "fluid"])
class FluidSectionMesherTest {

    private class Model(texture: Texture, override val tint: TintProvider? = null, override val overlay: Texture? = texture) : FluidModel {
        override val still = texture
        override val flowing = texture
        override fun load(context: RenderContext) = Unit
    }

    private fun context(session: PlaySession): RenderContext {
        val context = RenderContext::class.java.allocate()
        context::events.forceSet(EventMaster())
        context::session.forceSet(session)
        context::system.forceSet(DummyRenderSystem(context))
        context::camera.forceSet(Camera(context))
        context::tints.forceSet(TintManager(context))
        return context
    }

    private fun texture(): Texture {
        val manager = BakedModelTestUtil.createTextureManager("block/test")
        return manager.static.create(minecraft("block/test")).apply { this::loader.forceSet(DummyTextureLoader); load(RenderContext::class.java.allocate()); renderData = DummyTextureRenderData; transparency = TextureTransparencies.OPAQUE }
    }

    /** Face records and their baked quads of the fluids of [section] */
    private fun SolidSectionMesher.faces(context: RenderContext, section: ChunkSection): List<List<Int>> {
        val builder = ChunkMeshesBuilder(context, section, ChunkMeshDetails.ALL)
        mesh(section, ChunkMeshCache(context), section.chunk.neighbours, section.neighbours, builder)
        val mesh = builder.opaque
        val faces = List(mesh.size) { mesh.face(it).toList() } + List(mesh.unique) { mesh.quad(it).toList() }
        builder.drop()
        return faces
    }

    fun `mesher threads sharing one mesher get the faces of a single thread`() {
        val session = SessionTestUtil.createSession(worldSize = 1)
        for (x in 0 until 16) for (z in 0 until 16) {
            session.world[BlockPosition(x, 0, z)] = STONE
            for (y in 1 until 6) session.world[BlockPosition(x, y, z)] = water((x * 3 + y + z) % 8)
        }
        val context = context(session)
        val fluid = session.registries.fluid[WaterFluid.Companion]!!
        val previous = fluid.model
        fluid.model = Model(texture())
        val pool = Executors.newFixedThreadPool(8)
        try {
            val mesher = SolidSectionMesher(context)
            val section = session.world.chunks[0, 0]!!.sections[0]!!
            val expected = mesher.faces(context, section)
            assertTrue(expected.size > 16 * 16 * 5)
            val results = List(32) { pool.submit<List<List<Int>>> { mesher.faces(context, section) } }
            for (result in results) assertEquals(result.get(), expected)
        } finally {
            pool.shutdownNow()
            fluid.model = previous
        }
    }

    fun `mesher threads sharing one mesher get the falling columns and curtains of a single thread`() {
        val session = SessionTestUtil.createSession(worldSize = 1)
        for (y in 0 until 16) for (x in 2 until 14) session.world[BlockPosition(x, y, 8)] = STONE
        for (x in 3 until 13 step 3) for (z in intArrayOf(3, 9)) {
            session.world[BlockPosition(x, 15, z)] = WATER
            for (y in 0 until 15) session.world[BlockPosition(x, y, z)] = water(8)
        }
        val context = context(session)
        val fluid = session.registries.fluid[WaterFluid.Companion]!!
        val previous = fluid.model
        fluid.model = Model(texture())
        val pool = Executors.newFixedThreadPool(8)
        try {
            val mesher = SolidSectionMesher(context)
            val section = session.world.chunks[0, 0]!!.sections[0]!!
            val expected = mesher.faces(context, section)
            assertTrue(expected.size > 100)
            val results = List(64) { pool.submit<List<List<Int>>> { mesher.faces(context, section) } }
            for (result in results) assertEquals(result.get(), expected)
        } finally {
            pool.shutdownNow()
            fluid.model = previous
        }
    }

    fun `interrupted build of a section of only liquids stops`() {
        val session = SessionTestUtil.createSession(worldSize = 1)
        for (x in 0 until 16) for (y in 0 until 4) for (z in 0 until 16) session.world[BlockPosition(x, y, z)] = WATER
        val context = context(session)
        val fluid = session.registries.fluid[WaterFluid.Companion]!!
        val previous = fluid.model
        fluid.model = Model(texture())
        val section = session.world.chunks[0, 0]!!.sections[0]!!
        val builder = ChunkMeshesBuilder(context, section, ChunkMeshDetails.ALL)
        try {
            val mesher = SolidSectionMesher(context)
            val complete = mesher.faces(context, section).size
            Thread.currentThread().interrupt()
            assertThrows(InterruptedException::class.java) { mesher.mesh(section, ChunkMeshCache(context), section.chunk.neighbours, section.neighbours, builder) }
            assertFalse(Thread.currentThread().isInterrupted)
            assertTrue(builder.opaque.size + builder.opaque.unique < complete)
        } finally {
            Thread.interrupted()
            builder.drop()
            fluid.model = previous
        }
    }

    fun `fluid of a waterlogged block is meshed before its block model even with a sent fluid count of 0`() {
        val session = SessionTestUtil.createSession(worldSize = 1)
        val block = object : Block(libreblock("waterlogged_test"), BlockSettings(TestVersions.TEST, null)) {}
        val state = BlockState(block, emptyMap(), BlockStateFlags.of(block) + BlockStateFlags.WATERLOGGED)
        var before = -1
        state.model = object : BlockRender {
            override fun render(gui: GUIRenderer, offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?, size: Vec2f, stack: ItemStack, tints: RGBArray?) = Broken()
            override fun render(consumer: BlockVertexConsumer, state: BlockState, tints: RGBArray?, offset: Vec3f?, light: ByteArray?) = Broken()
            override fun render(offset: Vec3f, consumer: BlockVertexConsumer, stack: ItemStack, tints: RGBArray?) = Broken()
            override fun render(props: WorldRenderProps, position: BlockPosition, state: BlockState, entity: BlockEntity?, tints: RGBArray?): Boolean {
                val mesh = (props.mesh as ChunkMeshesBuilder).opaque
                before = mesh.size + mesh.unique
                mesh.add(Vec3f.EMPTY, FloatArray(12), PackedUVArray(), 0, IntArray(4), 0, IntArray(4))
                return true
            }
        }
        session.world[BlockPosition(5, 5, 5)] = state
        val section = session.world.chunks[0, 0]!!.sections[0]!!
        section.blocks.overrideCounts(1, 0)
        val context = context(session)
        val fluid = session.registries.fluid[WaterFluid.Companion]!!
        val previous = fluid.model
        fluid.model = Model(texture())
        try {
            val faces = SolidSectionMesher(context).faces(context, section)
            assertTrue(before > 0)
            assertTrue(faces.size > before)
        } finally {
            fluid.model = previous
        }
    }

    /** A block model that adds one face and records its position. */
    private fun body(drawn: MutableList<BlockPosition>) = object : BlockRender {
        override fun render(gui: GUIRenderer, offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?, size: Vec2f, stack: ItemStack, tints: RGBArray?) = Broken()
        override fun render(consumer: BlockVertexConsumer, state: BlockState, tints: RGBArray?, offset: Vec3f?, light: ByteArray?) = Broken()
        override fun render(offset: Vec3f, consumer: BlockVertexConsumer, stack: ItemStack, tints: RGBArray?) = Broken()
        override fun render(props: WorldRenderProps, position: BlockPosition, state: BlockState, entity: BlockEntity?, tints: RGBArray?): Boolean {
            (props.mesh as ChunkMeshesBuilder).opaque.add(Vec3f.EMPTY, FloatArray(12), PackedUVArray(), 0, IntArray(4), 0, IntArray(4))
            drawn += position
            return true
        }
    }

    /** The positions whose block model is meshed when [name] has a model with elements, and the number of faces. */
    private fun meshed(name: String, waterlogged: Boolean, sign: Boolean = false): Pair<List<BlockPosition>, Int> {
        val session = SessionTestUtil.createSession(worldSize = 1)
        val block = session.registries.block[minecraft(name)]!!
        val state = if (waterlogged) block.states.default.withProperties(BlockProperties.WATERLOGGED to true) else block.states.default
        val context = context(session)
        val fluid = session.registries.fluid[WaterFluid.Companion]!!
        val previous = Triple(fluid.model, block.model, state.model)
        val drawn = ArrayList<BlockPosition>()
        try {
            fluid.model = Model(texture())
            block.model = if (sign) SignBlockEntityRenderer(context) else null
            state.model = body(drawn)
            session.world[BlockPosition(5, 5, 5)] = state
            val section = session.world.chunks[0, 0]!!.sections[0]!!
            val builder = ChunkMeshesBuilder(context, section, ChunkMeshDetails.ALL - ChunkMeshDetails.ENTITIES)
            SolidSectionMesher(context).mesh(section, ChunkMeshCache(context), section.chunk.neighbours, section.neighbours, builder)
            val faces = builder.opaque.size
            builder.drop()
            return Pair(drawn, faces)
        } finally {
            fluid.model = previous.first
            block.model = previous.second
            state.model = previous.third
        }
    }

    fun `sign bodies are meshed with and without water`() {
        val (dry, dryFaces) = meshed("oak_sign", waterlogged = false, sign = true)
        assertEquals(dry, listOf(BlockPosition(5, 5, 5)))
        assertEquals(dryFaces, 1)
        val (wet, wetFaces) = meshed("oak_sign", waterlogged = true, sign = true)
        assertEquals(wet, listOf(BlockPosition(5, 5, 5)))
        assertTrue(wetFaces > 1)
    }

    fun `chest models with elements are meshed, models of invisible blocks are not`() {
        for (name in listOf("chest", "ender_chest", "conduit", "decorated_pot")) assertEquals(meshed(name, waterlogged = false).first, listOf(BlockPosition(5, 5, 5)), name)
        for (name in listOf("barrier", "light", "structure_void", "end_portal", "end_gateway", "moving_piston")) assertEquals(meshed(name, waterlogged = false).first, emptyList<BlockPosition>(), name)
    }

    fun `fluid other than water or lava is meshed through the missing fluid model`() {
        val session = SessionTestUtil.createSession(worldSize = 1)
        val fluid = PixLyzerFluid(libreblock("test_fluid"))
        session.registries.fluid[fluid.identifier] = fluid
        val block = object : Block(libreblock("test_fluid"), BlockSettings(TestVersions.TEST, null)), FluidHolder {
            override val fluid: Fluid = fluid
        }
        val state = BlockState(block, emptyMap(), BlockStateFlags.of(block))
        assertFalse(state.fluidContent.empty)
        session.world[BlockPosition(5, 5, 5)] = state
        val context = EntityRendererTestUtil.createContext(session)
        context::tints.forceSet(TintManager(context))
        context.prepare(mapOf(), mutableMapOf())
        context.models.fluids.load(SimpleLatch(0))
        context.upload()
        assertTrue(fluid.model is MissingFluidModel)
        val section = session.world.chunks[0, 0]!!.sections[0]!!
        assertTrue(SolidSectionMesher(context).faces(context, section).isNotEmpty())
    }

    fun `fluid without any eligible face samples no tint`() {
        val session = SessionTestUtil.createSession(worldSize = 1)
        for (x in 4..6) for (y in 4..6) for (z in 4..6) session.world[BlockPosition(x, y, z)] = WATER
        val context = context(session)
        val sampled = HashSet<BlockPosition>()
        val tint = object : TintProvider by WaterTintProvider {
            override fun getFluidTint(biome: Biome?, position: BlockPosition): RGBColor {
                sampled += position
                return Colors.WHITE_RGB
            }
        }
        val fluid = session.registries.fluid[WaterFluid.Companion]!!
        val previous = fluid.model
        fluid.model = Model(texture(), tint)
        try {
            val section = session.world.chunks[0, 0]!!.sections[0]!!
            val builder = ChunkMeshesBuilder(context, section, ChunkMeshDetails.ALL - ChunkMeshDetails.BIOME_SAMPLING)
            SolidSectionMesher(context).mesh(section, ChunkMeshCache(context), section.chunk.neighbours, section.neighbours, builder)
            builder.drop()
            assertFalse(BlockPosition(5, 5, 5) in sampled)
            assertEquals(sampled.size, 26)
        } finally {
            fluid.model = previous
        }
    }
}
