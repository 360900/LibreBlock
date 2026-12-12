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

import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.field
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.reflection.ReflectionUtil.getFieldOrNull
import de.bixilon.kutil.time.TimeUtil.sleep
import org.libreblock.assets.minecraft.MinecraftPackFormat.packFormat
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.camera.SessionCamera
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.accounts.types.test.TestAccount
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.blocks.state.TestBlockStates
import org.libreblock.data.registries.effects.attributes.EntityAttributes
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.world.World
import org.libreblock.data.world.chunk.chunk.ChunkData
import org.libreblock.data.world.chunk.update.SectionMarkEvent
import org.libreblock.data.world.chunk.update.WorldUpdateEvent
import org.libreblock.data.world.chunk.update.block.SingleBlockUpdate
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderingStates
import org.libreblock.gui.rendering.camera.Camera
import org.libreblock.gui.rendering.chunk.util.ChunkRendererChangeListener
import org.libreblock.gui.rendering.light.RenderLight
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureManager
import org.libreblock.gui.rendering.tint.TintManager
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil.blockPosition
import org.libreblock.modding.event.master.EventMaster
import org.libreblock.physics.entities.living.player.PlayerPhysics
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.test.IT
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import kotlin.time.Duration.Companion.milliseconds

@Test(groups = ["chunk_renderer"])
class ChunkRendererTest {

    private fun create(): ChunkRenderer {
        val player = LocalPlayerEntity::class.java.allocate()

        val session = PlaySession::class.java.allocate()
        session::player.forceSet(player)
        session::profiles.forceSet(createProfiles())
        session::assets.forceSet(SessionAssetsManager(AssetsManagerProperties(PackProperties(IT.VERSION.packFormat))))
        session::account.forceSet(TestAccount)
        session::events.forceSet(EventMaster())
        session::world.forceSet(World((session)).apply { view.viewDistance = 10 })
        session::state.forceSet(DataObserver(PlaySessionStates.PLAYING))
        session::registries.forceSet(Registries(version = IT.VERSION).apply { parent = IT.REGISTRIES })

        player::session.forceSet(session)
        player::attributes.forceSet(EntityAttributes())
        player::additional.forceSet(PlayerAdditional("Dummy"))
        player::class.java.getFieldOrNull("physics")!!.field[player] = PlayerPhysics(player)


        session::camera.forceSet(SessionCamera(session))
        session.camera::entity.forceSet(DataObserver(player))

        val context = RenderContext::class.java.allocate()
        context::events.forceSet(EventMaster())
        context::session.forceSet(session)
        context::system.forceSet(DummyRenderSystem(context))
        context::textures.forceSet(DummyTextureManager(context))
        context::light.forceSet(RenderLight(context))
        context::camera.forceSet(Camera(context))
        context::state.forceSet(DataObserver(RenderingStates.RUNNING))
        context::tints.forceSet(TintManager(context))


        return ChunkRenderer(session, context)
    }

    private fun ChunkRenderer.load(x: Int, z: Int, lit: Boolean = true) {
        world.chunks.update(ChunkPosition(x, z), ChunkData(), true).light.enabled = lit
    }

    private fun ChunkRenderer.loadAround(lit: Boolean = true, skip: ChunkPosition? = null) {
        for (x in -2..2) for (z in -2..2) if (ChunkPosition(x, z) != skip) load(x, z, lit)
    }

    private fun ChunkRenderer.frame() {
        sections.extract()
        postPrepareDraw()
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

    fun `dirty section in the visible list is meshed and uploaded`() {
        val renderer = create()
        renderer.loadAround()
        val section = renderer.camera()
        renderer.place(section)

        assertTrue(renderer.frames { renderer.loaded[section] != null })
        assertTrue(section in renderer.sections.visible)
        assertFalse(renderer.sections.tracker.isDirty(section))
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
}
