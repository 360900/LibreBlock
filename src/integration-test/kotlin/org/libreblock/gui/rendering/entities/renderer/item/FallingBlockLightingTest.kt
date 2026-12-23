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

package org.libreblock.gui.rendering.entities.renderer.item

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.enums.inline.enums.IntInlineEnumSet
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.config.profile.profiles.rendering.RenderingProfile
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.item.FallingBlockEntity
import org.libreblock.data.registries.biomes.Biome
import org.libreblock.data.registries.blocks.TestBlocks
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.dimension.CardinalLight
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.RGBColor.Companion.rgb
import org.libreblock.data.world.biome.source.DummyBiomeSource
import org.libreblock.data.world.chunk.light.engine.LightLayer
import org.libreblock.data.world.chunk.light.engine.LightStorage
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.mesher.TerrainSeeds
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.visibility.EntityVisibilityLevels
import org.libreblock.gui.rendering.models.block.state.baked.BakedFace
import org.libreblock.gui.rendering.models.block.state.baked.BakedModel
import org.libreblock.gui.rendering.models.block.state.baked.Shades.Companion.shade
import org.libreblock.gui.rendering.models.block.state.render.BlockRender
import org.libreblock.gui.rendering.models.block.state.render.WorldRenderProps
import org.libreblock.gui.rendering.models.util.CuboidUtil
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.system.dummy.texture.DummyTexture
import org.libreblock.gui.rendering.tint.TintManager
import org.libreblock.gui.rendering.tint.TintProvider
import org.libreblock.gui.rendering.tint.TintProviderFlags
import org.libreblock.gui.rendering.tint.TintedBlock
import org.libreblock.gui.rendering.util.mesh.uv.array.UnpackedUVArray
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.lang.reflect.Proxy
import java.util.Random
import kotlin.time.TimeSource.Monotonic

/** Falling blocks take their light, face shade and tint from the cell that contains them, like moving piston blocks. */
@Test(groups = ["entities"])
class FallingBlockLightingTest {

    private class Scene(cardinal: CardinalLight = CardinalLight.DEFAULT) : AutoCloseable {
        val session = SessionTestUtil.createSession(1, light = true, dimension = DimensionProperties(cardinalLight = cardinal))
        val entities = EntityRendererTestUtil.create(session)
        val context = entities.context
        val draws = ArrayList<DummyVertexBuffer>()
        val renderer: FallingBlockEntityRenderer

        init {
            context.profile = RenderingProfile()
            context::tints.forceSet(TintManager(context))
            context::thread.forceSet(Thread.currentThread())
            renderer = entities.create(FallingBlockEntity, 0.98f, 0.98f) as FallingBlockEntityRenderer
            (context.system as DummyRenderSystem).onDraw = { draws += it as DummyVertexBuffer }
        }

        fun fall(state: BlockState) = renderer.entity::blockState.forceSet(DataObserver(state))

        fun move(x: Double, y: Double = 64.0) {
            renderer.entity.forceTeleport(Vec3d(x, y, 8.5))
            renderer.entity.renderInfo.reset()
        }

        fun frame() {
            draws.clear()
            renderer.updateVisibility(EntityVisibilityLevels.VISIBLE)
            renderer.update(Monotonic.markNow())
            entities.queue.work()
            renderer.block.prepare()
            renderer.block.draw()
        }

        /** The vertices of each face, in the order of the directions. */
        fun faces(): List<List<List<Float>>> {
            frame()
            val buffer = draws.single()
            return buffer.data.toList().chunked(buffer.struct.floats).chunked(4)
        }

        override fun close() {
            renderer.block.unload()
            BlockEntityRenderSystem.unload(context)
        }
    }

    private fun cube(tint: Int = -1) = BakedModel(Array(Directions.SIZE) {
        val direction = Directions[it]
        arrayOf(BakedFace(CuboidUtil.positions(direction, Vec3f.EMPTY, Vec3f(1.0f)), UnpackedUVArray(FloatArray(8)), direction.shade, tint, direction, DummyTexture(), direction = direction))
    }, arrayOfNulls(Directions.SIZE), null, null)

    fun `faces follow the cardinal light of the dimension`() {
        for (cardinal in CardinalLight.entries) Scene(cardinal).use { scene ->
            scene.fall(TestBlocks.TestBlock(libreblock("falling_cube")).states.default.apply { model = cube() })
            scene.move(8.5)
            for ((index, face) in scene.faces().withIndex()) {
                for (vertex in face) assertEquals(vertex[8], (cardinal[Directions[index]] * 255.0f).toInt() / 255.0f, 1e-6f, "$cardinal ${Directions[index]}")
            }
        }
    }

