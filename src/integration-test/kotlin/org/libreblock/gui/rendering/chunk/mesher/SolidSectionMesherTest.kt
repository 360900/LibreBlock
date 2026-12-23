/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.chunk.mesher

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.exception.Broken
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.EndPortalBlockEntity
import org.libreblock.data.registries.blocks.settings.BlockSettings
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.blocks.types.entity.BlockWithEntity
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.formatting.color.RGBArray
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.text.formatting.color.RGBColor.Companion.rgb
import org.libreblock.data.world.chunk.light.engine.LightLayer
import org.libreblock.data.world.chunk.light.engine.LightStorage
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.InSectionPosition
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.camera.Camera
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderer
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.chunk.mesh.ChunkMeshes
import org.libreblock.gui.rendering.chunk.mesh.ChunkMeshesBuilder
import org.libreblock.gui.rendering.chunk.mesh.cache.ChunkMeshCache
import org.libreblock.gui.rendering.chunk.mesh.details.ChunkMeshDetails
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.models.block.state.baked.cull.side.FaceProperties
import org.libreblock.gui.rendering.models.block.state.baked.cull.side.SideProperties
import org.libreblock.gui.rendering.models.block.state.render.BlockRender
import org.libreblock.gui.rendering.models.block.state.render.WorldRenderProps
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.tint.TintManager
import org.libreblock.gui.rendering.tint.TintedBlock
import org.libreblock.gui.rendering.tint.tints.StaticTintProvider
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.protocol.versions.TestVersions
import org.libreblock.test.IT
import org.libreblock.test.ITUtil.allocate
import org.libreblock.modding.event.master.EventMaster
import org.testng.Assert.assertEquals
import org.testng.Assert.assertSame
import org.testng.annotations.Test
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.chunk.mesh.TerrainPacking
import org.libreblock.gui.rendering.chunk.mesh.types.ChunkMeshTypes
import org.libreblock.gui.rendering.models.baked.BakedModelTestUtil
import org.libreblock.gui.rendering.models.block.state.baked.BakedFace
import org.libreblock.gui.rendering.models.block.state.baked.BakedModel
import org.libreblock.gui.rendering.models.block.state.baked.Shades
import org.libreblock.gui.rendering.models.util.CuboidUtil
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureLoader
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureRenderData
import org.libreblock.gui.rendering.util.mesh.uv.array.UnpackedUVArray

@Test(groups = ["mesher"], dependsOnGroups = ["rendering", "block"])
class SolidSectionMesherTest {

    private fun createContext(session: PlaySession): RenderContext {
        val context = RenderContext::class.java.allocate()
        context::events.forceSet(EventMaster())
        context::session.forceSet(session)
        context::system.forceSet(DummyRenderSystem(context))
        context::camera.forceSet(Camera(context))
        context::tints.forceSet(TintManager(context))


        return context
    }

    private fun createSession(blocks: Map<BlockPosition, BlockState?>): PlaySession {
        val session = SessionTestUtil.createSession(worldSize = 2)
        for ((position, block) in blocks) {
            session.world[position] = block!!
        }

        return session
    }

    private fun PlaySession.mesh(): ChunkMeshes? {
        val context = createContext(this)
        val mesher = SolidSectionMesher(context)

        val chunk = world.chunks[0, 0]!!
        val section = chunk.sections[0]!!
        val meshes = ChunkMeshesBuilder(context, section, ChunkMeshDetails.ALL + ChunkMeshDetails.CULL_FULL_OPAQUE)

        mesher.mesh(section, ChunkMeshCache(context), chunk.neighbours, section.neighbours, meshes)

        return meshes.build(SectionPosition.of(chunk.position, 0))
    }


    private fun mesh(blocks: Map<BlockPosition, BlockState?>): ChunkMeshes? {
        val session = createSession(blocks)

        return session.mesh()
    }

