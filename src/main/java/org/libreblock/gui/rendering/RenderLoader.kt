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

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.profiler.stack.StackedProfiler.Companion.invoke
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.pack.PackMemoryError
import org.libreblock.gui.rendering.system.window.Window
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.options.OptionsSpec
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.config.profile.profiles.rendering.textures.TexturesC
import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.latch.ParentLatch
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.cast.CastUtil.unsafeNull
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.unit.UnitFormatter.format
import org.libreblock.gui.rendering.RenderUtil.runAsync
import org.libreblock.gui.rendering.camera.Camera
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.atlas.AtlasManager
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugShortcuts
import org.libreblock.gui.rendering.input.key.DebugKeyBindings
import org.libreblock.gui.rendering.input.key.DefaultKeyBindings
import org.libreblock.gui.rendering.map.GpuMapTextureBackend
import org.libreblock.gui.rendering.map.WorldMapDrawer
import org.libreblock.gui.rendering.reload.ReloadFrames
import org.libreblock.gui.rendering.models.loader.ModelLoader
import org.libreblock.gui.rendering.particle.ParticleDefinitions
import org.libreblock.gui.rendering.skeletal.SkeletalManager
import org.libreblock.gui.rendering.system.base.buffer.frame.TransparencyTargets
import org.libreblock.gui.rendering.system.base.shader.NativeShader
import org.libreblock.gui.rendering.textures.atlas.AtlasStitcher
import org.libreblock.gui.rendering.textures.atlas.EarlyAtlases
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasRegistry
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType
import org.libreblock.gui.rendering.textures.atlas.TextureMemory
import org.libreblock.modding.event.events.LanguageChangeEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.Cleanup
import org.libreblock.util.Stopwatch
import org.libreblock.util.collections.MemoryOptions
import org.libreblock.util.delegate.RenderingDelegate.observeRendering
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.concurrent.CompletableFuture

object RenderLoader {

    private fun RenderContext.setThread() {
        if (this.thread != null) { // unsafeNull
            throw IllegalStateException("Thread is already set!")
        }
        this::thread.forceSet(Thread.currentThread())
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

        val options = GameOptionsManager.options
        val size = OptionsSpec.windowSize(RenderingOptions.width ?: Window.DEFAULT_WINDOW_SIZE.x, RenderingOptions.height ?: Window.DEFAULT_WINDOW_SIZE.y, options.overrideWidth.value, options.overrideHeight.value)
        window.init(environment.profiles.rendering, Vec2i(size.first, size.second))
        if (OptionsSpec.startsFullscreen(RenderingOptions.fullscreen, GameOptionsManager.enabled && options.fullscreen.value, GameOptionsManager.cleanStartup)) window.fullscreen = true
        ignoreAll { window.setDefaultIcon(environment.assets) }


        Log.log(LogMessageType.RENDERING, LogLevels.VERBOSE) { "Creating context (after ${stopwatch.lab().format()})..." }

        system.init()
        GameOptionsManager.afterWindow(anisotropyQuirk = system.anisotropyQuirk)
        system.reset()
        window.maxSize = Vec2i(system.maxTextureSize, system.maxTextureSize)

        Log.log(LogMessageType.RENDERING, LogLevels.VERBOSE) { "We are running on ${system.vendorString} (detected ${system.vendor}). Version is ${system.version} and we got an ${system.gpuType}." }

        // Init stage
        val initLatch = ParentLatch(1, renderLatch)
        Log.log(LogMessageType.RENDERING, LogLevels.VERBOSE) { "Generating font, gathering textures and loading models (after ${stopwatch.lab().format()})..." }
        textures.dynamic.load(initLatch); textures.dynamic.upload(initLatch)
        textures.maps.load(initLatch); textures.maps.upload(initLatch)
        textures.loadDefaultTextures()

        initLatch.inc(); runAsync(initLatch) { font = FontManager.create(this, initLatch) }
        if (session == null) {
            // the first frame would wait for it
            initLatch.inc()
            runAsync(forcePool = true) { ignoreAll { ScreenText.prepareMenus(environment.assets, environment.profiles.eros.general.language) }; initLatch.dec() }
        }
        followLanguage()


        framebuffer.init()
        ignoreAll { framebuffer.post.startMenuBlur() }

        Log.log(LogMessageType.RENDERING, LogLevels.VERBOSE) { "Initializing renderer (after ${stopwatch.lab().format()})..." }
        renderer.init(initLatch)

        // Wait for init stage to complete
        initLatch.dec()
        initLatch.await()
    }

    /** Texts laid out in the previous language are laid out again once the session language changes: translations, wrapped lines and the text direction change with it */
    fun RenderContext.followLanguage() {
        events.listen<LanguageChangeEvent> { fontRevision++ }
    }

