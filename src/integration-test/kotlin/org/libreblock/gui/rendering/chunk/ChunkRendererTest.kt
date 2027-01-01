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

package org.libreblock.gui.rendering.chunk

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.cast.CastUtil.unsafeNull
import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.enums.inline.IntInlineSet
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.field
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.reflection.ReflectionUtil.getFieldOrNull
import de.bixilon.kutil.time.TimeUtil.sleep
import kotlin.math.abs
import kotlin.time.Duration.Companion.milliseconds
import org.libreblock.assets.minecraft.MinecraftPackFormat.packFormat
import org.libreblock.assets.pack.PackMemoryError
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.camera.SessionCamera
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.accounts.types.test.TestAccount
import org.libreblock.data.debug.DebugSubscriber
import org.libreblock.data.entities.EntityRenderInfo
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.block.BeaconBlockEntity
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.container.storage.StorageBlockEntity
import org.libreblock.data.entities.block.sign.SignBlockEntity
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataDelegate
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.player.local.HealthCondition
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.player.tab.TabList
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.TestBlockStates
import org.libreblock.data.registries.blocks.types.fluid.FluidBlock
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.effects.attributes.EntityAttributes
import org.libreblock.data.registries.fluid.fluids.WaterFluid
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.registry.RegistryItem
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.world.World
import org.libreblock.data.world.chunk.ChunkSection
import org.libreblock.data.world.chunk.ChunkSize
import org.libreblock.data.world.chunk.chunk.ChunkData
import org.libreblock.data.world.chunk.light.LightData
import org.libreblock.data.world.chunk.light.engine.LongSet
import org.libreblock.data.world.chunk.update.SectionMarkEvent
import org.libreblock.data.world.chunk.update.WorldUpdateEvent
import org.libreblock.data.world.chunk.update.block.SingleBlockUpdate
import org.libreblock.data.world.chunk.update.chunk.ChunkUnloadUpdate
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.InSectionPosition
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderLoader.reloadShaders
import org.libreblock.gui.rendering.RenderTestUtil.setRenderingCurrent
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.RenderingStates
import org.libreblock.gui.rendering.camera.Camera
import org.libreblock.gui.rendering.camera.CameraUtil
import org.libreblock.gui.rendering.camera.MatrixHandler
import org.libreblock.gui.rendering.camera.WorldOffset
import org.libreblock.gui.rendering.camera.frustum.ViewFrustum
import org.libreblock.gui.rendering.camera.frustum.FrustumCulling
import org.libreblock.gui.rendering.camera.view.person.FirstPersonView
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModelRegistry
import org.libreblock.gui.rendering.chunk.entities.renderer.beam.BeamDrawer
import org.libreblock.gui.rendering.chunk.entities.renderer.sign.SignTextRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.storage.chest.ChestBlockEntityRenderer
import org.libreblock.gui.rendering.chunk.fade.ChunkFade
import org.libreblock.gui.rendering.chunk.mesh.ChunkMesh
import org.libreblock.gui.rendering.chunk.mesh.ChunkMeshBuilder
import org.libreblock.gui.rendering.chunk.mesh.ChunkMeshes
import org.libreblock.gui.rendering.chunk.mesh.TerrainMemoryError
import org.libreblock.gui.rendering.chunk.mesh.TerrainMeshBuilder
import org.libreblock.gui.rendering.chunk.mesh.TerrainPacking
import org.libreblock.gui.rendering.chunk.mesh.cache.ChunkMeshCache
import org.libreblock.gui.rendering.chunk.mesh.types.ChunkMeshTypeMap
import org.libreblock.gui.rendering.chunk.mesh.types.ChunkMeshTypes
import org.libreblock.gui.rendering.chunk.shader.TerrainShader
import org.libreblock.gui.rendering.chunk.sections.ChunkUpdatePriority
import org.libreblock.gui.rendering.chunk.sections.SectionMeshManager
import org.libreblock.gui.rendering.chunk.sorting.TranslucentSorting
import org.libreblock.gui.rendering.chunk.transparency.ImprovedTransparency
import org.libreblock.gui.rendering.chunk.util.ChunkRendererChangeListener
import org.libreblock.gui.rendering.debug.WorldDebugRenderer
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.entities.visibility.VisibilityManager
import org.libreblock.gui.rendering.framebuffer.FramebufferManager
import org.libreblock.gui.rendering.framebuffer.world.WorldFramebuffer
import org.libreblock.gui.rendering.gui.atlas.textures.CodeTexturePart
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntries
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntryOptions
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntryStatus
import org.libreblock.gui.rendering.gui.test.GuiRenderTestUtil
import org.libreblock.gui.rendering.input.key.manager.InputManager
import org.libreblock.gui.rendering.light.RenderLight
import org.libreblock.gui.rendering.models.baked.BakedModelTestUtil
import org.libreblock.gui.rendering.models.block.state.render.BlockRender
import org.libreblock.gui.rendering.models.block.state.render.WorldRenderProps
import org.libreblock.gui.rendering.models.fluid.FluidModel
import org.libreblock.gui.rendering.models.loader.ModelLoader
import org.libreblock.gui.rendering.models.loader.SkeletalLoader
import org.libreblock.gui.rendering.renderer.renderer.RendererManager
import org.libreblock.gui.rendering.shader.ShaderManager
import org.libreblock.gui.rendering.shader.pack.*
import org.libreblock.gui.rendering.shader.pack.PackBackendFake.Companion.packFrame
import org.libreblock.gui.rendering.shader.pack.world.PackEffects
import org.libreblock.gui.rendering.shader.pack.world.PackTerrain
import org.libreblock.gui.rendering.skeletal.SkeletalManager
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalModel
import org.libreblock.gui.rendering.skeletal.baked.BakedSkeletalTransform
import org.libreblock.gui.rendering.sky.SkyRenderer
import org.libreblock.gui.rendering.system.base.PolygonModes
import org.libreblock.gui.rendering.system.base.RenderSystem
import org.libreblock.gui.rendering.system.base.buffer.frame.Framebuffer
import org.libreblock.gui.rendering.system.base.buffer.frame.TransparencyTargets
import org.libreblock.gui.rendering.system.base.buffer.frame.WaterMaskTarget
import org.libreblock.gui.rendering.system.base.buffer.texel.TexelBuffer
import org.libreblock.gui.rendering.system.base.layer.LayerTransparency
import org.libreblock.gui.rendering.system.base.layer.RenderLayer
import org.libreblock.gui.rendering.system.base.texture.TextureStates
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyFramebuffer
import org.libreblock.gui.rendering.system.dummy.buffer.DummyTexelBuffer
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.system.dummy.shader.DummyNativeShader
import org.libreblock.gui.rendering.system.dummy.shader.DummyShaderManagement
import org.libreblock.gui.rendering.system.dummy.texture.DummyTexture
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureLoader
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureManager
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureRenderData
import org.libreblock.gui.rendering.system.opengl.OpenGlRenderSystem
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.gui.rendering.textures.atlas.BuiltTextureAtlas
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasRegistry
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.gui.rendering.tint.TintManager
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.MeshStates
import org.libreblock.gui.rendering.util.mesh.integrated.PositionOnlyMeshStruct
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil.blockPosition
import org.libreblock.modding.event.master.EventMaster
import org.libreblock.physics.entities.living.player.PlayerPhysics
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.load.ClientLoad
import org.libreblock.protocol.network.session.play.load.ClientLoadTracker
import org.libreblock.protocol.network.session.play.load.WorldLoadReasons
import org.libreblock.protocol.network.session.play.tick.SessionTicker
import org.libreblock.protocol.packets.c2s.play.PlayerLoadedC2SP
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.TagList
import org.libreblock.tags.TagManager
import org.libreblock.test.IT
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.Assert.expectThrows
import org.testng.annotations.Test
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy
import java.util.BitSet
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.time.Duration.Companion.milliseconds

@Test(groups = ["chunk_renderer"])
class ChunkRendererTest {

    private fun create(): ChunkRenderer {
        val player = LocalPlayerEntity::class.java.allocate()

        val session = PlaySession::class.java.allocate()
        session::connection.forceSet(TestNetwork(session))
        session::player.forceSet(player)
        session::profiles.forceSet(createProfiles())
        session::assets.forceSet(SessionAssetsManager(AssetsManagerProperties(PackProperties(IT.VERSION.packFormat))))
        session::account.forceSet(TestAccount)
        session::events.forceSet(EventMaster())
        session::world.forceSet(World((session)).apply { view.viewDistance = 10 })
        session::state.forceSet(DataObserver(PlaySessionStates.PLAYING))
        session::tags.forceSet(TagManager())
        session::registries.forceSet(Registries(version = IT.VERSION).apply { parent = IT.REGISTRIES })
        session::tabList.forceSet(TabList())

        player::session.forceSet(session)
        val data = EntityData(session)
        player::data.forceSet(data)
        LivingEntity::class.java.getFieldOrNull("pose\$delegate")!!.field[player] = EntityDataDelegate(Poses.STANDING, Entity.POSE_DATA, data)
        player::type.forceSet(IT.REGISTRIES.entityType[PlayerEntity]!!)
        player::attributes.forceSet(EntityAttributes())
        PlayerEntity::class.java.getFieldOrNull("profile")!!.field[player] = PlayerAdditional("Dummy")
        player::class.java.getFieldOrNull("basePhysics")!!.field[player] = PlayerPhysics(player)


        session::load.forceSet(ClientLoad(session))
        session::camera.forceSet(SessionCamera(session))
        session.camera::entity.forceSet(DataObserver(player))

        val context = RenderContext::class.java.allocate()
        context::events.forceSet(EventMaster())
        context::queue.forceSet(Queue())
        context::session.forceSet(session)
        context::system.forceSet(DummyRenderSystem(context))
        context::textures.forceSet(DummyTextureManager(context))
        context::light.forceSet(RenderLight(context))
        context::camera.forceSet(Camera(context))
        context::state.forceSet(DataObserver(RenderingStates.RUNNING))
        context::tints.forceSet(TintManager(context))
        context::transparency.forceSet(ImprovedTransparency(context))


        return ChunkRenderer(session, context)
    }

    private fun ChunkRenderer.load(x: Int, z: Int, lit: Boolean = true) {
        world.chunks.update(ChunkPosition(x, z), ChunkData(), true).light.enabled = lit
    }

    private fun ChunkRenderer.loadAround(lit: Boolean = true, skip: ChunkPosition? = null) {
        for (x in -2..2) for (z in -2..2) if (ChunkPosition(x, z) != skip) load(x, z, lit)
    }

    private fun ChunkRenderer.frame() {
        prepareDrawAsync()
        postPrepareDraw()
        postFrameDraw()
    }


    fun `translucent resort budget counts visible sections`() {
        val renderer = create()
        val resort = ChunkRenderer::class.java.getDeclaredMethod("resortTranslucent").apply { isAccessible = true }
        resort.invoke(renderer)
        val visible = List(200) { SectionPosition(it % 10, 4, it / 10) }
        SectionMeshManager::class.java.getDeclaredField("visible").apply { isAccessible = true }.set(renderer.sections, visible)
        val records = IntArray(2 * TerrainPacking.FACE_INTS).also { it[5] = 0; it[TerrainPacking.FACE_INTS + 5] = 1 }
        val meshes = renderer.meshes.meshes[ChunkMeshTypes.TRANSLUCENT.ordinal]
        val built = List(30) { index ->
            ChunkMesh(DummyTexelBuffer(IntArray((2 * TerrainPacking.FACE_TEXELS + TerrainPacking.QUAD_TEXELS) * 4) { if (it < records.size) records[it] else -1 }), visible[index], 2, records, floatArrayOf(3.0f, 0.0f, 0.0f, 5.0f, 0.0f, 0.0f)).apply { load(); meshes += this }
        }
        resort.invoke(renderer)
        assertEquals(built.count { it.pointOfView != null }, TranslucentSorting.budget(visible.size))
        assertEquals(renderer.sections.queue.size, TranslucentSorting.budget(visible.size))
        assertTrue(built.all { (it.buffer as DummyTexelBuffer).updates.isEmpty() })
    }

