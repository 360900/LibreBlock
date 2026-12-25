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

package org.libreblock.gui.rendering.gui.gui

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.concurrent.lock.locks.reentrant.ReentrantRWLock
import de.bixilon.kutil.latch.SimpleLatch
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.RenderUtil.awaitAsync
import org.libreblock.gui.rendering.RenderUtil.runAsync
import org.libreblock.gui.rendering.gui.GUIElement
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.atlas.AtlasManager
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.LayoutedElement
import org.libreblock.gui.rendering.gui.elements.Pollable
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.checkbox.SwitchElement
import org.libreblock.gui.rendering.gui.elements.input.slider.SliderElement
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.elements.layout.ScrollListElement
import org.libreblock.gui.rendering.gui.gui.dragged.Dragged
import org.libreblock.gui.rendering.gui.gui.screen.Screen
import org.libreblock.gui.rendering.gui.gui.screen.TerrainScreen
import org.libreblock.gui.rendering.gui.gui.screen.credits.CreditsRollScreen
import org.libreblock.gui.rendering.gui.gui.screen.advancements.AdvancementsScreen
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerGUIManager
import org.libreblock.gui.rendering.gui.gui.screen.edit.EditScreenSprites
import org.libreblock.gui.rendering.gui.gui.screen.edit.EditScreens
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.DebugOptionsScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.EnvironmentAttributeOptionsScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogScreens
import org.libreblock.gui.rendering.gui.gui.screen.menu.pause.PauseMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.pause.RespawnMenu
import org.libreblock.client.ClientStates
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.session.ReconfigureScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenInterruption
import org.libreblock.gui.rendering.gui.hud.elements.chat.ChatElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenBackground
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleButtonElement
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.connect.ConnectScreen
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.gui.screen.social.SocialInteractionsScreen
import org.libreblock.gui.rendering.title.TitleBackgroundRenderer
import org.libreblock.gui.narrator.NarratableScreen
import org.libreblock.gui.narrator.NarratorHotkey
import org.libreblock.gui.narrator.ScreenNarrator
import org.libreblock.gui.rendering.gui.hud.elements.HUDBuilder
import org.libreblock.gui.rendering.gui.input.DraggableHandler
import org.libreblock.gui.rendering.gui.mesh.GuiMeshBuilder
import org.libreblock.gui.rendering.input.InputHandler
import org.libreblock.gui.rendering.input.key.manager.binding.BindingsManager
import org.libreblock.gui.rendering.renderer.drawable.AsyncDrawable
import org.libreblock.gui.rendering.renderer.drawable.Drawable
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.input.interaction.InteractionManager
import org.libreblock.protocol.network.session.play.tick.FrameTicks
import org.libreblock.util.Initializable
import org.libreblock.util.collections.floats.FloatListUtil
import org.libreblock.util.collections.ints.IntListUtil

