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

package org.libreblock.gui.rendering.entities

import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.profiler.stack.StackedProfiler.Companion.invoke
import de.bixilon.kutil.time.TimeUtil.now
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.entities.draw.EntityDrawer
import org.libreblock.gui.rendering.entities.feature.mesh.BuildQueue
import org.libreblock.gui.rendering.entities.feature.mesh.SharedMeshes
import org.libreblock.gui.rendering.entities.feature.register.EntityRenderFeatures
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.entities.renderer.living.mount.TrimTextures
import org.libreblock.gui.rendering.entities.visibility.VisibilityManager
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.profiling.ProfilingSources
import org.libreblock.gui.rendering.renderer.renderer.AsyncRenderer
import org.libreblock.gui.rendering.renderer.renderer.RendererBuilder
import org.libreblock.gui.rendering.renderer.renderer.world.LayerSettings
import org.libreblock.gui.rendering.renderer.renderer.world.WorldRenderer
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

class EntitiesRenderer(
    val session: PlaySession,
    override val context: RenderContext,
) : WorldRenderer, AsyncRenderer {
    override val layers = LayerSettings()
    val profile = context.environment.profiles.entity
    val features = EntityRenderFeatures(this)
    val renderers = EntityRendererManager(this)
    val visibility = VisibilityManager(this)
    val drawer = EntityDrawer(this)
    val pickups = PickupAnimations(this)
    val trims = TrimTextures(context)
    val meshes = SharedMeshes(this)

    /** The name tags and texts to lay out in this frame. */
    val texts = BuildQueue(TEXT_TIME)
    val queue = Queue().also { ProfilingSources.taskLoop("Entities", it) }


    /** Run after the world entities are collected, before sorting. */
    val lateSubmitters: MutableList<() -> Unit> = CopyOnWriteArrayList()

    private var invalid = false

    fun reload() {
        invalid = true
    }

    /** Entities drawn this frame. */
    var rendered = 0
        private set

    /** The time of this frame's entity update; code models, which play no skeletal animations, take it instead of reading the clock per draw */
    var time = now()
        private set

    /** The hide-HUD flag of this frame: entity name tags and item-frame item names are hidden with it (other/corrections-1 statement 5) */
    var hudHidden = false
        private set

    override fun registerLayers() = drawer.registerLayers()

    override fun prePrepareDraw() {
        queue.work()
    }

    override fun prepareDrawAsync() {
        this.features.update()
        this.hudHidden = context.renderer[GUIRenderer]?.hudHidden == true
        val time = now()
        this.time = time
        this.visibility.update()
        this.texts.collect()
        if (invalid) meshes.forget()
        drawer.clear()
        var rendered = 0
        renderers.iterate(update = { update(it, time) }, updated = texts::work) {
            rendered++
            try {
                it.collect(drawer)
            } catch (error: Throwable) {
                reportEntityError(error, it)
            }
        }
        this.invalid = false
        this.rendered = rendered
        pickups.collect(time, drawer)
        this.features.shadow.commit(drawer)
        this.features.flame.commit(drawer)
    }

    private fun update(renderer: EntityRenderer<*>, time: ValueTimeMark): Boolean {
        try {
            if (session.world.entities.isUnfinished(renderer.entity)) return false
            if (invalid) renderer.invalidate()
            renderer.updateVisibility(visibility.getVisibilityLevel(renderer))
            renderer.enqueueUnload()
            if (!renderer.isVisible()) return false

            renderer.update(time)
            renderer.enqueueUnload()
            return true
        } catch (error: Throwable) {
            reportEntityError(error, renderer)
            return false
        }
    }

    /** Lays out a text of [renderer] with [build], in this frame or a later one, see [BuildQueue]. */
    fun buildText(renderer: EntityRenderer<*>, urgent: Boolean, build: () -> Unit) = texts.submit(renderer.distance2, urgent) {
        try {
            build()
        } catch (error: Throwable) {
            reportEntityError(error, renderer)
        }
    }

    private fun reportEntityError(error: Throwable, renderer: EntityRenderer<*>) {
        if (!ClientCrashes.forward(error)) ClientCrashes.poolError(Exception("Exception while rendering entity (session=${session.id}, entity=${renderer.entity})", error))
    }

    override fun postPrepareDraw() {
        context.profiler("queue") { queue.work() }
        for (submit in lateSubmitters) submit()
        drawer.prepare()
    }

    override fun unload() {
        queue.work()
        renderers.unloadAll()
        pickups.unload()
        features.unload()
        queue.work()
    }

    override fun init(latch: AbstractLatch) {
        context.camera.offset::offset.observe(this) { invalid = true }
        features.init()
        renderers.init()
        visibility.init()
    }

    override fun postInit(latch: AbstractLatch) {
        features.postInit()
        renderers.postInit()
    }


    companion object : RendererBuilder<EntitiesRenderer> {
        private val TEXT_TIME = 40.milliseconds

        override fun build(context: RenderContext): EntitiesRenderer? {
            if (!context.environment.profiles.entity.general.enabled) return null
            return EntitiesRenderer(context.requireSession(), context)
        }
    }
}