    private fun RenderContext.atlasSettings(config: TexturesC = profile.textures) =
        EarlyAtlases.Settings(config.mipmaps, config.filtering, config.anisotropy, AtlasStitcher.computeMaxAtlasSide(system.maxTextureSize, system.maxSingleAllocationBytes))

    private fun RenderContext.buildAtlases() = atlasSettings().build(environment.assets, TextureMemory { textures.atlases?.release() })

    /** The atlases a join with [assets] and [profiles] will need, for any thread, until they are [dropped]; the ones in use stay as they are */
    internal fun RenderContext.earlyAtlases(assets: AssetsManager, profiles: SelectedProfiles, dropped: () -> Boolean) = EarlyAtlases.build(atlasSettings(profiles.rendering.textures), assets, TextureMemory(dropped = dropped))

    /** Atlases the selected packs can not build fail like a reload: the packs are dropped by the recovery, which starts once the join released the fence. Running out of memory ends the join, unless the packs are known to need too much. */
    private fun RenderContext.joinAtlases(early: EarlyAtlases?, failed: (Throwable) -> Unit): TextureAtlasRegistry = try {
        early?.registry ?: buildAtlases()
    } catch (error: InterruptedException) {
        throw error
    } catch (error: Throwable) {
        if (error is OutOfMemoryError && error !is PackMemoryError) throw error
        Log.log(LogMessageType.LOADING, LogLevels.WARN) { error }
        failed(error)
        TextureAtlasRegistry.empty(environment.assets)
    }

    fun RenderContext.applyAtlases(atlases: TextureAtlasRegistry) {
        textures.atlases = atlases
    }

    /** The texture step of a resource reload: the atlases and the static texture arrays are built again with the current mipmap levels, texture filtering and anisotropy (rendering/textures rules 2 and 21). */
    fun RenderContext.reloadTextures() {
        if (textures.atlases != null) textures.atlases = buildAtlases()
        textures.static.rebuild(profile.textures.mipmaps)
        textures.reload()
        // object glyphs and the text meshes holding them come from the old atlases
        fontRevision++
    }

    fun RenderContext.reloadShaders() {
        system.shader.reload()
        transparency.reload()
    }

    /** The render thread part of a pack or video reload; models and terrain belong to an attached session. */
    fun RenderContext.reloadResources(fonts: RenderContext.PreparedFonts? = null) {
        prepareReload(fonts).use { reload ->
            reload.prepare()
            reload.apply()
        }
    }