    fun `test simple stone block`() {
        val queue = TestQueue()
        val stone = queue.fullOpaque()
        val meshes = mesh(mapOf(BlockPosition(2, 2, 2) to stone))!!

        queue.assert(
            TestQueue.RenderedBlock(BlockPosition(2, 2, 2), stone),
        )

        assertEquals(meshes.min, InSectionPosition(2, 2, 2))
        assertEquals(meshes.max, InSectionPosition(2, 2, 2))
    }

    fun `only model render shapes mesh resource pack models`() {
        val session = createSession(emptyMap())
        val section = session.world.chunks[0, 0]!!.sections.create(0)!!
        val queue = TestQueue()
        val model = TestModel(queue, null)
        val invisible = listOf("barrier", "light", "structure_void", "moving_piston", "end_gateway", "bubble_column")
        val visible = listOf("stone", "oak_sign", "chest", "ender_chest", "conduit", "decorated_pot")
        val blocks = (invisible + visible).mapIndexed { x, id ->
            val position = BlockPosition(x + 1, 2, 2)
            val block = object : Block(minecraft(id), BlockSettings(TestVersions.TEST, null)) {}
            val state = BlockState(block, emptyMap(), BlockStateFlags.of(block)).apply { this.model = model }
            section.blocks[position.inSectionPosition] = state
            TestQueue.RenderedBlock(position, state)
        }
        val portalPosition = BlockPosition(14, 2, 2)
        val portal = object : Block(minecraft("end_portal"), BlockSettings(TestVersions.TEST, null)) {}
        portal.model = model
        val state = BlockState(portal, emptyMap(), BlockStateFlags.of(portal))
        val portalEntity = EndPortalBlockEntity(session, portalPosition, state)
        section.blocks[portalPosition.inSectionPosition] = state
        section.entities[portalPosition.inSectionPosition] = portalEntity

        val meshes = session.mesh()!!

        queue.assert(*blocks.drop(invisible.size).toTypedArray())
        assertSame(meshes.entities!!.single().entity, portalEntity)
    }

    fun `tinted and untinted block`() {
        val queue = TestQueue()
        val untinted = queue.fullOpaque()
        val tinted = queue.tinted()
        mesh(mapOf(
            BlockPosition(2, 2, 2) to untinted,
            BlockPosition(2, 3, 2) to tinted,
        ))

        queue.assert(
            TestQueue.RenderedBlock(BlockPosition(2, 2, 2), untinted),
            TestQueue.RenderedBlock(BlockPosition(2, 3, 2), tinted, 0x123456.rgb()),
        )
    }

    /** rendering/terrain rule 39 */
    fun `identical baked quads are stored once per layer mesh`() {
        val block = block(7)
        val state = BlockState(block, emptyMap(), BlockStateFlags.of(block) + BlockStateFlags.FULL_OPAQUE)
        state.model = cube()
        val blocks = HashMap<BlockPosition, BlockState?>()
        for (x in 0 until 16) for (y in 0 until 4) for (z in 0 until 16) blocks[BlockPosition(x, y, z)] = state

        val mesh = mesh(blocks)!!.meshes[ChunkMeshTypes.OPAQUE]!!

        assertEquals(mesh.faces, 16 * 16 * 2 + 4 * 16 * 4)
        assertEquals((mesh.buffer.texels - mesh.quads) / TerrainPacking.QUAD_TEXELS, 6)
    }

    private fun cube(): BakedModel {
        val manager = BakedModelTestUtil.createTextureManager("block/test")
        val texture = manager.static.create(minecraft("block/test")).apply { this::loader.forceSet(DummyTextureLoader); load(RenderContext::class.java.allocate()); renderData = DummyTextureRenderData; transparency = TextureTransparencies.OPAQUE }
        val faces = Array(Directions.SIZE) { arrayOf(BakedFace(CuboidUtil.positions(Directions[it], Vec3f.EMPTY, Vec3f(1.0f)), UnpackedUVArray(floatArrayOf(0f, 0f, 0f, 1f, 1f, 1f, 1f, 0f)), Shades.UP, -1, Directions[it], texture, direction = Directions[it])) }
        return BakedModel(faces, arrayOfNulls(Directions.SIZE), null, null)
    }

