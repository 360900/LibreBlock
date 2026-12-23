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

package org.libreblock.gui.rendering.chunk.entities.renderer.piston

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.config.profile.profiles.rendering.RenderingProfile
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.redstone.piston.PistonBlockEntity
import org.libreblock.data.registries.blocks.TestBlocks
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.dimension.CardinalLight
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBArray
import org.libreblock.data.world.chunk.light.engine.LightLayer
import org.libreblock.data.world.chunk.light.engine.LightStorage
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.camera.view.person.FirstPersonView
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.chunk.mesher.TerrainSeeds
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.models.block.state.baked.BakedFace
import org.libreblock.gui.rendering.models.block.state.baked.BakedModel
import org.libreblock.gui.rendering.models.block.state.baked.Shades.Companion.shade
import org.libreblock.gui.rendering.models.block.state.render.BlockRender
import org.libreblock.gui.rendering.models.block.state.render.WorldRenderProps
import org.libreblock.gui.rendering.models.util.CuboidUtil
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.system.dummy.texture.DummyDynamicTexture
import org.libreblock.gui.rendering.system.dummy.texture.DummyTexture
import org.libreblock.gui.rendering.tint.TintManager
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.libreblock.gui.rendering.util.mesh.uv.array.UnpackedUVArray
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.testng.Assert.assertEquals
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.Random
import kotlin.math.roundToInt

/** Moving pistons draw their block state through the position-seeded block model path. */
@Test(groups = ["block_entity_rendering"])
class MovingPistonRendererTest {

    /** Records the position-seed draws and rejects the unseeded model path. */
    private class Model(override val translucent: Boolean = false, val texture: ShaderTexture? = null) : BlockRender {
        val builds = mutableListOf<Long>()

        override fun render(consumer: BlockVertexConsumer, state: BlockState, tints: RGBArray?, offset: Vec3f?, light: ByteArray?, random: Random?) {
            builds += random!!.nextLong()
            if (texture != null) consumer.addQuad(Vec3f.EMPTY, FloatArray(12), PackedUVArray(), texture, 0, ChatColors.WHITE.rgb(), IntArray(4))
        }

        override fun render(consumer: BlockVertexConsumer, state: BlockState, tints: RGBArray?, offset: Vec3f?, light: ByteArray?) =
            throw AssertionError("moving blocks must be drawn with a position-seeded random")

        override fun render(props: WorldRenderProps, position: BlockPosition, state: BlockState, entity: BlockEntity?, tints: RGBArray?): Boolean {
            render(props.mesh, state, tints, props.offset, props.light, props.random)
            return texture != null
        }
        override fun render(gui: GUIRenderer, offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?, size: Vec2f, stack: ItemStack, tints: RGBArray?) = throw AssertionError()
        override fun render(offset: Vec3f, consumer: BlockVertexConsumer, stack: ItemStack, tints: RGBArray?) = throw AssertionError()
    }

    private fun seed(state: BlockState, position: BlockPosition) = Random(TerrainSeeds.seedPosition(state, position).hash).nextLong()

    private fun state(name: String, model: BlockRender): BlockState {
        val state = TestBlocks.TestBlock(libreblock(name)).states.default
        state.model = model
        return state
    }

    private fun setup(cardinal: CardinalLight = CardinalLight.NETHER): RenderContext {
        val session = SessionTestUtil.createSession(1, light = true, dimension = DimensionProperties(cardinalLight = cardinal))
        val context = EntityRendererTestUtil.createContext(session)
        context.profile = RenderingProfile()
        context::tints.forceSet(TintManager(context))
        context::thread.forceSet(Thread.currentThread())
        return context
    }

