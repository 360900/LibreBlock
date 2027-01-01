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

package org.libreblock.gui.rendering.gui

import org.libreblock.assets.AssetsManager
import org.libreblock.config.options.GameOptionsManager
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.observer.DataObserver.Companion.observed
import de.bixilon.kutil.observer.ObserverOwner
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.tutorial.Tutorial
import org.libreblock.data.world.environment.MusicTrack
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderUtil.handOver
import org.libreblock.gui.rendering.RenderUtil.runAsync
import org.libreblock.gui.rendering.chunk.entities.renderer.end.EndCubeRenderer
import org.libreblock.gui.rendering.events.input.FileDropEvent
import org.libreblock.gui.rendering.events.input.MouseEnterEvent
import org.libreblock.gui.rendering.events.input.PreeditInputEvent
import org.libreblock.gui.rendering.framebuffer.IntegratedFramebuffer
import org.libreblock.gui.rendering.gui.atlas.AtlasManager
import org.libreblock.gui.rendering.gui.gui.FileDropTarget
import org.libreblock.gui.rendering.gui.gui.GUIManager
import org.libreblock.gui.rendering.gui.gui.GUIMeshElement
import org.libreblock.gui.rendering.gui.gui.PreeditLayer
import org.libreblock.gui.rendering.gui.gui.dragged.DraggedManager
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerGUIManager
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerSprites
import org.libreblock.gui.rendering.gui.gui.screen.container.EnchantmentScreen
import org.libreblock.gui.rendering.gui.gui.popper.PopperManager
import org.libreblock.gui.rendering.gui.hud.HUDManager
import org.libreblock.gui.rendering.gui.hud.TextCache
import org.libreblock.gui.rendering.gui.hud.HudCarry
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSprites
import org.libreblock.gui.rendering.reload.ReloadFrames
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.spec.ToastSpec
import org.libreblock.gui.rendering.gui.hud.elements.other.ToastsElement
import org.libreblock.gui.rendering.gui.gui.screen.title.connect.ConnectScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.multiplayer.ServerListSprites
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.MenuItems
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogSprites
import org.libreblock.gui.rendering.gui.hud.HudSprites
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GuiBlend
import org.libreblock.gui.rendering.gui.widgets.CursorRequestTracker
import org.libreblock.gui.rendering.gui.widgets.WidgetInputTracker
import org.libreblock.gui.rendering.gui.widgets.WidgetKeys
import org.libreblock.gui.rendering.input.InputHandler
import org.libreblock.gui.rendering.renderer.drawable.Drawable
import org.libreblock.gui.rendering.renderer.renderer.AsyncRenderer
import org.libreblock.gui.rendering.renderer.renderer.RendererBuilder
import org.libreblock.gui.rendering.system.base.settings.RenderSettings
import org.libreblock.gui.rendering.system.window.CursorModes
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.TerrainScreen
import org.libreblock.gui.rendering.gui.gui.screen.Screen
import org.libreblock.gui.rendering.title.ReloadOverlay
import org.libreblock.gui.rendering.title.TitleBackgroundRenderer
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.util.delegate.RenderingDelegate.observeRendering
import org.libreblock.util.delegate.RenderingDelegate.runInContext
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.nio.file.Path

