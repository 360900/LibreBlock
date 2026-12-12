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
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.ObserverOwner
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.particle.AbstractParticleRenderer
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.model.updateModel
import org.libreblock.gui.rendering.entities.renderer.living.monster.GuardianRenderer
import org.libreblock.gui.rendering.particle.mesh.ParticleConsumer
import org.libreblock.gui.rendering.particle.mesh.ParticleMeshBuilder
import org.libreblock.gui.rendering.particle.types.BillboardParticle
import org.libreblock.gui.rendering.particle.types.ElderGuardianParticle
import org.libreblock.gui.rendering.particle.types.Particle
import org.libreblock.gui.rendering.renderer.renderer.AsyncRenderer
import org.libreblock.gui.rendering.renderer.renderer.RendererBuilder
import org.libreblock.gui.rendering.renderer.renderer.world.LayerSettings
import org.libreblock.gui.rendering.renderer.renderer.world.WorldRenderer
import org.libreblock.gui.rendering.skeletal.baked.SkeletalModelStates
import org.libreblock.gui.rendering.skeletal.instance.SkeletalInstance
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.layer.OpaqueLayer
import org.libreblock.gui.rendering.system.base.layer.RenderLayer
import org.libreblock.gui.rendering.system.base.layer.TranslucentLayer
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates.Companion.ticking
import org.libreblock.protocol.network.session.play.tick.TickTimer
import org.libreblock.util.collections.floats.FloatListUtil
import de.bixilon.kutil.primitive.FloatUtil.rad
import java.util.*
import kotlin.math.cos
import kotlin.math.sin

