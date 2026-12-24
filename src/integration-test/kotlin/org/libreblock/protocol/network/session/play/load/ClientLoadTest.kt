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
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import it.unimi.dsi.fastutil.ints.Int2LongOpenHashMap
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.entities.entities.player.local.HealthCondition
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.world.World
import org.libreblock.data.world.positions.BlockPosition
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
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.libreblock.protocol.packets.c2s.play.PlayerLoadedC2SP
import org.libreblock.protocol.packets.s2c.play.InitializeS2CP
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil
import org.libreblock.protocol.packets.s2c.play.PlayPacketTestUtil.read
import org.libreblock.protocol.packets.s2c.play.ReconfigureS2CP
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.UUID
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

    fun `client load waits while the renderer still prepares the session`() {
        val session = createSession(worldSize = 1)
        session.player.renderInfo::eyePosition.forceSet(Vec3d(8.5, 65.0, 8.5)._0)
        assertFalse(ready(session, attached = false))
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
        val position = BlockPosition(8, 65, 8)
        val previous = Rendering.current
        try {
            setRenderingCurrent(context)
            // The camera chunk is loaded, but the render section is not compiled yet.
            assertFalse(chunkRenderer.isReady(position))

            // Compiled empty section.
            empty += section
            assertTrue(chunkRenderer.isReady(position))

            // A mesh that has not faded in to at least 0.3 yet.
            empty -= section
            val meshes = ChunkMeshes::class.java.allocate()
            meshes.setField("fadeStart", System.currentTimeMillis() + 60_000L)
            val loadedMeshes = loaded.javaClass.getDeclaredField("meshes").apply { isAccessible = true }.get(loaded) as MutableMap<ChunkPosition, Int2ObjectOpenHashMap<ChunkMeshes>>
            loadedMeshes[section.chunkPosition] = Int2ObjectOpenHashMap<ChunkMeshes>().apply { put(section.y, meshes) }
            assertFalse(chunkRenderer.isReady(position))

            meshes.setField("fadeStart", System.currentTimeMillis() - 60_000L)
            assertTrue(chunkRenderer.isReady(position))
        } finally {
            setRenderingCurrent(previous)
        }
    }

    private fun ready(session: PlaySession, attached: Boolean = true): Boolean {
        val previous = Rendering.current
        val context = RenderContext::class.java.allocate()
        if (attached) context.session = session else context.preparing = session
        try {
            setRenderingCurrent(context)
            session.load.start(WorldLoadReasons.OTHER)
            session.load.chunksLoadStart()
            session.load.tick()
            return session.load.tracker == null
        } finally {
            session.load.stop()
            setRenderingCurrent(previous)
        }
    }

    /** [finish] ends the load, then the server reconfigures before the next tick; the login after it loads again. */
    private fun reconfigure(finish: (ClientLoadTracker) -> Unit) {
        val session = PlayPacketTestUtil.session()
        session::sessionId.forceSet(UUID.randomUUID())
        session::world.forceSet(World(session))
        session::util.forceSet(SessionUtil(session))
        session::state.forceSet(DataObserver(PlaySessionStates.SPAWNING))
        val network = session.connection as TestNetwork
        fun loaded() = generateSequence { network.take() }.count { it is PlayerLoadedC2SP }
        try {
            session.load.start(WorldLoadReasons.OTHER)
            session.load.chunksLoadStart()
            finish(session.load.tracker!!)
            read(session, "", ::ReconfigureS2CP).handle(session)
            session.load.tick()
            assertEquals(session.load.tracker?.state, ClientLoadTracker.States.CANCELLED)
            assertEquals(loaded(), 0)
            assertEquals(session.state, PlaySessionStates.SPAWNING)

            val overworld = "13 6D 69 6E 65 63 72 61 66 74 3A 6F 76 65 72 77 6F 72 6C 64"
            read(session, "00 00 00 01 00 01 $overworld 14 0A 0A 00 01 00 00 $overworld 00 00 00 00 00 3F 01 00", ::InitializeS2CP).handle(session)
            assertEquals(session.load.tracker?.state, ClientLoadTracker.States.WAITING_FOR_SERVER)
            session.load.chunksLoadStart()
            session.load.tracker!!.compiled()
            session.load.tick()
            assertEquals(loaded(), 1)
            assertEquals(session.state, PlaySessionStates.PLAYING)
        } finally {
            session.load.stop()
        }
    }

    fun `a reconfiguration after the frame that found the section stops the load`() = reconfigure { it.compiled() }

    fun `a reconfiguration at the time limit stops the load`() = reconfigure { it.setField("deadline", 0L) }

    fun `the next tick tests the old camera height against the new dimension`() {
        val session = createSession(worldSize = 1)
        session.player.renderInfo::eyePosition.forceSet(Vec3d(8.5, -30.0, 8.5)._0)
        session.world.dimension = DimensionProperties(minY = -64, height = 384)
        assertFalse(ready(session))
        session.world.dimension = DimensionProperties(minY = 0, height = 256)
        assertTrue(ready(session))
    }

    fun `a dead player is ready on the first tick`() {
        val session = createSession(worldSize = 1)
        session.player.renderInfo::eyePosition.forceSet(Vec3d(8.5, 65.0, 8.5)._0)
        assertFalse(ready(session))
        session.player.healthCondition = HealthCondition(hp = 0.0f)
        assertTrue(ready(session))
    }
}