    fun `piston stone keeps its geometry and uses live face and corner lighting at the source`() {
        val context = setup()
        val session = context.requireSession()
        val position = BlockPosition(10, 64, 0)
        val faces = Array(Directions.SIZE) { emptyArray<BakedFace>() }
        for (direction in listOf(Directions.UP, Directions.EAST)) {
            faces[direction.ordinal] = arrayOf(BakedFace(CuboidUtil.positions(direction, Vec3f.EMPTY, Vec3f(1.0f)),
                UnpackedUVArray(FloatArray(8)), direction.shade, -1, direction, DummyTexture(), direction = direction))
        }
        val moved = state("moving_stone", BakedModel(faces, arrayOfNulls(Directions.SIZE), null, null))
        val stone = session.registries.block[minecraft("stone")]!!.states.default
        val world = session.world
        val topEast = position + Directions.UP
        surround(context, position - Directions.EAST, stone)
        val light = world.light
        light.run()
        val section = LightStorage.key(0, 4, 0)
        val north = LightStorage.key(0, 4, -1)
        light.sky.handoff(section, LightLayer(value = 15))
        light.block.handoff(north, LightLayer(value = 4))
        val layer = LightLayer(value = 4)
        val aboveSource = (position - Directions.EAST + Directions.UP).inSectionPosition.index
        layer[aboveSource] = 8
        layer[position.inSectionPosition.index] = 2
        layer[topEast.inSectionPosition.index] = 12
        light.block.handoff(section, layer)
        light.run()

        val draws = ArrayList<DummyVertexBuffer>()
        (context.system as DummyRenderSystem).onDraw = { draws += it as DummyVertexBuffer }
        val renderer = MovingPistonRenderer(entity(context, moved, position, Directions.EAST, progress = 0.5f), context)
        fun vertices(): List<List<Float>> {
            renderer.draw()
            val buffer = draws.last()
            return buffer.data.toList().chunked(buffer.struct.floats)
        }
        try {
            context.profile.light.ambientOcclusion = false
            val flat = vertices()
            assertEquals(flat.map { it[6] to it[7] }, List(4) { 128f to 240f } + List(4) { 32f to 240f })
            assertEquals(BlockEntityRenderSystem.of(context).block.matrix[0, 3], 9.5f, 1e-6f)
            val updated = layer.copy().apply { this[aboveSource] = 5 }
            light.block.handoff(section, updated)
            light.run()
            assertEquals(vertices().take(4).map { it[6] }, List(4) { 80f })

            context.profile.light.ambientOcclusion = true
            val top = vertices().take(4)
            for (vertex in top) {
                val east = vertex[0] == 1.0f
                assertEquals(vertex[6], if (east) 100f else 68f)
                assertEquals(vertex[8], 229 / 255.0f, 1e-6f)
            }

            val buffer = draws.last()
            val unrelated = BlockPosition(0, 64, 8)
            light.block.handoff(section, updated.copy().apply { this[unrelated.inSectionPosition.index] = 9 })
            light.run()
            world[unrelated] = stone
            renderer.draw()
            assertSame(draws.last(), buffer)

            world[topEast] = null
            renderer.draw()
            assertSame(draws.last(), buffer)
        } finally {
            renderer.unload()
            BlockEntityRenderSystem.unload(context)
        }
    }

    /** The brightness bytes of [moved]'s [direction] quad between [from] and [to], smoothly lit with real stone on all sides. */
    private fun brightness(moved: String, direction: Directions, from: Vec3f = Vec3f.EMPTY, to: Vec3f = Vec3f(1.0f)): List<Int> {
        val context = setup(CardinalLight.DEFAULT)
        val session = context.requireSession()
        val source = BlockPosition(9, 64, 8)
        val stone = session.registries.block[minecraft("stone")]!!.states.default
        for (x in -1..1) for (y in -1..1) for (z in -1..1) session.world[source + BlockPosition(x, y, z)] = stone
        val faces = Array(Directions.SIZE) { emptyArray<BakedFace>() }
        faces[direction.ordinal] = arrayOf(BakedFace(CuboidUtil.positions(direction, from, to), UnpackedUVArray(FloatArray(8)), direction.shade, -1, null, DummyTexture(), direction = direction))
        val state = session.registries.block[minecraft(moved)]!!.states.default
        val previous = state.block.model
        state.block.model = BakedModel(faces, arrayOfNulls(Directions.SIZE), null, null)
        lateinit var buffer: DummyVertexBuffer
        (context.system as DummyRenderSystem).onDraw = { buffer = it as DummyVertexBuffer }
        val renderer = MovingPistonRenderer(entity(context, state, source + Directions.EAST, Directions.EAST, progress = 0.5f), context)
        try {
            context.profile.light.ambientOcclusion = true
            renderer.draw()
            return buffer.data.toList().chunked(buffer.struct.floats).map { (it[8] * 255.0f).roundToInt() }
        } finally {
            state.block.model = previous
            renderer.unload()
            BlockEntityRenderSystem.unload(context)
        }
    }

    fun `a moved stone between real stones is not darkened`() {
        assertEquals(brightness("stone", Directions.UP), List(4) { 255 })
        assertEquals(brightness("stone", Directions.NORTH), List(4) { 204 })
    }

    fun `the inner cube of a moved slime block is not darkened`() {
        val from = Vec3f(3 / 16.0f)
        val to = Vec3f(13 / 16.0f)
        assertEquals(brightness("slime_block", Directions.UP, from, to), List(4) { 255 })
        assertEquals(brightness("slime_block", Directions.NORTH, from, to), List(4) { 204 })
    }

