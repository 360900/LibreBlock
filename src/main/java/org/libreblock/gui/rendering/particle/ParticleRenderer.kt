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

import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.ObserverOwner
import org.libreblock.assets.util.InputStreamUtil.readJsonObject
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.world.chunk.ChunkUtil.isInViewDistance
import org.libreblock.data.world.particle.AbstractParticleRenderer
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.events.CameraMatrixChangeEvent
import org.libreblock.gui.rendering.particle.mesh.ParticleMeshBuilder
import org.libreblock.gui.rendering.particle.types.Particle
import org.libreblock.gui.rendering.renderer.renderer.AsyncRenderer
import org.libreblock.gui.rendering.renderer.renderer.RendererBuilder
import org.libreblock.gui.rendering.renderer.renderer.world.LayerSettings
import org.libreblock.gui.rendering.renderer.renderer.world.WorldRenderer
import org.libreblock.gui.rendering.system.base.layer.OpaqueLayer
import org.libreblock.gui.rendering.system.base.layer.TranslucentLayer
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.KUtil.toResourceLocation
import org.libreblock.util.collections.floats.FloatListUtil
import org.libreblock.util.nbt.tag.NBTUtil.listCast
import java.util.*


class ParticleRenderer(
    private val session: PlaySession,
    override val context: RenderContext,
) : WorldRenderer, AsyncRenderer, AbstractParticleRenderer, ObserverOwner {
    override val heldObservers = ObserverOwner.holder()
    override val random = Random()
    override val layers = LayerSettings()
    private val profile = context.environment.profiles.particle
    private val shader = context.system.shader.create(libreblock("particle")) { ParticleShader(it) }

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
            val textures = context.environment.assets.getOrNull(particle.identifier.prefix("particles/").suffix(".json"))?.readJsonObject()?.get("textures")?.listCast<String>() ?: continue
            particle.loadedTextures = textures.map { context.textures.static.create(it.toResourceLocation().prefix("particle/").texture()) }.toTypedArray()
        }
    }

    override fun init(latch: AbstractLatch) {
        profile::maxAmount.observe(this, true) { maxAmount = minOf(it, MAXIMUM_AMOUNT) }
        profile::enabled.observe(this, true) { enabled = it }

        // TODO: unload particles when renderer is paused

        context.environment.events.listen<CameraMatrixChangeEvent> { matrixUpdate = true }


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
            if (context.environment.profiles.particle.skipLoading) {
                return null
            }
            return ParticleRenderer(session, context)
        }
    }
}
