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

package org.libreblock.gui.rendering.gui.elements

import de.bixilon.kmath.vec.vec2.f.MVec2f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import de.bixilon.kutil.observer.ObserverOwner
import org.libreblock.gui.rendering.RenderConstants
import org.libreblock.gui.rendering.RenderingOptions
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.input.DragTarget
import org.libreblock.gui.rendering.gui.input.InputElement
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.GuiAnimation
import org.libreblock.gui.rendering.gui.mesh.GuiCacheCheck
import org.libreblock.gui.rendering.gui.mesh.GuiMeshBuilder
import org.libreblock.gui.rendering.gui.mesh.GuiMeshCache
import org.libreblock.gui.rendering.gui.mesh.consumer.CachedGuiVertexConsumer
import org.libreblock.gui.rendering.gui.mesh.consumer.ClippedGuiVertexConsumer
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.util.vec.vec2.Vec2Util.isGreater
import org.libreblock.gui.rendering.util.vec.vec2.Vec2Util.isSmaller
import org.libreblock.gui.rendering.util.vec.vec4.Vec4fUtil.horizontal
import org.libreblock.gui.rendering.util.vec.vec4.Vec4fUtil.vertical
import org.libreblock.gui.rendering.gui.widgets.FocusNavigationEvent
import org.libreblock.gui.rendering.gui.widgets.Composition
import java.util.concurrent.atomic.AtomicInteger

abstract class Element(val guiRenderer: GUIRenderer, estimate: Int = 32) : InputElement, DragTarget, ObserverOwner {
    override val heldObservers = ObserverOwner.holder()
    var ignoreDisplaySize = false

    /** Keeps the size set to it, also past the window and its parent: for content that a parent scrolls or cuts off. */
    var keepsSize = false
    val context = guiRenderer.context
    open val activeWhenHidden = false
    open var canPop: Boolean = true

    protected open var _parent: Element? = null
    open var parent: Element?
        get() = _parent
        set(value) {
            check(value !== this) { "Can not self as parent!" }
            _parent = value
            silentApply()
        }

    open var cacheEnabled: Boolean = true
        set(value) {
            if (field == value) {
                return
            }
            field = value
            parent?.cacheEnabled = value
        }
    /** The thread that draws the element now; what another thread changes meanwhile may be missing in that drawing. */
    @Volatile
    private var drawing: Thread? = null

    /** Counts the changes of other threads while the element is drawn. */
    private val missed = AtomicInteger()

    @Volatile
    open var cacheUpToDate: Boolean = false
        set(value) {
            if (!value) {
                val drawing = drawing
                if (drawing != null && drawing !== Thread.currentThread()) {
                    missed.incrementAndGet() // before the flag: the end of the drawing looks at them the other way round
                    parent?.cacheUpToDate = false
                }
            }
            if (field == value) {
                return
            }
            field = value
            if (!value) {
                parent?.cacheUpToDate = false
            }
        }

    open val cache = GuiMeshCache(context, guiRenderer.halfSize, estimate)

    private var previousMaxSize = Vec2f.EMPTY

    protected open var _prefSize: Vec2f = Vec2f.EMPTY

    open val canFocus: Boolean get() = false
    open val narratable: Boolean get() = canFocus
    open val capturesTextInput: Boolean get() = false

    /**
     * If maxSize was infinity, what size would the element have? (Excluded margin!)
     */
    open var prefSize: Vec2f
        get() = _prefSize
        set(value) {
            _prefSize = value
            apply()
        }

    protected open var _prefMaxSize: Vec2f = Vec2f(-1, -1)
    open var prefMaxSize: Vec2f
        get() = _prefMaxSize
        set(value) {
            _prefMaxSize = value
            apply()
        }

    protected open fun applyMaxSize(max: MVec2f) {
        if (keepsSize) return
        if (parent == null && !ignoreDisplaySize) {
            if (max.x < 0) max.x = guiRenderer.scaledSize.x
            if (max.y < 0) max.y = guiRenderer.scaledSize.y
        }

        val pref = prefMaxSize
        if (pref.x > 0 && pref.x < max.x) max.x = pref.x
        if (pref.y > 0 && pref.y < max.y) max.y = pref.y

        if (max.x < 0 || (pref.x < 0 && max.x > guiRenderer.scaledSize.x)) {
            max.x = guiRenderer.scaledSize.x
        }
        if (max.y < 0 || (pref.y < 0 && max.y > guiRenderer.scaledSize.y)) {
            max.y = guiRenderer.scaledSize.y
        }
        parent?.applyMaxSize(max)
        max.x = maxOf(0.0f, max.x - margin.horizontal)
        max.y = maxOf(0.0f, max.y - margin.vertical)
    }

    val maxSize: Vec2f
        get() = MVec2f(Float.MAX_VALUE).apply { applyMaxSize(this) }.unsafe