    fun `a resort skipped for a pending one is retried once the pending one was taken`() {
        val renderer = create()
        val resort = ChunkRenderer::class.java.getDeclaredMethod("resortTranslucent").apply { isAccessible = true }
        resort.invoke(renderer)
        val section = SectionPosition(8, 4, 8)
        SectionMeshManager::class.java.getDeclaredField("visible").apply { isAccessible = true }.set(renderer.sections, listOf(section))
        val records = IntArray(2 * TerrainPacking.FACE_INTS).also { it[5] = 0; it[TerrainPacking.FACE_INTS + 5] = 1 }
        val mesh = ChunkMesh(DummyTexelBuffer(IntArray((2 * TerrainPacking.FACE_TEXELS + TerrainPacking.QUAD_TEXELS) * 4) { if (it < records.size) records[it] else -1 }), section, 2, records, floatArrayOf(3.0f, 0.0f, 0.0f, 5.0f, 0.0f, 0.0f)).apply { load() }
        renderer.meshes.meshes[ChunkMeshTypes.TRANSLUCENT.ordinal] += mesh
        val queue = renderer.sections.queue
        assertNotNull(queue.resort(section, 0L) {})

        resort.invoke(renderer)
        assertNull(mesh.pointOfView)
        assertEquals(mesh.sortTicket, 0)
        assertEquals(queue.size, 1)

        assertNotNull(queue.poll(Vec3d.EMPTY))
        resort.invoke(renderer)
        assertNotNull(mesh.pointOfView)
        assertEquals(mesh.sortTicket, 1)
        assertEquals(queue.size, 1)
    }

    fun `fluid and block model quads are emitted in block traversal order`() {
        val renderer = create()
        renderer.load(0, 0)
        val texture = BakedModelTestUtil.createTextureManager("block/test").static.create(minecraft("block/test")).apply {
            this::loader.forceSet(DummyTextureLoader); load(RenderContext::class.java.allocate()); renderData = DummyTextureRenderData; transparency = TextureTransparencies.OPAQUE
        }
        val fluid = renderer.session.registries.fluid[WaterFluid.Companion]!!
        val previous = fluid.model
        fluid.model = object : FluidModel {
            override val still = texture; override val flowing = texture
            override fun load(context: RenderContext) = Unit
        }
        try {
            renderer.world[BlockPosition(0, 0, 0)] = renderer.session.registries.block[minecraft("water")]!!.states.withProperties(FluidBlock.LEVEL to 0)
            renderer.world[BlockPosition(0, 0, 1)] = TestBlockStates.MODEL1
            val section = renderer.world.chunks[0, 0]!!.sections[0]!!
            val mesh = renderer.mesher.mesh(ChunkMeshCache(renderer.context), section)!!.meshes[ChunkMeshTypes.OPAQUE]!!
            val buffer = mesh.buffer as DummyTexelBuffer
            val textures = List(mesh.faces) { face -> val quad = buffer.texel(face * TerrainPacking.FACE_TEXELS + 1)[1]; buffer.texel(mesh.quads + quad * TerrainPacking.QUAD_TEXELS + 1)[1] }
            assertTrue(textures.size > 1)
            assertEquals(textures.first(), 0)
            assertEquals(textures.last(), 1)
        } finally { fluid.model = previous }
    }

    fun `terrain that the shaders of a resource pack can not draw or that outlived them is drawn by the client's own in the same frame`() {
        for (software in listOf(false, true)) for (removed in listOf(false, true)) for (type in listOf(ChunkMeshTypes.OPAQUE, ChunkMeshTypes.CUTOUT, ChunkMeshTypes.TRANSLUCENT)) {
            val renderer = create()
            val context = renderer.context
            context::framebuffer.forceSet(FramebufferManager::class.java.allocate().apply {
                this::world.forceSet(WorldFramebuffer::class.java.allocate().apply { polygonMode = PolygonModes.FILL })
            })
            context::thread.forceSet(Thread.currentThread())
            val renderers = RendererManager::class.java.allocate()
            RendererManager::class.java.getDeclaredField("renderers").apply { isAccessible = true }.set(renderers, linkedMapOf<Any, Any>())
            context::renderer.forceSet(renderers)
            val backend = PackBackendFake()
            context::packShaders.forceSet(PackShaders(context, backend))
            context.packTerrain = if (removed) null else PackTerrain(context, backend, PackFrame(context, backend)) { null }
            val shader = ChunkRenderer::class.java.getDeclaredField(when (type) {
                ChunkMeshTypes.OPAQUE -> "solidShader"
                ChunkMeshTypes.CUTOUT -> "cutoutShader"
                else -> "translucentShader"
            }).apply { isAccessible = true }.get(renderer)
            val records = IntArray(2 * TerrainPacking.FACE_INTS).apply { this[TerrainPacking.FACE_INTS + 5] = 1 }
            fun mesh(packed: Boolean) = ChunkMesh(DummyTexelBuffer(IntArray((2 * TerrainPacking.FACE_TEXELS + 2 * TerrainPacking.QUAD_TEXELS) * 4)), SectionPosition(0, 0, 0), 2, records, floatArrayOf(3f, 0f, 0f, 5f, 0f, 0f), textureUnit = if (packed) 1 else -1, packed = packed).apply { load() }
            val meshes = listOf(mesh(true), mesh(false))
            val single = if (software) TerrainShader.Single(DummyNativeShader(context)) else null // one texture array for each draw
            renderer.meshes.meshes[type.ordinal] += meshes
            val system = context.system as DummyRenderSystem
            val draw = ChunkRenderer::class.java.declaredMethods.single { it.name == "drawMeshes" }.apply { isAccessible = true }
            repeat(2) {
                val before = system.drawnQuads
                draw.invoke(renderer, shader, type, single)
                assertEquals(system.drawnQuads - before, 4L, "$type, removed: $removed, software: $software")
                assertTrue(meshes.none { it.packed })
            }
            context.queue.work()
            assertNull(context.packTerrain)
        }
    }

    fun `the sampler of terrain is given back when the shaders of a resource pack throw`() {
        val renderer = create()
        val context = renderer.context
        val sampled = HashSet<Int>()
        context::system.forceSet(object : RenderSystem by context.system {
            override fun terrainSampler(units: Collection<Int>, anisotropy: Float?) { if (anisotropy == null) sampled -= units.toSet() else sampled += units }
        })
        val backend = PackBackendFake()
        val pack = PackTerrain(context, backend, PackFrame(context, backend)) { throw IllegalStateException("broken").also { assertEquals(sampled, PackTerrain.UNITS.toSet()) } }
        context::framebuffer.forceSet(FramebufferManager::class.java.allocate())
        context::renderer.forceSet(RendererManager::class.java.allocate().apply { RendererManager::class.java.getDeclaredField("renderers").apply { isAccessible = true }.set(this, linkedMapOf<Any, Any>()) })
        context.textures.atlases = TextureAtlasRegistry(mapOf(TextureAtlasType.BLOCKS to BuiltTextureAtlas::class.java.allocate()))
        context.packTerrain = pack
        val draw = ChunkRenderer::class.java.declaredMethods.single { it.name == "drawPacked" }.apply { isAccessible = true }
        val error = expectThrows(InvocationTargetException::class.java) { draw.invoke(renderer, ChunkMeshTypes.OPAQUE, emptyList<ChunkMesh>(), 0L, 0.0f, 1.0f) }
        assertEquals(error.cause!!.message, "broken")
        assertTrue(sampled.isEmpty())
    }

    /** rendering/terrain 78–80, 87: failure to reserve all four units must leave the classic sort and samplers usable. */
    fun `partial OIT capacity falls back to sorted quads and can be enabled again`() {
        val renderer = create()
        val context = renderer.context
        val hud = context.environment.profiles.gui.hud
        context::framebuffer.forceSet(FramebufferManager::class.java.allocate().apply {
            this::world.forceSet(WorldFramebuffer::class.java.allocate().apply { polygonMode = PolygonModes.FILL })
        })
        context::thread.forceSet(Thread.currentThread())
        // Use the real OpenGL target constructor. GPU storage is lazy and no GL calls are needed for allocation or release.
        val gl = OpenGlRenderSystem(context, log = false)
        val units = gl.textureUnits
        var attempts = 0
        context::system.forceSet(object : RenderSystem by context.system {
            override val textureUnits = units
            override fun createTransparencyTargets(): TransparencyTargets {
                attempts++
                return gl.createTransparencyTargets()
            }
        })
        val held = List(units.limit - units.used) { units.allocate() }
        val shader = DummyNativeShader(context)
        val records = IntArray(2 * TerrainPacking.FACE_INTS).apply { this[TerrainPacking.FACE_INTS + 5] = 1 }
        fun frame(sameView: Boolean = false, sorted: Boolean = true): DummyTexelBuffer {
            val buffer = DummyTexelBuffer(records.copyOf())
            val mesh = ChunkMesh(buffer, SectionPosition(0, 0, 0), 2, records, floatArrayOf(3f, 0f, 0f, 5f, 0f, 0f))
            if (sameView) mesh.pointOfView = SectionPosition(0, 0, 0)
            mesh.load()
            val meshes = renderer.meshes.meshes[ChunkMeshTypes.TRANSLUCENT.ordinal]
            meshes += mesh
            if (sorted) assertTrue(renderer.frames { buffer.updates.isNotEmpty() }) else renderer.frames(3)
            meshes.remove(mesh)
            mesh.unload()
            return buffer
        }

        // the first graph rebuilds the drawn list, which would drop the meshes added here
        assertTrue(renderer.frames { renderer.sections.graph != null })
        renderer.frames(3)
        for (free in 1..3) {
            units.release(held[free * 2])
            hud.oit = true
            val buffer = frame()
            assertEquals(buffer.data[5], 1, "farther quad first")
            assertFalse(context.transparency.active)
            assertEquals(attempts, free, "one attempt per enable")
            assertEquals(units.used, units.limit - free)
            context.transparency.fog(shader)
            assertEquals(shader.uints, mapOf("uFogClouds" to -1, "uFogCloudDepth" to -1))
            assertTrue(shader.samplers.isEmpty())
            if (free == 2) {
                context.transparency.unload() // The option can stay on across sessions.
            } else {
                hud.oit = false
                assertFalse(context.transparency.active)
            }
        }

        units.release(held[8])
        hud.oit = true
        assertTrue(frame(sorted = false).updates.isEmpty())
        assertTrue(context.transparency.active)
        assertEquals(attempts, 4)
        assertEquals(units.used, units.limit)
        context.transparency.fog(shader)
        assertEquals(shader.uints, mapOf("uFogClouds" to 6, "uFogCloudDepth" to 8))
        assertEquals(shader.samplers, mapOf("uTextures[6]" to 6, "uTextures[8]" to 8))
        hud.oit = false
        assertEquals(frame(sameView = true).data[5], 1, "returning to classic must resort even without a camera move")
        context.transparency.fog(shader)
        assertEquals(shader.uints, mapOf("uFogClouds" to -1, "uFogCloudDepth" to -1))
        hud.oit = true
        assertTrue(context.transparency.active)
        assertEquals(attempts, 4, "reuse the same units across successful toggles")
        context.transparency.unload()
        assertEquals(units.used, units.limit - 4)
    }

    /** Compiling the variants of all shaders at the first use stopped a frame for seconds */
    fun `improved transparency starts once the shaders have their variants`() {
        val renderer = create()
        val context = renderer.context
        val hud = context.environment.profiles.gui.hud
        context::framebuffer.forceSet(FramebufferManager::class.java.allocate().apply {
            this::world.forceSet(WorldFramebuffer::class.java.allocate().apply { polygonMode = PolygonModes.FILL })
        })
        context::thread.forceSet(Thread.currentThread())
        val gl = OpenGlRenderSystem(context, log = false)
        context::system.forceSet(object : RenderSystem by context.system {
            override fun createTransparencyTargets(): TransparencyTargets = gl.createTransparencyTargets()
        })
        val shaders = context.system.shader as DummyShaderManagement
        var calls = 0
        shaders.onStages = { ++calls % 3 == 0 }
        try {
            hud.oit = false
            assertTrue(context.transparency.prepare(), "nothing to wait for while it is off")
            assertEquals(calls, 0)
            hud.oit = true
            val shader = DummyNativeShader(context)
            repeat(2) {
                assertFalse(context.transparency.active)
                context.transparency.fog(shader)
                assertEquals(shader.uints["uFogClouds"], -1)
            }
            CompletableFuture.runAsync { assertFalse(context.transparency.active) }.get()
            assertEquals(calls, 2, "only the render thread compiles")
            assertTrue(context.transparency.prepare())
            assertTrue(context.transparency.active)
            assertEquals(calls, 3)
            context.transparency.fog(shader)
            assertTrue(shader.uints["uFogClouds"]!! >= 0)

            context.reloadShaders()
            assertFalse(context.transparency.active, "drawn before the reloaded shaders have their variants")
            assertFalse(context.transparency.prepare())
            assertTrue(context.transparency.active)
            assertEquals(calls, 6)

            shaders.stagesFailed = true
            assertFalse(context.transparency.active)
            assertTrue(context.transparency.prepare(), "a join does not wait for shaders that do not compile")
            context.transparency.fog(shader)
            assertEquals(shader.uints["uFogClouds"], -1)
        } finally {
            shaders.stagesFailed = false
            shaders.onStages = null
            hud.oit = false
            context.transparency.unload()
        }
    }