    /**
     * Prepares the rendering of the [preparing][RenderContext.preparing] session, which only draws once [commitPlay] made it the session.
     * Decoding, stitching, model loading and baking run on the calling thread and the workers; what needs the GL context runs in short steps through [gl], on the render thread, which draws a frame between two steps.
     */
    fun RenderContext.preparePlay(fonts: String?, timings: JoinTimings?, gl: (() -> Unit) -> Unit) {
        val session = requireSession()
        val latch = SimpleLatch(1)
        ModelLoader.loadClasses()
        var recovering = false // one recovery drops the packs
        val failed = { error: Throwable -> if (!recovering) reloadFailed(error); recovering = true }
        val early = joinStep(timings, "atlases") { session.takeAtlases()?.takeIf { it.fits(atlasSettings(), environment.assets) } }
        joinStep(timings, "atlases") { textures.atlases = joinAtlases(early, failed) }
        joinStep(timings, "particle sprites") {
            try {
                val read = early?.particles ?: ParticleDefinitions.read(session.assets)
                particles.apply(read)
                textures.atlases?.takeIf { !recovering }?.get(TextureAtlasType.PARTICLES)?.let { ParticleDefinitions.warnMissing(read, it.sprites.keys) }
            } catch (error: InterruptedException) {
                throw error
            } catch (error: Exception) {
                Log.log(LogMessageType.LOADING, LogLevels.WARN) { error }
                failed(error)
            }
        }
        font.syncObjects() // queued before the rebuild so menu text textures leave the arrays first
        // the arrays keep no more levels than the blocks atlas just built
        gl { joinStep(timings, "texture levels") { textures.static.rebuild(profile.textures.mipmaps, reload = false) } }
        textures.atlases?.let(textures.static::registerEarly)
        val prepared = joinStep(timings, "font build") { prepareFonts(session.assets, fonts) }
        // cancelled before the fonts step, or the render loop stopped: the build is not used
        prepared.use {
            gl { joinStep(timings, "fonts") { reloadFonts(prepared) } }
        }
        val setup = sequenceOf(
            {
                session.world.maps.textures.backend = GpuMapTextureBackend(textures.maps)
                camera = Camera(this)
                skeletal = SkeletalManager(this)
                camera.init()
            },
            { tints.init(environment.assets) },
            { textures.initializeSkins(environment) },
            {
                mapAtlas.load()
                mapDrawer = WorldMapDrawer(this, mapAtlas)
            },
            { framebuffer.initWorld() },
            { light.init() },
        )
        spread(setup.map { "camera, tints, skins, maps" to it }, timings, gl)
        val earlyShaders = startShaders(timings, gl)
        joinStep(timings, "registry models") {
            try {
                models.loadRegistry(latch)
            } catch (error: PackMemoryError) {
                // like atlases that can not be built: the recovery loads them without the packs
                Log.log(LogMessageType.LOADING, LogLevels.WARN) { error }
                models.forgetRegistry(latch)
                failed(error)
            }
        }
        spread(renderer.playSteps(latch).map { "renderers init" to it }, timings, gl)
        compileShaders(earlyShaders, timings, gl)
        joinStep(timings, "dynamic models") { models.loadDynamic(latch) }
        font.syncObjects() // the textures of menu texts are not uploaded any more
        joinStep(timings, "texture load") { textures.static.load(latch) }
        joinStep(timings, "texture memory") { textures.static.reserve(ReloadFrames(gl)) }
        gl { joinStep(timings, "texture upload") { textures.static.place(latch) } }
        val gui = renderer[GUIRenderer]
        val atlas = CompletableFuture<AtlasManager?>()
        runAsync({ atlas.complete(null) }) { atlas.complete(gui?.prepareAtlas(session.assets)) }
        joinStep(timings, "model bake") { models.bake(latch) }
        val guiAtlas = joinStep(timings, "GUI atlas") { atlas.join() }
        val steps = ArrayList<Pair<String, () -> Unit>>()
        for (upload in textures.static.uploads()) steps += "texture upload" to upload
        for (model in models.skeletal.uploads()) steps += "model upload" to model
        spread(steps.asSequence(), timings, gl)
        models.cleanup()
        if (gui != null) gl { joinStep(timings, "GUI atlas") { gui.syncAtlas(guiAtlas) } }
        joinStep(timings, "HUD") { gui?.preparePlay() }
        startShaders(timings, gl)
        awaitShaders(timings, gl)
        steps.clear()
        steps += "renderers post init" to { skeletal.postInit() }
        steps += "renderers post init" to { mapDrawer?.postInit() }
        for (pending in renderer.pendingPostInit()) steps += "renderers post init" to { renderer.postInit(pending, latch) }
        steps += "framebuffer post init" to { framebuffer.postInitWorld() }
        for (step in packShaders.steps()) steps += "pack shaders" to step
        for (step in framebuffer.post.steps()) steps += "post effects" to { ignoreAll { step() } } // the first use reports the error
        steps += "block entities" to { ignoreAll { BlockEntityRenderSystem.of(this).load() } }
        spread(steps.asSequence(), timings, gl)
        joinStep(timings, "transparency") {
            var ready = false
            while (!ready) gl { ready = transparency.prepare() }
        }
        joinStep(timings, "wait") {
            latch.dec()
            latch.await()
        }
    }

    /** Runs [steps] through [gl], as many in one frame as fit into [ReloadFrames.FRAME_BUDGET] and [ReloadFrames.FRAME_BYTES] */
    private fun RenderContext.spread(steps: Sequence<Pair<String, () -> Unit>>, timings: JoinTimings?, gl: (() -> Unit) -> Unit) {
        val left = steps.iterator()
        var done = false
        var waiting: Pair<String, () -> Unit>? = null
        while (!done) {
            waiting?.let { ReloadFrames.await(it.second) }
            gl {
                val start = System.nanoTime()
                var bytes = 0L
                while (System.nanoTime() - start < ReloadFrames.FRAME_BUDGET && bytes < ReloadFrames.FRAME_BYTES) {
                    val next = waiting ?: if (left.hasNext()) left.next() else null
                    waiting = next
                    if (next == null) {
                        done = true
                        break
                    }
                    val (name, step) = next
                    if (!ReloadFrames.ready(step)) break
                    waiting = null
                    joinStep(timings, name, step)
                    bytes += ReloadFrames.bytes(step)
                }
            }
        }
    }

    /** Hands the shaders of the created renderers to the driver, which compiles them on its own threads while the join goes on; without such threads they compile when they are loaded */
    private fun RenderContext.startShaders(timings: JoinTimings?, gl: (() -> Unit) -> Unit): List<NativeShader> {
        var shaders: List<NativeShader> = emptyList()
        gl { shaders = system.shader.takeUnloaded() }
        if (shaders.isEmpty()) return shaders
        joinStep(timings, "shader code") { for (shader in shaders) ignoreAll { shader.prepare() } } // loading reports the error
        spread(shaders.asSequence().map { "shader start" to { system.shader.compile(it) } }, timings, gl)
        return shaders
    }

