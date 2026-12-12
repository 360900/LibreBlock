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

package org.libreblock.gui.rendering.chunk.mesh.cache

import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.enums.inline.IntInlineSet
import de.bixilon.kutil.exception.Broken
import de.bixilon.kutil.reflection.ReflectionUtil.field
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.reflection.ReflectionUtil.getFieldOrNull
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.registries.blocks.state.TestBlockStates
import org.libreblock.data.world.chunk.ChunkSection
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.InSectionPosition
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderer
import org.libreblock.gui.rendering.chunk.mesh.ChunkMeshes
import org.libreblock.gui.rendering.chunk.mesh.types.ChunkMeshTypeMap
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.*
import org.testng.annotations.Test

@Test(groups = ["mesher"])
class BlockMesherCacheTest {
    private val ENTITIES by lazy { ChunkMeshCache::class.java.getFieldOrNull("entities")!!.field }

    private fun ChunkMeshCache.entities(): BlockEntityCacheState? = ENTITIES[this]

    private fun create(): ChunkMeshCache {
        val context = RenderContext::class.java.allocate()
        context::queue.forceSet(Queue(1))


        return ChunkMeshCache(context)
    }

    fun `entities initially null`() {
        val cache = create()
        assertEquals(cache.entities(), null)
    }


    fun `create renderer once`() {
        val cache = create()
        val entity = TestBlockEntity()

        val renderer = cache.createEntity(InSectionPosition(1, 2, 3), entity)
        assertSame(entity.renderer, renderer)

        assertNotNull(cache.entities())
        assertEquals(entity.creations, 1)
    }

    fun `create renderer twice`() {
        val cache = create()
        val entity = TestBlockEntity()

        cache.createEntity(InSectionPosition(1, 2, 3), entity)
        cache.createEntity(InSectionPosition(1, 2, 3), entity)

        assertNotNull(cache.entities())
        assertEquals(entity.creations, 1)
    }

    fun `create renderer twice with cleanup`() {
        val cache = create()
        val entity = TestBlockEntity()

        cache.createEntity(InSectionPosition(1, 2, 3), entity)
        cache.unmark()
        cache.cleanup()
        cache.createEntity(InSectionPosition(1, 2, 3), entity)

        assertNotNull(cache.entities())
        assertEquals(entity.creations, 2)
    }

    fun `recreate renderer when the state changes`() {
        val cache = create()
        val entity = TestBlockEntity()

        cache.createEntity(InSectionPosition(1, 2, 3), entity)
        entity.update(TestBlockStates.ENTITY2)
        cache.createEntity(InSectionPosition(1, 2, 3), entity)
        cache.createEntity(InSectionPosition(1, 2, 3), entity)

        assertEquals(entity.creations, 2)
    }

    fun `drop all`() {
        val cache = create()
        val entity = TestBlockEntity()

        cache.createEntity(InSectionPosition(1, 2, 3), entity)
        cache.drop()

        cache.context.queue.work()

        assertEquals(entity.status, TestBlockEntity.State.DROPPED)
    }

    fun `unload all`() {
        val cache = create()
        val entity = TestBlockEntity()

        cache.createEntity(InSectionPosition(1, 2, 3), entity)
        cache.unload()

        cache.context.queue.work()

        assertEquals(entity.status, TestBlockEntity.State.UNLOADED)
    }

    fun `unload single unused`() {
        val cache = create()
        val entity = TestBlockEntity()

        cache.createEntity(InSectionPosition(1, 2, 3), entity)
        cache.unmark()
        cache.cleanup()

        cache.context.queue.work()

        assertEquals(entity.status, TestBlockEntity.State.UNLOADED)
    }

    fun `multiple entities`() {
        val cache = create()
        val a = TestBlockEntity()
        val b = TestBlockEntity()

        val aa = cache.createEntity(InSectionPosition(1, 2, 3), a)
        val bb = cache.createEntity(InSectionPosition(1, 2, 4), b)

        assertSame(a.renderer, aa)
        assertSame(b.renderer, bb)
        assertNotSame(aa, bb)
    }