    /** The option stays on, so switching it off and on has to be a new try */
    fun `a broken shader frees the targets and the option tries again`() {
        val renderer = create()
        val context = renderer.context
        val hud = context.environment.profiles.gui.hud
        context::framebuffer.forceSet(FramebufferManager::class.java.allocate().apply {
            this::world.forceSet(WorldFramebuffer::class.java.allocate().apply { polygonMode = PolygonModes.FILL })
        })
        context::thread.forceSet(Thread.currentThread())
        val gl = OpenGlRenderSystem(context, log = false)
        var freed = 0
        var stage = 0
        context::system.forceSet(object : RenderSystem by context.system {
            override fun createTransparencyTargets(): TransparencyTargets = object : TransparencyTargets by gl.createTransparencyTargets() {
                override val stage get() = stage
                override fun free() {
                    freed++
                }
            }
        })
        val shaders = context.system.shader as DummyShaderManagement
        try {
            hud.oit = true
            assertTrue(context.transparency.active)
            assertEquals(freed, 0)

            stage = 2
            shaders.stagesFailed = true
            assertFalse(context.transparency.active)
            assertEquals(freed, 0, "they are drawn to")
            stage = 0
            assertFalse(context.transparency.active)
            assertEquals(freed, 1)
            assertTrue(shaders.stagesFailed)

            hud.oit = false
            assertFalse(context.transparency.active)
            assertFalse(shaders.stagesFailed)
            hud.oit = true
            assertTrue(context.transparency.active)
        } finally {
            shaders.stagesFailed = false
            hud.oit = false
            context.transparency.unload()
        }
    }

    /** The water mask's extra unit leaves the partial OIT capacity fallback and later enable intact. */
    fun `water mask unit shares capacity with the partial OIT fallback`() {
        val renderer = create()
        val context = renderer.context
        val hud = context.environment.profiles.gui.hud
        context::framebuffer.forceSet(FramebufferManager::class.java.allocate().apply {
            this::world.forceSet(WorldFramebuffer::class.java.allocate().apply { polygonMode = PolygonModes.FILL })
        })
        context::thread.forceSet(Thread.currentThread())
        val gl = OpenGlRenderSystem(context, log = false)
        val units = gl.textureUnits
        var maskUnloaded = false
        var maskUnit = -1
        var maskAttempts = 0
        context::system.forceSet(object : RenderSystem by context.system {
            override val textureUnits = units
            override fun createWaterMaskTarget(): WaterMaskTarget {
                maskAttempts++
                return object : WaterMaskTarget {
                    override val unit = units.allocate().also { maskUnit = it }
                    override fun begin(framebuffer: Framebuffer) = Unit
                    override fun finish(framebuffer: Framebuffer) = Unit
                    override fun unload() {
                        maskUnloaded = true
                        units.release(unit)
                    }
                }
            }
            override fun createTransparencyTargets(): TransparencyTargets = gl.createTransparencyTargets()
        })
        val held = List(units.limit - units.used) { units.allocate() }
        for (index in intArrayOf(2, 4, 6, 8)) units.release(held[index])
        hud.oit = true
        context.transparency.waterMask.submit { }
        context.transparency.waterMask.pass(DummyFramebuffer())
        assertTrue(context.transparency.waterMask.used)
        assertEquals(maskAttempts, 1)
        assertEquals(units.used, units.limit - 3, "the water mask takes one of the four freed units")
        val maskShader = DummyNativeShader(context)
        context.transparency.waterMask.apply(maskShader)
        assertEquals(maskShader.uints["uWaterMask"], maskUnit)
        assertEquals(maskShader.samplers["uTextures[$maskUnit]"], maskUnit)
        assertFalse(context.transparency.active, "only three units remain, so OIT falls back")
        assertEquals(units.used, units.limit - 3, "the failed OIT allocation takes no unit")
        val fogShader = DummyNativeShader(context)
        context.transparency.fog(fogShader)
        assertEquals(fogShader.uints, mapOf("uFogClouds" to -1, "uFogCloudDepth" to -1))
        assertTrue(fogShader.samplers.isEmpty())

        units.release(held[10])
        hud.oit = false
        assertFalse(context.transparency.active)
        hud.oit = true
        assertTrue(context.transparency.active, "the remaining four units let OIT start beside the water mask")
        assertEquals(units.used, units.limit)
        context.transparency.unload()
        assertTrue(maskUnloaded)
        assertEquals(units.used, units.limit - 5)
    }

    /** Runs frames until [condition] holds, waiting for background rebuilds and workers. */
    private fun ChunkRenderer.frames(condition: () -> Boolean): Boolean {
        for (i in 0 until 200) {
            frame()
            if (condition()) return true
            sleep(5.milliseconds)
        }
        return false
    }

    private fun ChunkRenderer.frames(count: Int) = repeat(count) { frame(); sleep(5.milliseconds) }

    private fun ChunkRenderer.camera(): SectionPosition {
        frame()
        return sections.cameraBlock.sectionPosition
    }

    private fun ChunkRenderer.place(section: SectionPosition): BlockPosition {
        val position = BlockPosition.of(section) + BlockPosition(1, 2, 3)
        world[position] = TestBlockStates.MODEL1
        return position
    }

    fun `translucent faces bake without the camera once the world is left`() {
        val context = create().context
        val builder = TerrainMeshBuilder(context, SectionPosition(0, 0, 0), sorted = true)
        builder.add(Vec3f.EMPTY, FloatArray(12), PackedUVArray(), 0, IntArray(4), 0, IntArray(4))
        context::camera.forceSet(unsafeNull())
        val mesh = builder.bake()!!
        assertEquals(mesh.faces, 1)
        mesh.drop()
    }

    fun `dirty section in the visible list is meshed and uploaded`() {
        val renderer = create()
        renderer.loadAround()
        val section = renderer.camera()
        renderer.place(section)

        assertTrue(renderer.frames { renderer.loaded[section] != null })
        assertTrue(section in renderer.sections.visible)
        assertFalse(renderer.sections.tracker.isDirty(section))
    }

    fun `a frame between clearing the chunks and the new dimension does not keep the old height`() {
        val renderer = create()
        renderer.world.dimension = DimensionProperties(minY = 256)
        renderer.frame()
        renderer.world.chunks.clear()
        renderer.frame()
        renderer.world.dimension = DimensionProperties()
        renderer.loadAround()
        val section = renderer.camera()
        renderer.place(section)

        assertEquals(renderer.sections.tracker.minSection, 0)
        assertTrue(renderer.frames { renderer.loaded[section] != null })
    }

    fun `graph passes through empty sections right after a reset with a still camera`() {
        val renderer = create()
        renderer.loadAround()
        val center = renderer.camera()
        val diagonal = SectionPosition(center.x + 1, center.y + 1, center.z + 1)
        assertTrue(renderer.frames { renderer.sections.graph != null })
        assertTrue(diagonal in renderer.sections.graph!!)

        val previous = renderer.sections.graph
        renderer.sections.requestReset()
        assertTrue(renderer.frames { renderer.sections.graph.let { it != null && it !== previous } })
        assertTrue(diagonal in renderer.sections.graph!!)
    }

    fun `visible list is kept while the cull frustum is captured`() {
        val renderer = create()
        renderer.meshed()
        renderer.frames(10)
        val sections = renderer.sections
        val view = renderer.context.camera.view.view as FirstPersonView
        val frustum = renderer.context.camera.frustum
        val visible = sections.visible

        frustum.capture()
        renderer.frame()
        assertSame(sections.visible, visible)
        view.rotation = EntityRotation(90.0f, 0.0f)
        renderer.frame()
        assertSame(sections.visible, visible)
        view.rotation = EntityRotation.EMPTY
        frustum.clearCapture()
        renderer.frame()
        assertSame(sections.visible, visible)

        frustum.capture()
        val graph = sections.graph
        view.eyePosition = Vec3d(view.eyePosition.x + 8.0, view.eyePosition.y, view.eyePosition.z)
        assertTrue(renderer.frames { sections.graph !== graph })
        renderer.frame()
        assertSame(sections.visible, visible)
        frustum.clearCapture()
        renderer.frame()
        assertNotSame(sections.visible, visible)
    }

    /** The visible list is rebuilt before the frame that draws it */
    fun `a turned camera draws its own visible list in the same frame`() {
        val renderer = create()
        val camera = renderer.camera()
        val behind = SectionPosition(camera.x, camera.y, camera.z - 2)
        for (x in -1..1) renderer.load(camera.x + x, camera.z - 3)
        renderer.loadAround()
        renderer.place(behind)
        val view = renderer.context.camera.view.view as FirstPersonView
        val frustum = FrustumCulling::class.java.getFieldOrNull("frustum")!!
        fun turn(yaw: Float) {
            view.rotation = EntityRotation(yaw, 0.0f)
            view.front = view.rotation.front
            frustum[renderer.context.camera.frustum] = ViewFrustum.calculate(MatrixHandler.cullingProjection(70.0f, Vec2f(1920, 1080), 768.0f) * CameraUtil.lookAt(Vec3f.EMPTY, view.front, Vec3f(0.0f, 1.0f, 0.0f)))
        }
        turn(180.0f)
        assertTrue(renderer.frames { renderer.loaded[behind] != null }, "meshed")
        turn(0.0f)
        renderer.frames(3)
        fun draws() = renderer.loaded[behind]!!.meshes[ChunkMeshTypes.OPAQUE]!! in renderer.drawn()
        assertFalse(draws(), "drawn behind the camera")

        turn(180.0f)
        renderer.prepareDrawAsync()
        renderer.postPrepareDraw()

        assertTrue(behind in renderer.sections.visible)
        assertTrue(draws(), "drawn in the same frame")
    }

    fun `a full reset while the cull frustum is captured meshes the kept visible list again`() {
        val renderer = create()
        val window = renderer.initWindow()
        fun minimise(iconified: Boolean) {
            window.iconified = iconified
            renderer.context.queue.work()
        }
        val section = renderer.meshed()
        renderer.frames(10)
        val sections = renderer.sections
        val visible = sections.visible
        assertTrue(section in visible)

        renderer.context.camera.frustum.capture()
        for (reset in listOf({ sections.requestReset() }, { renderer.world.view.viewDistance = 4 }, { minimise(true); minimise(false) })) {
            val mesh = renderer.loaded[section]
            reset()
            assertTrue(renderer.frames { renderer.loaded[section].let { it != null && it !== mesh } })
            assertSame(sections.visible, visible)
        }
        assertTrue(renderer.frames { sections.graph != null })
        renderer.context.camera.frustum.clearCapture()
        renderer.frame()
        assertNotSame(sections.visible, visible)
        assertTrue(section in sections.visible)
    }

    fun `selection snapshot survives world changes before compiling`() {
        val renderer = create()
        renderer.context.environment.profiles.rendering.performance.chunkUpdatePriority = 2
        renderer.loadAround()
        val section = renderer.camera()
        val position = renderer.place(section)
        assertTrue(renderer.frames { renderer.loaded[section] != null })
        renderer.sections.tracker.mark(section, false)
        renderer.prepareDrawAsync()
        assertFalse(renderer.sections.tracker.isDirty(section))
        renderer.world[position] = null
        renderer.postFrameDraw()
        assertTrue(renderer.loaded[section] != null)
    }

    fun `compile and upload happen after the frame is drawn`() {
        val renderer = create()
        renderer.context.environment.profiles.rendering.performance.chunkUpdatePriority = 2
        renderer.loadAround()
        val section = renderer.camera()
        renderer.place(section)
        assertTrue(renderer.frames { renderer.loaded[section] != null })
        val before = renderer.loaded[section]!!
        renderer.sections.tracker.mark(section, true)
        renderer.prepareDrawAsync()
        assertEquals(renderer.loadingQueue.size, 0)
        renderer.postPrepareDraw()
        assertSame(renderer.loaded[section], before)
        assertEquals(renderer.loadingQueue.size, 0)
        renderer.postFrameDraw()
        assertTrue(renderer.loaded[section] !== before)
    }