class GUIManager(
    private val guiRenderer: GUIRenderer,
) : Initializable, InputHandler, DraggableHandler, Drawable, AsyncDrawable {
    private val elementCache: MutableMap<GUIBuilder<*>, GUIElement> = mutableMapOf()
    private val transient: MutableSet<GUIElement> = mutableSetOf()
    private var orderLock = ReentrantRWLock()
    var elementOrder: MutableList<GUIElement> = mutableListOf()

    /** A copy of [elementOrder] taken under its lock, safe to read from any thread. */
    fun elementOrderSnapshot(): List<GUIElement> {
        orderLock.acquire()
        try {
            return elementOrder.toList()
        } finally {
            orderLock.release()
        }
    }
    private val context = guiRenderer.context
    private val ticks = FrameTicks()

    private fun stopTextInput() {
        guiRenderer.preedit.stopTextInput()
    }

    private var order: Collection<GUIElement> = emptyList()
    private var preservedChat: GUIElement? = null
    // made again after an unload: the title goes on with new assets
    private var panoramaData = panoramaData()
    private var panoramaIndex = panoramaIndex()

    private fun panoramaData() = lazy { FloatListUtil.direct(512, false) }
    private fun panoramaIndex() = lazy { IntListUtil.direct(128, false) }

    val narration by lazy { ScreenNarrator(context.narrator, { guiRenderer.widgetInput.inputType.isKeyboard }) }

    private fun narrateTop() {
        val top = (elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout as? NarratableScreen
        if (top == null) narration.close(narration.screen) else narration.open(top)
    }

    override fun init() {
        for (element in elementCache.values) {
            element.init()
        }
        loadBaseAtlases(guiRenderer.atlas)
    }

    fun initPlay() {
        ContainerGUIManager.register(guiRenderer)
        EditScreens.register(guiRenderer)
        RespawnMenu.register(guiRenderer)
        TerrainScreen.register(guiRenderer)
        CreditsRollScreen.register(guiRenderer)
        DialogScreens.register(guiRenderer)
        AdvancementsScreen.register(guiRenderer)
        val session = context.requireSession()
        val interactions = session.camera.interactions
        interactions.earlyScreenKeys = { if (context.session === session) openEarlyScreens() }
        interactions.lateScreenKeys = { if (context.session === session) openLateScreens() }
    }

    private fun openEarlyScreens() {
        val bindings = context.input.bindings
        while (bindings.consumePress(AdvancementsScreen.KEY_BINDING)) AdvancementsScreen.open(guiRenderer)
        while (bindings.consumePress(SocialInteractionsScreen.BINDING)) SocialInteractionsScreen.open(guiRenderer, keybind = true)
        guiRenderer.hud?.get(ChatElement)?.layout?.openFromKeys()
    }

    private fun openLateScreens() {
        val bindings = context.input.bindings
        while (bindings.consumePress(ContainerGUIManager.INVENTORY)) ContainerGUIManager.openFromKey(guiRenderer)
        while (bindings.consumePress(DialogScreens.QUICK_ACTIONS)) DialogScreens.openQuickActions(guiRenderer)
    }

    fun clearHover() {
        orderLock.acquire()
        val top = elementOrder.firstOrNull()
        orderLock.release()
        val element = (top as? LayoutedGUIElement<*>)?.layout as? Element ?: top as? Element
        element?.onMouseLeave()
    }

    /** Hovers what the open screen has below the resting pointer. */
    fun hover() {
        orderLock.acquire()
        val top = elementOrder.firstOrNull()
        orderLock.release()
        (top as? LayoutedGUIElement<*>)?.hover()
    }

    /** The keyboard became the input: the open screen hovers nothing and shows its focus. */
    fun onKeyboardInput() {
        orderLock.acquire()
        val top = elementOrder.firstOrNull()
        orderLock.release()
        ((top as? LayoutedGUIElement<*>)?.layout as? Screen)?.onKeyboardInput()
    }

    fun unloadPlay() {
        dropPreservedChat()
        context.narrator.clear()
        for (builder in PLAY_ELEMENTS) {
            val element = elementCache.remove(builder) ?: continue
            if (element in elementOrder) rearrange { it -= element } // popping the death screen of a dead player opens the next one
            element.unload()
        }
    }

    fun loadBaseAtlases(atlas: AtlasManager) {
        atlas.load(SwitchElement.ATLAS)
        atlas.load(ButtonElement.ATLAS)
        atlas.load(SliderElement.ATLAS)
        atlas.load(TextBoxElement.ATLAS)
        atlas.load(ScrollListElement.ATLAS)
        atlas.load(TitleButtonElement.ATLAS)
        ContainerGUIManager.loadAtlases(atlas)
        EditScreenSprites.register(atlas)
    }

    override fun postInit() {
        context.input.bindings.register(
            BindingsManager.BACK,
            KeyBinding(
                KeyActions.PRESS to setOf(KeyCodes.KEY_ESCAPE),
                ignoreConsumer = true,
            )
        ) {
            if (escapeTaken) {
                escapeTaken = false
                return@register
            }
            if (context.input.isDebugModifierDown() && elementOrder.firstOrNull()?.pausesOnEscape() != false) context.input.markDebugUsed()
            popOrPause()
        }
        // a screen chord: an F6 the open screen takes (the key binds screen capturing it) does not reach it
        context.input.bindings.register(BindingsManager.DEBUG_OPTIONS, KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3), KeyActions.PRESS to setOf(KeyCodes.KEY_F6))) { if (!context.input.debugCrash.suppressing()) debugOptions() }
        context.input.bindings.register(BindingsManager.DEBUG_ENVIRONMENT_ATTRIBUTES, KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3), KeyActions.PRESS to setOf(KeyCodes.KEY_5))) { if (!context.input.debugCrash.suppressing()) environmentAttributeOptions() }
        SocialInteractionsScreen.register(guiRenderer)
        NarratorHotkey.register(guiRenderer)


        for (element in elementCache.values) {
            element.postInit()
        }
    }

    fun onScreenChange() {
        for (element in elementCache.values) {
            // ToDo: Just the current active one
            if (element is LayoutedGUIElement<*>) {
                element.element.forceSilentApply()
            }
            element.apply()
        }
        orderLock.acquire()
        for (element in elementOrder) {
            if (element is LayoutedGUIElement<*>) {
                element.element.forceSilentApply()
            }
            element.apply()
        }
        val top = elementOrder.firstOrNull()
        orderLock.release()
        ((top as? LayoutedGUIElement<*>)?.layout as? Screen)?.onGuiResize()
        (top as? LayoutedGUIElement<*>)?.placeMouse()
        narration.resized()
    }

    override fun drawAsync() {
        narration.frame()
        orderLock.acquire()
        this.order = elementOrder.reversed()
        orderLock.release()

        val due = ticks.due()
        if (elementOrder.isEmpty() && dead) repeat(due) { context.queue += { if (elementOrder.isEmpty() && dead) openNoScreen() } } // opening a screen touches the window
        val latch = SimpleLatch(1)
        for ((index, element) in order.withIndex()) {
            if (!element.enabled) {
                continue
            }
            if (index != order.size - 1 && !element.activeWhenHidden) {
                continue
            }
            val hudTicked = element === guiRenderer.hud?.get(ChatElement) // still prepared here: a hidden HUD does not
            if (!hudTicked) repeat(due) {
                element.tick()
                if (element is Pollable) {
                    if (element.poll()) {
                        element.apply()
                    }
                }
            }

            if (element is AsyncDrawable && !element.skip) {
                element.drawAsync()
            }
            if (element is LayoutedGUIElement<*>) {
                element.prepare()
                latch.inc()
                context.runAsync(latch) { element.prepareAsync() }
            }
        }
        latch.dec()
        awaitAsync(latch)
    }

    override fun draw() {
        var alone = true
        for ((index, element) in order.withIndex()) {
            if (!element.enabled) {
                continue
            }
            if (index != order.size - 1 && !element.activeWhenHidden) {
                continue
            }
            if (index == order.size - 1) {
                element.screen()?.let { screen ->
                    val still = if (alone) still(screen) else null
                    if (still == null || !context.framebuffer.reuseBlur(still)) {
                        screen.drawBehindBlur()
                        screen.drawBelow(
                            context.environment.profiles.gui.menuBackgroundBlur >= 1,
                            ::drawPanorama,
                            { below -> drawMesh { below.forceRender(Vec2f.EMPTY, it, null) } },
                            { context.framebuffer.blurMenu(still) },
                        )
                    }
                    screen.drawAfterBlur()
                }
            }
            alone = false
            if (element is Drawable && !element.skip) {
                element.draw()
            }
            if (element is LayoutedGUIElement<*>) {
                element.postPrepare()
            }

            guiRenderer.setup()
            if (element !is LayoutedGUIElement<*> || !element.enabled) {
                continue
            }
            element.mesh?.draw()
        }
    }

    /** Identifies what is blurred below [screen] while it is the same picture in every frame, null when it may change. */
    private fun still(screen: Screen): Any? {
        if (context.session != null || guiRenderer.hud != null || !screen.menuBlur || !screen.panorama || screen.backgroundScreen != null || screen.drawsBehindBlur || screen is TitleBackgroundRenderer.BackgroundScreen) return null
        if (context.environment.profiles.gui.menuBackgroundBlur < 1) return null
        val panorama = ScreenBackground.still(guiRenderer) ?: return null
        return Pair(panorama, guiRenderer.halfSize)
    }

    private fun drawPanorama() = drawMesh { ScreenBackground.panorama(HudCanvas(guiRenderer, Vec2f.EMPTY, it, null)) }

    private fun drawMesh(draw: (GuiMeshBuilder) -> Unit) {
        val builder = GuiMeshBuilder(context, guiRenderer.halfSize, panoramaData.value, panoramaIndex.value)
        draw(builder)
        builder.fixIndex()
        val data = builder._data
        if (data == null || data.isEmpty) return
        val mesh = builder.bake()
        mesh.load()
        guiRenderer.setup()
        mesh.draw()
        mesh.dispose()
    }

    private fun GUIElement.screen() = (this as? LayoutedGUIElement<*>)?.element as? Screen

    val capturesTextInput: Boolean
        get() = (elementOrder.firstOrNull() as? GUIMeshElement<*>)?.element?.capturesTextInput == true

    /** Set when the open screen closed or replaced itself on an Escape press, or used it for something else, so the press does not close a screen too. */
    var escapeTaken = false

    /** The pause screen is the current screen. */
    val pauseMenu get() = (elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout is PauseMenu
    val winScreen get() = (elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout is CreditsRollScreen

    /** Escape on these screens pauses the game instead of closing them. */
    private fun GUIElement.pausesOnEscape(): Boolean {
        val screen = (this as? LayoutedGUIElement<*>)?.layout
        return screen is PauseMenu && !screen.showMenu
    }

    fun pause() {
        val session = context.session ?: return
        session.camera.interactions.use.cancel()
        if (elementOrder.firstOrNull()?.pausesOnEscape() == false) return
        clear()
        push(PauseMenu(guiRenderer, ScreenSpec.pauseShowsMenu(SingleplayerSessions.pausable(session), context.input.isDebugModifierDown())))
    }

    /** A pause request of focus loss: cancels item use and opens the pause screen only when no screen is open. */
    fun pauseRequest() {
        val session = context.session ?: return
        session.camera.interactions.use.cancel()
        if (elementOrder.isEmpty()) push(PauseMenu(guiRenderer, ScreenSpec.pauseShowsMenu(SingleplayerSessions.pausable(session), false)))
    }

    private val GUIElement.screen: Any get() = (this as? LayoutedGUIElement<*>)?.layout ?: this

    /** Closes the open screen to no screen when it may not stay inside a nether portal. */
    fun closeInPortal() {
        val screen = elementOrder.firstOrNull()?.screen ?: return
        if (screen is TerrainScreen || guiRenderer.joining || ScreenInterruption.allowedInPortal(screen)) return
        if (screen !is ContainerScreen<*>) ContainerGUIManager.keepMenus(guiRenderer)
        clear()
    }

    /** The interruption check. */
    fun interruptible(): Boolean {
        val top = elementOrder.firstOrNull()
        val closes = top?.canPop == true && (top.screen as? EscapeHandler)?.closesOnEscape != false
        return ScreenInterruption.interruptible(top?.screen, closes, context.rendering.client?.state == ClientStates.QUITTING)
    }

    /** F3 + F6. */
    fun debugOptions() {
        if ((elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout is DebugOptionsScreen) return pop()
        if (!interruptible()) return
        closeAsEscape()
        if (guiRenderer.joining) push(DebugOptionsScreen) else open(DebugOptionsScreen)
    }

    /** F3 + 5: toggles the Environment Attribute Options screen over the current screen without closing it. */
    fun environmentAttributeOptions() {
        if (context.reducedDebugInfo) return
        if ((elementOrder.firstOrNull() as? LayoutedGUIElement<*>)?.layout is EnvironmentAttributeOptionsScreen) return pop()
        if (!interruptible()) return
        push(EnvironmentAttributeOptionsScreen(guiRenderer))
    }

    /** Runs the open screen's Escape close action with every effect it has. */
    fun closeAsEscape() {
        val top = elementOrder.firstOrNull() ?: return
        when (val screen = top.screen) {
            is EscapeHandler -> return screen.onEscape()
            is ChatElement -> screen.escape()
            is ContainerScreen<*> -> screen.canPop = true
        }
        pop()
    }

    private fun runForEach(run: (element: GUIElement) -> Boolean): Boolean {
        orderLock.acquire()
        val copy = elementOrder.toList()
        orderLock.release()
        for ((index, element) in copy.withIndex()) {
            if (index != 0 && !element.activeWhenHidden) {
                continue
            }
            if (run(element)) {
                return true
            }
        }
        return false
    }

    override fun onCharPress(char: Int): Boolean {
        return runForEach { it.onCharPress(char) }
    }

    override fun onMouseMove(position: Vec2f): Boolean {
        narration.mouseMove()
        return runForEach { it.onMouseMove(position) }
    }

    override fun onPointerDrag() {
        ((elementOrderSnapshot().firstOrNull() as? LayoutedGUIElement<*>)?.layout as? Screen)?.onPointerDrag()
    }

    /** Hovers what a newly shown screen has below the resting mouse, which is no mouse movement to the narrator. */
    private fun placeMouse() {
        if (!guiRenderer.pointerShown) return
        runForEach { it.onMouseMove(guiRenderer.currentMousePosition) }
    }

    override fun onKey(code: KeyCodes, change: KeyChangeTypes): Boolean {
        if (change != KeyChangeTypes.RELEASE) if (code.name.startsWith("MOUSE")) narration.mouseAction() else narration.keyboardAction()
        return runForEach { it.onKey(code, change) }
    }

    override fun onScroll(scrollOffset: Vec2f): Boolean {
        narration.mouseAction()
        return runForEach { it.onScroll(scrollOffset) }
    }

    private fun runForEachDrag(run: (element: GUIElement) -> Element?): Element? {
        orderLock.acquire()
        val copy = elementOrder.toList()
        orderLock.release()
        for ((index, element) in copy.withIndex()) {
            if (index != 0 && !element.activeWhenHidden) {
                continue
            }

            run(element)?.let { return it }
        }
        return null
    }

    override fun onDragMove(position: Vec2f, dragged: Dragged): Element? {
        return runForEachDrag { it.onDragMove(position, dragged) }
    }

    override fun onDragKey(type: KeyChangeTypes, key: KeyCodes, dragged: Dragged): Element? {
        return runForEachDrag { it.onDragKey(type, key, dragged) }
    }

    override fun onDragScroll(scrollOffset: Vec2f, dragged: Dragged): Element? {
        return runForEachDrag { it.onDragScroll(scrollOffset, dragged) }
    }

    override fun onDragChar(char: Int, dragged: Dragged): Element? {
        return runForEachDrag { it.onDragChar(char, dragged) }
    }

    fun open(builder: GUIBuilder<*>, noScreen: Boolean = false) {
        val replacing = elementOrder.isNotEmpty()
        clear(preserveChat = false, follows = replacing)
        _push(this[builder], replacing, noScreen)
    }

    /** Opens [element] in place of every open screen. */
    fun open(element: LayoutedElement) {
        val replacing = elementOrder.isNotEmpty()
        clear(preserveChat = false, follows = replacing)
        _push(layout(element), replacing)
    }

    /** Opens [element], a screen the server asked for, in place of every open screen. While the session still joins it goes on top of the connecting screen, in place of those above that. */
    fun openFromServer(element: LayoutedElement) {
        val above = screens.indexOfFirst { it is ConnectScreen }
        if (above < 0) return open(element)
        if (above == 0) return push(element)
        val layouted = layout(element)
        context.input.clear()
        rearrange { stack ->
            stack.removeAbove(above)
            stack.add(stack.indexOfFirst { !it.reconfiguring }, layouted)
        }
    }

    private val GUIElement.reconfiguring get() = (this as? LayoutedGUIElement<*>)?.layout is ReconfigureScreen

    /** The server can not close the reconfiguring screen: it has the disconnect button. */
    private fun MutableList<GUIElement>.removeAbove(index: Int) {
        subList(0, index).removeAll { !it.reconfiguring }
    }

    /** Closes every open screen for the server, except the connecting screen of a session that still joins and what is below it; true if none is left. */
    fun clearFromServer(): Boolean {
        val above = screens.indexOfFirst { it is ConnectScreen }
        if (above < 0) {
            clear()
            return true
        }
        if (above > 0) rearrange { it.removeAbove(above) }
        return false
    }

    fun popOrPause() {
        val top = elementOrder.firstOrNull()
        if (top == null || top.pausesOnEscape()) return pause()
        if (guiRenderer.dragged.element == null && top is LayoutedGUIElement<*>) {
            (top.layout as? EscapeHandler)?.let { return it.onEscape() }
        }
        pop()
    }

    fun push(builder: GUIBuilder<*>) {
        _push(this[builder])
    }

    private fun _push(element: GUIElement, replacing: Boolean = false, noScreen: Boolean = false) {
        stopTextInput()
        if (element === preservedChat || element.isChat()) {
            if (preservedChat != null && preservedChat !== element) dropPreservedChat()
            preservedChat = null
        }
        if (elementOrder.isEmpty()) {
            context.input.handler.handler = guiRenderer
            guiRenderer.widgetInput.onScreenOpened(replacing)
            if (!replacing) (context.session?.camera?.interactions as InteractionManager?)?.screenOpened(!noScreen)
        } else {
            context.input.clear()
        }
        orderLock.acquire()
        val copy = elementOrder.toList()
        orderLock.release()
        for ((index, elementEntry) in copy.withIndex()) {
            if (index != 0 && !elementEntry.activeWhenHidden) {
                continue
            }
            elementEntry.onHide()
        }
        orderLock.lock()
        elementOrder.add(0, element)
        orderLock.unlock()
        guiRenderer.widgetInput.anchor()
        element.onOpen()
        narrateTop()
        placeMouse()
    }

    fun push(element: LayoutedElement) {
        _push(layout(element))
    }

    /** Wraps a screen so it can be put into the stack with [rearrange] */
    fun layout(element: LayoutedElement): GUIElement {
        val layouted = LayoutedGUIElement(element)
        layouted.init()
        layouted.postInit()
        transient += layouted
        return layouted
    }

    /** The open screens from top to bottom */
    val screens: List<Any>
        get() {
            orderLock.acquire()
            val screens = elementOrder.map { (it as? LayoutedGUIElement<*>)?.element ?: it }
            orderLock.release()
            return screens
        }

    /** Edits the stack of open screens (top first), ignoring [GUIElement.canPop] */
    fun rearrange(edit: (MutableList<GUIElement>) -> Unit) {
        orderLock.lock()
        val before = elementOrder.toList()
        try {
            edit(elementOrder)
        } finally {
            orderLock.unlock()
        }
        orderLock.acquire()
        val after = elementOrder.toList()
        orderLock.release()
        val top = before.firstOrNull()
        val next = after.firstOrNull()
        if (top !== next && top != null && top in after) top.onHide()
        for (element in before) {
            if (element in after) continue
            if (element !is GUIMeshElement<*> || element.state != ElementStates.CLOSED) element.onClose()
            unloadTransient(element)
        }
        if (after.isNotEmpty()) context.input.handler.handler = guiRenderer
        if (top !== next) {
            stopTextInput()
            if (next != null) guiRenderer.widgetInput.anchor()
            next?.onOpen()
            narrateTop()
        }
        if (after.isEmpty()) {
            context.input.handler.handler = null
            guiRenderer.popper.clear()
            guiRenderer.dragged.element = null
        } else if (top !== next) {
            placeMouse()
        }
    }

    /** Adds [element] at [index] of the stack (0 is the top) without showing it unless it becomes the top. */
    fun insert(index: Int, element: LayoutedElement) {
        if (index <= 0 || elementOrder.isEmpty()) return push(element)
        val layouted = layout(element)
        orderLock.lock()
        elementOrder.add(minOf(index, elementOrder.size), layouted)
        orderLock.unlock()
    }

    fun find(element: LayoutedElement): GUIElement? {
        orderLock.acquire()
        try {
            return elementOrder.find { it is LayoutedGUIElement<*> && it.layout === element }
        } finally {
            orderLock.release()
        }
    }

    /** Removes every stack entry showing [layout], ignoring [GUIElement.canPop]. */
    fun remove(layout: LayoutedElement) {
        rearrange { stack -> stack.removeAll { (it as? LayoutedGUIElement<*>)?.layout === layout } }
    }

    /** Pushes the title screen when no screen is open. */
    fun ensureTitleScreen() {
        if (elementOrder.isEmpty()) push(TitleScreen)
    }

    private fun unloadTransient(element: GUIElement) {
        if (!transient.remove(element)) return
        element.unload()
    }

    fun pop(element: GUIElement) {
        if (elementOrder.isEmpty() || !element.canPop) {
            return
        }

        orderLock.lock()
        val index = elementOrder.indexOf(element)
        if (index < 0) {
            orderLock.unlock()
            throw IllegalArgumentException("Can not pop element $element: Not opened!")
        }
        elementOrder.removeAt(index)
        var first: GUIElement? = null
        if (index == 0) {
            first = elementOrder.firstOrNull()
        }
        orderLock.unlock()
        if (index == 0) stopTextInput()
        if (element !is GUIMeshElement<*> || element.state != ElementStates.CLOSED) element.onClose()
        unloadTransient(element)
        if (first != null) guiRenderer.widgetInput.anchor()
        first?.onOpen()
        if (index == 0) narrateTop()

        orderLock.acquire()
        val empty = elementOrder.isEmpty()
        val follows = screenFollows
        if (empty) {
            releaseInput(follows)
            guiRenderer.popper.clear()
            guiRenderer.dragged.element = null
        }
        orderLock.release()
        if (empty) openNoScreen(follows)
    }

    fun pop() {
        if (guiRenderer.dragged.element != null) {
            guiRenderer.dragged.element = null
            return
        }
        if (elementOrder.firstOrNull()?.canPop == false) {
            return
        }
        orderLock.lock()
        val toPop = elementOrder.removeFirstOrNull()
        orderLock.unlock()
        if (toPop == null) {
            return
        }
        stopTextInput()
        toPop.onClose()
        unloadTransient(toPop)
        orderLock.acquire()
        if (elementOrder.isEmpty()) {
            val follows = screenFollows
            releaseInput(follows)
            guiRenderer.popper.clear()
            guiRenderer.dragged.element = null
            orderLock.release()
            openNoScreen(follows)
        } else {
            val toOpen = elementOrder.firstOrNull()
            orderLock.release()
            guiRenderer.widgetInput.anchor()
            toOpen?.onOpen()
        }
        narrateTop()
    }

    private val dead get() = (context.session?.player as LocalPlayerEntity?)?.isDeadOrDying == true

    /** Whether [openNoScreen] opens the title or a preserved chat screen. */
    private val screenFollows get() = context.session == null || (!dead && preservedChat != null)

    /** Nothing is open anymore. If a screen [follows] at once the pointer stays released: capturing it in between would warp it, and that movement counts as mouse input. */
    private fun releaseInput(follows: Boolean) {
        if (follows) context.input.clear() else context.input.handler.handler = null
    }

    /** Opening "no screen" opens the title screen without a world, the death screen while dead, otherwise a preserved chat screen (ui/screens). */
    fun openNoScreen(replacing: Boolean = false) {
        val session = context.session
        if (session == null) {
            dropPreservedChat()
            return _push(this[TitleScreen], replacing)
        }
        if (dead) {
            RespawnMenu.openDead(guiRenderer, session)
            return
        }
        val chat = preservedChat ?: return
        preservedChat = null
        _push(chat, replacing, noScreen = true)
    }

    private fun GUIElement.isChat() = (this as? LayoutedGUIElement<*>)?.layout is ChatElement

    private fun dropPreservedChat() {
        val chat = preservedChat ?: return
        preservedChat = null
        if (chat !is GUIMeshElement<*> || chat.state != ElementStates.CLOSED) chat.onClose()
        unloadTransient(chat)
    }

    fun clear(preserveChat: Boolean = false) = clear(preserveChat, false)

    /** Opens [element] in place of every open screen; a chat screen kept behind a level load stays kept. */
    fun replace(element: LayoutedElement) {
        val replacing = elementOrder.isNotEmpty()
        clear(preserveChat = false, follows = replacing, keepPreserved = true)
        _push(layout(element), replacing)
    }

    private fun clear(preserveChat: Boolean, follows: Boolean, keepPreserved: Boolean = false) {
        if (elementOrder.isNotEmpty()) stopTextInput()
        var preserved: GUIElement? = null
        if (keepPreserved) {
            // nothing to choose
        } else if (!preserveChat || context.session == null) {
            dropPreservedChat()
        } else {
            val chat = elementOrder.firstOrNull { it.isChat() }
            if (chat == null) {
                dropPreservedChat()
            } else {
                if (chat is GUIMeshElement<*> && chat.state == ElementStates.OPENED) chat.onHide()
                if (preservedChat != null && preservedChat !== chat) dropPreservedChat()
                preservedChat = chat
                preserved = chat
            }
        }
        orderLock.acquire()
        try {
            for (element in elementOrder) {
                if (element === preserved) continue
                if (element !is GUIMeshElement<*> || element.state != ElementStates.CLOSED) element.onClose()
                unloadTransient(element)
            }
            transient.clear()
        } finally {
            orderLock.release()
        }
        orderLock.lock()
        elementOrder.clear()
        orderLock.unlock()
        narration.close(narration.screen)
        guiRenderer.popper.clear()
        guiRenderer.dragged.element = null
        releaseInput(follows)
    }

    fun unload() {
        clear(preserveChat = false)
        orderLock.lock()
        try {
            val iterator = elementCache.entries.iterator()

            while (iterator.hasNext()) {
                val (_, element) = iterator.next()
                iterator.remove()
                element.unload()
            }
        } finally {
            orderLock.unlock()
        }
        if (panoramaData.isInitialized()) panoramaData.value.free()
        if (panoramaIndex.isInitialized()) panoramaIndex.value.free()
        panoramaData = panoramaData()
        panoramaIndex = panoramaIndex()
    }

    fun <T : GUIElement> getOrNull(builder: GUIBuilder<T>): T? {
        return elementCache[builder]?.unsafeCast()
    }

    operator fun <T : GUIElement> get(builder: GUIBuilder<T>): T {
        return elementCache.getOrPut(builder) {
            if (builder is HUDBuilder<*>) {
                guiRenderer.hud?.get(builder)?.let { return it.unsafeCast() }
            }
            val element = builder.build(guiRenderer)
            element.init()
            element.postInit()
            return@getOrPut element
        }.unsafeCast() // init mesh
    }

    companion object {
        private val PLAY_ELEMENTS: List<GUIBuilder<*>> = listOf(RespawnMenu)
    }
}
