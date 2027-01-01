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

import de.bixilon.kutil.cast.CastUtil.unsafeNull
import de.bixilon.kutil.concurrent.queue.Queue
import de.bixilon.kutil.file.PathUtil.div
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.DataObserver.Companion.observed
import de.bixilon.kutil.observer.ObserverOwner
import de.bixilon.kutil.profiler.stack.StackedProfiler
import de.bixilon.kutil.profiler.stack.StackedProfiler.Companion.invoke
import org.libreblock.assets.AssetsManager
import org.libreblock.assets.AssetsProgress
import org.libreblock.client.crash.ClientCrashes
import org.libreblock.client.resourcepack.PackService
import org.libreblock.config.options.OptionsSpec
import org.libreblock.config.profile.ProfileOptions
import org.libreblock.data.SoundCategories
import org.libreblock.data.debug.DebugSamples
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.narrator.Narrator
import org.libreblock.gui.narrator.NarratorBackend
import org.libreblock.gui.rendering.RenderLoader.reloadResources
import org.libreblock.gui.rendering.camera.Camera
import org.libreblock.gui.rendering.camera.CameraTicker
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderSystem
import org.libreblock.gui.rendering.chunk.transparency.ImprovedTransparency
import org.libreblock.gui.rendering.entities.model.code.EntityLight
import org.libreblock.gui.rendering.font.loader.FontLoader
import org.libreblock.gui.rendering.font.manager.FontBuild
import org.libreblock.gui.rendering.font.manager.FontManager
import org.libreblock.gui.rendering.frame.FpsCounter
import org.libreblock.gui.rendering.framebuffer.FramebufferManager
import org.libreblock.gui.rendering.glint.GlintManager
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenInterruption
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugEntryOptions
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugFormat
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugShortcuts
import org.libreblock.gui.rendering.input.key.manager.InputManager
import org.libreblock.gui.rendering.light.RenderLight
import org.libreblock.gui.rendering.map.MapDecorationsAtlas
import org.libreblock.gui.rendering.map.WorldMapDrawer
import org.libreblock.gui.rendering.models.loader.ModelLoader
import org.libreblock.gui.rendering.particle.ParticleDefinitions
import org.libreblock.gui.rendering.profiling.ProfilingSources
import org.libreblock.gui.rendering.reload.LoadingOverlayState
import org.libreblock.gui.rendering.reload.ResourceReloadManager
import org.libreblock.gui.rendering.renderer.renderer.RendererManager
import org.libreblock.gui.rendering.shader.ShaderManager
import org.libreblock.gui.rendering.shader.pack.PackShaders
import org.libreblock.gui.rendering.shader.pack.model.PackModels
import org.libreblock.gui.rendering.shader.pack.text.PackText
import org.libreblock.gui.rendering.shader.pack.world.PackEffects
import org.libreblock.gui.rendering.shader.pack.world.PackLines
import org.libreblock.gui.rendering.shader.pack.world.PackParticles
import org.libreblock.gui.rendering.shader.pack.world.PackSky
import org.libreblock.gui.rendering.shader.pack.world.PackTerrain
import org.libreblock.gui.rendering.skeletal.SkeletalManager
import org.libreblock.gui.rendering.stats.AbstractRenderStats
import org.libreblock.gui.rendering.stats.ExperimentalRenderStats
import org.libreblock.gui.rendering.stats.RenderStats
import org.libreblock.gui.rendering.system.base.RenderSystemFactory
import org.libreblock.gui.rendering.system.window.WindowFactory
import org.libreblock.gui.rendering.tint.TintManager
import org.libreblock.gui.rendering.util.ScreenshotTaker
import org.libreblock.input.interaction.spectator.SpectatorMenu
import org.libreblock.modding.event.master.EventMaster
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates.Companion.disconnected
import org.libreblock.protocol.network.session.play.tick.TickTimer
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicReference

