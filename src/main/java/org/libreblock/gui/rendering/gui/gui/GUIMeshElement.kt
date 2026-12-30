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
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.time.TimeUtil.now
import org.libreblock.config.key.KeyCodes
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.RenderingOptions
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.gui.dragged.Dragged
import org.libreblock.gui.rendering.gui.elements.TextureHolder
import org.libreblock.gui.rendering.gui.hud.HUDElement
import org.libreblock.gui.rendering.gui.hud.Skippable
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GuiCacheCheck
import org.libreblock.gui.rendering.gui.mesh.GuiMeshBuilder
import org.libreblock.gui.rendering.input.count.MouseClickCounter
import org.libreblock.gui.rendering.renderer.drawable.AsyncDrawable
import org.libreblock.gui.rendering.renderer.drawable.Drawable
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.gui.rendering.util.mesh.MeshStates
import org.libreblock.util.Initializable
import org.libreblock.util.collections.floats.FloatListUtil
import org.libreblock.util.collections.floats.FloatListUtil.sameBits
import org.libreblock.util.collections.ints.IntListUtil

open class GUIMeshElement<T : Element>(
    val element: T,
) : HUDElement, AsyncDrawable, Drawable {
    override val guiRenderer: GUIRenderer = element.guiRenderer
    override val context: RenderContext = guiRenderer.context
    private val clickCounter = MouseClickCounter()
    private val data = FloatListUtil.direct(1024, false)
    private val index = IntListUtil.direct(1024 / 4, false)
    /** What [mesh] was built from */
    private val uploaded = FloatListUtil.direct(1024, false)
    private val check by lazy { GuiCacheCheck() }
    var mesh: Mesh? = null
    private var unloaded = false
    override val skip get() = if (element is Skippable) element.skip else false
    protected var lastRevision = 0L
    protected var lastPosition: Vec2f? = null
    protected var lastDragPosition: Vec2f? = null
    protected var dragged = false
    override var enabled = true
        set(value) {
            if (field == value) {
                return
            }
            field = value
            if (value) return
            if (state != ElementStates.CLOSED) onClose()
            forget()
        }
    var state: ElementStates = ElementStates.CLOSED
        private set

    override val activeWhenHidden: Boolean
        get() = element.activeWhenHidden
    override val canPop: Boolean
        get() = element.canPop

    init {
        element.cache.data = data
    }

    override fun tick() {
        element.tick()
        redraw()
    }

    protected fun redraw() {
        if (element is TickDrawn) element.cacheUpToDate = false
    }

    override fun init() {
        if (element is Initializable) {
            element.init()
        }
    }

    override fun postInit() {
        if (element is Initializable) {
            element.postInit()
        }
    }

    fun prepare() = Unit

    fun prepareAsync(offset: Vec2f) {
        synchronized(this) {
            if (unloaded) return
            val builder = GuiMeshBuilder(context, guiRenderer.halfSize, this.data, this.index, kept = true, held = element.cache.held)
            element.render(offset, builder, null)
            upload(builder)
            if (RenderingOptions.debugGuiCache) check.check(element, uploaded, element.cache, System.nanoTime())
        }
    }

    /** Lets the drawing of an element that does not show any more go, and with it the layers of the textures in it; it is made again once it shows */
    fun forget() = synchronized(this) {
        if (unloaded) return@synchronized
        mesh?.let { context.queue += { it.dispose() } }
        mesh = null
        uploaded.clear()
        release()
        element.cache.clear()
        element.cacheUpToDate = false
    }

    private fun release() {
        if (element is TextureHolder) element.releaseTextures()
    }

    private fun upload(builder: GuiMeshBuilder) {
        val revision = element.cache.revision
        if (revision == lastRevision) return
        lastRevision = revision
        if (uploaded.sameBits(data)) return
        uploaded.clear()
        uploaded.add(data)
        builder.fixIndex()
        this.mesh?.let { context.queue += { it.dispose() } }
        this.mesh = if (data.isEmpty) null else builder.bake()
    }

    open fun postPrepare() {
        val mesh = this.mesh ?: return

        if (mesh.state == MeshStates.PREPARING) {
            mesh.load()
        }
    }

    open fun prepareAsync() {
        prepareAsync(Vec2f.EMPTY)
    }

    override fun draw() {
        if (element is Drawable) {
            element.draw()
        }
    }

    override fun drawAsync() {
        if (element is AsyncDrawable) {
            element.drawAsync()
        }
    }

    override fun onCharPress(char: Int): Boolean {
        return element.onCharPress(char).also { redraw() }
    }

    override fun onMouseMove(position: Vec2f): Boolean {
        lastPosition = position
        return element.onMouseMove(position, position).also { redraw() }
    }

    override fun onKey(code: KeyCodes, change: KeyChangeTypes) = key(code, change).also { redraw() }

    private fun key(code: KeyCodes, change: KeyChangeTypes): Boolean {
        val mouseButton = MouseButtons[code] ?: return element.onKey(code, change)
        val position = (lastPosition ?: return false)

        val mouseAction = MouseActions[change] ?: return false
        if (mouseAction != MouseActions.PRESS) return element.onMouseAction(position, mouseButton, mouseAction, 1)

        val clicks = guiRenderer.widgetInput
        val double = clicks.isDoubleClick(this, mouseButton.ordinal)
        val accepted = element.onMouseAction(position, mouseButton, mouseAction, if (double) 2 else 1)
        if (accepted) clicks.recordClick(this, mouseButton.ordinal)
        return accepted
    }

    override fun onScroll(scrollOffset: Vec2f): Boolean {
        val position = (lastPosition ?: return false)
        return element.onScroll(position, scrollOffset).also { redraw() }
    }

    override fun onDragMove(position: Vec2f, dragged: Dragged): Element? {
        lastDragPosition = position
        if (!this.dragged) {
            this.dragged = true
            return element.onDragEnter(position, position, dragged)
        }
        return element.onDragMove(position, position, dragged)
    }

    override fun onDragKey(type: KeyChangeTypes, key: KeyCodes, dragged: Dragged): Element? {
        val mouseButton = MouseButtons[key] ?: return element.onDragKey(key, type, dragged)
        val position = (lastDragPosition ?: return null)

        val mouseAction = MouseActions[type] ?: return null

        return element.onDragMouseAction(position, mouseButton, mouseAction, clickCounter.getClicks(mouseButton, mouseAction, position, now()), dragged)
    }

    override fun onDragScroll(scrollOffset: Vec2f, dragged: Dragged): Element? {
        return element.onDragScroll(lastDragPosition ?: return null, scrollOffset, dragged)
    }

    override fun onDragChar(char: Int, dragged: Dragged): Element? {
        return element.onDragChar(char.toChar(), dragged)
    }


    override fun onClose() {
        check(state != ElementStates.CLOSED) { "Element not active!" }
        state = ElementStates.CLOSED
        element.onClose()
        element.onMouseLeave()
        lastPosition = null
    }

    override fun onOpen() {
        check(state != ElementStates.OPENED) { "Element already active!" }
        state = ElementStates.OPENED
        element.onOpen()
        redraw()
        if (guiRenderer.pointerShown) onMouseMove(guiRenderer.currentMousePosition)
    }

    override fun onHide() {
        check(state == ElementStates.OPENED) { "Can not hide in $state" }
        state = ElementStates.HIDDEN
        element.onHide()
        element.onMouseLeave()
        redraw()
    }

    override fun unload() {
        synchronized(this) {
            if (unloaded) return
            unloaded = true
            release()
            this.mesh?.let { context.queue += { it.dispose() } }
            this.mesh = null

            this.data.free()
            this::data.forceSet(null)

            this.index.free()
            this::index.forceSet(null)

            this.uploaded.free()
            this::uploaded.forceSet(null)
        }
    }
}