class ParticleRenderer(
    private val session: PlaySession,
    override val context: RenderContext,
) : WorldRenderer, AsyncRenderer, AbstractParticleRenderer, ObserverOwner {
    override val heldObservers = ObserverOwner.holder()
    override val random: Random = ParticleRandom()
    override val layers = LayerSettings()
    private val profile = context.environment.profiles.particle
    private val shader = context.system.shader.create(libreblock("particle")) { ParticleShader(it) }

    private val meshData = FloatListUtil.direct(1024 * ParticleMeshBuilder.ParticleMeshStruct.floats, false)
    private val translucentData = FloatListUtil.direct(512 * ParticleMeshBuilder.ParticleMeshStruct.floats, false)
    var mesh: Mesh? = null
    var translucentMesh: Mesh? = null

    val engine = ParticleEngine(random)
    private val sprites: MutableMap<ResourceLocation, Texture> = HashMap()
    @Volatile private var lastTick = System.nanoTime()
    @Volatile private var guardians = FloatArray(0)
    private val guardianInstances = ArrayList<SkeletalInstance>()

    override val skip get() = !enabled

    var enabled = true
        set(value) {
            if (!value) removeAll()
            field = value
        }

    val size: Int get() = engine.size

    /** The partial tick of the particle engine. */
    val partial: Float get() = ((System.nanoTime() - lastTick) / (TickTimer.GAME.target * 1_000_000.0)).toFloat().coerceIn(0.0f, 1.0f)

    override fun registerLayers() {
        layers.register(OpaqueLayer, shader, renderer = { mesh?.draw() }, skip = { mesh == null })
        layers.register(PARTICLE_TRANSLUCENT, shader, renderer = { translucentMesh?.draw() }, skip = { translucentMesh == null })
        layers.register(PARTICLE_TRANSLUCENT, null, renderer = ::drawGuardians, skip = { guardians.isEmpty() })
    }

    /** The elder guardian group of rule 126: drawn after the billboards, without frustum culling, as the elder guardian model in camera space. */
    private fun drawGuardians() {
        val progress = guardians
        val model = GuardianRenderer.ELDER_MODEL
        val baked = context.models.skeletal[model.name] ?: return
        val view = context.camera.matrix.viewMatrix
        for ((index, a) in progress.withIndex()) {
            val instance = guardianInstances.getOrNull(index) ?: baked.createInstance(context).apply { load() }.also { guardianInstances += it }
            instance.matrix.set(ElderGuardianParticle.matrix(view, a).unsafe)
            instance.updateModel(model.mesh)
            instance.draw(LightLevel.MAX, ChatColors.WHITE.rgb(), true, ElderGuardianParticle.alpha(a))
        }
    }

    override fun init(latch: AbstractLatch) {
        profile::enabled.observe(this, true) { enabled = it }
        for (set in ParticleSprites.ALL) {
            for (name in set.names) sprites.getOrPut(name) { context.textures.static.create(name.prefix("particle/").texture()) }
        }
        DefaultParticleBehavior.register(session, this)
    }

    override fun postInit(latch: AbstractLatch) {
        shader.load()
        session.ticker += { tick() }
        session.world.particle = this
    }

    fun tick() {
        if (!session.state.ticking || !enabled || !context.state.running || !session.world.runsNormally) return
        engine.tick()
        lastTick = System.nanoTime()
    }

    override val camera: Vec3d? get() = context.camera.view.view.eyePosition

    override fun add(particle: Particle) {
        if (!context.state.running || !enabled) return
        engine.add(particle)
    }

    override fun release(particle: Particle) = engine.release(particle)

    override fun prePrepareDraw() {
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
        val partial = partial

        val view = context.camera.view.view
        val (right, up, yawRight) = vectors(view.front, view.rotation.yaw)
        val consumer = context.camera.offset.offset.let { Vec3d(it.x.toDouble(), it.y.toDouble(), it.z.toDouble()) }.let { offset -> ParticleConsumer(mesh, translucent, offset, right, up, yawRight, UP) { set, index -> sprites[set.names[index]] } }
        val frustum = context.camera.frustum

        engine.lock.lock()
        try {
            for (particle in engine[ParticleGroups.BILLBOARD]) {
                if (particle !is BillboardParticle || particle.removed) continue
                val center = Vec3d(particle.interpolatedX(partial), particle.interpolatedY(partial), particle.interpolatedZ(partial))
                if (center !in frustum) continue
                particle.render(consumer, partial)
            }
            guardians = engine[ParticleGroups.ELDER_GUARDIAN].filter { it is ElderGuardianParticle && !it.removed }.map { (it as ElderGuardianParticle).progress(partial) }.toFloatArray()
        } finally {
            engine.lock.unlock()
        }

        mesh._data?.takeIf { !it.isEmpty }?.let { this.mesh = mesh.bake() }
        translucent._data?.takeIf { !it.isEmpty }?.let { this.translucentMesh = translucent.bake() }
    }

    override fun postPrepareDraw() {
        mesh?.load()
        translucentMesh?.load()
    }

    override fun removeAll() = engine.clear()

    override fun unload() {
        for (instance in guardianInstances) if (instance.state == SkeletalModelStates.LOADED) instance.unload()
        guardianInstances.clear()
        mesh?.unload()
        translucentMesh?.unload()
        mesh = null
        translucentMesh = null
        meshData.free()
        translucentData.free()
    }

    companion object : RendererBuilder<ParticleRenderer> {
        const val MAXIMUM_AMOUNT = 50000
        val UP = Vec3f(0.0f, 1.0f, 0.0f)

        val PARTICLE_TRANSLUCENT = object : RenderLayer {
            override val settings = RenderSettings(
                blending = true,
                sourceRGB = BlendingFunctions.SOURCE_ALPHA,
                destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA,
                sourceAlpha = BlendingFunctions.ONE,
                destinationAlpha = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA,
            )
            override val priority get() = TranslucentLayer.priority
        }

        /** The camera-facing right and up vectors and the yaw-only right vector for a camera [front], rule 140. */
        fun vectors(front: Vec3f, yaw: Float = 0.0f): Triple<Vec3f, Vec3f, Vec3f> {
            val raw = front cross UP
            val right = if (raw.length2() < 1.0E-12f) Vec3f(-cos(yaw.rad), 0.0f, -sin(yaw.rad)) else raw.normalize()
            val horizontal = Vec3f(front.x, 0.0f, front.z)
            val yawRight = if (horizontal.length2() < 1.0E-12f) right else horizontal.normalize() cross UP
            return Triple(right, (right cross front).normalize(), yawRight)
        }

        override fun build(context: RenderContext): ParticleRenderer? {
            if (context.environment.profiles.particle.skipLoading) {
                return null
            }
            return ParticleRenderer(context.requireSession(), context)
        }
    }
}