    fun `test 2 stone block in extreme directions`() {
        val queue = TestQueue()
        val stone = queue.fullOpaque()
        val meshes = mesh(mapOf(
            BlockPosition(0, 0, 0) to stone,
            BlockPosition(15, 15, 15) to stone,
        ))!!

        queue.assert(
            TestQueue.RenderedBlock(BlockPosition(0, 0, 0), stone),
            TestQueue.RenderedBlock(BlockPosition(15, 15, 15), stone),
        )

        assertEquals(meshes.min, InSectionPosition(0, 0, 0))
        assertEquals(meshes.max, InSectionPosition(15, 15, 15))
        assertEquals(meshes.entities, null)
    }

    fun `optimize out when all neighbour blocks are full opaque`() {
        val queue = TestQueue()
        val stone = queue.fullOpaqueFlagged()
        val small = queue.nonTouching()
        mesh(mapOf(
            BlockPosition(2, 1, 2) to stone,
            BlockPosition(2, 3, 2) to stone,
            BlockPosition(2, 2, 1) to stone,
            BlockPosition(2, 2, 3) to stone,
            BlockPosition(1, 2, 2) to stone,
            BlockPosition(3, 2, 2) to stone,

            BlockPosition(2, 2, 2) to small,
        ))

        queue.assert(
            TestQueue.RenderedBlock(BlockPosition(2, 1, 2), stone),
            TestQueue.RenderedBlock(BlockPosition(2, 3, 2), stone),
            TestQueue.RenderedBlock(BlockPosition(2, 2, 1), stone),
            TestQueue.RenderedBlock(BlockPosition(2, 2, 3), stone),
            TestQueue.RenderedBlock(BlockPosition(1, 2, 2), stone),
            TestQueue.RenderedBlock(BlockPosition(3, 2, 2), stone),
        )
    }

    fun `render stub block entity`() {
        val queue = TestQueue()
        val entity = queue.blockEntity()
        val stone = queue.fullOpaque()
        val meshes = mesh(mapOf(
            BlockPosition(2, 2, 2) to entity,
            BlockPosition(2, 5, 2) to stone,
        ))!!

        queue.assert(
            TestQueue.RenderedBlock(BlockPosition(2, 5, 2), stone),
        )
        queue.assert(
            TestQueue.RenderedEntity(BlockPosition(2, 2, 2), entity),
        )
        assertEquals(meshes.entities?.size, 1)
    }

    fun `optimize out block entity if all neighbour blocks are full opaque`() {
        val queue = TestQueue()
        val opaque = queue.fullOpaqueFlagged()
        val entity = queue.blockEntity()
        mesh(mapOf(
            BlockPosition(2, 1, 2) to opaque,
            BlockPosition(2, 3, 2) to opaque,
            BlockPosition(2, 2, 1) to opaque,
            BlockPosition(2, 2, 3) to opaque,
            BlockPosition(1, 2, 2) to opaque,
            BlockPosition(3, 2, 2) to opaque,

            BlockPosition(2, 2, 2) to entity,
        ))

        queue.assert(
            TestQueue.RenderedBlock(BlockPosition(2, 1, 2), opaque),
            TestQueue.RenderedBlock(BlockPosition(2, 3, 2), opaque),
            TestQueue.RenderedBlock(BlockPosition(2, 2, 1), opaque),
            TestQueue.RenderedBlock(BlockPosition(2, 2, 3), opaque),
            TestQueue.RenderedBlock(BlockPosition(1, 2, 2), opaque),
            TestQueue.RenderedBlock(BlockPosition(3, 2, 2), opaque),
        )
        assertEquals(queue.entities.size, 0)
    }