    fun `section without a mesh waits until its neighbour columns are lit`() {
        val renderer = create()
        renderer.loadAround(lit = false)
        val section = renderer.context.camera.view.view.eyePosition.blockPosition.sectionPosition
        renderer.place(section)

        renderer.frames(50)
        assertNull(renderer.loaded[section])
        assertTrue(renderer.sections.tracker.isDirty(section))

        for (x in -1..1) for (z in -1..1) renderer.world.chunks[ChunkPosition(x, z)]!!.light.enabled = true
        assertTrue(renderer.frames { renderer.loaded[section] != null })
    }

    fun `section of an unloaded column waits and joins once the column is stored`() {
        val renderer = create()
        val camera = renderer.camera()
        val column = ChunkPosition(camera.x + 1, camera.z)
        renderer.loadAround(skip = column)
        assertTrue(renderer.frames { renderer.sections.graph?.waitingColumns?.contains(column) == true })

        renderer.load(column.x, column.z)
        val section = SectionPosition(column.x, camera.y, column.z)
        renderer.place(section)
        assertTrue(renderer.frames { renderer.loaded[section] != null })
    }

    fun `block change marks the sections around it`() {
        val renderer = create()
        ChunkRendererChangeListener.register(renderer)
        renderer.loadAround()
        val section = renderer.camera()
        val tracker = renderer.sections.tracker
        val corner = BlockPosition.of(section)
        val marked = listOf(0, -1).flatMap { x -> listOf(0, -1).flatMap { y -> listOf(0, -1).map { z -> SectionPosition(section.x + x, section.y + y, section.z + z) } } }
        for (position in marked) tracker.clean(position)

        val chunk = renderer.world.chunks[corner.chunkPosition]!!
        renderer.context.events.fire(WorldUpdateEvent(renderer.session, SingleBlockUpdate(chunk, corner, null, TestBlockStates.MODEL1, playerCaused = true)))

        for (position in marked) {
            if (position !in tracker) continue
            assertTrue(tracker.isDirty(position), "$position")
            assertTrue(tracker.isPlayerCaused(position), "$position")
        }
        assertTrue(tracker.isDirty(section))
    }

    fun `section marks reach sections without a chunk section`() {
        val renderer = create()
        ChunkRendererChangeListener.register(renderer)
        renderer.loadAround()
        val section = renderer.camera()
        val tracker = renderer.sections.tracker
        tracker.clean(section)
        assertNull(renderer.world.chunks[section.chunkPosition]!![section.y])

        renderer.context.events.fire(SectionMarkEvent(renderer.session, listOf(section)))

        assertTrue(tracker.isDirty(section))
        assertFalse(tracker.isPlayerCaused(section))
    }

    fun `marked block entity marks its section`() {
        val renderer = create()
        renderer.loadAround()
        val section = renderer.camera()
        renderer.sections.tracker.clean(section)

        renderer.world.invalidate(BlockPosition.of(section) + BlockPosition(1, 2, 3))
        renderer.invalidateMarked()

        assertTrue(renderer.sections.tracker.isDirty(section))
        assertTrue(renderer.world.invalidated.isEmpty())
    }

    fun `empty section gets the empty mesh state`() {
        val renderer = create()
        renderer.loadAround()
        val section = renderer.camera()

        assertTrue(renderer.frames { renderer.sections.hasMesh(section) })
        assertNull(renderer.loaded[section])
    }

    fun `render distance change meshes sections behind empty ones for a camera at rest`() {
        val renderer = create()
        renderer.loadAround()
        for (x in -1..1) renderer.load(x, 3)
        val camera = renderer.camera()
        val section = SectionPosition(camera.x, camera.y, camera.z + 2)
        renderer.place(section)
        assertTrue(renderer.frames { renderer.sections.graph != null })

        renderer.world.view.viewDistance = 4
        renderer.frame()
        assertNull(renderer.loaded[section])
        assertTrue(renderer.frames { renderer.loaded[section] != null })
        assertTrue(renderer.sections.hasMesh(SectionPosition(camera.x, camera.y, camera.z + 1)))
    }

    fun `a graph built in the background sees through sections it finds empty`() {
        val renderer = create()
        renderer.loadAround()
        val camera = renderer.camera()
        val section = SectionPosition(camera.x, camera.y + 3, camera.z)
        renderer.place(section)

        assertTrue(renderer.frames { renderer.sections.graph?.contains(section) == true })
    }

    fun `render distance change resets every mesh`() {
        val renderer = create()
        renderer.loadAround()
        val section = renderer.camera()
        renderer.place(section)
        assertTrue(renderer.frames { renderer.loaded[section] != null })

        renderer.world.view.viewDistance = 4
        renderer.frame()
        assertEquals(renderer.sections.distance, 4)
        assertNull(renderer.loaded[section])
        assertTrue(renderer.frames { renderer.loaded[section] != null })
    }

    private fun ChunkRenderer.initWindow(iconified: Boolean = false): DummyWindow {
        val window = DummyWindow(context).apply { this.iconified = iconified }
        context::window.forceSet(window)
        session::ticker.forceSet(SessionTicker(session))
        session.player::renderInfo.forceSet(EntityRenderInfo(session.player))
        context::input.forceSet(InputManager(context))
        context::renderer.forceSet(RendererManager::class.java.allocate().also { RendererManager::class.java.getFieldOrNull("renderers")!!.field[it] = linkedMapOf<Any, Any>() })
        postInit(SimpleLatch(0))
        context.queue.work()
        return window
    }

    fun `camera offset change keeps the meshes and minimising unloads them until restored`() {
        val renderer = create()
        val window = renderer.initWindow()
        renderer.loadAround()
        val section = renderer.camera()
        renderer.place(section)
        assertTrue(renderer.frames { renderer.loaded[section] != null })
        val mesh = renderer.loaded[section]!!

        val view = renderer.context.camera.view.view as FirstPersonView
        val eye = view.eyePosition
        view.eyePosition = Vec3d(100000.0, 64.0, 100000.0)
        renderer.context.camera.offset.draw()
        assertTrue(renderer.context.camera.offset.offset != BlockPosition())
        view.eyePosition = eye
        renderer.frames(3)
        assertSame(renderer.loaded[section], mesh, "a camera offset change keeps the built meshes")

        window.iconified = true
        renderer.context.queue.work()
        assertNull(renderer.loaded[section], "minimising unloads the meshes")
        mesh.meshes.forEach { _, layer -> assertEquals(layer.state, MeshStates.UNLOADED) }
        assertTrue(renderer.drawn().isEmpty())

        window.iconified = false
        window.iconified = true
        renderer.context.queue.work()
        renderer.frames(5)
        assertNull(renderer.loaded[section], "minimising again before a restored frame keeps the meshes unloaded")

        window.iconified = false
        renderer.context.queue.work()
        assertTrue(renderer.frames { renderer.loaded[section] != null }, "restoring the window rebuilds the meshes")
        assertNotSame(renderer.loaded[section], mesh)
    }

    fun `terrain arriving while minimised is meshed only after restoring the window`() {
        val renderer = create()
        val window = renderer.initWindow(iconified = true)
        renderer.context.environment.profiles.rendering.performance.chunkUpdatePriority = ChunkUpdatePriority.NEARBY.ordinal
        renderer.loadAround(lit = false)
        val section = renderer.camera()
        renderer.place(section)
        assertTrue(renderer.frames { section in renderer.sections.visible })
        assertNull(renderer.loaded[section])

        for (x in -1..1) for (z in -1..1) renderer.world.chunks[ChunkPosition(x, z)]!!.light.enabled = true
        renderer.frames(3)
        assertTrue(renderer.sections.tracker.isDirty(section))
        assertNull(renderer.loaded[section])
        assertEquals(renderer.loadingQueue.size, 0)

        window.iconified = false
        renderer.context.queue.work()
        assertTrue(renderer.frames { renderer.loaded[section] != null }, "terrain received while minimised is rebuilt")
    }

    fun `joining while minimised reports the player as loaded once the terrain arrived`() {
        val renderer = create()
        val session = renderer.session
        val network = TestNetwork(session)
        session::connection.forceSet(network)
        session::state.forceSet(DataObserver(PlaySessionStates.SPAWNING))
        session::load.forceSet(ClientLoad(session))
        session.player::healthCondition.forceSet(DataObserver(HealthCondition()))
        renderer.initWindow(iconified = true)
        RendererManager::class.java.getFieldOrNull("renderers")!!.field[renderer.context.renderer] = linkedMapOf<Any, Any>(ChunkRenderer to renderer)
        fun loaded() = generateSequence { network.take() }.any { it is PlayerLoadedC2SP }
        val previous = Rendering.current
        try {
            setRenderingCurrent(renderer.context)
            session.load.start(WorldLoadReasons.OTHER)
            session.load.chunksLoadStart()
            val center = ChunkPosition(0, 0)
            renderer.loadAround(skip = center)
            assertEquals(renderer.camera().chunkPosition, center)
            session.load.tick()
            assertFalse(loaded(), "the chunk of the camera is missing")

            renderer.load(0, 0)
            renderer.world.chunks[ChunkPosition(1, 0)]!!.light.enabled = false
            renderer.place(renderer.camera())
            renderer.frames(3)
            session.load.tick()
            assertFalse(loaded(), "a neighbour is not lit yet")
            assertEquals(session.state, PlaySessionStates.SPAWNING)

            renderer.world.chunks[ChunkPosition(1, 0)]!!.light.enabled = true
            session.load.tick()
            assertFalse(loaded(), "only a frame tests the section")
            renderer.frame()
            session.load.tick()
            assertTrue(loaded())
            assertEquals(session.state, PlaySessionStates.PLAYING)
            assertNull(renderer.loaded[renderer.camera()], "no mesh was built for it")
        } finally {
            session.load.stop()
            setRenderingCurrent(previous)
        }
    }

    private fun ChunkRenderer.startLoad(fade: Float): ClientLoadTracker {
        session.profiles.block.rendering.chunkFade = fade
        session.load.start(WorldLoadReasons.OTHER)
        return session.load.tracker!!
    }

    fun `a camera section of air is compiled without neighbours once the level chunks start`() {
        val renderer = create()
        val tracker = renderer.startLoad(0.0f)
        renderer.load(0, 0)
        renderer.frames(20)
        assertTrue(renderer.sections.hasMesh(renderer.camera()))
        assertFalse(tracker.compiled, "tested only after the level chunks started")
        tracker.chunksLoadStart()
        renderer.frame()
        assertTrue(tracker.compiled)
        assertTrue(renderer.drawn().isEmpty(), "nothing else is drawn yet")
    }

    fun `a camera section of air waits for its fade`() {
        val renderer = create()
        val tracker = renderer.startLoad(0.75f)
        tracker.chunksLoadStart()
        val start = System.currentTimeMillis()
        renderer.load(0, 0)
        assertTrue(renderer.frames { tracker.compiled })
        assertTrue(System.currentTimeMillis() - start >= 225)
    }

    fun `a camera section with blocks waits for its neighbours and its mesh`() {
        val renderer = create()
        val tracker = renderer.startLoad(0.0f)
        tracker.chunksLoadStart()
        renderer.load(0, 0)
        renderer.place(renderer.camera())
        renderer.frames(20)
        assertFalse(tracker.compiled)
        renderer.loadAround(skip = ChunkPosition(0, 0))
        assertTrue(renderer.frames { tracker.compiled })
    }

    fun `a frame started before the level chunks does not count for the load`() {
        val renderer = create()
        val tracker = renderer.startLoad(0.0f)
        renderer.load(0, 0)
        renderer.frames(20)
        renderer.prepareDrawAsync()
        renderer.postPrepareDraw()
        tracker.chunksLoadStart()
        renderer.postFrameDraw()
        assertFalse(tracker.compiled)
    }