class RenderContext(
    val rendering: Rendering,
    environment: RenderEnvironment? = null,
    session: PlaySession? = null,
) : ObserverOwner {
    override val heldObservers = ObserverOwner.holder()
    @Volatile
    var session: PlaySession? = session
        set(value) {
            val previous = field
            field = value
            if (previous != null && previous !== value) previous.ticker.undrawn()
        }
    @Volatile
    private var _environment: RenderEnvironment? = environment
    var environment: RenderEnvironment
        get() = _environment ?: RenderEnvironment.from(requireSession()).also { _environment = it }
        set(value) { _environment = value }
    val environmentOrNull: RenderEnvironment? get() = _environment
    var profile = this.environment.profiles.rendering

    /** The session being attached: the work that prepares it sees it through [requireSession], everything else only once it is [session] */
    @Volatile
    var preparing: PlaySession? = null

    /** The attached session, or the one being attached while it prepares. */
    val sessionOrPreparing: PlaySession? get() = session ?: preparing

    /** Whether a level exists; a session that is configured again has none. */
    val inWorld: Boolean get() = session?.world?.loaded == true

    fun requireSession(): PlaySession = sessionOrPreparing ?: throw IllegalStateException("No play session is attached to this render context")

    /** Client wide event bus. Does not belong to the environment, so it survives environment switches. */
    val events = EventMaster()

    val window = WindowFactory.factory?.create(this) ?: throw IllegalStateException("Expected a window factory, but none is set.")
    val system = RenderSystemFactory.factory?.create(this) ?: throw IllegalStateException("Expected a rendering api factory, but none is set.")
    lateinit var camera: Camera
    val cameraOrNull: Camera? get() = if (this::camera.isInitialized) camera else null
    /** Eye-height and field-of-view smoothing: starts at 0 once per client and is never reset (rendering/camera). */
    val cameraTicker = CameraTicker()

    @Volatile
    var panoramic = false

    val input = InputManager(this)
    /** Survives disconnects and world changes (ui/spectator-menu statement 2). */
    val spectatorMenu = SpectatorMenu()
    val fpsCounter = FpsCounter()
    val debugSamples = DebugSamples()
    val fence = PreparationFence { queue += it }

    /** Handles a failed video or manual reload; the client sets pack recovery here. */
    var reloadFailed: (Throwable) -> Unit = { throw it }
    val reloadManager = ResourceReloadManager(
        getSelectedPacks = { PackService.repository.selectedIds },
        onStartReload = { reason ->
            val gui = renderer[GUIRenderer]
            val work = {
                try {
                    reloadResources()
                } catch (error: Throwable) {
                    reloadFailed(error)
                } finally {
                    reloadDone = true
                }
            }
            val start = { fence.reload(work) }
            reloadDone = false
            if (gui == null) queue += start else gui.showReload(ResourceReloadManager.fadesIn(reason), { reloadDone }, start)
        },
    )
    val loadingOverlay: LoadingOverlayState? get() = reloadManager.overlay
    val overlayActive: Boolean get() = loadingOverlay != null || renderer[GUIRenderer]?.overlay != null

    @Volatile
    var paused = false
        private set

    private var screenOpen = false
    private var overlayOpen = false

    /** Sounds paused on pause resume when the open screen closes to none with no overlay up, or when an overlay ends with no screen open. */
    fun updatePause() {
        val gui = renderer[GUIRenderer]
        val top = gui?.gui?.elementOrder?.firstOrNull()
        val overlay = loadingOverlay != null || gui?.overlay != null
        if (top == null && !overlay && (screenOpen || overlayOpen)) rendering.audioPlayer?.resume()
        screenOpen = top != null
        overlayOpen = overlay
        val session = this.session
        if (session == null) {
            setPaused(false)
            return
        }
        val screen = (top as? LayoutedGUIElement<*>)?.layout ?: top
        val pausing = overlay || (screen != null && ScreenInterruption.pauses(screen))
        setPaused(SingleplayerSessions.pausable(session) && pausing && gui?.joining != true) // a paused world would never finish loading
    }

    private fun setPaused(next: Boolean) {
        if (paused == next) return
        paused = next
        TickTimer.GAME.paused = next
        if (next) rendering.audioPlayer?.pause()
    }

    /** Fullscreen state asked by F11, applied at the start of the next frame. */
    var requestedFullscreen: Boolean? = null

    /** False while the work of a reload asked from [reloadManager] is outstanding. */
    @Volatile
    var reloadDone = true
        private set

    /** While a resource reload changes textures and models over several frames, only its overlay is drawn; set and cleared on the render thread between two frames. */
    @Volatile
    var applyingReload = false

    /** Set when the terrain loading screen opens, so that its first frame shows at once: that one has no world. */
    var withoutWorld = false

    /** Whether the loop step is advancing game time (false while recovering from an out-of-memory error). */
    @Volatile
    var advancingGameTime = true

    data class FirstPersonState(val partial: Float, val light: LightLevel)

    /** The local player's render state of the first-person pass, extracted once per frame at the start of world extraction. */
    @Volatile
    var firstPerson: FirstPersonState? = null
        private set

    fun extractFirstPerson() {
        val session = session
        firstPerson = if (session != null && advancingGameTime && reloadDone && session.world.loaded && session.load.tracker == null) {
            val player = session.player
            val partial = player.renderInfo.partial()
            FirstPersonState(partial, EntityLight.light(player, partial, session.world::getLight))
        } else {
            null
        }
    }

    fun clearFirstPerson() {
        firstPerson = null
    }

    val screenshotTaker = ScreenshotTaker(this)
    val tints = TintManager(this)
    val glint = GlintManager(this)
    val textures = system.createTextureManager()
    val particles = ParticleDefinitions()

    val queue = Queue(runner = ClientCrashes::runTask).also { ProfilingSources.taskLoop("Client", it) }

    /** Actions run once on the render thread at the end of the next frame. */
    val afterFrame = ConcurrentLinkedQueue<() -> Unit>()

    /** Runs the [afterFrame] actions added before this call; those they add wait for the next frame. */
    fun runAfterFrame() {
        repeat(afterFrame.size) { afterFrame.poll()?.let { ClientCrashes.runTask(Runnable(it)) } }
    }

    val shaders = ShaderManager(this)
    val framebuffer = FramebufferManager(this)
    val transparency = ImprovedTransparency(this)
    val packShaders = PackShaders(this)

    /** Draws text with the shader of a resource pack; null while no selected pack has a file of it */
    @Volatile
    var packText: PackText? = null

    /** Draws models and items with the shaders of a resource pack; null while no selected pack has a file of them */
    @Volatile
    var packModels: PackModels? = null

    /** Draws the sky, clouds and lightmap with the shaders of a resource pack; null while no selected pack has a file of them */
    @Volatile
    var packSky: PackSky? = null

    /** Draws the world border, beams, shadows and other effects with the shaders of a resource pack; null while no selected pack has a file of them */
    @Volatile
    var packEffects: PackEffects? = null

    /** Draws the block outline with the shaders of a resource pack; null while no selected pack has a file of them */
    @Volatile
    var packLines: PackLines? = null

    /** Draws terrain with the shaders of a resource pack; null while no selected pack has a file of them */
    @Volatile
    var packTerrain: PackTerrain? = null

    /** Draws particles and weather with the shaders of a resource pack; null while no selected pack has a file of them */
    @Volatile
    var packParticles: PackParticles? = null
    val renderer = RendererManager(this)
    val models = ModelLoader(this)

    val light = RenderLight(this)
    val mapAtlas = MapDecorationsAtlas(this)
    var mapDrawer: WorldMapDrawer? = null

    private var _narrator: Narrator? = null

    /** The system narrator, created on first use. */
    val narrator: Narrator
        @Synchronized get() = _narrator ?: createNarrator().also { _narrator = it }

    private fun createNarrator(): Narrator {
        val chat = { this.environment.profiles.gui.chat }
        return Narrator(NarratorBackend.system(), { chat().narrator }, { chat().narrator = it }, { this.environment.profiles.audio.volume.gain(SoundCategories.VOICE) }).apply {
            translator = { key, data -> (session?.language ?: IntegratedLanguage.LANGUAGE).forceTranslate(minecraft(key), *data).plain }
        }
    }

    /** The block entity render system of the current session, managed by [BlockEntityRenderSystem.of]. */
    internal var blockEntitySystem: BlockEntityRenderSystem? = null

    lateinit var skeletal: SkeletalManager
    val skeletalOrNull: SkeletalManager? get() = if (this::skeletal.isInitialized) skeletal else null

    var renderStats: AbstractRenderStats = RenderStats()
        private set

    /** The effective framerate limit snapshotted for the current frame (other/client-lifecycle-telemetry, rule 12). */
    @Volatile
    var framerateLimit = OptionsSpec.UNLIMITED_FPS

    /** Whether the current frame is minimized or deeply inactive, which suppresses continuous profiler recording. */
    @Volatile
    var heavyThrottled = false

    var font: FontManager = unsafeNull()

    /** Counts the font rebuilds. Whatever keeps glyphs or text sizes (GUI mesh caches, text layouts, world text meshes) records it and rebuilds when it differs, drawn in the frame of the rebuild or not */
    @Volatile
    var fontRevision = 0

    /**
     * Rebuilds the fonts and their glyph textures from the current assets, on the render thread.
     * Font definitions come from every enabled pack (rendering/text statements 1 to 3, data/translations-fonts statements 20 to 23), so this runs whenever the pack stack or the assets change.
     * Skipped when [key], the [FontLoader.key] of the assets, equals the one of the fonts already built: they would be built again from the same files.
     * Only uploads [prepared] when it was built from the current assets; [prepared] is closed unless its fonts become the current ones.
     */
    fun reloadFonts(key: String? = fontKey(environment.assets), prepared: FontBuild? = null) {
        var unused = prepared
        try {
            if (fontsCurrent(key)) return
            fontKey = null
            val assets = environment.assets
            val build = prepared?.takeIf { it.assets === assets } ?: font.build(this, assets)
            // from here on the build belongs to the font manager, which closes it if the upload fails
            if (build === prepared) unused = null
            font.use(this, build)
            fontKey = key
        } finally {
            unused?.close()
        }
        renderer[GUIRenderer]?.onFontsChanged()
    }

    /** [reloadFonts] with [prepared], whose key is only used while its assets are the current ones; the build is taken from [prepared] only once the key is known */
    fun reloadFonts(prepared: PreparedFonts) {
        val key = if (prepared.assets === environment.assets) prepared.key else fontKey(environment.assets)
        reloadFonts(key, prepared.take())
    }

    /** Builds the fonts of [assets] for [reloadFonts] off the render thread; no build when the current ones are built from [key] or the build fails, which the render thread then retries */
    fun prepareFonts(assets: AssetsManager, key: String? = fontKey(assets)): PreparedFonts {
        // while loading the fonts are built with the render system
        val build = if (state == RenderingStates.LOADING || state.ended) null else try {
            if (fontsCurrent(key)) null else font.build(this, assets)
        } catch (error: Exception) {
            if (!state.ended) Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Could not build the fonts off the render thread: $error" }
            null
        }
        return PreparedFonts(assets, key, build)
    }

    /** Fonts built for [reloadFonts]; [close] frees the build when it was not handed to [reloadFonts], so every path that drops it closes it */
    class PreparedFonts(val assets: AssetsManager, val key: String?, build: FontBuild?) : AutoCloseable {
        private val build = AtomicReference(build)

        /** The build, once; the caller makes it the current fonts or closes it */
        fun take(): FontBuild? = build.getAndSet(null)

        override fun close() {
            take()?.close()
        }
    }

    private fun fontsCurrent(key: String?) = key != null && key == fontKey && !font.failed

    @Volatile
    private var fontKey: String? = null

    fun fontKey(assets: AssetsManager): String? = try {
        FontLoader.key(assets)
    } catch (error: Exception) {
        null
    }


    var thread: Thread = unsafeNull()
        internal set

    var state by observed(RenderingStates.LOADING)

    var profiler: StackedProfiler? = null

    @Volatile
    var assetsProgress: AssetsProgress? = null

    val debug = DebugEntryOptions(if (ProfileOptions.saving) (ProfileOptions.path / "debug-profile.json").toFile() else null).apply { reduced = { reducedDebugInfo } }

    val gpuUtilization = DebugFormat.GpuUtilization()

    /** Counts real time between frames, independent of the game tick rate and pauses. */
    val realtime = TickTimer()

    @Volatile var profilerPieActive = false

    @Volatile var profilerSnapshot: Map<String, Long> = emptyMap()

    @Volatile var debugShortcuts: DebugShortcuts? = null

    /** Reduced debug info of spec ui/debug-overlay, Behavior 7.1. */
    val reducedDebugInfo: Boolean get() = session?.let { it.player.reducedDebugInfo || environment.profiles.gui.hud.reducedDebugInfo } ?: false
    var bootProgress: AbstractLatch? = null

    /** Boot and the startup asset load have finished. Resource reloads use their own progress. */
    val gameLoaded: Boolean get() = (bootProgress?.count ?: 0) <= 0 && assetsProgress?.finished != false

    private val join = AtomicReference<JoinTimings?>()
    var joinTimings: JoinTimings?
        get() = join.get()
        set(value) = join.set(value)

    /** A new connection can replace the record even while [JoinTimings.frame] logs the old one. */
    internal fun clearJoin(timings: JoinTimings) {
        join.compareAndSet(timings, null)
    }

    /** Runs a step of a join; one on the render thread has its own name in the frame profile */
    fun <T> joinStep(timings: JoinTimings?, name: String, action: () -> T): T {
        val render = Thread.currentThread() === thread
        val step = if (render) ({ profiler(name, action) }) else action
        return if (timings == null) step() else timings.step(name, render, step)
    }

    /** The session of the current connection, published before it is attached: its level exists, and is lit, from the login on. */
    @Volatile
    var connecting: PlaySession? = null

    /**
     * Runs the level's queued light work once the startup asset load finished, while the loop is advancing game time and a loaded level exists:
     * the attached session's, else the connecting one's. An ended session's level is not lit.
     */
    fun updateLevelLighting() {
        if (!advancingGameTime || assetsProgress?.finished == false) return
        val session = session?.takeIf(::lit) ?: connecting?.takeIf(::lit) ?: return
        session.world.lightTasks.frame()
    }

    private fun lit(session: PlaySession) = !session.closed && !session.state.disconnected && session.world.loaded

    init {
        profile.experimental::fps.observe(this, true) { renderStats = if (it) ExperimentalRenderStats() else RenderStats() }
    }
}