    fun `corners blend the light around the cell`() = Scene().use { scene ->
        scene.session.world[BlockPosition(0, 64, 0)] = scene.session.registries.block[minecraft("stone")]!!.states.default // light needs a section with blocks
        val light = scene.session.world.light
        light.run()
        val layer = LightLayer(value = 4)
        layer[BlockPosition(9, 65, 8).inSectionPosition.index] = 12
        light.block.handoff(LightStorage.key(0, 4, 0), layer)
        light.run()
        scene.fall(TestBlocks.TestBlock(libreblock("falling_cube")).states.default.apply { model = cube() })
        scene.move(8.5)
        for (vertex in scene.faces()[Directions.UP.ordinal]) assertEquals(vertex[6], if (vertex[0] == 1.0f) 96.0f else 64.0f)

        light.block.handoff(LightStorage.key(0, 4, 0), LightLayer(value = 9))
        light.run()
        for (vertex in scene.faces()[Directions.UP.ordinal]) assertEquals(vertex[6], 144.0f)
    }

    fun `tint follows the biome while falling`() = Scene().use { scene ->
        val biomes = listOf(0x112233, 0x445566).map { Biome(libreblock("falling_$it"), 0.5f, 0.5f, grassColor = it.rgb()) }
        for ((x, biome) in biomes.withIndex()) scene.session.world.chunks[BlockPosition(x * 16, 64, 8).chunkPosition]!!.biomeSource = DummyBiomeSource(biome)
        val block = object : TestBlocks.TestBlock(libreblock("falling_tinted")), TintedBlock {
            override val tintProvider = object : TintProvider {
                override val flags = IntInlineEnumSet<TintProviderFlags>() + TintProviderFlags.BIOME
                override fun getBlockTint(state: BlockState, biome: Biome?, position: BlockPosition, tintIndex: Int) = biome!!.grassColor!!
            }
        }
        scene.fall(BlockState(block, emptyMap(), BlockStateFlags.of(block)).apply { model = cube(tint = 0) })
        for ((x, biome) in listOf(15.5, 16.5).zip(biomes)) {
            scene.move(x)
            for (vertex in scene.faces().flatten()) assertEquals(vertex[5].toRawBits() and 0xFFFFFF, biome.grassColor!!.rgb and 0xFFFFFF)
        }
    }

    fun `model parts keep the seed of the start position`() = Scene().use { scene ->
        val seeds = ArrayList<Long>()
        val model = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(BlockRender::class.java)) { _, method, arguments ->
            (arguments?.firstOrNull() as? WorldRenderProps)?.let { seeds += it.random!!.nextLong() }
            if (method.returnType == Boolean::class.javaPrimitiveType) false else null
        } as BlockRender
        val state = TestBlocks.TestBlock(libreblock("falling_seeded")).states.default.apply { this.model = model }
        scene.fall(state)
        for (y in listOf(70.0, 69.0)) {
            scene.move(8.5, y)
            scene.frame()
        }
        assertEquals(seeds, List(2) { Random(TerrainSeeds.seedPosition(state, scene.renderer.entity.spawnPosition).hash).nextLong() })
    }

    fun `a block that landed is no longer drawn`() = Scene().use { scene ->
        val state = TestBlocks.TestBlock(libreblock("falling_cube")).states.default.apply { model = cube() }
        scene.fall(state)
        scene.move(8.5)
        scene.frame()
        assertEquals(scene.draws.size, 1)
        scene.session.world[BlockPosition(8, 64, 8)] = state
        scene.frame()
        assertTrue(scene.draws.isEmpty())
    }

    fun `a block without a block model keeps its shadow and name`() = Scene().use { scene ->
        scene.fall(TestBlocks.TestBlock(minecraft("chest")).states.default.apply { model = BakedModel(Array(Directions.SIZE) { emptyArray() }, arrayOfNulls(Directions.SIZE), null, null) })
        scene.move(8.5)
        scene.frame()
        assertTrue(scene.draws.isEmpty())
        assertTrue(scene.renderer.showsName)
        assertEquals(scene.renderer.shadowRadius, FallingBlockEntityRenderer.SHADOW)
    }

    fun `a sign draws its block model only`() = Scene().use { scene ->
        scene.fall(TestBlocks.TestBlock(minecraft("oak_sign")).states.default.apply { model = cube() })
        scene.move(8.5)
        assertEquals(scene.faces().size, Directions.SIZE)
    }
}