class GUIRenderer(
    override val context: RenderContext,
) : AsyncRenderer, InputHandler, Drawable, ObserverOwner {
    override val heldObservers = ObserverOwner.holder()
    val environment get() = context.environment
    private val profile = environment.profiles.gui
    var scaledSize: Vec2f by observed(Vec2f(context.window.size))
    var windowSize: Vec2f = Vec2f(context.window.size)
        private set
    val gui = GUIManager(this)
    var hud: HUDManager? = null
        private set

    /** The hide-HUD flag (other/corrections-1 statement 1): only the hide-HUD key changes it, so it outlives the world and holds at the title screen. */
    var hudHidden = false

    /** The now-playing toast, shared by the toast layers of the menus and of every session. */
    val nowPlaying = ToastSpec.NowPlaying.Panel()
    private var carry: HudCarry? = null
    val popper = PopperManager(this)
    val dragged = DraggedManager(this)
    val preedit = PreeditLayer(this)
    private var tooltipLayer: GUIMeshElement<*>? = null
    private var menuToasts: LayoutedGUIElement<ToastsElement>? = null
    var halfSize: Vec2f = Vec2f()
        private set
    var guiScale = 1
        private set
    var resolutionUpdate = true
    override val framebuffer: IntegratedFramebuffer get() = context.framebuffer.gui
    val shader = context.system.shader.create(libreblock("gui")) { GUIShader(it) }
    internal var basicShader: GUIShader? = null
        private set
    var atlas = AtlasManager(context)
    /** Assets [atlas] was built from. */
    @Volatile
    private var atlasAssets: AssetsManager? = null

    var currentMousePosition: Vec2f by observed(Vec2f.EMPTY)
        private set
    /** The pointer in window pixels; it stays there when the GUI size changes. */
    private var pointer = Vec2f.EMPTY
    val widgetInput = WidgetInputTracker()
    private var cursorState: CursorState? = null
    private val cursor: CursorState get() = cursorState ?: CursorState().also { cursorState = it }

    private var _texts: TextCache? = null

    /** The laid out texts of the HUD and the screens. */
    val texts: TextCache
        get() = _texts ?: synchronized(this) { _texts ?: TextCache(this).also { _texts = it } }

    private var _menuItems: MenuItems? = null

    /** The item icons of the menus, shared by every screen, so reopening one loads nothing again. */
    val menuItems: MenuItems
        @Synchronized get() = _menuItems ?: MenuItems(context).also { _menuItems = it }

    /** The resource reload overlay drawn above every screen while it is active. */
    @Volatile
    var overlay: ReloadOverlay? = null

    /** The reload overlay's phase on the frame being prepared and drawn, null without overlay; resolved before the screens prepare. */
    @Volatile
    var overlayPhase: ReloadOverlay.Phases? = null
        private set

    /** Shows the resource reload overlay until [complete] holds and it has faded out; reload work that blocks frames goes in [work], which runs once the overlay covers the screen. The open screen is laid out again when the fade-out starts (spec ui/title-loading statements 14 and 19). */
    fun showReload(fadeIn: Boolean, complete: () -> Boolean, work: (() -> Unit)? = null, progress: () -> Float = { if (complete()) 1.0f else 0.0f }) {
        hideReload()
        overlay = ReloadOverlay(this, fadeIn, progress, complete) { context.queue += { gui.onScreenChange() } }.apply { covered = work?.let { { context.queue += it } } }
    }

    /** Removes the reload overlay at once (failed recovery, data/resource-packs rule 41); work it still held back runs now. */
    fun hideReload() {
        val overlay = overlay ?: return
        this.overlay = null
        overlay.covered?.invoke()
        context.queue += { overlay.element.unload() }
    }

    override fun init(latch: AbstractLatch) {
        if (context.system.softwareRasterizer) {
            shader.useSingleArray()
            basicShader = context.system.shader.create(libreblock("gui")) { GUIShader(it, basic = true) }
        }
        context.events.listen<FileDropEvent> { onFileDrop(it.paths, it.rejected) }
        context.events.listen<MouseEnterEvent> { widgetInput.onMouseEnter() }
        context.events.listen<PreeditInputEvent> { event -> context.input.pendingPaste.input(release = true) { preedit.route(event.composition) } }
        context.narrator.toast = { title, message -> systemToast(ScreenText.tr(context, title), message.firstOrNull()?.let { ScreenText.tr(context, it) }, ToastsElement.Kinds.NARRATOR) }
        gui.init()
        popper.init()
        register(atlas)
        if (context.session != null) return atlas.load()
        // decoded while the render thread goes on; it only uploads
        latch.inc()
        context.runAsync(forcePool = true) { handOver({ latch.dec() }) { atlas.prepare() } }
    }

    /** The HUD of the session being prepared, and what its elements were laid out with. */
    var nextHud: HUDManager? = null
        private set
    private var nextLayout: Any? = null

    private fun layout() = listOf(scaledSize, context.fontRevision)

    /** Makes the HUD of the session being prepared with its atlas in use, on any thread but the render thread; [initPlay] takes it. */
    fun preparePlay() {
        val layout = layout()
        val hud = HUDManager(this)
        nextLayout = layout
        nextHud = hud // before its elements, some of which follow options until they are unloaded
        hud.build()
    }

    /** Ends the HUD of a session that is not going to be drawn. */
    @Synchronized
    fun dropNext() {
        val hud = nextHud
        nextHud = null
        nextLayout = null
        hud?.unload()
    }

    fun initPlay() {
        syncAtlas()
        gui.initPlay()
        val hud = nextHud ?: HUDManager(this)
        nextHud = null
        this.hud = hud
        hud.init()
    }

    private fun register(atlas: AtlasManager) {
        for (name in HUDManager.ATLASES) atlas.load(name)
        HudSprites.register(atlas)
        ScreenSprites.register(atlas)
        ContainerSprites.register(atlas)
        ServerListSprites.register(atlas)
        DialogSprites.register(atlas)
    }

    /** The atlas of [assets] for [reloadAtlas], read off the render thread; null when that fails, the render thread then builds it */
    fun prepareAtlas(assets: AssetsManager): AtlasManager? = try {
        AtlasManager(context, assets).also { register(it); gui.loadBaseAtlases(it); it.prepare() }
    } catch (error: Exception) {
        Log.log(LogMessageType.RENDERING, LogLevels.WARN) { "Could not build the GUI atlas off the render thread: $error" }
        null
    }

    /** [prepareAtlas], or null while the atlas of [assets] is in use */
    internal fun prepareOther(assets: AssetsManager) = if (atlasAssets === assets) null else prepareAtlas(assets)

    private fun loadAtlas() {
        atlas.load()
        context.textures.static.load(null)
        context.textures.static.upload(null)
        atlasAssets = context.environment.assets
    }

    /** Rebuilds [atlas] if the environment's assets changed, from [prepared] when that is for them; render thread only. */
    fun syncAtlas(prepared: AtlasManager? = null) {
        if (atlasAssets !== context.environment.assets) reloadAtlas(prepared)
    }

    /** What the reload overlay is drawn with: its layers are filled in the frame that changes them, the others follow */
    fun overlayTextures(): Set<Texture> = listOfNotNull(context.textures.debugTextureOrNull, context.textures.whiteTexture.texture, ScreenSprites[this, ScreenSprites.LIBREBLOCK_ICON]?.texture).toSet()

    /** [reloadAtlas] in the steps of a reload, prepared off the render thread */
    fun reloadAtlas(frames: ReloadFrames, valid: () -> Boolean) {
        val prepared = frames.work("GUI atlas") { prepareAtlas(context.environment.assets) }
        var uploads = emptyList<() -> Unit>()
        frames.gl("GUI atlas") {
            if (!valid()) return@gl
            replaceAtlas(prepared)
            atlas.load()
            context.textures.static.load(null)
            context.textures.static.place(null)
            uploads = context.textures.static.uploads(overlayTextures())
            atlasAssets = context.environment.assets
            resolutionUpdate = true
        }
        frames.flush()
        frames.gl("texture upload", uploads)
    }

    private fun replaceAtlas(prepared: AtlasManager?) {
        atlas.unload()
        this.atlas = prepared?.takeIf { it.assets === context.environment.assets } ?: AtlasManager(context).also { register(it); gui.loadBaseAtlases(it) }
    }

    fun reloadAtlas(prepared: AtlasManager? = null) {
        replaceAtlas(prepared)
        loadAtlas()
        resolutionUpdate = true
    }

    fun postInitPlay() {
        val carry = carry
        this.carry = null
        val hud = hud ?: return
        hud.postInit()
        if (nextLayout.let { it != null && it != layout() }) hud.onScreenChange() // resized while the join waited
        nextLayout = null
        if ((context.session?.connection as? NetworkConnection)?.transfer == true) carry?.restore(context, hud)
    }

    fun unloadPlay() {
        carry = hud?.takeIf { context.session?.handedOff == true }?.let { HudCarry(context, it) }
        context.session?.chat?.detach()
        Tutorial.instance.detach()
        gui.unloadPlay()
        try {
            hud?.unload()
        } finally {
            hud = null
            dropNext()
        }
    }

    override fun postInit(latch: AbstractLatch) {
        shader.load()
        basicShader?.load()
        shader.fontArrays = context.textures.font.units

        context.window::size.observeRendering(this, true) { // TODO: updateResolution changes the state of the mesh (crosshair). Don't do that, call it async
            updateResolution(Vec2f(it))
        }

        profile::scale.observeRendering(this) { updateResolution(scale = it) }
        profile::allowCursorChanges.observeRendering(this) { updateCursor() }
        profile::forceUnicodeFont.observeRendering(this) { if (!context.font.interrupted) updateResolution() }
        profile::japaneseGlyphVariants.observeRendering(this) { if (!context.font.interrupted) updateResolution() }

        if (context.session == null) {
            loadAtlas()
        }

        gui.postInit()
        hud?.postInit()
        popper.postInit()
    }

    /** Lays the GUI out again; without a [resize] the anchor of the keyboard mode stays while the size does. */
    private fun updateResolution(windowSize: Vec2f = Vec2f(context.window.size), scale: Float = profile.scale, resize: Boolean = true) {
        val previous = Pair(this.windowSize, guiScale)
        this.windowSize = windowSize
        val options = GameOptionsManager.options
        options.maxGuiScale = { HudSpec.scale(windowSize.x.toInt(), windowSize.y.toInt(), forcedUnicode = profile.forceUnicodeFont).scale }
        val size = HudSpec.scale(windowSize.x.toInt(), windowSize.y.toInt(), scale.toInt(), profile.forceUnicodeFont)
        guiScale = size.scale
        scaledSize = Vec2f(size.width, size.height)
        halfSize = windowSize / (2.0f * size.scale)
        resolutionUpdate = true
        currentMousePosition = pointer.scale()
        if (resize || previous != Pair(windowSize, guiScale)) widgetInput.onResize(currentMousePosition.x.toDouble(), currentMousePosition.y.toDouble())

        gui.onScreenChange()
        hud?.onScreenChange()
        popper.onScreenChange()
        dragged.onScreenChange()
    }

    /** The fonts were rebuilt: cached glyphs and text sizes are stale, so the GUI is laid out again (data/translations-fonts statement 24) */
    fun onFontsChanged() = updateResolution(resize = false)

    fun setup() {
        context.system.set(SETTINGS)
        context.textures.font.flush()
        shader.use()
        // glyph pages added to a new array since the last frame
        shader.fontArrays = context.textures.font.units
        EndCubeRenderer.setup(context, shader)
    }

    override fun onMouseMove(position: Vec2f): Boolean {
        pointer = position
        val scaledPosition = position.scale()
        currentMousePosition = scaledPosition
        widgetInput.onMouseMove(scaledPosition.x.toDouble(), scaledPosition.y.toDouble())
        updateCursorVisibility()
        if (overlay != null) {
            if (overlayPhase == ReloadOverlay.Phases.FADE_IN) hover()
            return true
        }
        return popper.onMouseMove(scaledPosition) || dragged.onMouseMove(scaledPosition) || gui.onMouseMove(scaledPosition)
    }

    override fun onPointerDrag() {
        if (dragged.element == null) gui.onPointerDrag()
    }

    /** No screen shows the pointer while the reload overlay covers it or fades out. */
    val pointerShown get() = overlayPhase == null || overlayPhase == ReloadOverlay.Phases.FADE_IN

    /** The pointer the open screen is drawn with. */
    val shownPointer get() = if (pointerShown) currentMousePosition else NO_POINTER

    /** The pointer is placed without having moved: screens hover what is below it and drag nothing. */
    var placingPointer = false
        private set

    /** Whether pointer motion drags what a button holds. */
    val pointerDrags get() = !placingPointer && !widgetInput.releaseMissed

    /** Hovers what is below the resting pointer. */
    fun hover() {
        if (!pointerShown) return
        placingPointer = true
        try {
            if (!popper.onMouseMove(currentMousePosition)) gui.hover()
        } finally {
            placingPointer = false
        }
    }

    override fun onCharPress(char: Int): Boolean {
        if (overlay != null) return true
        return popper.onCharPress(char) || dragged.onCharPress(char) || gui.onCharPress(char)
    }

    /** Keys still reach the screen under the reload overlay; mouse buttons, pointer moves and typed text do not (ui/controls). */
    override fun onKey(code: KeyCodes, change: KeyChangeTypes): Boolean {
        if (overlay != null && MouseButtons[code] != null) {
            widgetInput.onHiddenButton(change != KeyChangeTypes.RELEASE, true)
            updateCursorVisibility()
            return true
        }
        val keyboard = widgetInput.inputType.isKeyboard
        if (MouseButtons[code] != null) {
            widgetInput.onMouseButton()
            if (change == KeyChangeTypes.PRESS) widgetInput.onButtonPressed()
        } else if (gui.elementOrder.isNotEmpty()) {
            widgetInput.onKeyEvent(WidgetKeys.fromKeyCode(code, repeat = change == KeyChangeTypes.REPEAT), true, gui.capturesTextInput)
        }
        updateCursorVisibility()
        if (keyboard != widgetInput.inputType.isKeyboard) if (keyboard) hover() else gui.onKeyboardInput()
        if (code != KeyCodes.KEY_ESCAPE || change == KeyChangeTypes.RELEASE) return popper.onKey(code, change) || dragged.onKey(code, change) || gui.onKey(code, change)
        val top = gui.elementOrder.firstOrNull()
        gui.escapeTaken = false
        val taken = popper.onKey(code, change) || dragged.onKey(code, change) || gui.onKey(code, change)
        gui.escapeTaken = gui.escapeTaken || gui.elementOrder.firstOrNull() !== top
        return taken
    }

    override fun onScroll(scrollOffset: Vec2f): Boolean {
        val keyboard = widgetInput.inputType.isKeyboard
        widgetInput.onMouseWheel()
        updateCursorVisibility()
        if (overlay != null) return true
        if (keyboard) hover()
        return popper.onScroll(scrollOffset) || dragged.onScroll(scrollOffset) || gui.onScroll(scrollOffset)
    }

    /** Dropped files go to the current screen only; names that are no path are reported afterwards (spec ui/pack-selection statement 28). */
    fun onFileDrop(paths: List<Path>, rejected: Int = 0) {
        ((gui.elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout as? FileDropTarget)?.onFileDrop(paths)
        if (rejected > 0) systemToast(ScreenText.tr(context, "gui.fileDropFailure.title"), ScreenText.tr(context, "gui.fileDropFailure.detail", rejected))
    }

    /** The toasts drawn now: the HUD's in a world, else those shown over the menus. */
    val toasts: ToastsElement? get() = hud?.get(ToastsElement)?.layout ?: menuToasts?.layout

    /** A system toast (spec ui/screens statement 70); outside a play session, where there is no HUD, a toast layer of its own shows it. */
    fun systemToast(title: ChatComponent, message: ChatComponent?, kind: ToastsElement.Kinds? = null, long: Boolean = false) = withToasts { it.add(it.SystemToast(kind, title, message, long)) }

    /** The client's music player started [track], or none, while no session's HUD takes its now-playing toast. */
    fun musicToast(track: MusicTrack?) = withToasts { it.music(track) }

    /** Runs [action] on the toast layer shown now, on the render thread: only there layers are looked up and made. */
    private fun withToasts(action: (ToastsElement) -> Unit) = runInContext(context, Unit) {
        action(toasts ?: LayoutedGUIElement(ToastsElement(this)).also { menuToasts = it; it.layout.menu() }.layout)
    }

    fun dismissToast(kind: ToastsElement.Kinds) = runInContext(context, Unit) {
        hud?.get(ToastsElement)?.layout?.dismiss(kind)
        menuToasts?.layout?.dismiss(kind)
    }

    /** The world is already drawn behind the connecting screen, which stays until the session plays. */
    val joining get() = context.session != null && gui.screens.any { it is ConnectScreen }

    /** The loading-level screen is open: the HUD block, camera overlays included, is not drawn (ui/hud statement 2). */
    val levelLoading get() = (gui.elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout is TerrainScreen || joining

    /** Whether the HUD block is left out: the level is loading, or there is none while the session is configured again. */
    val levelHidden get() = levelLoading || !context.inWorld

    override fun prePrepareDraw() {
        if (context.applyingReload) return
        val screen = (gui.elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout
        (screen as? EnchantmentScreen)?.prepareBookPicture()
    }

    override fun prepareDrawAsync() {
        context.font.syncObjects()
        var overlay = overlay
        if (overlay != null && !overlay.update()) {
            this.overlay = null
            val expired = overlay
            context.queue += { expired.element.unload() }
            overlay = null
        }
        val phase = overlay?.phase()
        val previous = overlayPhase
        overlayPhase = phase
        if (phase != previous) {
            if (!pointerShown) gui.clearHover() else if (previous != null) hover()
        }
        if (context.applyingReload) {
            overlay?.element?.prepareAsync()
            return
        }
        hud?.drawAsync(levelHidden)
        gui.drawAsync()
        preedit.drawAsync()
        tooltipLayer = ((gui.elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout as? Screen)?.tooltipLayer?.apply { prepareAsync() }
        popper.drawAsync()
        dragged.drawAsync()
        hud?.drawToastsAsync()
        menuToasts?.takeIf { hud == null }?.let {
            it.drawAsync()
            it.prepareAsync()
        }
        overlay?.element?.prepareAsync()
    }

    override fun draw() {
        if (context.applyingReload) return drawOverlay()
        if (overlayPhase != ReloadOverlay.Phases.COVERED) {
            hud?.draw()
            context.renderer[TitleBackgroundRenderer]?.draw()
            gui.draw()
            preedit.draw()
            tooltipLayer?.let {
                it.postPrepare()
                setup()
                it.mesh?.draw()
            }
            popper.draw()
            dragged.draw()
            if (overlayPhase != null) hud?.drawDeferredCaptions()
        }
        drawOverlay()
        hud?.drawSaving()
        if (context.gameLoaded) {
            hud?.drawToasts()
            menuToasts?.takeIf { hud == null }?.let {
                it.postPrepare()
                setup()
                it.mesh?.draw()
            }
        }
        hud?.drawDebug()
        if (overlayPhase == null) hud?.drawDeferredCaptions()
        if (this.resolutionUpdate) {
            this.resolutionUpdate = false
        }
        updateCursor()
    }

    private fun drawOverlay() {
        val element = overlay?.element ?: return
        element.postPrepare()
        setup()
        element.mesh?.draw()
    }

    override fun unload() {
        hud?.unload()
        dropNext()
        gui.unload()
        menuToasts?.unload()
        menuToasts = null // the next toast makes another
    }

    fun Vec2f.scale(): Vec2f {
        val window = context.window.size
        val (x, y) = WidgetInputTracker.scaleMouse(this.x.toDouble(), this.y.toDouble(), window.x, window.y, scaledSize.x.toInt(), scaledSize.y.toInt())
        return Vec2f(x.toFloat(), y.toFloat())
    }

    /**
     * Sets the cursor shape [owner] asks for while it stays hovered; null withdraws it.
     * The shape is evaluated every frame, and a fresh request counts as the latest one of the frame.
     */
    fun requestCursor(owner: Any, shape: () -> CursorShapes?) {
        val cursor = cursor
        synchronized(cursor) {
            cursor.requests.remove(owner)
            cursor.requests[owner] = shape
        }
    }

    fun requestCursor(owner: Any, shape: CursorShapes?) {
        if (shape == null) releaseCursor(owner) else requestCursor(owner) { shape }
    }

    fun releaseCursor(owner: Any) {
        val cursor = cursor
        synchronized(cursor) {
            cursor.requests.remove(owner)
            cursor.clickableText.remove(owner)
        }
    }

    /** Clickable text of [owner] is under the mouse; it wins over every widget request. */
    fun requestClickableText(owner: Any, hovered: Boolean) {
        val cursor = cursor
        synchronized(cursor) { if (hovered) cursor.clickableText += owner else cursor.clickableText -= owner }
    }

    /** Collects this frame's cursor requests and sets the window cursor once. */
    fun updateCursor() {
        val cursor = cursor
        val shape = synchronized(cursor) {
            cursor.tracker.beginFrame()
            for (request in cursor.requests.values) cursor.tracker.request(request())
            if (cursor.clickableText.isNotEmpty()) cursor.tracker.requestClickableText()
            cursor.tracker.finishFrame(profile.allowCursorChanges)
        }
        if (context.window.cursorShape != shape) context.window.cursorShape = shape
    }

    private fun updateCursorVisibility() {
        if (gui.elementOrder.isEmpty() || dragged.element != null) return
        val mode = if (widgetInput.cursorHidden) CursorModes.HIDDEN else CursorModes.NORMAL
        if (context.window.cursorMode != mode) context.window.cursorMode = mode
    }

    fun isKeyDown(vararg keyCodes: KeyCodes): Boolean {
        return context.input.isKeyDown(*keyCodes)
    }

    fun isKeyDown(modifier: ModifierKeys): Boolean {
        return context.input.isKeyDown(modifier)
    }

    private class CursorState {
        val tracker = CursorRequestTracker()
        val requests = LinkedHashMap<Any, () -> CursorShapes?>()
        val clickableText = LinkedHashSet<Any>()
    }

    companion object : RendererBuilder<GUIRenderer> {
        /** The pointer of a screen drawn without one. */
        val NO_POINTER = Vec2f(-1.0f, -1.0f)

        /** The GUI pipelines: no depth, translucent blend, no face culling, so mirrored quads draw in either winding. */
        val SETTINGS = RenderSettings(
            blending = true,
            depthTest = false,
            sourceRGB = GuiBlend.NORMAL.sourceRGB,
            destinationRGB = GuiBlend.NORMAL.destinationRGB,
            sourceAlpha = GuiBlend.NORMAL.sourceAlpha,
            destinationAlpha = GuiBlend.NORMAL.destinationAlpha,
            faceCulling = false,
        )

        override fun build(context: RenderContext): GUIRenderer {
            return GUIRenderer(context)
        }
    }
}
