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

package org.libreblock.gui.rendering.entities.renderer.display

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.reflection.ReflectionUtil.field
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.reflection.ReflectionUtil.getFieldOrNull
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.assets.TestAssetsManager.box
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.entities.data.EntityDataLayout
import org.libreblock.data.entities.entities.display.BlockDisplayEntity
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.model.BlockStateForms
import org.libreblock.gui.rendering.chunk.entities.model.CodeModelEmitter
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil.create
import org.libreblock.gui.rendering.entities.feature.block.BlockMeshBuilder.BlockMeshStruct
import org.libreblock.gui.rendering.entities.feature.mesh.MeshedFeature
import org.libreblock.gui.rendering.system.base.texture.TextureTransparencies
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.dummy.buffer.DummyVertexBuffer
import org.libreblock.gui.rendering.system.dummy.texture.DummyStaticTextureArray
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureLoader
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureRenderData
import org.libreblock.gui.rendering.tint.TintManager
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotNull
import org.testng.Assert.assertNull
import org.testng.annotations.Test
import kotlin.time.Duration
import kotlin.time.TimeSource

/** What a block display draws for fluids and blocks without visible models. */
@Test(groups = ["entities", "rendering"])
class BlockDisplayContentTest {
    private val named = DummyStaticTextureArray::class.java.getFieldOrNull("named")!!.field

    /** Loads the block states with [model] for every block of [names], shows each state in a display and restores the shared registry afterwards. */
    private fun show(names: List<String>, model: String, check: (BlockDisplayRenderer, BlockState) -> Unit) {
        val render = EntityRendererTestUtil.create()
        val context = render.context
        context::tints.forceSet(TintManager(context))
        EntityDataLayout.load(render.session.registries)
        val assets = MemoryAssetsManager()
        assets.push(minecraft("models/block/test.json"), model)
        val loader = context.models.block
        loader::assets.forceSet(assets.box())
        loader::version.forceSet(render.session.version)
        val renderer = render.create(BlockDisplayEntity) as BlockDisplayRenderer
        for (name in names) {
            val block = CreativeTestUtil.vanilla.block[minecraft(name)]!!
            assets.push(minecraft("blockstates/$name.json"), """{"variants":{"":{"model":"block/test"}}}""")
            val previous = block.model
            val states = block.states.associateWith { it.model }
            try {
                val prototype = loader.loadState(block)
                assertNotNull(prototype, name)
                named.get<Map<String, Texture>>(context.textures.static).values.forEach { it::loader.forceSet(DummyTextureLoader); it.load(context); it.renderData = DummyTextureRenderData; it.transparency = TextureTransparencies.OPAQUE }
                prototype!!.bake(context, block)
                for (state in block.states) check(renderer, state)
            } finally {
                block.model = previous
                for ((state, old) in states) state.model = old
            }
        }
    }

    private fun BlockDisplayRenderer.quads(state: BlockState): Int {
        block.state = state
        block.transform = MMat4f()
        block.update(Duration.ZERO)
        val mesh = MeshedFeature::class.java.getDeclaredMethod("getMesh").apply { isAccessible = true }.invoke(block) as Mesh? ?: return 0
        return (mesh.buffer as DummyVertexBuffer).data.size / (4 * BlockMeshStruct.floats)
    }

    fun `models without elements draw nothing in any state`() = show(NOTHING, """{"textures":{"particle":"block/test"}}""") { renderer, state ->
        assertEquals(renderer.quads(state), 0, "$state")
        assertNull(BlockStateForms.form(state))
        assertNull(BlockStateForms.endCube(state))
    }

    fun `a pack that adds elements makes them visible`() = show(NOTHING, CUBE) { renderer, state -> assertEquals(renderer.quads(state), 6, "$state") }

    fun `a waterlogged block draws its model alone`() = show(listOf("oak_stairs"), CUBE) { renderer, state -> assertEquals(renderer.quads(state), 6, "$state") }

    fun `a display that draws nothing keeps its shadow`() = show(listOf("water"), """{"textures":{"particle":"block/test"}}""") { renderer, state ->
        val entity = renderer.entity
        entity.data[18] = 1.5f
        entity.data[23] = state
        entity.forceTick()
        renderer.update(TimeSource.Monotonic.markNow(), Duration.ZERO)
        assertEquals(entity.shownBlockState, state)
        assertEquals(renderer.quads(state), 0)
        assertEquals(renderer.shadowRadius, 1.5f)
    }

    fun `the end portal is a flat box and the gateway a cube, both with six faces`() {
        for ((name, height) in listOf("end_portal" to 0.375f, "end_gateway" to 1.0f)) {
            val matrix = BlockStateForms.endCube(CreativeTestUtil.vanilla.block[minecraft(name)]!!.states.default)!!
            val faces = BlockEntityRenderLogic.END_CUBE_FACES.values.map { face -> (0 until 4).map { CodeModelEmitter.transform(matrix, face[it * 3], face[it * 3 + 1], face[it * 3 + 2]) } }
            assertEquals(faces.size, 6)
            val points = faces.flatten()
            fun size(axis: (Vec3f) -> Float) = points.maxOf(axis) - points.minOf(axis)
            assertEquals(Vec3f(size { it.x }, size { it.y }, size { it.z }), Vec3f(1.0f, height, 1.0f))
        }
    }

    private companion object {
        val NOTHING = listOf("water", "lava", "bubble_column", "barrier", "light", "moving_piston")
        const val CUBE = """{"textures":{"all":"block/test","particle":"#all"},"elements":[{"from":[0,0,0],"to":[16,16,16],"faces":{"down":{"texture":"#all"},"up":{"texture":"#all"},"north":{"texture":"#all"},"south":{"texture":"#all"},"west":{"texture":"#all"},"east":{"texture":"#all"}}}]}"""
    }
}