    fun `a resort for this frame's camera is uploaded before the translucent layer draws`() {
        val renderer = create()
        renderer.frame()
        val records = IntArray(2 * TerrainPacking.FACE_INTS).apply { this[TerrainPacking.FACE_INTS + 5] = 1 }
        val buffer = DummyTexelBuffer(records.copyOf())
        val mesh = ChunkMesh(buffer, SectionPosition(0, 0, 0), 2, records, floatArrayOf(3f, 0f, 0f, 5f, 0f, 0f))
        mesh.load()
        renderer.meshes.meshes[ChunkMeshTypes.TRANSLUCENT.ordinal] += mesh

        // The frame's preparation queues the resort and starts workers; the translucent layer uploads what finished, without waiting for the end of the frame.
        renderer.prepareDrawAsync()
        renderer.postPrepareDraw()
        var uploaded = false
        for (i in 0 until 200) {
            renderer.sections.uploadSorted()
            if (buffer.updates.isNotEmpty()) { uploaded = true; break }
            sleep(5.milliseconds)
        }
        assertTrue(uploaded)
        assertEquals(buffer.data[5], 1, "farther quad first")
    }

    fun `a resort finishing after a newer one of the same mesh is dropped`() {
        val renderer = create()
        val records = IntArray(2 * TerrainPacking.FACE_INTS).apply { this[TerrainPacking.FACE_INTS + 5] = 1 }
        val buffer = DummyTexelBuffer(records.copyOf())
        val mesh = ChunkMesh(buffer, SectionPosition(0, 0, 0), 2, records, floatArrayOf(3f, 0f, 0f, 5f, 0f, 0f))
        mesh.load()
        val queue = renderer.sections.queue
        renderer.sections.resort(mesh, 10.0f, 0.0f, 0.0f)
        val stale = queue.poll(Vec3d.EMPTY)!!
        renderer.sections.resort(mesh, 0.0f, 0.0f, 0.0f)
        val fresh = queue.poll(Vec3d.EMPTY)!!
        fresh.sort!!.invoke()
        stale.sort!!.invoke()
        renderer.sections.uploadSorted()
        assertEquals(buffer.updates.size, 1)
        assertEquals(buffer.data[5], 1, "the newer camera sees the quad at 5 as the farther one")
    }

    fun `block tag change re-meshes every section`() {
        val renderer = create()
        renderer.loadAround()
        val section = renderer.camera()
        renderer.place(section)
        assertTrue(renderer.frames { renderer.loaded[section] != null })

        renderer.session.tags = renderer.session.tags.with(mapOf(MinecraftTagTypes.ITEM to TagList<RegistryItem>()))
        renderer.frame()
        assertNotNull(renderer.loaded[section])

        renderer.session.tags = renderer.session.tags.with(mapOf(MinecraftTagTypes.BLOCK to TagList<RegistryItem>()))
        renderer.frame()
        assertNull(renderer.loaded[section])
        assertTrue(renderer.frames { renderer.loaded[section] != null })
    }

    fun `improved fog toggle keeps meshes and tints`() {
        val renderer = create()
        renderer.loadAround()
        val section = renderer.camera()
        renderer.place(section)
        assertTrue(renderer.frames { renderer.loaded[section] != null })
        val tints = renderer.world.biomes.tints
        tints.set(this, 0, 64, 0, 0x123456)

        val fog = renderer.context.environment.profiles.rendering.fog
        fog.improved = !fog.improved
        renderer.frame()
        assertNotNull(renderer.loaded[section])
        assertEquals(tints.get(this, 0, 64, 0), 0x123456)
    }

    private class SlowBuffer(private val buffer: TexelBuffer) : TexelBuffer by buffer {
        override fun init() = sleep(10.milliseconds)
    }

    /** world/client-chunks 6.6.4: the old limit stopped after 20 ms, or 3 ms while the player moved. */
    fun `every finished build is uploaded in the frame`() {
        val renderer = create()
        val sections = (0 until 12).map { SectionPosition(it, 4, 0) }
        for (position in sections) {
            val meshes = ChunkMeshTypeMap()
            meshes.data[ChunkMeshTypes.OPAQUE.ordinal] = ChunkMesh(SlowBuffer(DummyTexelBuffer(IntArray(0))), position, 0)
            renderer.loadingQueue += ChunkMeshes(ChunkSection::class.java.allocate(), position, InSectionPosition(0, 0, 0), InSectionPosition(15, 15, 15), IntInlineSet(), meshes, null)
        }
        assertEquals(renderer.loadingQueue.size, 12)

        renderer.loadingQueue.work()

        assertEquals(renderer.loadingQueue.size, 0)
        for (position in sections) assertEquals(renderer.loaded[position]?.meshes?.get(ChunkMeshTypes.OPAQUE)?.state, MeshStates.LOADED, "$position")
    }

    fun `only new far sections wait while the texel buffers grow`() {
        val renderer = create()
        val camera = renderer.sections.cameraBlock.sectionPosition
        val near = SectionPosition(camera.x + 2, camera.y, camera.z)
        val shown = SectionPosition(camera.x + 9, camera.y, camera.z)
        val far = SectionPosition(camera.x + 8, camera.y, camera.z)
        fun queue(position: SectionPosition) = ChunkMeshes(ChunkSection::class.java.allocate(), position, InSectionPosition(0, 0, 0), InSectionPosition(15, 15, 15), IntInlineSet(), ChunkMeshTypeMap(), null).also { renderer.loadingQueue += it }
        queue(shown)
        renderer.loadingQueue.work()

        val system = renderer.context.system as DummyRenderSystem
        system.texelsGrowing = true
        queue(far)
        val rebuilt = queue(shown)
        queue(near)
        repeat(3) { renderer.loadingQueue.work() }
        assertSame(renderer.loaded[shown], rebuilt)
        assertNotNull(renderer.loaded[near])
        assertNull(renderer.loaded[far])
        assertEquals(renderer.loadingQueue.size, 1)

        system.texelsGrowing = false
        renderer.loadingQueue.work()
        assertNotNull(renderer.loaded[far])
        assertEquals(renderer.loadingQueue.size, 0)
    }

    fun `workers build near and shown sections while far ones that wait fill the queue`() {
        val renderer = create()
        renderer.context.environment.profiles.rendering.performance.chunkUpdatePriority = 0 // every build by a worker
        val sections = renderer.sections
        val camera = renderer.camera()
        for (x in -1..2) for (z in -1..4) renderer.load(x, z)
        val changed = SectionPosition(camera.x, camera.y, camera.z + 1)
        val shown = SectionPosition(camera.x + 1, camera.y, camera.z + 3)
        val empty = SectionPosition(camera.x + 1, camera.y + 1, camera.z + 3)
        val first = SectionPosition(camera.x - 1, camera.y, camera.z + 2)
        for (position in listOf(changed, shown, first)) renderer.place(position) // the first one waits for its neighbours
        assertTrue(renderer.frames { renderer.loaded[changed] != null && renderer.loaded[shown] != null && sections.hasMesh(empty) })
        assertFalse(sections.hasMesh(first))

        val system = renderer.context.system as DummyRenderSystem
        system.texelsGrowing = true
        for (x in -9..9) for (z in -9..9) if (x !in -1..2 || z !in -1..4) renderer.load(x, z, lit = x != -2 || z != 3)
        for (x in -8..8) for (z in -8..8) for (y in camera.y - 3..camera.y + 3) if (maxOf(abs(x), abs(z)) > 4) renderer.place(SectionPosition(x, y, z))
        val queue = renderer.loadingQueue
        assertTrue(renderer.frames { queue.size >= queue.max && sections.activeWorkers == 0 })
        renderer.frames(5)
        assertTrue(queue.size <= queue.max + sections.maxWorkers, "${queue.size}") // the far ones do not take the room of the others
        assertTrue(sections.queue.size > 0)

        val before = listOf(changed, shown).map { renderer.loaded[it] }
        renderer.place(empty)
        for (position in listOf(changed, shown, empty)) sections.mark(position, false)
        renderer.world.chunks[ChunkPosition(-2, 3)]!!.light.enabled = true
        assertTrue(renderer.frames { renderer.loaded[changed] !== before[0] && renderer.loaded[shown] !== before[1] && renderer.loaded[empty] != null && renderer.loaded[first] != null })
        assertTrue(queue.size in queue.max..queue.max + sections.maxWorkers, "${queue.size}")

        system.texelsGrowing = false
        assertTrue(renderer.frames { queue.size == 0 && sections.queue.size == 0 && sections.activeWorkers == 0 })
    }

    fun `the queue stays bounded while the texel buffers grow`() {
        val renderer = create()
        val camera = renderer.camera()
        val system = renderer.context.system as DummyRenderSystem
        val queue = renderer.loadingQueue
        val near = SectionPosition(camera.x + 1, camera.y, camera.z)
        fun fill(size: Int) {
            while (queue.size < size) queue += ChunkMeshes(ChunkSection::class.java.allocate(), SectionPosition(100 + queue.size, camera.y, camera.z), InSectionPosition(0, 0, 0), InSectionPosition(15, 15, 15), IntInlineSet(), ChunkMeshTypeMap(), null)
        }
        fun taken(): Boolean {
            renderer.sections.queue.add(near, true, 0L)
            repeat(20) {
                renderer.sections.work()
                sleep(5.milliseconds)
                if (renderer.sections.queue.size == 0) return true
            }
            return false
        }
        system.texelsGrowing = true
        fill(queue.max)
        assertTrue(taken())
        fill(2 * queue.max)
        assertFalse(taken())

        queue.clear()
        fill(queue.max)
        system.texelsGrowing = false
        assertFalse(taken()) // the next frame uploads them all
    }

    fun `sections draw in the order of the visible list`() {
        val renderer = create()
        renderer.loadAround()
        val camera = renderer.camera()
        val sections = listOf(camera, SectionPosition(camera.x + 1, camera.y, camera.z), SectionPosition(camera.x - 1, camera.y, camera.z), SectionPosition(camera.x, camera.y, camera.z + 1), SectionPosition(camera.x + 1, camera.y, camera.z + 1))
        for (section in sections) renderer.place(section)
        assertTrue(renderer.frames { sections.all { renderer.loaded[it] != null } })
        renderer.frames(3)

        val expected = renderer.sections.visible.mapNotNull { renderer.loaded[it]?.meshes?.get(ChunkMeshTypes.OPAQUE) }
        assertTrue(expected.size >= 2, "${expected.size}")
        assertEquals(renderer.meshes.meshes[ChunkMeshTypes.OPAQUE.ordinal], expected)
    }

    /** block/entities, Render gate */
    fun `beacon is drawn from the level wide set, not from its section`() {
        val renderer = create()
        renderer.loadAround()
        renderer.load(20, 20)
        val section = renderer.camera()
        val beacon = BlockPosition.of(section) + BlockPosition(4, 5, 6)
        val far = BlockPosition(20 * 16 + 3, 70, 20 * 16 + 5)
        val state = IT.REGISTRIES.block[minecraft("beacon")]!!.states.default
        renderer.place(section)
        renderer.world[beacon] = state
        renderer.world[far] = state
        assertTrue(renderer.global.isEmpty)

        assertTrue(renderer.frames { renderer.loaded[section] != null })
        assertTrue(beacon in renderer.global)
        assertTrue(far in renderer.global)
        assertFalse(far.sectionPosition in renderer.sections.visible)
        assertNull(renderer.loaded[section]!!.entities)

        renderer.world[beacon] = null
        renderer.global.update()
        assertFalse(beacon in renderer.global)
        assertTrue(far in renderer.global)

        renderer.world.chunks.clear()
        renderer.global.update()
        assertTrue(renderer.global.isEmpty)
    }

    fun `active beacons are drawn together by the shaders of a pack, or by the client's own`() {
        for (broken in listOf(null, "beacon_beam__translucent", "beacon_beam__opaque")) beacons { renderer, _, _, draws ->
            val context = renderer.context
            renderer.session::ticker.forceSet(SessionTicker(renderer.session))
            val shapes = ArrayList<Pair<String, Int>>()
            val backend = object : PackBackendFake() {
                override fun shape(program: PackProgram, texture: PackSampled?, vertices: IntArray, count: Int, shape: PackShape, id: Int?, others: Map<String, PackSampled>) = true.also { shapes += (program as Program).name to count }
            }
            context.packEffects = PackEffects(backend, context.packFrame(backend)) { if (it.name == broken) null else PackBackendFake.Program(it) }
            renderer.global.draw(Vec3d(0.5, 64.5, 0.5), 10)
            BlockEntityRenderSystem.of(context).glows.single()()
            val names = listOf("beacon_beam__opaque", "beacon_beam__translucent")
            assertEquals(shapes, names.filter { it != broken }.map { it to 32 })
            assertEquals(draws.size, if (broken == null) 0 else 1, "$broken")
            assertEquals(backend.skipped, if (broken == null) emptyList() else listOf(Triple(PackBatch.WORLD, 32, PackShaderFamilies.BLOCK.stride)), "$broken")
        }
    }