    fun `cleanup just one entity`() {
        val cache = create()
        val a = TestBlockEntity()
        val b = TestBlockEntity()

        val aa = cache.createEntity(InSectionPosition(1, 2, 3), a)
        val bb = cache.createEntity(InSectionPosition(1, 2, 4), b)

        cache.unmark()
        cache.createEntity(InSectionPosition(1, 2, 3), a)
        cache.cleanup()

        cache.context.queue.work()

        assertEquals(a.status, TestBlockEntity.State.LOADED)
        assertEquals(b.status, TestBlockEntity.State.UNLOADED)
    }

    fun `replace block entity`() {
        val cache = create()
        val a = TestBlockEntity()
        val b = TestBlockEntity()

        val aa = cache.createEntity(InSectionPosition(1, 2, 3), a)
        val bb = cache.createEntity(InSectionPosition(1, 2, 3), b)

        cache.context.queue.work()

        assertEquals(a.status, TestBlockEntity.State.UNLOADED)
        assertEquals(b.status, TestBlockEntity.State.LOADED)
    }

    private fun ChunkMeshCache.mesh(vararg renderers: BlockEntityRenderer) = ChunkMeshes(ChunkSection::class.java.allocate(), SectionPosition(0, 0, 0), InSectionPosition(0, 0, 0), InSectionPosition(0, 0, 0), IntInlineSet(), ChunkMeshTypeMap(), arrayOf(*renderers), references)

    fun `renderer removed from the cache stays loaded while a mesh draws it`() {
        val cache = create()
        val entity = TestBlockEntity()
        val mesh = cache.mesh(cache.createEntity(InSectionPosition(1, 2, 3), entity)!!)

        cache.unmark()
        cache.cleanup()
        cache.context.queue.work()
        assertEquals(entity.status, TestBlockEntity.State.LOADED)

        mesh.unload()
        cache.context.queue.work()
        assertEquals(entity.status, TestBlockEntity.State.UNLOADED)
    }

    fun `replaced renderer stays loaded while a mesh draws it`() {
        val cache = create()
        val a = TestBlockEntity()
        val b = TestBlockEntity()
        val mesh = cache.mesh(cache.createEntity(InSectionPosition(1, 2, 3), a)!!)

        cache.createEntity(InSectionPosition(1, 2, 3), b)
        cache.context.queue.work()
        assertEquals(a.status, TestBlockEntity.State.LOADED)

        mesh.drop()
        cache.context.queue.work()
        assertEquals(a.status, TestBlockEntity.State.UNLOADED)
        assertEquals(b.status, TestBlockEntity.State.LOADED)
    }

    fun `unloaded cache keeps the renderers of its meshes and releases them with the last mesh`() {
        val cache = create()
        val entity = TestBlockEntity()
        val renderer = cache.createEntity(InSectionPosition(1, 2, 3), entity)!!
        val old = cache.mesh(renderer)
        val next = cache.mesh(renderer)

        cache.unload()
        old.unload()
        cache.context.queue.work()
        assertEquals(entity.status, TestBlockEntity.State.LOADED)

        next.unload()
        cache.context.queue.work()
        assertEquals(entity.status, TestBlockEntity.State.UNLOADED)
        assertEquals(cache.references.size, 0)
    }

    private class TestBlockEntity : BlockEntity(PlaySession::class.java.allocate(), BlockPosition(1, 2, 3), TestBlockStates.ENTITY1) {
        val renderer = Renderer()
        var creations = 0
        var status = State.LOADED

        override fun createRenderer(context: RenderContext): BlockEntityRenderer {
            creations++
            return renderer
        }

        inner class Renderer : BlockEntityRenderer {
            override val entity get() = this@TestBlockEntity
            override fun load() = Broken()

            override fun unload() {
                assert(status == State.LOADED)
                status = State.UNLOADED
            }

            override fun drop() {
                assert(status == State.LOADED)
                status = State.DROPPED
            }

            override fun draw() = Broken()

        }

        enum class State {
            LOADED,
            UNLOADED,
            DROPPED,
        }
    }
}
