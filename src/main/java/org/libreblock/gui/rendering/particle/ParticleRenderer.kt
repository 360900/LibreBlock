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
import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.concurrent.pool.ThreadPool
import de.bixilon.kutil.concurrent.pool.runnable.ThreadPoolRunnable
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.ObserverOwner
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.particle.AbstractParticleRenderer
import org.libreblock.data.world.particle.PendingParticles
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.camera.frustum.FrustumCulling
import org.libreblock.gui.rendering.chunk.entities.model.updateModel
import org.libreblock.gui.rendering.entities.renderer.living.monster.GuardianRenderer
import org.libreblock.gui.rendering.particle.mesh.ParticleConsumer
import org.libreblock.gui.rendering.particle.mesh.ParticleMesh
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
import org.libreblock.gui.rendering.system.base.layer.LayerTransparency
import org.libreblock.gui.rendering.system.base.layer.OpaqueLayer
import org.libreblock.gui.rendering.system.base.layer.RenderLayer
import org.libreblock.gui.rendering.system.base.layer.TranslucentLayer
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.atlas.MissingTexture
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates.Companion.ticking
import org.libreblock.util.collections.floats.FloatListUtil
import org.libreblock.util.collections.ints.IntListUtil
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
    private val shader = ParticleShader(context.system.shader.create(vertex = libreblock("particle.vsh"), fragment = libreblock("particle.fsh")))
    private val single = if (context.system.softwareRasterizer) {
        ParticleShader(context.system.shader.create(vertex = libreblock("particle.vsh"), fragment = libreblock("particle.fsh")), single = true)
    } else null

    private val data = ParticleMeshLayer.entries.associateWith {
        FloatListUtil.direct((if (it in TRANSLUCENT_LAYERS) 512 else 1024) * ParticleMeshBuilder.ParticleMeshStruct.floats, false)
    }
    private val indices = allocateIndices()
    private val slices = ArrayList<Slice>()
    private var meshes: Map<ParticleMeshLayer, ParticleMesh> = emptyMap()

    val engine = ParticleEngine(random)
    override val definitions = context.particles
    @Volatile private var sprites: Map<ResourceLocation, Texture> = emptyMap()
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
    val partial: Float get() = session.world.environment.partial

    override fun registerLayers() {
        for (layer in OPAQUE_LAYERS) layers.register(OpaqueLayer, null, renderer = { draw(layer, false) }, skip = { meshes[layer] == null })
        for (layer in TRANSLUCENT_LAYERS) layers.register(PARTICLE_TRANSLUCENT, null, renderer = { draw(layer, true) }, skip = { meshes[layer] == null })
        layers.register(GUARDIANS, null, renderer = ::drawGuardians, skip = { guardians.isEmpty() })
    }

    private fun draw(layer: ParticleMeshLayer, translucent: Boolean) {
        val mesh = meshes[layer] ?: return
        if (context.packParticles?.draw(data.getValue(layer), translucent) == true) return
        if (single != null && mesh.textureUnit >= 0) {
            single.use()
            single.native.setTexture("uImage", mesh.textureUnit)
        } else {
            shader.use()
        }
        mesh.draw()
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
        updateSprites()
        context.textures.static.sprite(TextureAtlasType.ITEMS, MissingTexture.ID)
        DefaultParticleBehavior.register(session, this)
    }

    /** Registers every sprite of the [definitions]; one the atlas does not have shows the missing texture. */
    internal fun updateSprites() {
        sprites = definitions.names.associateWith { context.textures.static.sprite(TextureAtlasType.PARTICLES, it) }
    }

    override fun postInit(latch: AbstractLatch) {
        shader.load()
        single?.load()
        session.ticker += { tick() }
        val pending = session.world.particle as? PendingParticles
        session.world.particle = this
        pending?.attach(this)
    }

    fun tick() {
        if (!session.state.ticking || !enabled || !context.state.active || !session.world.runsNormally) return
        engine.tick(profile.maxAmount)
    }

    override val camera: Vec3d? get() = context.cameraOrNull?.view?.view?.eyePosition

    override fun add(particle: Particle) {
        if (!context.state.active || !enabled) return
        engine.add(particle)
    }

    override fun release(particle: Particle) = engine.release(particle)

    override fun prePrepareDraw() {
        for (mesh in meshes.values) mesh.unload()
        meshes = emptyMap()
    }

    override fun prepareDrawAsync() {
        for (list in data.values) list.clear()
        for (list in indices.values) list.clear()
        val builders = data.mapValues { ParticleMeshBuilder(context, it.value, indices.getValue(it.key)) }
        val partial = partial
        val view = context.camera.view.view
        val (right, up, yawRight) = vectors(view.front, view.rotation.yaw)
        val offset = context.camera.offset.offset.let { Vec3d(it.x.toDouble(), it.y.toDouble(), it.z.toDouble()) }
        val frustum = context.camera.frustum
        fun consumer(builders: Map<ParticleMeshLayer, ParticleMeshBuilder>) = ParticleConsumer(builders, offset, right, up, yawRight, UP) { set, index -> sprites[set.names[index]] }

        engine.lock.lock()
        try {
            val particles = engine[ParticleGroups.BILLBOARD]
            val count = minOf(particles.size / SLICE_PARTICLES, DefaultThreadPool.threadCount)
            if (count <= 1) {
                render(particles, 0, particles.size, consumer(builders), partial, frustum)
            } else {
                while (slices.size < count) slices += Slice()
                val latch = SimpleLatch(count - 1)
                var error: Throwable? = null
                val work = { index: Int ->
                    val slice = slices[index]
                    for (list in slice.data.values) list.clear()
                    for (list in slice.indices.values) list.clear()
                    render(particles, particles.size * index / count, particles.size * (index + 1) / count, consumer(slice.data.mapValues { ParticleMeshBuilder(context, it.value, slice.indices.getValue(it.key)) }), partial, frustum)
                }
                for (index in 1 until count) {
                    DefaultThreadPool += ThreadPoolRunnable(priority = ThreadPool.Priorities.HIGHER) {
                        try {
                            work(index)
                        } catch (exception: Throwable) {
                            error = exception
                        } finally {
                            latch.dec()
                        }
                    }
                }
                work(0)
                latch.await()
                error?.let { throw it }
                for (index in 0 until count) {
                    val slice = slices[index]
                    for (layer in ParticleMeshLayer.entries) {
                        val destination = data.getValue(layer)
                        val source = slice.data.getValue(layer)
                        val vertexOffset = destination.size / ParticleMeshBuilder.ParticleMeshStruct.floats
                        destination.add(source, 0, source.size)
                        val destinationIndex = indices.getValue(layer)
                        val sourceIndex = slice.indices.getValue(layer)
                        for (i in 0 until sourceIndex.size) destinationIndex.add(sourceIndex[i] + vertexOffset)
                    }
                }
            }
            guardians = engine[ParticleGroups.ELDER_GUARDIAN].filter { it is ElderGuardianParticle && !it.removed }.map { (it as ElderGuardianParticle).progress(partial) }.toFloatArray()
        } finally {
            engine.lock.unlock()
        }

        meshes = builders.mapNotNull { (layer, builder) -> builder._data?.takeIf { !it.isEmpty }?.let { layer to builder.bake() } }.toMap()
    }

    /** Billboards [start] until [end] of [particles] that are in the frustum, in list order (rules 140 to 142). */
    private fun render(particles: List<Particle>, start: Int, end: Int, consumer: ParticleConsumer, partial: Float, frustum: FrustumCulling) {
        for (index in start until end) {
            val particle = particles[index]
            if (particle !is BillboardParticle || particle.removed) continue
            if (!frustum.containsPoint(particle.interpolatedX(partial), particle.interpolatedY(partial), particle.interpolatedZ(partial))) continue
            particle.render(consumer, partial)
        }
    }

    /** The vertex data of one part of the billboard list, built on its own thread and appended in list order. */
    private class Slice {
        val data = ParticleMeshLayer.entries.associateWith {
            FloatListUtil.direct((if (it in TRANSLUCENT_LAYERS) 512 else 1024) * ParticleMeshBuilder.ParticleMeshStruct.floats, false)
        }
        val indices = allocateIndices()
    }

    override fun postPrepareDraw() {
        for (mesh in meshes.values) mesh.load()
    }

    override fun removeAll() = engine.clear()

    override fun unload() {
        for (instance in guardianInstances) if (instance.state == SkeletalModelStates.LOADED) instance.unload()
        guardianInstances.clear()
        for (mesh in meshes.values) mesh.unload()
        meshes = emptyMap()
        for (list in data.values) list.free()
        for (list in indices.values) list.free()
        for (slice in slices) {
            for (list in slice.data.values) list.free()
            for (list in slice.indices.values) list.free()
        }
        slices.clear()
    }

    companion object : RendererBuilder<ParticleRenderer> {
        /** What all groups together hold. */
        const val MAXIMUM_AMOUNT = 4 * ParticleEngine.MAX_GROUP_SIZE
        private const val SLICE_PARTICLES = 2048
        val UP = Vec3f(0.0f, 1.0f, 0.0f)
        private val OPAQUE_LAYERS = listOf(ParticleMeshLayer.TERRAIN_OPAQUE, ParticleMeshLayer.ITEMS_OPAQUE, ParticleMeshLayer.PARTICLES_OPAQUE)
        private val TRANSLUCENT_LAYERS = listOf(ParticleMeshLayer.TERRAIN_TRANSLUCENT, ParticleMeshLayer.ITEMS_TRANSLUCENT, ParticleMeshLayer.PARTICLES_TRANSLUCENT)

        private fun allocateIndices() = ParticleMeshLayer.entries.associateWith {
            IntListUtil.direct((if (it in TRANSLUCENT_LAYERS) 512 else 1024) * 6, false)
        }

        val PARTICLE_TRANSLUCENT = object : RenderLayer {
            override val settings = RenderSettings(
                blending = true,
                sourceRGB = BlendingFunctions.SOURCE_ALPHA,
                destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA,
                sourceAlpha = BlendingFunctions.ONE,
                destinationAlpha = BlendingFunctions.ONE_MINUS_SOURCE_ALPHA,
            )
            override val priority get() = TranslucentLayer.priority
            override val transparency get() = LayerTransparency.TRANSLUCENT
        }

        /** The elder guardian group: after the translucent billboards and the item-pickup animations. */
        val GUARDIANS = object : RenderLayer {
            override val settings get() = PARTICLE_TRANSLUCENT.settings
            override val priority get() = TranslucentLayer.priority + 2
            override val transparency get() = LayerTransparency.TRANSLUCENT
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