    /** Two active beacons, whose uploads and draws are noted */
    private fun beacons(test: (renderer: ChunkRenderer, positions: List<BlockPosition>, uploads: List<DummyVertexBuffer>, draws: List<DummyVertexBuffer>) -> Unit) {
        val renderer = create()
        val context = renderer.context
        context::thread.forceSet(Thread.currentThread())
        LocalPlayerEntity::class.java.getFieldOrNull("using\$delegate")!!.field[renderer.session.player] = DataObserver(null)
        context.textures.static.create(BeamDrawer.BEACON).apply {
            this::loader.forceSet(DummyTextureLoader)
            load(context)
            renderData = DummyTextureRenderData
            state = TextureStates.LOADED
        }
        renderer.load(0, 0)
        val state = IT.REGISTRIES.block[minecraft("beacon")]!!.states.default
        val positions = listOf(BlockPosition(2, 64, 3), BlockPosition(5, 64, 3))
        for ((index, position) in positions.withIndex()) {
            renderer.world[position] = state
            val beacon = renderer.world.getBlockEntity(position) as BeaconBlockEntity
            beacon.levels = 1
            beacon.published = listOf(BeaconBlockEntity.Section(RGBAColor(50 * index, 120, 220, 255)))
            renderer.global.touch(position.sectionPosition)
        }
        renderer.global.update()

        val render = context.system as DummyRenderSystem
        val uploads = ArrayList<DummyVertexBuffer>()
        val draws = ArrayList<DummyVertexBuffer>()
        render.onUpload = { if (it.struct == BeamDrawer.BeamMeshStruct) uploads += it }
        render.onDraw = { if (it.struct == BeamDrawer.BeamMeshStruct) draws += it as DummyVertexBuffer }
        try {
            test(renderer, positions, uploads, draws)
        } finally {
            renderer.global.close()
            BlockEntityRenderSystem.unload(context)
        }
    }

    fun `active beacons upload one solid mesh and reuse one glow mesh across transparency passes`() = beacons { renderer, positions, uploads, draws ->
        val system = BlockEntityRenderSystem.of(renderer.context)
        renderer.global.draw(Vec3d(0.5, 64.5, 0.5), 10)
        assertEquals(draws.size, 1, "one opaque draw for both beacons")
        val stride = BeamDrawer.BeamMeshStruct.floats
        val solid = draws.single().data.asList().chunked(stride)
        assertEquals(solid.size, 32)
        val centers = solid.chunked(16).map { vertices -> vertices.map { it[0] }.average() }.sorted()
        for ((index, position) in positions.withIndex()) assertEquals(centers[index], system.camera(position).x + 0.5, 0.00001)
        assertEquals(system.glows.size, 1)
        repeat(2) { system.glows.single()() }
        assertEquals(uploads.size, 2)
        assertEquals(draws.size, 3)
        assertSame(draws[1], draws[2])
        assertEquals(draws[1].data.size, draws[0].data.size)
        assertTrue(draws[1].data.asList().chunked(stride).all { it[3].toRawBits() and 0xFF == 32 })
        system.beginFrame()
        assertTrue(system.glows.isEmpty())
    }

    fun `block change in a section that stays non empty reaches the level wide set`() {
        val renderer = create()
        ChunkRendererChangeListener.register(renderer)
        renderer.loadAround()
        val section = renderer.camera()
        renderer.place(section)
        renderer.frame()
        val position = BlockPosition.of(section) + BlockPosition(5, 5, 5)
        val state = IT.REGISTRIES.block[minecraft("beacon")]!!.states.default
        renderer.world[position] = state
        renderer.context.events.fire(WorldUpdateEvent(renderer.session, SingleBlockUpdate(renderer.world.chunks[position.chunkPosition]!!, position, null, state, playerCaused = false)))

        renderer.global.update()
        assertTrue(position in renderer.global)
    }

    fun `new world clears the loaded columns`() {
        val renderer = create()
        renderer.loadAround()
        val section = renderer.camera()
        renderer.place(section)
        assertTrue(renderer.frames { renderer.loaded[section] != null })

        renderer.world.chunks.clear()
        renderer.frame()
        assertNull(renderer.loaded[section])
        assertTrue(renderer.frames { renderer.sections.graph != null })
        renderer.frames(10)
        assertNull(renderer.loaded[section])
        assertTrue(section !in renderer.sections.visible)
    }

    fun `empty set keeps an unloaded column in the mesh grid and forgets one outside it`() {
        val renderer = create()
        val camera = renderer.camera()
        val inside = ChunkPosition(camera.x + 3, camera.z)
        val outside = ChunkPosition(camera.x + 40, camera.z)
        renderer.load(inside.x, inside.z)
        renderer.load(outside.x, outside.z)
        renderer.frame()
        renderer.world.chunks.unload(inside)
        renderer.world.chunks.unload(outside)
        renderer.frame()

        assertTrue(renderer.sections.isEmpty(SectionPosition(inside.x, camera.y, inside.z)))
        assertFalse(renderer.sections.isEmpty(SectionPosition(outside.x, camera.y, outside.z)))
    }

    fun `empty set forgets an unloaded column once it left the mesh grid`() {
        val renderer = create()
        val camera = renderer.camera()
        val column = ChunkPosition(camera.x - 3, camera.z)
        val section = SectionPosition(column.x, camera.y, column.z)
        renderer.load(column.x, column.z)
        renderer.frame()
        renderer.world.chunks.unload(column)
        renderer.frame()
        assertTrue(renderer.sections.isEmpty(section))

        (renderer.context.camera.view.view as FirstPersonView).eyePosition = Vec3d(16.0 * (camera.x + 20) + 8.0, 16.0 * camera.y + 8.0, 16.0 * camera.z + 8.0)
        renderer.frame()

        assertEquals(renderer.sections.cameraBlock.sectionPosition.x, camera.x + 20)
        assertFalse(renderer.sections.isEmpty(section))
    }

    fun `empty set stays bounded while the camera flies over new columns`() {
        val renderer = create()
        val camera = renderer.camera()
        val view = renderer.context.camera.view.view as FirstPersonView
        for (x in camera.x until camera.x + 200) {
            view.eyePosition = Vec3d(16.0 * x + 8.0, 16.0 * camera.y + 8.0, 16.0 * camera.z + 8.0)
            for (z in camera.z - 2..camera.z + 2) renderer.load(x + 12, z)
            for (z in camera.z - 2..camera.z + 2) renderer.world.chunks.unload(ChunkPosition(x - 12, z))
            renderer.frame()
        }
        val sets = SectionMeshManager::class.java.getDeclaredField("emptySections").apply { isAccessible = true }[renderer.sections] as LongSet
        assertTrue(sets.size <= 25 * 5 * renderer.world.dimension.sections, "${sets.size} empty sections")
    }

    fun `section debug lines stay drawn until the worker's replacement is uploaded`() {
        val renderer = create()
        val context = renderer.context
        context::renderer.forceSet(RendererManager::class.java.allocate().also {
            RendererManager::class.java.getFieldOrNull("renderers")!!.field[it] = linkedMapOf(ChunkRenderer to renderer)
        })
        val debug = DebugEntryOptions()
        context::debug.forceSet(debug)
        val subscriber = DebugSubscriber()
        renderer.session::debugSubscriber.forceSet(subscriber)
        val builds = ArrayDeque<Runnable>()
        val overlay = WorldDebugRenderer(renderer.session, context) { builds.addLast(it) }
        val field = WorldDebugRenderer::class.java.getDeclaredField("sectionLines").apply { isAccessible = true }
        val view = context.camera.view.view as FirstPersonView

        fun mesh() = field.get(overlay) as Mesh?

        fun debugFrame() {
            overlay.prePrepareDraw()
            overlay.prepareDrawAsync()
            overlay.postPrepareDraw()
            overlay.postFrameDraw()
        }

        try {
            renderer.loadAround()
            assertTrue(renderer.frames { renderer.sections.graph != null })
            val graph = renderer.sections.graph
            debug[DebugEntries.CHUNK_SECTION_PATHS] = DebugEntryStatus.ALWAYS_ON
            debugFrame()
            assertEquals(builds.size, 1)
            assertNull(mesh())
            builds.removeFirst().run()
            assertNull(mesh(), "the worker must not upload")
            debugFrame()
            val original = checkNotNull(mesh())
            assertEquals(original.state, MeshStates.LOADED)

            view.eyePosition += Vec3d(8.0, 0.0, 0.0)
            assertTrue(renderer.frames { renderer.sections.graph !== graph })
            repeat(2) {
                debugFrame()
                assertTrue(builds.isEmpty(), "at most one terrain update is scheduled per tick")
                assertSame(mesh(), original)
            }

            subscriber.tick()
            debugFrame()
            assertEquals(builds.size, 1)
            assertSame(mesh(), original)
            val offset = context.camera.offset.offset
            view.eyePosition += Vec3d(2.0 * WorldOffset.MAX_DISTANCE, 0.0, 0.0)
            context.camera.offset.draw()
            assertTrue(context.camera.offset.offset != offset)
            debugFrame()
            assertSame(mesh(), original, "a camera rebase must not clear the old mesh")
            builds.removeFirst().run()
            assertEquals(original.state, MeshStates.LOADED)
            debugFrame()
            val moved = checkNotNull(mesh())
            assertNotSame(moved, original)
            assertEquals(original.state, MeshStates.UNLOADED)

            debug[DebugEntries.CHUNK_SECTION_OCTREE] = DebugEntryStatus.ALWAYS_ON
            debugFrame()
            assertEquals(builds.size, 1)
            assertSame(mesh(), moved, "switching views keeps the previous mesh until upload")
            builds.removeFirst().run()
            debugFrame()
            val withOctree = checkNotNull(mesh())
            assertNotSame(withOctree, moved)

            debug[DebugEntries.CHUNK_SECTION_OCTREE] = DebugEntryStatus.NEVER
            debugFrame()
            assertEquals(builds.size, 1)
            debug.reduced = { true }
            debugFrame()
            assertNull(mesh())
            assertEquals(withOctree.state, MeshStates.UNLOADED)
            builds.removeFirst().run()
            debugFrame()
            assertNull(mesh(), "the pending build must not reappear under reduced debug info")
        } finally {
            overlay.unload()
            renderer.unload()
        }
    }

    fun `a finished build leaves no per section entry behind`() {
        val renderer = create()
        val section = renderer.meshed()
        renderer.frames(5)
        for (field in SectionMeshManager::class.java.declaredFields) {
            if (!Map::class.java.isAssignableFrom(field.type)) continue
            field.isAccessible = true
            assertFalse((field[renderer.sections] as Map<*, *>).keys.any { it == section }, field.name)
        }
    }

    private fun ChunkRenderer.drawn() = ChunkMeshTypes.VALUES.flatMap { meshes.meshes[it.ordinal] }

    private fun ChunkRenderer.meshed(): SectionPosition {
        loadAround()
        val section = camera()
        place(section)
        assertTrue(frames { loaded[section] != null && drawn().isNotEmpty() })
        return section
    }

    fun `mesh that left the grid is unloaded only after the visible list dropped it`() {
        val renderer = create()
        val section = renderer.meshed()
        val mesh = renderer.drawn().first()

        renderer.loaded -= section
        renderer.sections.changed = false // the frame runs between the removal and its change notice
        renderer.frame()

        assertEquals(mesh.state, MeshStates.UNLOADED)
        assertTrue(renderer.drawn().isEmpty())
    }

    fun `meshes dropped at a disconnect stay loaded until the render thread dropped them from the visible list`() {
        val renderer = create()
        renderer.meshed()
        val mesh = renderer.drawn().first()

        Thread { renderer.unloadMeshes() }.apply { start(); join() }
        assertEquals(mesh.state, MeshStates.LOADED)
        assertTrue(mesh in renderer.drawn())

        renderer.context.queue.work()
        assertEquals(mesh.state, MeshStates.UNLOADED)
        assertTrue(renderer.drawn().isEmpty())
    }

