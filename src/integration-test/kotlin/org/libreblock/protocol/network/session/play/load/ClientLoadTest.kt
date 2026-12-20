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

package org.libreblock.protocol.network.session.play.load

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.concurrent.lock.RWLock
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.RenderTestUtil.setRenderingCurrent
import org.libreblock.gui.rendering.chunk.ChunkRenderer
import org.libreblock.gui.rendering.chunk.LoadedMeshes
import org.libreblock.gui.rendering.chunk.mesh.ChunkMeshes
import org.libreblock.gui.rendering.chunk.sections.SectionMeshManager
import org.libreblock.gui.rendering.renderer.renderer.RendererManager
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.concurrent.ConcurrentHashMap

/** Readiness waits for the camera's compiled and faded-in render section (ui/title-loading). */
@Test(groups = ["protocol"])
class ClientLoadTest {

    private fun Any.setField(name: String, value: Any?) {
        var type: Class<*>? = javaClass
        while (type != null) {
            try {
                type.getDeclaredField(name).apply { isAccessible = true }.set(this, value)
                return
            } catch (_: NoSuchFieldException) {
                type = type.superclass
            }
        }
        error("No field $name on ${javaClass.name}")
    }

    private fun renderer(session: PlaySession, empty: MutableSet<SectionPosition>): ChunkRenderer {
        val chunkRenderer = ChunkRenderer::class.java.allocate()
        val sections = SectionMeshManager::class.java.allocate()
        sections.setField("renderer", chunkRenderer)
        sections.setField("empty", empty)
        val loaded = LoadedMeshes::class.java.allocate()
        loaded.setField("lock", RWLock.rwlock())
        loaded.setField("meshes", HashMap<ChunkPosition, Int2ObjectOpenHashMap<ChunkMeshes>>())
        loaded.setField("fades", HashMap<ChunkPosition, Int2LongOpenHashMap>())
        chunkRenderer.setField("sections", sections)
        chunkRenderer.setField("loaded", loaded)
        chunkRenderer.setField("profile", createProfiles().block)
        return chunkRenderer
    }

    fun `client load does not treat a loaded chunk as ready without a renderer`() {
        val session = createSession(worldSize = 1)
        session.player.renderInfo::eyePosition.forceSet(Vec3d(8.5, 65.0, 8.5)._0)
        val context = RenderContext::class.java.allocate()
        context.session = session
        val manager = RendererManager::class.java.allocate()
        manager.setField("renderers", linkedMapOf<Any, Any>())
        context.setField("renderer", manager)
        val escape = ClientLoad::class.java.getDeclaredMethod("escape").apply { isAccessible = true }
        val previous = Rendering.current
        try {
            setRenderingCurrent(context)
            assertFalse(escape.invoke(session.load) as Boolean)
        } finally {
            setRenderingCurrent(previous)
        }
    }

    fun `client load waits for the camera block section to compile and fade in`() {
        val session = createSession(worldSize = 1)
        session.player.renderInfo::eyePosition.forceSet(Vec3d(8.5, 65.0, 8.5)._0)
        val section = SectionPosition(0, 4, 0)
        val empty = ConcurrentHashMap.newKeySet<SectionPosition>()
        val chunkRenderer = renderer(session, empty)
        val loaded = ChunkRenderer::class.java.getDeclaredField("loaded").apply { isAccessible = true }.get(chunkRenderer) as LoadedMeshes
        val context = RenderContext::class.java.allocate()
        context.session = session
        val manager = RendererManager::class.java.allocate()
        manager.setField("renderers", linkedMapOf<Any, Any>(ChunkRenderer to chunkRenderer))
        context.setField("renderer", manager)
        val escape = ClientLoad::class.java.getDeclaredMethod("escape").apply { isAccessible = true }
        val previous = Rendering.current
        try {
            setRenderingCurrent(context)
            // The camera chunk is loaded, but the render section is not compiled yet.
            assertFalse(escape.invoke(session.load) as Boolean)

            // Compiled empty section.
            empty += section
            assertTrue(escape.invoke(session.load) as Boolean)

            // A mesh that has not faded in to at least 0.3 yet.
            empty -= section
            val meshes = ChunkMeshes::class.java.allocate()
            meshes.setField("fadeStart", System.currentTimeMillis() + 60_000L)
            val loadedMeshes = loaded.javaClass.getDeclaredField("meshes").apply { isAccessible = true }.get(loaded) as MutableMap<ChunkPosition, Int2ObjectOpenHashMap<ChunkMeshes>>
            loadedMeshes[section.chunkPosition] = Int2ObjectOpenHashMap<ChunkMeshes>().apply { put(section.y, meshes) }
            assertFalse(escape.invoke(session.load) as Boolean)

            meshes.setField("fadeStart", System.currentTimeMillis() - 60_000L)
            assertTrue(escape.invoke(session.load) as Boolean)
        } finally {
            setRenderingCurrent(previous)
        }
    }
}
