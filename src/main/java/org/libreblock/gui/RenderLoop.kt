/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui

import de.bixilon.kutil.math.simple.DoubleMath.rounded10
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.ObserverOwner
import de.bixilon.kutil.profiler.stack.StackedProfiler
import de.bixilon.kutil.profiler.stack.StackedProfiler.Companion.invoke
import de.bixilon.kutil.profiler.stack.StackedSegment
import de.bixilon.kutil.time.TimeUtil.sleep
import org.libreblock.gui.rendering.RenderConstants
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderingOptions
import org.libreblock.gui.rendering.RenderingStates
import org.libreblock.gui.rendering.events.WindowCloseEvent
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntries
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.system.base.IntegratedBufferTypes
import org.libreblock.gui.rendering.system.window.EventPolling
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.terminal.RunConfiguration
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogMessageType
import java.io.FileOutputStream
import kotlin.time.Duration.Companion.milliseconds

class RenderLoop(
    private val context: RenderContext,
    private val exitOnSessionEnd: Boolean = context.session != null,
) : ObserverOwner {
    override val heldObservers = ObserverOwner.holder()
    private var slowRendering = context.profile.performance.slowRendering

    init {
        context.profile.performance::slowRendering.observe(this) { this.slowRendering = it }
        context.events.listen<WindowCloseEvent> { context.state = RenderingStates.QUITTING }
    }

    private fun loop() {
        if (context.state == RenderingStates.PAUSED) {
            context.window.title = "LibreBlock | Paused"
        }

        while (context.state == RenderingStates.PAUSED) {
            sleep(20.milliseconds)
            EventPolling.poll(context.window)
            context.queue.work()
        }

        val frameStart = System.nanoTime()
        context.profiler = if (RenderingOptions.profileFrames || context.profilerPieActive) StackedProfiler() else null
        context.renderStats.startFrame()

        context.profiler("window poll events") { EventPolling.poll(context.window) }

        context.profiler("begin") { context.window.begin() }

        context.profiler("framebuffer update") {
            context.framebuffer.update()
            context.framebuffer.clear()
            context.system.framebuffer = null
            context.system.clear(IntegratedBufferTypes.COLOR_BUFFER, IntegratedBufferTypes.DEPTH_BUFFER)
        }


        context.profiler("input") { if (context.session != null) context.input.draw() }
        context.profiler("camera") { if (context.session != null) context.camera.draw() }
        context.profiler("glint") { context.glint.draw() }

        val drawStart = System.nanoTime()
        context.profiler("draw") { context.renderer.draw() }
        val drawNanos = System.nanoTime() - drawStart


        context.profiler("post draw") { context.renderer.forEach { it.postDraw() } }

        // handle opengl context tasks, but limit it per frame
        context.profiler("queue") { context.queue.workTimeLimited(RenderConstants.MAXIMUM_QUEUE_TIME_PER_FRAME) }

        context.renderStats.endDraw()


        context.profiler("light") {
            if (context.session != null) {
                context.session!!.world.lightTasks.frame()
                context.light.updateAsync() // TODO: do async
                context.light.update()
            }
        }

        context.profiler("animations") {
            context.textures.static.animator.updateAsync() // TODO: do async
            context.textures.static.animator.update()
        }

        context.profiler("end") { context.window.end() }


        if (context.state == RenderingStates.BACKGROUND && slowRendering) {
            sleep(100.milliseconds)
        }

        for (error in context.system.getErrors()) {
            context.session?.util?.sendDebugMessage(error.message)
        }

        if (RenderConstants.SHOW_FPS_IN_WINDOW_TITLE) {
            context.window.title = "${RunConfiguration.APPLICATION_NAME} | FPS: ${context.renderStats.smoothAvgFPS.rounded10}"
        }
        context.renderStats.endFrame()
        val gpuActive = context.debug.isEnabled(DebugEntries.GPU_UTILIZATION) || context.profilerPieActive
        context.gpuUtilization.record(drawNanos, System.nanoTime() - frameStart, gpuActive)



        context.profiler?.let {
            context.profiler = null
            val segment = it.finish()
            if (context.profilerPieActive) {
                context.profilerSnapshot = flattenProfiler(segment)
                context.debugShortcuts?.recordProfilerFrame(context.profilerSnapshot)
            }
            if (RenderingOptions.profileFrames && segment.duration > 20.milliseconds) {
                FileOutputStream("libreblock.perf").use { out -> out.write(segment.toPerf().toByteArray()) }
            }
        }
    }

    companion object {
        fun flattenProfiler(segment: StackedSegment): Map<String, Long> {
            val map = linkedMapOf<String, Long>()
            fun visit(node: StackedSegment, path: String) {
                map[path] = (map[path] ?: 0L) + node.duration.inWholeNanoseconds
                for (child in node.children) {
                    visit(child, path + HudSpec.PROFILER_SEPARATOR + child.name)
                }
            }
            visit(segment, "root")
            return map
        }
    }


    fun startLoop() {
        Log.log(LogMessageType.RENDERING) { "Starting loop" }
        while (true) {
            if (context.state == RenderingStates.QUITTING || !context.state.active || (exitOnSessionEnd && context.session?.established == true)) {
                break
            }
            loop()
        }
    }
}
