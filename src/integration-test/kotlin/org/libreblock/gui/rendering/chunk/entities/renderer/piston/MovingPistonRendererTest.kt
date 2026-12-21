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
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.redstone.piston.PistonBlockEntity
import org.libreblock.data.registries.blocks.TestBlocks
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBArray
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.mesh.BlockVertexConsumer
import org.libreblock.gui.rendering.chunk.mesher.TerrainSeeds
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.models.block.state.render.BlockRender
import org.libreblock.gui.rendering.models.block.state.render.WorldRenderProps
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.texture.DummyDynamicTexture
import org.libreblock.gui.rendering.tint.TintManager
import org.libreblock.gui.rendering.util.mesh.uv.array.PackedUVArray
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.Random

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

        override fun render(props: WorldRenderProps, position: BlockPosition, state: BlockState, entity: BlockEntity?, tints: RGBArray?) = throw AssertionError()
        override fun render(gui: GUIRenderer, offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?, size: Vec2f, stack: ItemStack, tints: RGBArray?) = throw AssertionError()
        override fun render(offset: Vec3f, consumer: BlockVertexConsumer, stack: ItemStack, tints: RGBArray?) = throw AssertionError()
    }

    private fun seed(state: BlockState, position: BlockPosition) = Random(TerrainSeeds.seedPosition(state, position).hash).nextLong()

    private fun state(name: String, model: BlockRender): BlockState {
        val state = TestBlocks.TestBlock(libreblock(name)).states.default
        state.model = model
        return state
    }

    private fun setup(): RenderContext {
        val context = EntityRendererTestUtil.createContext(SessionTestUtil.createSession(1))
        context::tints.forceSet(TintManager(context))
        context::thread.forceSet(Thread.currentThread())
        return context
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