    fun `not optimize out block entity if one neighbour blocks is not full opaque`() {
        val queue = TestQueue()
        val opaque = queue.fullOpaqueFlagged(1)
        val small = queue.nonTouching(1)
        mesh(mapOf(
            BlockPosition(2, 1, 2) to opaque,
            BlockPosition(2, 3, 2) to opaque,
            BlockPosition(1, 2, 2) to opaque,
            BlockPosition(3, 2, 2) to opaque,
            BlockPosition(2, 2, 1) to opaque,
            BlockPosition(2, 2, 3) to small,

            BlockPosition(2, 2, 2) to opaque,
        ))

        queue.assert(
            TestQueue.RenderedBlock(BlockPosition(2, 1, 2), opaque),
            TestQueue.RenderedBlock(BlockPosition(2, 3, 2), opaque),
            TestQueue.RenderedBlock(BlockPosition(2, 2, 1), opaque),
            TestQueue.RenderedBlock(BlockPosition(2, 2, 3), small),
            TestQueue.RenderedBlock(BlockPosition(1, 2, 2), opaque),
            TestQueue.RenderedBlock(BlockPosition(3, 2, 2), opaque),

            TestQueue.RenderedBlock(BlockPosition(2, 2, 2), opaque),
        )
        assertEquals(queue.entities.size, 0)
    }

    fun `render meshed`() {
        val queue = TestQueue()
        val entity = queue.blockEntity()
        val stone = queue.fullOpaque()
        mesh(mapOf(
            BlockPosition(2, 2, 2) to entity,
            BlockPosition(2, 5, 2) to stone,
        ))

        queue.assert(
            TestQueue.RenderedBlock(BlockPosition(2, 5, 2), stone),
        )
        queue.assert(
            TestQueue.RenderedEntity(BlockPosition(2, 2, 2), entity),
        )
    }

    fun `render meshed only`() {
        val queue = TestQueue()
        val entity = queue.meshedOnlyEntity()
        val stone = queue.fullOpaque()
        mesh(mapOf(
            BlockPosition(2, 2, 2) to entity,
            BlockPosition(2, 5, 2) to stone,
        ))

        queue.assert(
            TestQueue.RenderedBlock(BlockPosition(2, 5, 2), stone),
        )
        queue.assert(
            TestQueue.RenderedEntity(BlockPosition(2, 2, 2), entity, true),
        )
    }

    fun `simple light`() {
        val queue = TestQueue()
        val stone = queue.lighted()
        val session = createSession(emptyMap())
        session.world.dimension = DimensionProperties()
        session.world[BlockPosition(6, 7, 9)] = stone
        val block = LightLayer()
        block[InSectionPosition(6, 6, 9).index] = 1
        block[InSectionPosition(6, 8, 9).index] = 2
        block[InSectionPosition(6, 7, 8).index] = 3
        block[InSectionPosition(6, 7, 10).index] = 4
        block[InSectionPosition(5, 7, 9).index] = 5
        block[InSectionPosition(7, 7, 9).index] = 6

        block[InSectionPosition(6, 7, 9).index] = 7
        val light = session.world.light
        light.block.published[LightStorage.key(0, 0, 0)] = block
        light.sky.published[LightStorage.key(0, 0, 0)] = LightLayer()
        light.sky.publishedTops[LightStorage.column(0, 0)] = 1

        session.mesh()
    }

    fun `neighbours are correctly set`() {
        val queue = TestQueue()
        val blocks = Array(6) { queue.nonTouching(it) }
        mesh(mapOf(
            BlockPosition(2, 1, 2) to blocks[0],
            BlockPosition(2, 3, 2) to blocks[1],
            BlockPosition(2, 2, 1) to blocks[2],
            BlockPosition(2, 2, 3) to blocks[3],
            BlockPosition(1, 2, 2) to blocks[4],
            BlockPosition(3, 2, 2) to blocks[5],

            BlockPosition(2, 2, 2) to queue.neighbours(blocks),
        ))

        assertEquals(queue.blocks.size, 7)
    }
    /*
    @Test
    fun benchmark() {
        LibreBlockSIT.setup()
        RenderTestLoader().init()
        val session = SessionTestUtil.createSession(worldSize = 2)
        val context = createContext(session)
        val mesher = SolidSectionMesher(context)
        
        val chunk = session.world.chunks[0,0]!!
        val section = chunk.getOrPut(2,false)!!
        
        val random = Random(12L.murmur64())
        val block = session.registries.block[StoneBlock.Block]!!.states.default
        for(index in 0 until ChunkSize.BLOCKS_PER_SECTION) {
            if(!random.nextBoolean()) continue
            section.blocks[index] = block
        }
        
        println("Starting")

       val time = measureTime {
            for (i in 0 until 30_000) {
                val meshes = ChunkMeshes(context, chunk.chunkPosition, 2, true)

                mesher.mesh(chunk.chunkPosition, 2, chunk, section, chunk.neighbours.get()!!, section.neighbours!!, meshes)
                
                meshes.unload()
            }
        }
        println("Took: ${time.format()}")
    }
     */

