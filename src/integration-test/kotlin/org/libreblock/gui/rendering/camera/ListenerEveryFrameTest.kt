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

package org.libreblock.gui.rendering.camera

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.gui.rendering.events.CameraPositionChangeEvent
import org.libreblock.gui.rendering.sound.SoundBackend
import org.libreblock.gui.rendering.sound.SoundEngine
import org.libreblock.gui.rendering.sound.SoundManager
import org.libreblock.gui.rendering.sound.SoundVoice
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.network.session.play.tick.TickTimer
import org.libreblock.protocol.network.session.play.tick.TickTimerTestUtil.withResidual
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNotEquals
import org.testng.annotations.Test

/** The sound listener follows the camera every frame, while the camera position event only fires when the camera changed. */
@Test(groups = ["rendering"])
class ListenerEveryFrameTest {

    private class Backend : SoundBackend {
        override var running = true
        val listeners: MutableList<Vec3d> = mutableListOf()

        override fun acquire(stream: Boolean): SoundVoice? = null
        override fun service() = Unit
        override fun releaseAll() = Unit
        override fun listener(position: Vec3d, forward: Vec3f, up: Vec3f) {
            listeners += position
        }
    }

    private fun context() = EntityRendererTestUtil.createContext().apply {
        this::window.forceSet(DummyWindow(this))
        environment.profiles.rendering.camera.shaking.walking = false
    }

    fun `unchanged camera updates the listener every frame without firing the position event`() = TickTimer.GAME.withResidual(0.5f) { assertUnchanged() }

    fun `unchanged camera at residual 0 does not fire the position event`() = TickTimer.GAME.withResidual(0.0f) { assertUnchanged() }

    private fun assertUnchanged() {
        val context = context()
        val camera = context.camera
        val view = camera.view.view
        camera.matrix.draw()

        val events = mutableListOf<Vec3d>()
        context.events.listen<CameraPositionChangeEvent> { events += it.position }
        val backend = Backend()
        val engine = SoundEngine(SoundManager(), backend, { 1.0f })

        repeat(2) {
            camera.matrix.draw()
            engine.listener(camera)
        }
        assertEquals(events, emptyList<Vec3d>())
        assertEquals(backend.listeners, listOf(view.eyePosition, view.eyePosition))
    }

    fun `moved camera fires the position event and moves the listener`() {
        val context = context()
        val camera = context.camera
        val view = camera.view.view
        camera.matrix.draw()
        val before = view.eyePosition

        val events = mutableListOf<Vec3d>()
        context.events.listen<CameraPositionChangeEvent> { events += it.position }
        val backend = Backend()
        val engine = SoundEngine(SoundManager(), backend, { 1.0f })

        context.requireSession().camera.entity.renderInfo.snapPosition(Vec3d(10.0, 70.0, -20.0))
        view.draw()
        camera.matrix.draw()
        engine.listener(camera)

        assertNotEquals(view.eyePosition, before)
        assertEquals(events, listOf(view.eyePosition))
        assertEquals(backend.listeners, listOf(view.eyePosition))
    }
}