    private fun RenderContext.compileShaders(earlyShaders: List<NativeShader>, timings: JoinTimings?, gl: (() -> Unit) -> Unit) {
        gl {
            joinStep(timings, "block entities") { ignoreAll { BlockEntityRenderSystem.of(this) } }
            this.shaders.preparePlay()
        }
        var targets: TransparencyTargets? = null
        val shaders = earlyShaders + startShaders(timings, gl)
        val starts = listOf({ ignoreAll { framebuffer.post.start() }; Unit }) + packShaders.starts()
        spread(starts.asSequence().map { "shader start" to it }, timings, gl)
        gl { targets = transparency.allocate() }
        val stages = joinStep(timings, "shader code") { targets?.let { system.shader.startStages(shaders, it) } } ?: return
        spread(stages.asSequence().map { "shader start" to it }, timings, gl)
    }

    private fun RenderContext.awaitShaders(timings: JoinTimings?, gl: (() -> Unit) -> Unit) = joinStep(timings, "shader wait") {
        var compiling = true
        while (compiling) gl { compiling = system.shader.compiling }
    }

    /** Makes the prepared session the drawn one, on the render thread */
    fun RenderContext.commitPlay() {
        val session = requireSession()
        session.debugSamples.shareFrames(debugSamples)
        this.session = session
        preparing = null
        font.syncObjects()
        profiler("renderers") { renderer.commitPlay() }
        profiler("screens") { renderer[GUIRenderer]?.initPlay() }
        profiler("input") {
            input.initPlay()
            DebugKeyBindings.registerPlay(this)
            debugShortcuts?.registerPlay()
        }
        profiler("textures") {
            textures.static.load(null)
            textures.static.upload(null)
        }
        profiler("models") { models.synced.commit() }
        profiler("HUD init") { renderer[GUIRenderer]?.postInitPlay() }
    }

    /** Every step runs, also for a session whose preparation stopped half way; the first error is thrown, later ones are suppressed in it. */
    fun RenderContext.unloadPlay() {
        val cleanup = Cleanup()
        if (session != null) debugShortcuts?.cancelProfiling()
        cleanup.step { renderer[GUIRenderer]?.unloadPlay() }
        cleanup.step { clearFirstPerson() }
        cleanup.step { cameraOrNull?.unload() }
        cleanup.step { renderer.unregisterPlay() }
        cleanup.step { BlockEntityRenderSystem.unload(this) }
        cleanup.step { shaders.unloadPlay() }

        cleanup.step { framebuffer.unloadWorld() }
        cleanup.step { if (packShaders.supplied) framebuffer.post.reload() }
        cleanup.step { free(models.release().iterator()) }
        cleanup.step { skeletalOrNull?.unload() }
        cleanup.step { light.unload() }
        cleanup.step { mapDrawer?.unload() }
        mapDrawer = null
        cleanup.step { mapAtlas.unload() }
        cleanup.step {
            sessionOrPreparing?.world?.maps?.textures?.let {
                it.freeAll()
                it.backend = null
            }
        }
        cleanup.step { packShaders.leave() }
        cleanup.step { textures.static.unloadSession() }
        cleanup.step { textures.atlases = null }
        // the context outlives its sessions: what still references the session would keep its whole world alive on the menus
        this::camera.forceSet(unsafeNull())
        this::skeletal.forceSet(unsafeNull())
        cleanup.finish()
    }

    /** One slice for each frame */
    private fun RenderContext.free(slices: Iterator<() -> Unit>) {
        if (!slices.hasNext()) return
        queue += { ignoreAll { slices.next()() }; free(slices) }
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

        system.pollDebugMessages()
        Log.log(LogMessageType.RENDERING, LogLevels.VERBOSE) { "Baking models..." }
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

        window::focused.observeRendering(this) {
            if (state.active) state = if (it) RenderingStates.RUNNING else RenderingStates.BACKGROUND
        }


        input.init()
        DefaultKeyBindings.register(this)
        DebugKeyBindings.register(this)
        debugShortcuts = DebugShortcuts(this).also { it.register() }
        window::size.observeRendering(this, true) { system.viewport = window.framebufferSize }

        latch.dec() // initial count from rendering
        latch.await()

        system.pollDebugMessages()
        Log.log(LogMessageType.RENDERING) { "Rendering is fully prepared" }
    }
}
