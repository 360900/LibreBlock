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

package org.libreblock.gui.rendering

import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.latch.ParentLatch
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.unit.UnitFormatter.format
import org.libreblock.gui.rendering.RenderUtil.pause
import org.libreblock.gui.rendering.RenderUtil.runAsync
import org.libreblock.gui.rendering.camera.Camera
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.input.key.DebugKeyBindings
import org.libreblock.gui.rendering.input.key.DefaultKeyBindings
import org.libreblock.gui.rendering.skeletal.SkeletalManager
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.util.Stopwatch
import org.libreblock.util.collections.MemoryOptions
import org.libreblock.util.delegate.RenderingDelegate.observeRendering
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import kotlin.time.measureTime

object RenderLoader {

    private fun RenderContext.setThread() {
        if (this.thread != null) { // unsafeNull
            throw IllegalStateException("Thread is already set!")
        }
        this::thread.forceSet(Thread.currentThread())
    }

    fun RenderContext.load(latch: AbstractLatch) {
        val renderLatch = ParentLatch(1, latch)
        initBase(renderLatch)
        if (session != null) {
            loadPlay(renderLatch)
        }
        finish(renderLatch)
    }

    fun RenderContext.loadBase(latch: AbstractLatch) {
        val renderLatch = ParentLatch(1, latch)
        initBase(renderLatch)
        finish(renderLatch)
    }

    private fun RenderContext.initBase(renderLatch: ParentLatch) {
        if (!MemoryOptions.native) {
            Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Native memory is disabled! Performance will be degraded!" }
        }

        setThread()
        Log.log(LogMessageType.RENDERING, LogLevels.VERBOSE) { "Creating window..." }
        val stopwatch = Stopwatch()
        renderer.registerBase()

        window.init(environment.profiles.rendering)
        ignoreAll { window.setDefaultIcon(environment.assets) }


        Log.log(LogMessageType.RENDERING, LogLevels.VERBOSE) { "Creating context (after ${stopwatch.lab().format()})..." }

        system.init()
        system.reset()

        Log.log(LogMessageType.RENDERING, LogLevels.VERBOSE) { "We are running on ${system.vendorString} (detected ${system.vendor}). Version is ${system.version} and we got an ${system.gpuType}." }

        // Init stage
        val initLatch = ParentLatch(1, renderLatch)
        Log.log(LogMessageType.RENDERING, LogLevels.VERBOSE) { "Generating font, gathering textures and loading models (after ${stopwatch.lab().format()})..." }
        textures.dynamic.load(initLatch); textures.dynamic.upload(initLatch)
        textures.loadDefaultTextures()

        initLatch.inc(); runAsync { font = FontManager.create(this, initLatch); initLatch.dec() }


        framebuffer.init()


        Log.log(LogMessageType.RENDERING, LogLevels.VERBOSE) { "Initializing renderer (after ${stopwatch.lab().format()})..." }
        renderer.init(initLatch)

        // Wait for init stage to complete
        initLatch.dec()
        initLatch.await()
    }

    fun RenderContext.loadPlay(latch: AbstractLatch) {
        requireSession()
        camera = Camera(this)
        skeletal = SkeletalManager(this)

        camera.init()

        tints.init(environment.assets)
        textures.initializeSkins(environment)
        framebuffer.initWorld()

        models.loadRegistry(latch)

        light.init()
        skeletal.init()

        renderer.registerPlay()
        renderer[GUIRenderer]?.initPlay()
        renderer.initPlay(latch)

        models.loadDynamic(latch)
    }

    fun RenderContext.finishPlay(latch: AbstractLatch) {
        models.bake(latch)
        models.upload()
        models.cleanup()

        skeletal.postInit()
        renderer.postInitPlay(latch)
        renderer[GUIRenderer]?.postInitPlay()
        framebuffer.postInitWorld()
    }

    fun RenderContext.attachPlay() {
        val latch = SimpleLatch(1)
        loadPlay(latch)
        textures.static.load(latch)
        textures.static.upload(latch)
        finishPlay(latch)

        input.initPlay()
        DebugKeyBindings.registerPlay(this)

        textures.static.load(latch)
        textures.static.upload(latch)

        latch.dec()
        latch.await()
    }

    fun RenderContext.unloadPlay() {
        renderer[GUIRenderer]?.unloadPlay()
        renderer.unregisterPlay()

        framebuffer.unloadWorld()
        models.unload()
        skeletal.unload()
        light.unload()
        textures.static.unloadSession()
    }

    private fun RenderContext.finish(latch: AbstractLatch) {
        Log.log(LogMessageType.RENDERING, LogLevels.VERBOSE) { "Finishing up..." }

        // Post init stage
        Log.log(LogMessageType.RENDERING, LogLevels.VERBOSE) { "Loading textures..." }
        // TODO: async load both
        textures.static.load(latch)
        textures.font.load(latch)

        Log.log(LogMessageType.RENDERING, LogLevels.VERBOSE) { "Uploading textures..." }
        textures.static.upload(latch)
        textures.font.upload(latch)

        Log.log(LogMessageType.RENDERING, LogLevels.VERBOSE) { "Baking models..." }
        font.postInit(latch)
        if (session != null) {
            models.bake(latch)
            models.upload()
            models.cleanup()
        }

        Log.log(LogMessageType.RENDERING, LogLevels.VERBOSE) { "Post loading renderer..." }
        shaders.postInit()
        if (session != null) {
            skeletal.postInit()
        }
        renderer.postInit(latch)
        framebuffer.postInit()

        window::focused.observeRendering(this) { state = if (it) RenderingStates.RUNNING else RenderingStates.BACKGROUND }

        window::iconified.observeRendering(this) { state = if (it) RenderingStates.PAUSED else RenderingStates.RUNNING }


        input.init()
        DefaultKeyBindings.register(this)
        DebugKeyBindings.register(this)
        if (session != null) {
            input.initPlay()
            DebugKeyBindings.registerPlay(this)
        }
        window::size.observeRendering(this, true) { system.viewport = it }

        this::state.observe(this) {
            if (it == RenderingStates.PAUSED || it == RenderingStates.BACKGROUND) {
                pause()
            }
        }

        latch.dec() // initial count from rendering
        latch.await()

        Log.log(LogMessageType.RENDERING) { "Rendering is fully prepared" }
    }

    fun RenderContext.awaitPlaying() {
        state = RenderingStates.AWAITING

        val latch = SimpleLatch(1)

        requireSession()::state.observe(this, instant = true) {
            if (it == PlaySessionStates.PLAYING && latch.count > 0) {
                latch.dec()
            }
        }

        val time = measureTime {
            latch.await()
            state = RenderingStates.RUNNING
            window.visible = true
        }
        Log.log(LogMessageType.RENDERING) { "Showing window after ${time.format()}" }
    }
}
