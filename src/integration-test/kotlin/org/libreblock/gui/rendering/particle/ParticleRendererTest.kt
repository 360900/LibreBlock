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

package org.libreblock.gui.rendering.particle

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.world.particle.PendingParticles
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderingStates
import org.libreblock.gui.rendering.camera.Camera
import org.libreblock.gui.rendering.light.RenderLight
import org.libreblock.gui.rendering.particle.mesh.ParticleConsumer
import org.libreblock.gui.rendering.particle.types.BillboardParticle
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureManager
import org.libreblock.gui.rendering.system.window.dummy.DummyWindow
import org.libreblock.modding.event.master.EventMaster
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.tick.TickTimer
import org.libreblock.test.ITUtil.allocate
import org.libreblock.config.profile.profiles.particle.ParticleProfile
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test

@Test(groups = ["particle"])
class ParticleRendererTest {

    private fun create(): ParticleRenderer {
        val context = RenderContext::class.java.allocate()
        context::events.forceSet(EventMaster())
        context::particles.forceSet(ParticleDefinitions())
        context::session.forceSet(createSession(1))
        context::state.forceSet(DataObserver(RenderingStates.RUNNING))
        context::system.forceSet(DummyRenderSystem(context))
        context::textures.forceSet(DummyTextureManager(context))
        context::light.forceSet(RenderLight(context))
        context::camera.forceSet(Camera(context))
        val renderer = ParticleRenderer(context.requireSession(), context)
        context::thread.forceSet(Thread.currentThread())
        context.requireSession().state = PlaySessionStates.PLAYING

        return renderer
    }

    private fun ParticleRenderer.draw() {
        prePrepareDraw()
        prepareDrawAsync()
        postPrepareDraw()
    }

    fun setup() {
        create()
    }

    fun `queued until the next tick`() {
        val renderer = create()
        val particle = TestParticle(renderer.context.requireSession())
        renderer += particle
        assertEquals(renderer.size, 0)
        renderer.tick()
        assertEquals(renderer.size, 1)
        assertEquals(particle.ticks, 0)
    }

    fun `ticked once per engine tick`() {
        val renderer = create()
        val particle = TestParticle(renderer.context.requireSession())
        renderer += particle
        renderer.tick(); renderer.tick(); renderer.tick()
        assertEquals(particle.ticks, 2)
        assertEquals(renderer.size, 1)
    }

    fun `a minimized window keeps ticking particles`() {
        val renderer = create()
        renderer.context::window.forceSet(DummyWindow(renderer.context).apply { iconified = true })
        val particle = TestParticle(renderer.context.requireSession())
        renderer += particle
        renderer.tick(); renderer.tick()
        assertEquals(particle.ticks, 1)
    }

    fun `drawing does not tick`() {
        val renderer = create()
        val particle = TestParticle(renderer.context.requireSession())
        renderer += particle
        renderer.tick()
        renderer.draw(); renderer.draw()
        assertEquals(particle.ticks, 0)
        assertEquals(particle.renders, 2)
    }

    fun `removed particles leave their group`() {
        val renderer = create()
        val particle = TestParticle(renderer.context.requireSession())
        renderer += particle
        renderer.tick(); renderer.tick()
        particle.remove()
        renderer.tick()
        assertEquals(particle.ticks, 1)
        assertEquals(renderer.size, 0)
        renderer.draw()
        assertEquals(particle.renders, 0)
    }

    fun `add 2 particles`() {
        val renderer = create()
        val a = TestParticle(renderer.context.requireSession())
        val b = TestParticle(renderer.context.requireSession())
        renderer += a; renderer += b
        assertEquals(renderer.size, 0)
        renderer.tick()
        assertEquals(renderer.size, 2)
        renderer.draw()
        assertEquals(a.renders, 1); assertEquals(b.renders, 1)
    }

    fun `partial tick comes from the world render partial tick`() {
        val renderer = create()
        val timer = TickTimer.GAME
        val previous = timer.frozen
        try {
            timer.frozen = true
            renderer.tick()
            assertEquals(renderer.partial, 1.0f)
        } finally {
            timer.frozen = previous
        }
    }

    fun `discard above render group cap`() {
        val renderer = create()
        ParticleEngine::class.java.getDeclaredField("random").apply { isAccessible = true }.set(renderer.engine, ParticleTestUtil.Constant(0.0))
        repeat(ParticleEngine.MAX_GROUP_SIZE + 1) { renderer += TestParticle(renderer.context.requireSession()) }
        renderer.tick()
        assertEquals(renderer.size, ParticleEngine.MAX_GROUP_SIZE)
    }

    fun `the most particles of the profile are kept`() {
        val renderer = create()
        val profile = ParticleRenderer::class.java.getDeclaredField("profile").apply { isAccessible = true }.get(renderer) as ParticleProfile
        profile.maxAmount = 1
        val a = TestParticle(renderer.context.requireSession())
        val b = TestParticle(renderer.context.requireSession())
        renderer += a; renderer += b
        renderer.tick()
        assertEquals(renderer.size, 1)
        assertFalse(a.removed)
        assertTrue(b.removed)
    }

    fun `disabled renderer drops and clears`() {
        val renderer = create()
        val particle = TestParticle(renderer.context.requireSession())
        renderer += particle
        renderer.tick()
        renderer.enabled = false
        assertTrue(particle.removed)
        assertEquals(renderer.size, 0)
        val next = TestParticle(renderer.context.requireSession())
        renderer += next
        renderer.enabled = true
        renderer.tick()
        assertEquals(renderer.size, 0)
        assertFalse(next.removed)
    }

    /** Particles a session spawned before its renderer was attached reach the renderer once it is, and so do later ones from emitters that kept the held sink. */
    fun `particles spawned before attaching are handed over`() {
        val renderer = create()
        val session = renderer.context.requireSession()
        val pending = PendingParticles()
        session.world.particle = pending
        session.world.particle!! += TestParticle(session)
        session.world.particle!! += TestParticle(session)
        assertEquals(pending.size, 2)

        renderer.postInit(SimpleLatch(0))
        assertSame(session.world.particle, renderer)
        assertEquals(pending.size, 0)
        pending += TestParticle(session)
        renderer.tick()
        assertEquals(renderer.size, 3)
    }

    private class TestParticle(session: PlaySession) : BillboardParticle(session, 0.0, 0.0, 0.0, Vec3d.EMPTY, ParticleTestUtil.Scripted()) {
        var ticks = 0
        var renders = 0

        init {
            lifetime = 10
        }

        override fun tick() {
            ticks++
        }

        override fun render(consumer: ParticleConsumer, partial: Float) {
            renders++
        }
    }
}