    // TODO: test sign block entity rendering
    // TODO: test skylight (w/ heightmap), fast bedrock, camera offset, block random offset

    class TestQueue {
        val blocks: MutableSet<RenderedBlock> = mutableSetOf()
        val entities: MutableSet<RenderedEntity> = mutableSetOf()


        fun assert(vararg blocks: RenderedBlock) {
            assertEquals(this.blocks, blocks.toSet())
        }

        fun assert(vararg entities: RenderedEntity) {
            assertEquals(this.entities, entities.toSet())
        }

        data class RenderedBlock(
            val position: BlockPosition,
            val block: BlockState,
            val tint: RGBColor? = null,
        )

        data class RenderedEntity(
            val position: BlockPosition,
            val block: BlockState,
            val meshed: Boolean = false,
        )
    }

    fun block(index: Int = 0): Block = object : Block(libreblock("test$index"), BlockSettings(TestVersions.TEST, null)) {
    }

    fun TestQueue.fullOpaque(index: Int = 0): BlockState {
        val block = block(index)
        val state = BlockState(block, emptyMap(), BlockStateFlags.of(block))
        state.model = TestModel(this, SideProperties(arrayOf(FaceProperties(Vec2f.EMPTY, Vec2f(1.0f), TextureTransparencies.OPAQUE)), TextureTransparencies.OPAQUE))

        return state
    }

    fun TestQueue.fullOpaqueFlagged(index: Int = 0): BlockState {
        val block = block(index)
        val state = BlockState(block, emptyMap(), BlockStateFlags.of(block) + BlockStateFlags.FULL_OPAQUE)
        state.model = TestModel(this, SideProperties(arrayOf(FaceProperties(Vec2f.EMPTY, Vec2f(1.0f), TextureTransparencies.OPAQUE)), TextureTransparencies.OPAQUE))

        return state
    }

    fun TestQueue.nonTouching(index: Int = 0): BlockState {
        val block = block(index)
        val state = BlockState(block, emptyMap(), BlockStateFlags.of(block))
        state.model = TestModel(this, null)

        return state
    }

    fun TestQueue.tinted(): BlockState {
        val block = object : Block(libreblock("test3"), BlockSettings.of(IT.VERSION, IT.REGISTRIES, emptyMap())), TintedBlock {
            override val tintProvider = StaticTintProvider(0x123456.rgb())
        }
        val state = BlockState(block, emptyMap(), BlockStateFlags.of(block))
        state.model = TestModel(this, null)

        return state
    }

    fun TestQueue.lighted(required: IntArray = IntArray(7) { it + 1 }): BlockState {
        val block = object : Block(libreblock("testdroelf"), BlockSettings.of(IT.VERSION, IT.REGISTRIES, emptyMap())) {
        }
        val state = BlockState(block, emptyMap(), BlockStateFlags.of(block))
        state.model = object : TestModel(this, null) {
            override fun render(props: WorldRenderProps, position: BlockPosition, state: BlockState, entity: BlockEntity?, tints: RGBArray?): Boolean {
                assertEquals(props.light.size, 7)
                for ((index, entry) in props.light.withIndex()) {
                    assertEquals(required[index], entry.toInt() and 0xFF)
                }
                return super.render(props, position, state, entity, tints)
            }
        }

        return state
    }