    /** rendering/terrain rule 83: the old GPU occlusion queries dropped a mesh that covered few pixels (water seen from inside) until the visible list was collected with the camera in another block. */
    fun `meshes of the visible list stay drawn after frames that showed none of them`() {
        val renderer = create()
        renderer.meshed()
        val drawn = renderer.drawn()

        repeat(3) {
            renderer.postDraw()
            renderer.frame()
        }

        assertEquals(renderer.drawn(), drawn)
    }

    fun `frames only draw loaded meshes while other threads drop meshes`() {
        val renderer = create()
        val section = renderer.meshed()
        val stop = AtomicBoolean()
        val dropper = Thread {
            var round = 0
            while (!stop.get()) {
                when (round++ % 3) {
                    0 -> renderer.loaded -= section
                    1 -> renderer.clearMeshes()
                    else -> renderer.unloadMeshes()
                }
                renderer.sections.mark(section, false)
                Thread.sleep(1)
            }
        }
        dropper.start()
        var drawn = 0
        try {
            repeat(3000) {
                renderer.frame()
                renderer.context.queue.work()
                for (mesh in renderer.drawn()) {
                    assertEquals(mesh.state, MeshStates.LOADED)
                    drawn++
                }
            }
        } finally {
            stop.set(true)
            dropper.join()
        }
        assertTrue(drawn > 0)
    }

    fun `unload releases every mesh and drops builds that finish later`() {
        val renderer = create()
        val section = renderer.meshed()
        val meshes = renderer.loaded[section]!!
        renderer.world[BlockPosition.of(section) + BlockPosition(4, 5, 6)] = IT.REGISTRIES.block[minecraft("beacon")]!!.states.default
        renderer.global.touch(section)
        renderer.global.update()
        assertFalse(renderer.global.isEmpty)
        renderer.sections.mark(section, false)
        renderer.sections.extract()
        renderer.sections.compile()
        renderer.sections.work() // a build is queued or running while the renderer unloads

        renderer.unload()

        assertTrue(renderer.global.isEmpty)
        meshes.meshes.forEach { _, mesh -> assertEquals(mesh.state, MeshStates.UNLOADED) }
        assertTrue(renderer.drawn().isEmpty())
        assertNull(renderer.loaded[section])
        for (i in 0 until 400) {
            if (renderer.sections.activeWorkers == 0) break
            sleep(5.milliseconds)
        }
        renderer.context.queue.work()
        assertEquals(renderer.sections.activeWorkers, 0)
        assertEquals(renderer.loadingQueue.size, 0)
        assertEquals(renderer.unloadingQueue.size, 0)
        assertEquals(renderer.cache.references.size, 0)
    }

    /** At a disconnect the session's unload runs before the queued drop of the meshes, and takes the camera with it. */
    fun `meshes dropped at a disconnect are released without the camera once the renderer unloaded`() {
        val renderer = create()
        renderer.meshed()
        val mesh = renderer.drawn().first()

        renderer.unloadMeshes()
        renderer.unload()
        renderer.context::camera.forceSet(unsafeNull())
        ChunkRenderer::class.java.getDeclaredMethod("unloadRetired").apply { isAccessible = true }.invoke(renderer)
        renderer.context.queue.work()

        assertEquals(mesh.state, MeshStates.UNLOADED)
        assertEquals(renderer.unloadingQueue.size, 0)
    }

    fun `chunk data marks no section, its light task marks the columns around it`() {
        val renderer = create()
        ChunkRendererChangeListener.register(renderer)
        renderer.session.events.addParent(renderer.context.events)
        renderer.loadAround()
        val section = renderer.camera()
        val column = section.chunkPosition
        val tracker = renderer.sections.tracker
        val dimension = renderer.world.dimension
        for (x in -1..1) for (z in -1..1) for (y in dimension.minSection..dimension.maxSection) tracker.clean(SectionPosition(column.x + x, y, column.z + z))

        val blocks = arrayOfNulls<Array<BlockState?>?>(dimension.sections)
        blocks[section.y - dimension.minSection] = arrayOfNulls<BlockState?>(ChunkSize.BLOCKS_PER_SECTION).apply { this[0] = TestBlockStates.MODEL1 }
        renderer.world.chunks.update(column, ChunkData(blocks = blocks), false)
        assertFalse(tracker.isDirty(section))

        renderer.world.lightTasks.chunk(column, LightData(BitSet(), BitSet(), BitSet(), BitSet(), emptyList(), emptyList()))
        renderer.world.lightTasks.frame()
        for (x in -1..1) for (z in -1..1) {
            val position = SectionPosition(column.x + x, section.y, column.z + z)
            assertTrue(tracker.isDirty(position), "$position")
            assertFalse(tracker.isPlayerCaused(position), "$position")
        }
    }

    fun `translucent block entity draws follow the sky in both transparency modes until the next frame`() {
        val renderer = create()
        renderer.registerLayers()
        val system = BlockEntityRenderSystem.of(renderer.context)
        val sky = Class.forName(SkyRenderer::class.java.name + "\$BlitLayer").getDeclaredField("INSTANCE").get(null) as RenderLayer
        val drawn = ArrayList<String>()
        system.movingBlocks += { drawn += "block" }
        system.glows += { drawn += "glow" }
        system.models += { drawn += "model" }
        val elements = renderer.layers.elements.sorted().filter { it.layer::class.simpleName == "TranslucentBlockEntitiesLayer" }
        for (element in elements) {
            assertFalse(element.skipped())
            assertTrue(element.layer.priority > sky.priority)
            assertEquals(element.layer.transparency, LayerTransparency.TRANSLUCENT)
            element.renderer()
        }
        assertEquals(drawn, listOf("model", "glow", "block"))
        assertTrue(elements.first().layer.priority in EntityLayer.Shadow.priority + 1 until EntityLayer.Translucent.priority)
        assertTrue(elements[1].layer.priority in EntityLayer.Translucent.priority + 1 until EntityLayer.TranslucentBlocks.priority)
        renderer.postPrepareDraw()
        assertTrue(elements.all { it.skipped() })
    }

    private fun ChunkRenderer.blockEntityLayer(): () -> Unit {
        registerLayers()
        return layers.elements.single { it.layer::class.simpleName == "BlockEntitiesLayer" }.renderer
    }

    private class CountingRenderer(override val entity: BlockEntity) : BlockEntityRenderer {
        var draws = 0
        override fun load() = Unit
        override fun unload() = Unit
        override fun drop() = Unit
        override fun draw() { draws++ }
    }

    private fun ChunkRenderer.blockEntityMesh(position: BlockPosition): Pair<ChunkMeshes, CountingRenderer> {
        world[position] = IT.REGISTRIES.block[minecraft("chest")]!!.states.default
        val drawn = CountingRenderer(world.getBlockEntity(position)!!)
        val section = world.chunks[position.chunkPosition]!![position.sectionHeight]!!
        return ChunkMeshes(section, position.sectionPosition, InSectionPosition(0, 0, 0), InSectionPosition(15, 15, 15), IntInlineSet(), ChunkMeshTypeMap(), arrayOf(drawn)) to drawn
    }

    private fun ChunkRenderer.unloadColumn(position: ChunkPosition) {
        val chunk = world.chunks[position]!!
        world.chunks.unload(position)
        context.events.fire(WorldUpdateEvent(session, ChunkUnloadUpdate(chunk)))
        context.queue.work()
    }

    fun `a section keeps its fade start through an empty recompile until its column is discarded`() {
        val renderer = create()
        renderer.load(0, 0)
        val position = BlockPosition(1, 2, 3)
        val first = renderer.blockEntityMesh(position).first
        renderer.loaded += first
        first.fadeStart = 0L
        renderer.loaded -= position.sectionPosition
        val second = renderer.blockEntityMesh(position).first
        renderer.loaded += second
        assertEquals(second.fadeStart, 0L)

        renderer.discard(LongSet().also { it += position.chunkPosition.raw }) { it.chunkPosition == position.chunkPosition }
        val third = renderer.blockEntityMesh(position).first
        renderer.loaded += third
        assertTrue(third.fadeStart > 0L)
    }

    /** rendering/terrain: a first empty mesh starts the fade, whose entities wait for visibility 0.3; empty recompiles and remeshes keep it. */
    fun `entities follow the fade of a first empty mesh and keep it through empty recompiles and remeshes`() {
        val renderer = create()
        renderer.load(0, 0)
        val position = BlockPosition(1, 2, 3)
        val section = position.sectionPosition
        assertNull(renderer.loaded.fadeStart(section))

        renderer.loaded -= section
        val start = renderer.loaded.fadeStart(section)!!
        assertTrue(renderer.getSectionVisibility(position) < ChunkFade.ENTITY_VISIBILITY)
        assertFalse(VisibilityManager.sectionGate(false, true, renderer.getSectionVisibility(position)))
        renderer.loaded -= section
        assertEquals(renderer.loaded.fadeStart(section), start)
        val mesh = renderer.blockEntityMesh(position).first
        renderer.loaded += mesh
        assertEquals(mesh.fadeStart, start)

        mesh.fadeStart = 0L
        renderer.loaded -= section
        assertEquals(renderer.getSectionVisibility(position), 1.0f)
        assertTrue(VisibilityManager.sectionGate(false, true, renderer.getSectionVisibility(position)))
        val remeshed = renderer.blockEntityMesh(position).first
        renderer.loaded += remeshed
        assertEquals(remeshed.fadeStart, 0L)
        assertTrue(VisibilityManager.sectionGate(false, true, renderer.getSectionVisibility(position)))

        renderer.discard(LongSet().also { it += position.chunkPosition.raw }) { it.chunkPosition == position.chunkPosition }
        assertNull(renderer.loaded.fadeStart(section))
    }

    /** The empty meshes a graph built off the render thread finds are staged: set once the graph is accepted, dropped with a graph of an earlier epoch. */
    fun `a rebuilt graph sets its empty meshes only once accepted for the current epoch`() {
        val renderer = create()
        renderer.loadAround()
        renderer.frame()
        val sections = renderer.sections
        val rebuilt = SectionMeshManager::class.java.getDeclaredField("rebuilt").apply { isAccessible = true }
        for (i in 0 until 400) if (rebuilt[sections] == null) sleep(5.milliseconds)
        val stale = rebuilt[sections]!!
        val discovered = stale.javaClass.getDeclaredField("discovered").apply { isAccessible = true }[stale] as LongSet
        assertFalse(discovered.isEmpty())
        val found = SectionPosition(discovered.toArray().first())
        assertNull(sections.graph)
        assertFalse(sections.hasMesh(found))
        assertNull(renderer.loaded.fadeStart(found))

        SectionMeshManager::class.java.getDeclaredMethod("reset", Boolean::class.javaPrimitiveType).apply { isAccessible = true }(sections, false)
        rebuilt[sections] = stale
        sections.update()
        assertNull(sections.graph)
        assertFalse(sections.hasMesh(found))
        assertNull(renderer.loaded.fadeStart(found))

        assertTrue(renderer.frames { sections.graph != null && sections.hasMesh(found) })
        assertNotNull(renderer.loaded.fadeStart(found))
    }

    /** A far view has many thousands of empty sections and drops a row of columns at once. */
    fun `discarding a column does not go through the empty sections of the others`() {
        val renderer = create()
        val sections = renderer.sections
        val field = SectionMeshManager::class.java.getDeclaredField("empty").apply { isAccessible = true }
        val left = SectionPosition(0, 1, 0)
        val kept = SectionPosition(1, 1, 0)
        field[sections] = object : HashSet<Any>(listOf(left, kept)) {
            override fun iterator() = throw AssertionError("went through every section")
            override fun removeIf(filter: java.util.function.Predicate<in Any>) = throw AssertionError("went through every section")
        }
        SectionMeshManager::class.java.getDeclaredMethod("discard", LongSet::class.java).apply { isAccessible = true }(sections, LongSet().also { it += ChunkPosition(0, 0).raw })
        assertFalse(sections.hasMesh(left))
        assertTrue(sections.hasMesh(kept))
    }