    fun `the inner cube of a translucent moving block is drawn before the outer faces in front of it`() {
        val context = setup()
        val position = BlockPosition(10, 64, 8)
        val sides = listOf(Directions.NORTH, Directions.SOUTH)
        val faces = Array(Directions.SIZE) { emptyArray<BakedFace>() }
        for (side in sides) faces[side.ordinal] = arrayOf(0.0f, 3 / 16.0f).map {
            BakedFace(CuboidUtil.positions(side, Vec3f(it), Vec3f(1.0f - it)), UnpackedUVArray(FloatArray(8)), side.shade, -1, null, DummyTexture(), direction = side, transparency = TextureTransparencies.TRANSLUCENT)
        }.toTypedArray()
        val model = BakedModel(faces, arrayOfNulls(Directions.SIZE), null, null)
        lateinit var buffer: DummyVertexBuffer
        (context.system as DummyRenderSystem).onDraw = { buffer = it as DummyVertexBuffer }
        val renderer = MovingPistonRenderer(entity(context, state("moving_slime", model), position, Directions.EAST, progress = 0.5f), context)
        val system = BlockEntityRenderSystem.of(context)

        /** The z of the quads in the order they are drawn in, in sixteenths. */
        fun order(z: Double): List<Int> {
            (context.camera.view.view as FirstPersonView).eyePosition = Vec3d(10.0, 64.5, z)
            system.clearTranslucent()
            renderer.draw()
            system.movingBlocks.forEach { it() }
            val perQuad = buffer.indices.size / 4
            return List(4) { (buffer.data[buffer.indices[it * perQuad] * buffer.struct.floats + 2] * 16.0f).roundToInt() }
        }
        try {
            assertEquals(order(0.0), listOf(16, 13, 3, 0))
            assertEquals(order(20.0), listOf(0, 3, 13, 16))
        } finally {
            renderer.unload()
            BlockEntityRenderSystem.unload(context)
        }
    }

    private fun surround(context: RenderContext, center: BlockPosition, state: BlockState) {
        val world = context.requireSession().world
        for (x in -1..1) for (y in -1..2) for (z in -1..1) {
            if (x == 0 && y == 0 && z == 0) continue
            world[BlockPosition(center.x + x, center.y + y, center.z + z)] = state
        }
    }

    fun `a flat quad off the boundary of a partial collision block takes its own shade`() {
        assertEquals(brightness("soul_sand", Directions.UP, to = Vec3f(1.0f, 0.875f, 1.0f)), List(4) { 204 })
    }

    private fun entity(context: RenderContext, moved: BlockState, position: BlockPosition, facing: Directions, progress: Float): PistonBlockEntity {
        val session = context.requireSession()
        val state = session.registries.block[minecraft("moving_piston")]!!.states.default
        return PistonBlockEntity(session, position, state).apply {
            setMovement(moved, facing, extending = true, source = false, progress = progress)
        }
    }

    fun `moving piston models are seeded at their lookup position`() {
        val context = setup()
        try {
            val model = Model()
            val moved = state("moving_seed_a", model)
            val entity = entity(context, moved, BlockPosition(10, 64, 0), Directions.EAST, progress = 0.5f)
            MovingPistonRenderer(entity, context).draw()

            val lookup = BlockPosition(9, 64, 0)
            assertEquals(model.builds, listOf(seed(moved, lookup)))
        } finally {
            BlockEntityRenderSystem.unload(context)
        }
    }

    fun `only translucent moving blocks wait for the translucent draws`() {
        val context = setup()
        try {
            var draws = 0
            (context.system as DummyRenderSystem).onDraw = { draws++ }
            val system = BlockEntityRenderSystem.of(context)
            for (translucent in listOf(false, true)) {
                draws = 0
                val moved = state("moving_$translucent", Model(translucent, DummyDynamicTexture("moving")))
                MovingPistonRenderer(entity(context, moved, BlockPosition(10, 64, 0), Directions.EAST, progress = 0.5f), context).draw()
                assertEquals(draws, if (translucent) 0 else 1)
                assertEquals(system.movingBlocks.size, if (translucent) 1 else 0)
            }
            system.movingBlocks.single()()
            assertEquals(draws, 1)
            assertTrue(context.system.settings.blending)
        } finally {
            BlockEntityRenderSystem.unload(context)
        }
    }

    fun `moving piston model cache follows the lookup position`() {
        val context = setup()
        try {
            val model = Model()
            val moved = state("moving_seed_b", model)
            val entity = entity(context, moved, BlockPosition(10, 64, 0), Directions.EAST, progress = 0.5f)
            val renderer = MovingPistonRenderer(entity, context)
            renderer.draw()
            entity.setMovement(moved, Directions.SOUTH, extending = true, source = false, progress = 0.5f)
            renderer.draw()

            val first = BlockPosition(9, 64, 0)
            val second = BlockPosition(10, 64, -1)
            assertEquals(model.builds, listOf(seed(moved, first), seed(moved, second)))
        } finally {
            BlockEntityRenderSystem.unload(context)
        }
    }
}