    fun TestQueue.neighbours(required: Array<BlockState>): BlockState {
        val block = object : Block(libreblock("testdroelfe"), BlockSettings.of(IT.VERSION, IT.REGISTRIES, emptyMap())) {
        }
        val state = BlockState(block, emptyMap(), BlockStateFlags.of(block))
        state.model = object : TestModel(this, null) {
            override fun render(props: WorldRenderProps, position: BlockPosition, state: BlockState, entity: BlockEntity?, tints: RGBArray?): Boolean {
                assertEquals(props.neighbours.size, 6)
                for ((index, entry) in props.neighbours.withIndex()) {
                    assertEquals(required[index], entry)
                }
                return super.render(props, position, state, entity, tints)
            }
        }

        return state
    }

    fun TestQueue.blockEntity(): BlockState {
        val block = object : Block(libreblock("test2"), BlockSettings(TestVersions.TEST, null)), BlockWithEntity<BlockEntity> {
            private inner class ABlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state) {

                override fun createRenderer(context: RenderContext) = object : BlockEntityRenderer {
                    override val entity get() = this@ABlockEntity

                    init {
                        entities.add(TestQueue.RenderedEntity(position, state, false)).let { if (!it) throw IllegalArgumentException("Twice!!!") }
                    }

                    override fun draw() = Broken()
                    override fun drop() = Broken()
                    override fun load() = Broken()
                    override fun unload() = Broken()
                }
            }

            override fun createBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) = ABlockEntity(session, position, state)
        }
        val state = BlockState(block, emptyMap(), BlockStateFlags.of(block))

        return state
    }

    fun TestQueue.meshedOnlyEntity(): BlockState {
        val block = object : Block(libreblock("test4"), BlockSettings.of(IT.VERSION, IT.REGISTRIES, emptyMap())), BlockWithEntity<BlockEntity> {
            override fun createBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) = object : BlockEntity(session, position, state) {
            }

            init {
                this.model = object : BlockRender {

                    override fun render(props: WorldRenderProps, position: BlockPosition, state: BlockState, entity: BlockEntity?, tints: RGBArray?): Boolean {
                        entities.add(TestQueue.RenderedEntity(position, state, true)).let { if (!it) throw IllegalArgumentException("Twice!!!") }

                        return true
                    }

                    override fun render(gui: GUIRenderer, offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?, size: Vec2f, stack: ItemStack, tints: RGBArray?) = Broken()
                    override fun render(consumer: BlockVertexConsumer, state: BlockState, tints: RGBArray?, offset: Vec3f?, light: ByteArray?) = Broken()
                    override fun render(offset: Vec3f, consumer: BlockVertexConsumer, stack: ItemStack, tints: RGBArray?) = Broken()
                }
            }

        }
        val state = BlockState(block, emptyMap(), BlockStateFlags.of(block))

        return state
    }

    private open class TestModel(val queue: TestQueue, val properties: SideProperties?) : BlockRender {

        override fun render(gui: GUIRenderer, offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?, size: Vec2f, stack: ItemStack, tints: RGBArray?) = Broken()
        override fun render(consumer: BlockVertexConsumer, state: BlockState, tints: RGBArray?, offset: Vec3f?, light: ByteArray?) = Broken()
        override fun render(offset: Vec3f, consumer: BlockVertexConsumer, stack: ItemStack, tints: RGBArray?) = Broken()

        override fun getProperties(direction: Directions) = this.properties

        override fun render(props: WorldRenderProps, position: BlockPosition, state: BlockState, entity: BlockEntity?, tints: RGBArray?): Boolean {
            (props.mesh as ChunkMeshesBuilder).opaque.add(Vec3f.EMPTY, FloatArray(12), PackedUVArray(), 0, IntArray(4), 0, IntArray(4))
            queue.blocks.add(TestQueue.RenderedBlock(position, state, tints?.getOrNull(0))).let { if (!it) throw IllegalArgumentException("Twice!!!") }
            return true
        }
    }
}