    protected open var _size: Vec2f = Vec2f.EMPTY
    open var size: Vec2f
        get() {
            return _size.min(maxSize)
        }
        set(value) {
            _size = value
            apply()
        }

    protected open var _margin: Vec4f = Vec4f.EMPTY

    /**
     * Margin for the element
     *
     * The max size already includes the margin, the size not. To get the actual size of an element, add the margin to the element.
     * For rendering: Every element adds its padding itself
     */
    open var margin: Vec4f
        get() = _margin
        set(value) {
            _margin = value
            apply()
        }

    /**
     * Renders the element (eventually from a cache) to a vertex consumer
     *
     * @return The number of z layers used
     */
    open fun render(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val offset = offset
        var direct = false
        if (consumer is GuiMeshBuilder && consumer.data == cache.data) {
            direct = true
        }

        val clipped = consumer as? ClippedGuiVertexConsumer
        if (RenderConstants.DISABLE_GUI_CACHE || GuiCacheCheck.bypass || !cacheEnabled || (consumer !is CachedGuiVertexConsumer && clipped?.cached == null)) {
            if (direct) {
                cache.clear()
            }
            forceRender(offset, consumer, options)
            if (direct) {
                cache.revision++
            }
            return
        }

        if (!cacheUpToDate || cache.animated || cache.outdated(guiRenderer, offset, options)) {
            val missed = missed.get()
            drawing = Thread.currentThread()
            try {
                cache.remember(guiRenderer, offset, options)
                val outer = GuiAnimation.enter()
                forceRender(offset, cache, options)
                cache.animated = GuiAnimation.leave(outer)
                cacheUpToDate = true
                if (this.missed.get() != missed) cacheUpToDate = false
            } finally {
                drawing = null
            }
            check?.reset()
        } else if (RenderingOptions.debugGuiCache) {
            val check = check ?: GuiCacheCheck().also { check = it }
            check.check(this, cache, System.nanoTime()) { forceRender(offset, it, options) }
        }

        if (clipped != null) clipped.add(cache) else if (!direct) (consumer as CachedGuiVertexConsumer).add(cache)
    }

    private var check: GuiCacheCheck? = null

    /**
     * Force renders the element to the cache/vertex consumer
     *
     * @return The number of z layers used
     */
    abstract fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?)

    /**
     * Force applies all changes made to any property, but does not notify the parent about the change
     */
    @Deprecated("Generally a bad idea to call")
    protected fun forceSilentApply(poll: Boolean) {
        if (poll && this is Pollable) {
            poll()
        }
        forceSilentApply()
    }

    /**
     * Force applies all changes made to any property, but does not notify the parent about the change
     */
    abstract fun forceSilentApply()

    /**
     * Force applied all changes made to any property and calls `parent?.onChildChange(this)`
     */
    open fun forceApply() {
        if (this is Pollable) {
            poll()
        }
        forceSilentApply()
        parent?.onChildChange(this)
    }

    /**
     * Applied all changes made to any property and calls `parent?.onChildChange(this)`
     */
    open fun apply() {
        if (!silentApply()) {
            return
        }
        parent?.onChildChange(this)
    }

    /**
     * Calls when the client needs to check if it needs to apply (maybe the parent changed?) changes
     * Otherwise, force silent applies.
     * Can be used to improve the performance
     *
     * @return true, if force applied
     */
    @Suppress("DEPRECATION")
    open fun silentApply(): Boolean {
        val maxSize = maxSize
        if (this is Pollable && this.poll() || (previousMaxSize != maxSize && (maxSize isSmaller _size || maxSize isSmaller _prefMaxSize || (maxSize isGreater previousMaxSize && _size isSmaller _prefSize)))) {
            forceSilentApply(false)
            previousMaxSize = maxSize
            return true
        }
        previousMaxSize = maxSize
        return false
    }

    /**
     * Called by the child of an element (probably a layout), because the child changed a relevant property (probably size)
     */
    open fun onChildChange(child: Element) {
        parent?.onChildChange(this)
    }

    /**
     * Called every tick to execute time based actions
     */
    open fun tick() {
        if (this is Pollable && poll()) {
            forceSilentApply()
            parent?.onChildChange(this)
        }
    }

    open fun onFocusChange(focused: Boolean) = Unit

    /** Puts a focused text field into edit mode, whatever gave it the focus. */
    open fun startEditing() = Unit

    /** Keyboard navigation [event] focused this element. */
    open fun onFocusNavigation(event: FocusNavigationEvent) = Unit

    /** An arrow key this element passes on to its screen takes its focus away, even when the screen finds nothing else to focus. */
    open val dropsFocusOnArrowExit: Boolean get() = false

    /** A composition routed down the focus path (spec other/gaps-8 statement 9): containers pass it to their focused child, edit boxes keep it. */
    open fun onComposition(composition: Composition?) = Unit
    open fun onOpen() = Unit
    open fun onHide() = Unit
    open fun onClose() = Unit
}