    /** Reset and column discards cancel builds with commits held off, so a commit in progress finishes first and none publishes after them. */
    fun `reset and discard wait for a commit in progress`() {
        val renderer = create()
        renderer.loadAround()
        renderer.frame()
        val sections = renderer.sections
        val reset = SectionMeshManager::class.java.getDeclaredMethod("reset", Boolean::class.javaPrimitiveType).apply { isAccessible = true }
        val discard = SectionMeshManager::class.java.getDeclaredMethod("discard", LongSet::class.java).apply { isAccessible = true }
        val calls = listOf<() -> Unit>({ reset(sections, false) }, { discard(sections, LongSet().also { it += ChunkPosition(0, 0).raw }) })
        for (call in calls) {
            val task = sections.queue.add(SectionPosition(0, 4, 0), false, 0L)
            val entered = CountDownLatch(1)
            val finish = CountDownLatch(1)
            val commit = Thread { sections.queue.commit(task) { entered.countDown(); finish.await() } }.apply { start() }
            assertTrue(entered.await(5, TimeUnit.SECONDS))
            val done = AtomicBoolean(false)
            val caller = Thread { call(); done.set(true) }.apply { start() }
            sleep(50.milliseconds)
            assertFalse(done.get())
            finish.countDown()
            commit.join(5000)
            caller.join(5000)
            assertTrue(done.get())
        }
    }

    fun `block entities draw from the view eye until their column is forgotten`() {
        val renderer = create()
        ChunkRendererChangeListener.register(renderer)
        val draw = renderer.blockEntityLayer()
        renderer.load(0, 0)
        val position = BlockPosition(1, 2, 3)
        val (mesh, drawn) = renderer.blockEntityMesh(position)
        renderer.loaded += mesh
        mesh.fadeStart = 0L
        renderer.meshes.add(mesh)

        val view = renderer.context.camera.view.view as FirstPersonView
        view.eyePosition = Vec3d(1.5, 66.5, 3.5)
        draw()
        assertEquals(drawn.draws, 0)
        view.eyePosition = Vec3d(1.5, 65.5, 3.5)
        draw()
        assertEquals(drawn.draws, 1)

        renderer.unloadColumn(position.chunkPosition)
        draw()
        assertEquals(drawn.draws, 1)
        assertNull(mesh.entities)
        assertSame(renderer.loaded[position.sectionPosition], mesh)
    }

    @Suppress("UNCHECKED_CAST")
    fun `a sign between chests does not interrupt their batch and the section fade still gates both`() {
        val renderer = create()
        val context = renderer.context
        context::thread.forceSet(Thread.currentThread())
        context::shaders.forceSet(ShaderManager(context))
        context::framebuffer.forceSet(FramebufferManager::class.java.allocate())
        context::renderer.forceSet(RendererManager(context))
        context::models.forceSet(ModelLoader(context))
        context::skeletal.forceSet(SkeletalManager(context))
        context.textures::whiteTexture.forceSet(CodeTexturePart(DummyTexture(), size = Vec2i(16, 16)))
        context.font = GuiRenderTestUtil.font()
        renderer.load(0, 0)
        val position = BlockPosition(1, 2, 3)
        val (section, _) = renderer.blockEntityMesh(position)
        renderer.loaded += section
        (context.camera.view.view as FirstPersonView).eyePosition = Vec3d(1.5, 2.5, 0.5)
        renderer.session.profiles.block.rendering.chunkFade = 1.0f

        val dummy = context.system as DummyRenderSystem
        val buffer = DummyVertexBuffer(dummy, PositionOnlyMeshStruct)
        val model = BakedSkeletalModel(Mesh(buffer).apply { load() }, BakedSkeletalTransform(0, Vec3f.EMPTY, emptyMap()), 1, emptyMap())
        val first = renderer.world.getBlockEntity(position) as StorageBlockEntity
        val name = BlockEntityModelRegistry.chest(ChestBlockEntityRenderer.material(first, context.models.christmas), ChestBlockEntityRenderer.type(first))
        val baked = SkeletalLoader::class.java.getDeclaredField("baked").apply { isAccessible = true }.get(context.models.skeletal) as MutableMap<ResourceLocation, BakedSkeletalModel>
        baked[name] = model

        val secondPosition = BlockPosition(4, 2, 3)
        renderer.world[secondPosition] = first.state
        val second = renderer.world.getBlockEntity(secondPosition) as StorageBlockEntity
        val signPosition = BlockPosition(2, 2, 3)
        renderer.world[signPosition] = IT.REGISTRIES.block[minecraft("oak_sign")]!!.states.default
        val sign = renderer.world.getBlockEntity(signPosition) as SignBlockEntity
        sign.front.text[0] = TextComponent("Sign")
        val placed = listOf(ChestBlockEntityRenderer(first, context), SignTextRenderer(sign, context), ChestBlockEntityRenderer(second, context))
        placed.forEach { it.load() }
        renderer.meshes.entities.addAll(placed)
        val draw = renderer.blockEntityLayer()
        val draws = ArrayList<DummyVertexBuffer>()
        dummy.onDraw = { draws += it as DummyVertexBuffer }
        try {
            context.skeletal.postInit()
            section.fadeStart = System.currentTimeMillis()
            draw()
            assertTrue(draws.isEmpty())
            section.fadeStart = 0L
            draw()
            assertEquals(buffer.instanced, listOf(2))
            assertEquals(draws.size, 2)
            assertSame(draws.first(), buffer)
            assertEquals(draws.last().struct, ChunkMeshBuilder.ChunkMeshStruct)
        } finally {
            dummy.onDraw = null
            placed.forEach { it.unload() }
            context.skeletal.unload()
            BlockEntityRenderSystem.unload(context)
        }
    }

    /** rendering/block-breaking-outline: crumbling comes from a block entity drawn this frame, in a section faded in to at least 0.3, within its own view distance. */
    fun `crumbling block entity is the one drawn this frame`() {
        val renderer = create()
        renderer.load(0, 0)
        val position = BlockPosition(1, 2, 3)
        val (mesh, drawn) = renderer.blockEntityMesh(position)
        renderer.loaded += mesh
        renderer.meshes.add(mesh)
        val view = renderer.context.camera.view.view as FirstPersonView
        view.eyePosition = Vec3d(1.5, 42.5, 3.5)

        mesh.fadeStart = System.currentTimeMillis()
        assertNull(renderer.drawnBlockEntity(position))
        mesh.fadeStart = 0L
        assertSame(renderer.drawnBlockEntity(position), drawn)
        assertNull(renderer.drawnBlockEntity(position + BlockPosition(1, 0, 0)))
        view.eyePosition = Vec3d(1.5, 66.5, 3.5)
        assertNull(renderer.drawnBlockEntity(position))
    }

    fun `a mesh queued when its column unloads is uploaded without its block entities`() {
        val renderer = create()
        ChunkRendererChangeListener.register(renderer)
        val draw = renderer.blockEntityLayer()
        renderer.load(0, 0)
        val position = BlockPosition(1, 2, 3)
        val (mesh, drawn) = renderer.blockEntityMesh(position)
        renderer.loadingQueue += mesh

        renderer.unloadColumn(position.chunkPosition)
        renderer.loadingQueue.work()
        mesh.fadeStart = 0L
        renderer.meshes.add(mesh)
        (renderer.context.camera.view.view as FirstPersonView).eyePosition = Vec3d(1.5, 65.5, 3.5)
        draw()

        assertEquals(drawn.draws, 0)
        assertNull(mesh.entities)
    }

    /** Runs [test] with a block whose geometry [fails], given how many sections are built at that time. */
    private fun detailed(fails: (building: Int) -> Boolean, error: () -> OutOfMemoryError = { TerrainMemoryError("test") }, test: (ChunkRenderer, List<OutOfMemoryError>) -> Unit) {
        val state = TestBlockStates.MODEL1
        val model = state.model!!
        val building = AtomicInteger()
        val failures = CopyOnWriteArrayList<OutOfMemoryError>()
        val type = BlockRender::class.java
        state.model = Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, arguments ->
            if (arguments?.firstOrNull() !is WorldRenderProps) return@newProxyInstance method.invoke(model, *(arguments ?: emptyArray()))
            building.incrementAndGet()
            try {
                sleep(20.milliseconds)
                if (fails(building.get())) throw error()
                method.invoke(model, *arguments)
            } finally {
                building.decrementAndGet()
            }
        } as BlockRender
        try {
            val renderer = create()
            renderer.context.reloadFailed = { failures += it as OutOfMemoryError }
            renderer.loadAround()
            test(renderer, failures)
            renderer.unload()
        } finally {
            state.model = model
        }
    }

    fun `sections that only fit one after the other are all built`() = detailed({ it > 1 }) { renderer, failures ->
        val camera = renderer.camera()
        for (x in -1..1) for (z in -1..1) renderer.place(SectionPosition(camera.x + x, camera.y, camera.z + z))
        assertTrue(renderer.frames { renderer.sections.visible.let { it.size > 1 && it.all { section -> renderer.loaded[section] != null } } }, "${renderer.sections.visible}")
        assertEquals(failures, emptyList<Throwable>())
    }

    fun `sections built at once wait for the one that is built alone, too`() = detailed({ it > 1 }) { renderer, failures ->
        renderer.session.profiles.rendering.performance.chunkUpdatePriority = ChunkUpdatePriority.PLAYER_AFFECTED.ordinal
        val camera = renderer.camera()
        for (x in -1..1) for (z in -1..1) renderer.place(SectionPosition(camera.x + x, camera.y, camera.z + z))
        repeat(40) {
            renderer.sections.mark(camera, true)
            renderer.frame()
            sleep(5.milliseconds)
        }
        assertTrue(renderer.frames { renderer.sections.visible.let { it.size > 1 && it.all { section -> renderer.loaded[section] != null } } }, "${renderer.sections.visible}")
        assertEquals(failures, emptyList<Throwable>())
    }

    fun `any allocation that fails next to other builds is tried again alone`() = detailed({ it > 1 }, { OutOfMemoryError("Java heap space") }) { renderer, failures ->
        val camera = renderer.camera()
        for (x in -1..1) for (z in -1..1) renderer.place(SectionPosition(camera.x + x, camera.y, camera.z + z))
        assertTrue(renderer.frames { renderer.sections.visible.let { it.size > 1 && it.all { section -> renderer.loaded[section] != null } } }, "${renderer.sections.visible}")
        assertEquals(failures, emptyList<Throwable>())
    }

    fun `a mesh that can not be sorted keeps its order and its packs`() = detailed({ false }) { renderer, failures ->
        val section = renderer.camera()
        renderer.place(section)
        assertTrue(renderer.frames { renderer.loaded[section] != null })
        val sorts = AtomicInteger()
        renderer.sections.queue.resort(section, 0L) { sorts.incrementAndGet(); throw TerrainMemoryError("test") }
        // again alone, and once more for each worker that was about to end then
        assertTrue(renderer.frames { sorts.get() >= 2 && renderer.sections.activeWorkers == 0 && renderer.sections.queue.size == 0 }, "$sorts")
        val tries = sorts.get()
        renderer.frames(10)
        assertEquals(sorts.get(), tries)
        assertEquals(failures, emptyList<Throwable>())
    }

    fun `a build that was cancelled does not drop the packs`() {
        val started = AtomicInteger()
        val release = CountDownLatch(1)
        detailed({
            val build = started.incrementAndGet()
            if (build == 2) release.await(10, TimeUnit.SECONDS) // the one that is alone
            build <= 2
        }) { renderer, failures ->
            val section = renderer.camera()
            renderer.place(section)
            assertTrue(renderer.frames { started.get() == 2 })
            renderer.sections.requestReset()
            renderer.frame() // cancels it
            release.countDown()
            assertTrue(renderer.frames { renderer.loaded[section] != null })
            assertEquals(failures, emptyList<Throwable>())
        }
    }

    fun `a section that does not fit alone drops the packs once and is built with the next ones`() {
        var fits = false
        val most = AtomicInteger()
        detailed({ building -> if (fits) most.accumulateAndGet(building, ::maxOf); !fits }) { renderer, failures ->
            val section = renderer.camera()
            renderer.place(section)
            assertTrue(renderer.frames { failures.isNotEmpty() })
            renderer.frames(20)
            assertEquals(failures.size, 1)
            assertTrue(failures.single() is PackMemoryError)
            assertNull(renderer.loaded[section])

            fits = true
            for (x in -1..1) for (z in -1..1) renderer.place(SectionPosition(section.x + x, section.y, section.z + z))
            renderer.sections.requestReset()
            assertTrue(renderer.frames { renderer.loaded[section] != null })
            assertTrue(renderer.frames { renderer.sections.visible.all { renderer.loaded[it] != null } })
            if (renderer.sections.maxWorkers > 1) assertTrue(most.get() > 1, "still one after the other")
        }
    }
}
