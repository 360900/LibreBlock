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

package org.libreblock.gui.rendering.entities.model.code

import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.registries.Motif
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.registries.Registries
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModels
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.entities.renderer.decoration.PaintingRenderer
import org.libreblock.gui.rendering.models.loader.ModelLoader
import org.libreblock.gui.rendering.models.loader.SkeletalLoader
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureManager
import org.libreblock.protocol.network.session.play.SessionTestUtil
import org.libreblock.test.IT
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.*
import org.testng.annotations.Test
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** The model loader belongs to the render context and outlives sessions: every session's load registers the code entity models again. */
@Test(groups = ["skeletal"])
class EntityModelsTest {
    private val name = libreblock("entity_model/test/chest")

    private fun createLoader(): ModelLoader {
        val context = RenderContext::class.java.allocate()
        context::session.forceSet(SessionTestUtil.createSession())
        context::system.forceSet(DummyRenderSystem(context))
        context::textures.forceSet(DummyTextureManager(context))
        return ModelLoader(context)
    }

    private fun ModelLoader.session() {
        EntityModels.register(this, name, BlockEntityModels.CHEST_SINGLE)
        EntityModels.register(this, name, BlockEntityModels.CHEST_SINGLE)
        assertTrue(name in skeletal)
        skeletal.load(SimpleLatch(0))
        assertTrue(name in skeletal)
        skeletal.cleanup()
        unload()
    }

    /** Every server names its own variants of paintings and animals: what stayed grew with each of them. */
    fun `nothing of a server's models stays after its session`() {
        val loader = createLoader()
        val motif = Motif(libreblock("test"), 2, 2)
        val painting = loader.code.painting(motif)
        assertSame(loader.code.painting(motif), painting)
        loader.session()
        assertNull(loader.code.definitions[name])
        assertNotSame(loader.code.painting(motif), painting)
        val custom = SkeletalLoader::class.java.getDeclaredField("custom").apply { isAccessible = true }.get(loader.skeletal) as Map<*, *>
        assertEquals(custom.size, 0)
    }

    fun `a reload that ends after its session was detached adds no models`() {
        val loader = createLoader()
        val reload = loader.Reload()
        loader.unload()
        EntityModels.add(loader, mapOf(name to BlockEntityModels.CHEST_SINGLE), reload = reload)
        assertEquals(loader.code.definitions.size, 0)
        assertFalse(name in loader.skeletal)
    }

    /** The packet that replaces the registries still computes the models of the paintings while the session is detached. */
    fun `a packet that ends after its session was detached adds no paintings`() {
        val context = EntityRendererTestUtil.createContext()
        context::queue.forceSet(Queue())
        val session = context.requireSession()
        session::registries.forceSet(Registries(version = IT.VERSION).apply { motif.add(null, Motif(libreblock("test"), 2, 2)) })
        val loader = context.models
        val computing = CountDownLatch(1)
        val detached = CountDownLatch(1)
        var packet = false
        loader.synced.register {
            if (packet) {
                computing.countDown()
                check(detached.await(30, TimeUnit.SECONDS))
            }
            emptyMap()
        }
        PaintingRenderer.FACTORY.register(loader)
        fun paintings() = SessionModels::class.java.getDeclaredField("paintings").apply { isAccessible = true }.get(loader.code) as Map<*, *>
        assertEquals(paintings().size, 1)

        packet = true
        val update = CompletableFuture.runAsync({ loader.synced.update(session) }) { Thread(it, "Packet").start() }
        try {
            check(computing.await(30, TimeUnit.SECONDS))
            context.session = null
            loader.unload()
        } finally {
            detached.countDown()
        }
        update.get(30, TimeUnit.SECONDS)
        context.queue.work()
        assertEquals(paintings().size, 0)
        assertEquals(loader.code.definitions.size, 0)
    }

    fun `each session registers the models again`() {
        val loader = createLoader()
        loader.session()
        loader.session()
    }
}
