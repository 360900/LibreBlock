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

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.particle.ParticleType
import org.libreblock.data.registries.particle.data.ParticleData
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderingStates
import org.libreblock.gui.rendering.camera.Camera
import org.libreblock.gui.rendering.light.RenderLight
import org.libreblock.gui.rendering.particle.mesh.ParticleMeshBuilder
import org.libreblock.gui.rendering.particle.types.Particle
import org.libreblock.gui.rendering.system.dummy.DummyRenderSystem
import org.libreblock.gui.rendering.system.dummy.texture.DummyTextureManager
import org.libreblock.modding.event.master.EventMaster
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.annotations.Test
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

@Test(groups = ["particle"])
class ParticleRendererTest {

    private fun create(): ParticleRenderer {
        val context = RenderContext::class.java.allocate()
        context::events.forceSet(EventMaster())
        context::session.forceSet(createSession(1))
        context::state.forceSet(DataObserver(RenderingStates.RUNNING))
        context::system.forceSet(DummyRenderSystem(context))
        context::textures.forceSet(DummyTextureManager(context))
        context::light.forceSet(RenderLight(context))
        context::camera.forceSet(Camera(context))
        val renderer = ParticleRenderer(context.requireSession(), context)
        context::thread.forceSet(Thread.currentThread())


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

    fun `draw once`() {
        val renderer = create()
        assertEquals(renderer.size, 0)
        val particle = TestParticle(renderer.context.requireSession())
        renderer += particle
        renderer.draw()
        assertEquals(particle.vertices, 1)
        assertEquals(particle.tryTicks, 1)
        assertFalse(particle.dead)
        assertEquals(renderer.size, 1)
    }

    fun `draw twice`() {
        val renderer = create()
        val particle = TestParticle(renderer.context.requireSession())
        renderer += particle
        renderer.draw(); renderer.draw()
        assertEquals(particle.vertices, 2)
        assertEquals(particle.tryTicks, 2)
        assertEquals(renderer.size, 1)
    }

    fun kill() {
        val renderer = create()
        val particle = TestParticle(renderer.context.requireSession())
        renderer += particle
        renderer.draw(); renderer.draw()
        particle.dead = true
        renderer.draw()
        assertEquals(particle.vertices, 2)
        assertEquals(particle.tryTicks, 2)
        assertEquals(renderer.size, 0)
    }

    fun `add 2 particles`() {
        val renderer = create()
        assertEquals(renderer.size, 0)
        val a = TestParticle(renderer.context.requireSession())
        val b = TestParticle(renderer.context.requireSession())
        renderer += a; renderer += b
        assertEquals(renderer.size, 0) // queue not updated yet
        renderer.draw()
        assertEquals(renderer.size, 2)
        assertEquals(a.vertices, 1); assertEquals(a.tryTicks, 1)
        assertEquals(b.vertices, 1); assertEquals(b.tryTicks, 1)
    }

    fun `discard above render group cap`() {
        val renderer = create()
        ParticleRenderer::class.java.getDeclaredField("random").apply { isAccessible = true }.set(renderer, object : java.util.Random() {
            override fun nextFloat() = 0.0f
        })
        repeat(ParticleQueue.MAX_GROUP_SIZE + 1) { renderer += TestParticle(renderer.context.requireSession()) }
        renderer.draw()
        assertEquals(renderer.size, ParticleQueue.MAX_GROUP_SIZE)
    }

    fun `discard with maxAmount`() {
        val renderer = create()
        assertEquals(renderer.size, 0)
        renderer.maxAmount = 1
        val a = TestParticle(renderer.context.requireSession())
        val b = TestParticle(renderer.context.requireSession())
        renderer += a; renderer += b
        assertEquals(renderer.size, 0) // queue not updated yet
        renderer.draw()
        assertEquals(renderer.size, 1)
        assertEquals(a.vertices, 1); assertEquals(a.tryTicks, 1)
        assertEquals(b.vertices, 0); assertEquals(b.tryTicks, 0)
    }


    // TODO: auto ticking (task registering)

    private class TestParticle(session: PlaySession) : Particle(session, Vec3d.EMPTY, MVec3d.EMPTY, DATA) {
        var vertices = 0
        var tryTicks = 0

        init {
            maxAge = 10
        }

        override fun tryTick(time: ValueTimeMark) {
            tryTicks++
        }

        override fun addVertex(mesh: ParticleMeshBuilder, translucentMesh: ParticleMeshBuilder, time: ValueTimeMark) {
            vertices++
        }


        companion object {
            val DATA = ParticleData(ParticleType(libreblock("test"), false, null))
        }
    }
}
