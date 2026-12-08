/*
 * OpenBlock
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

package org.openblock.gui.rendering.particle

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.array.ArrayUtil.cast
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.ObserverOwner
import org.openblock.data.registries.identified.Namespaces.openblock
import org.openblock.data.world.chunk.ChunkUtil.isInViewDistance
import org.openblock.data.world.particle.AbstractParticleRenderer
import org.openblock.gui.rendering.RenderContext
import org.openblock.gui.rendering.events.CameraMatrixChangeEvent
import org.openblock.gui.rendering.particle.mesh.ParticleMeshBuilder
import org.openblock.gui.rendering.particle.types.Particle
import org.openblock.gui.rendering.renderer.renderer.AsyncRenderer
import org.openblock.gui.rendering.renderer.renderer.RendererBuilder
import org.openblock.gui.rendering.renderer.renderer.world.LayerSettings
import org.openblock.gui.rendering.renderer.renderer.world.WorldRenderer
import org.openblock.gui.rendering.system.base.layer.OpaqueLayer
import org.openblock.gui.rendering.system.base.layer.TranslucentLayer
import org.openblock.gui.rendering.system.base.texture.texture.Texture
import org.openblock.gui.rendering.util.mesh.Mesh
import org.openblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.openblock.protocol.network.session.play.PlaySession
import org.openblock.util.collections.floats.FloatListUtil
import java.util.*


class ParticleRenderer(
    private val session: PlaySession,
    override val context: RenderContext,
) : WorldRenderer, AsyncRenderer, AbstractParticleRenderer, ObserverOwner {
    override val heldObservers = ObserverOwner.holder()
    override val random = Random()
    override val layers = LayerSettings()
    private val profile = session.profiles.particle
    private val shader = context.system.shader.create(openblock("particle")) { ParticleShader(it) }

    private val meshData = FloatListUtil.direct(1024 * ParticleMeshBuilder.ParticleMeshStruct.floats, false)
    private val translucentData = FloatListUtil.direct(512 * ParticleMeshBuilder.ParticleMeshStruct.floats, false)
    var mesh: Mesh? = null
    var translucentMesh: Mesh? = null

    val particles = ParticleList(profile.maxAmount)
    val queue = ParticleQueue(this)
    val ticker = ParticleTicker(this)
    private var matrixUpdate = true


    override val skip get() = !enabled


    var enabled = true
        set(value) {
            if (!value) {
                particles.clear()
                queue.clear()
            }
            field = value
        }
    var maxAmount = MAXIMUM_AMOUNT
        set(value) {
            if (value < 0) throw IllegalStateException("Can not set negative amount of particles!")
            if (value < field) {
                removeAll()
            }
            field = value
        }

    val size: Int
        get() = particles.size

    override fun registerLayers() {
        layers.register(OpaqueLayer, shader, renderer = { mesh?.draw() }, skip = { mesh != null })
        layers.register(TranslucentLayer, shader, renderer = { translucentMesh?.draw() }, skip = { translucentMesh != null })
    }

    private fun loadTextures() {
        for (particle in session.registries.particleType) {
            val loaded: Array<Texture> = arrayOfNulls<Texture?>(particle.textures.size).cast()
            for ((index, texture) in particle.textures.withIndex()) {
                loaded[index] = context.textures.static.create(texture)
            }
            particle.loadedTextures = loaded
        }
    }

    override fun init(latch: AbstractLatch) {
        profile::maxAmount.observe(this, true) { maxAmount = minOf(it, MAXIMUM_AMOUNT) }
        profile::enabled.observe(this, true) { enabled = it }

        // TODO: unload particles when renderer is paused

        session.events.listen<CameraMatrixChangeEvent> { matrixUpdate = true }


        loadTextures()
        DefaultParticleBehavior.register(session, this)
    }

    override fun postInit(latch: AbstractLatch) {
        shader.load()
        ticker.init()

        session.world.particle = this
    }

    override fun add(particle: Particle) {
        if (!context.state.running || !enabled) {
            return
        }
        if (!particle.chunkPosition.isInViewDistance(session.world.view.particleViewDistance, session.player.physics.positionInfo.chunkPosition)) {
            particle.dead = true
            return
        }

        queue += particle
    }

    private fun updateShader() {
        val matrix = context.camera.matrix.viewProjectionMatrix
        shader.cameraRight = Vec3f(matrix[0, 0], matrix[0, 1], matrix[0, 2])
        shader.cameraUp = Vec3f(matrix[1, 0], matrix[1, 1], matrix[1, 2])
    }

    override fun prePrepareDraw() {
        if (matrixUpdate) {
            updateShader()
            matrixUpdate = false
        }
        mesh?.unload()
        translucentMesh?.unload()

        this.mesh = null
        this.translucentMesh = null
    }

    override fun prepareDrawAsync() {
        this.meshData.clear()
        this.translucentData.clear()

        val mesh = ParticleMeshBuilder(context, this.meshData)
        val translucent = ParticleMeshBuilder(context, this.translucentData)

        ticker.tick(mesh, translucent)

        mesh._data?.takeIf { !it.isEmpty }?.let { this.mesh = mesh.bake() }
        translucent._data?.takeIf { !it.isEmpty }?.let { this.translucentMesh = mesh.bake() }
    }

    override fun postPrepareDraw() {
        mesh?.load()
        translucentMesh?.load()
    }

    override fun removeAll() {
        particles.clear()
        queue.clear()
    }

    override fun unload() {
        meshData.free()
        translucentData.free()
    }

    companion object : RendererBuilder<ParticleRenderer> {
        const val MAXIMUM_AMOUNT = 50000

        override fun build(session: PlaySession, context: RenderContext): ParticleRenderer? {
            if (session.profiles.particle.skipLoading) {
                return null
            }
            return ParticleRenderer(session, context)
        }
    }
}
