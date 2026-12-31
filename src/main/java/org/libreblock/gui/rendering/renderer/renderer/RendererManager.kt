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

package org.libreblock.gui.rendering.renderer.renderer

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.concurrent.worker.unconditional.UnconditionalWorker
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.latch.ParentLatch
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.profiler.stack.StackedProfiler.Companion.invoke
import de.bixilon.kutil.reflection.ReflectionUtil.realName
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderUtil.runAsync
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.renderer.drawable.Drawable
import org.libreblock.gui.rendering.renderer.renderer.pipeline.RendererPipeline
import org.libreblock.gui.rendering.renderer.renderer.world.WorldRenderer
import org.libreblock.gui.rendering.title.TitleBackgroundRenderer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.concurrent.ArrayBlockingQueue

class RendererManager(
    val context: RenderContext,
) : Drawable, Iterable<Renderer> {
    private val list: MutableList<Renderer> = mutableListOf()
    private val base: MutableSet<Renderer> = mutableSetOf()
    private val renderers: MutableMap<RendererBuilder<*>, Renderer> = linkedMapOf()
    private val pending: MutableList<Renderer> = mutableListOf()
    private val pipeline = RendererPipeline(this)
    private val initialized: MutableSet<Renderer> = mutableSetOf()
    private val postInitialized: MutableSet<Renderer> = mutableSetOf()


    fun <T : Renderer> register(renderer: T): T {
        this.list += renderer

        return renderer
    }

    fun <T : Renderer> register(builder: RendererBuilder<T>): T? {
        val renderer = builder.build(context) ?: return null
        val previous = renderers.put(builder, renderer)
        if (previous != null) {
            Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Renderer $previous ($builder) got replaced by $renderer!" }
        }
        list += renderer
        pipeline += renderer
        return renderer
    }

    fun registerBase() {
        for (builder in DefaultRenderer.base) {
            register(builder)?.let { base += it }
        }
    }

    /** The steps that build and then initialize the play renderers, in their order; they stay pending and are only drawn after [commitPlay] */
    fun playSteps(latch: AbstractLatch): Sequence<() -> Unit> = sequence {
        for (builder in DefaultRenderer.play) yield { registerPlay(builder) }
        val added = ArrayList<Renderer>()
        yield {
            added += (list + pending).filter { it !in initialized }
            prepareInit(latch, added)
        }
        for (renderer in added) yield { renderer.init(latch) }
        yield { initialized += added }
    }

    private fun registerPlay(builder: RendererBuilder<*>) {
        val renderer = builder.build(context) ?: return
        renderers.put(builder, renderer)?.let { Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Renderer $it ($builder) got replaced by $renderer!" } }
        pending += renderer
    }

    /** The play renderers left to post initialize */
    fun pendingPostInit(): List<Renderer> = pending.filter { it !in postInitialized }

    fun postInit(renderer: Renderer, latch: AbstractLatch) = postInit(latch, listOf(renderer))

    /** Draws the pending play renderers from now on */
    fun commitPlay() {
        list += pending
        for (renderer in pending) {
            if (renderer !is WorldRenderer) pipeline += renderer
        }
        pending.clear()
        pipeline.world.rebuild()
        get(TitleBackgroundRenderer)?.let(::moveToEnd)
        get(GUIRenderer)?.let(::moveToEnd)
    }

    fun unregisterPlay() {
        for (builder in DefaultRenderer.play) {
            val renderer = renderers.remove(builder) ?: continue
            pending -= renderer
            list -= renderer
            initialized -= renderer
            postInitialized -= renderer
            pipeline.remove(renderer)
            try {
                renderer.unload()
            } catch (error: Throwable) { // the other renderers still have to release their buffers
                error.printStackTrace()
            }
        }
        pipeline.world.clear()
    }

    private fun moveToEnd(renderer: Renderer) {
        if (!list.remove(renderer)) return
        list += renderer
        pipeline.moveToEnd(renderer)
    }

    operator fun plusAssign(builder: RendererBuilder<*>) {
        register(builder)
    }

    operator fun <T : Renderer> get(builder: RendererBuilder<T>): T? {
        return renderers[builder].unsafeCast()
    }

    private fun runAsync(latch: AbstractLatch?, renderers: Collection<Renderer>, runnable: (Renderer, AbstractLatch) -> Unit) {
        val inner = if (latch == null) SimpleLatch(0) else ParentLatch(0, latch)

        val worker = UnconditionalWorker()
        for (renderer in renderers) {
            worker += { runnable.invoke(renderer, inner) }
        }
        worker.work(inner)
    }

    private fun prepareInit(latch: AbstractLatch, renderers: List<Renderer>) {
        for (renderer in renderers) {
            if (renderer !is WorldRenderer) continue
            renderer.registerLayers()
        }
        pipeline.world.rebuild()

        runAsync(latch, renderers, Renderer::asyncInit)
    }

    private fun init(latch: AbstractLatch, renderers: List<Renderer>) {
        if (renderers.isEmpty()) return
        prepareInit(latch, renderers)
        for (renderer in renderers) {
            renderer.init(latch)
        }
        initialized += renderers
    }

    fun init(latch: AbstractLatch) {
        init(latch, list.filter { it !in initialized })
    }

    private fun postInit(latch: AbstractLatch, renderers: List<Renderer>) {
        if (renderers.isEmpty()) return
        for (renderer in renderers) {
            renderer.postInit(latch)
        }
        postInitialized += renderers
    }

    fun postInit(latch: AbstractLatch) {
        postInit(latch, list.filter { it !in postInitialized })
    }

    fun postInitPlay(latch: AbstractLatch) {
        postInit(latch, (list + pending).filter { it !in postInitialized })
    }

    private class ProfilerNames(name: String) {
        val pre = "pre $name"
        val async = "?async $name"
        val post = "post $name"
        val frame = "post frame $name"
    }

    private val names = HashMap<Class<*>, ProfilerNames>()

    private fun names(renderer: Renderer) = names.getOrPut(renderer::class.java) { ProfilerNames(renderer::class.java.realName) }

    private fun prepare(renderers: List<Renderer>) {
        val total = renderers.size
        if (total == 0) return
        val queue = ArrayBlockingQueue<Renderer>(total)

        for (renderer in renderers) {
            val names = names(renderer)
            context.profiler(names.pre) { renderer.prePrepareDraw() }
            if (renderer is AsyncRenderer) {
                context.profiler(names.async) { context.runAsync({ queue += renderer }) { renderer.prepareDrawAsync() } }
            } else {
                queue += renderer
            }
        }

        var done = 0
        while (true) {
            if (done >= total) break
            val renderer = context.profiler("wait") { queue.take() }
            ClientCrashes.check(tasks = false)
            context.profiler(names(renderer).post) { renderer.postPrepareDraw() }
            done++
        }
    }

    private fun prepare() {
        if (context.applyingReload) return prepare(listOfNotNull(get(GUIRenderer)))
        prepare(list.filter { it in base })
        context.profiler("lighting") { context.updateLevelLighting() }
        context.extractFirstPerson()
        prepare(list.filter { it !in base })
    }

    override fun draw() {
        context.profiler("prepare") { prepare() }
        context.profiler("glyphs") { context.textures.font.flush() }
        context.debugShortcuts?.profilingExtract()
        context.profiler("draw") { pipeline.draw() }
        if (context.applyingReload) return
        for (renderer in list) context.profiler(names(renderer).frame) { renderer.postFrameDraw() }
        context.withoutWorld = false
    }

    override fun iterator(): Iterator<Renderer> {
        return list.iterator()
    }

    fun unload() {
        (list + pending).forEach { it.unload() }
    }
}
