/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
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
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.gui.GUIElement
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.gui.screen.ScreenCanvas
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.GuiAnimation
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.Composition
import org.libreblock.gui.rendering.gui.widgets.CompositionHolder
import org.libreblock.gui.rendering.gui.widgets.CompositionPopup
import org.libreblock.gui.rendering.gui.widgets.CompositionSource
import kotlin.math.roundToInt

/** Stores and routes pre-edit input and draws the composition popup. */
class PreeditLayer(private val guiRenderer: GUIRenderer) : CompositionSource {
    @Volatile
    override var stored: Composition? = null
        private set
    override val screenOpen get() = guiRenderer.gui.elementOrder.isNotEmpty()

    @Volatile
    private var pending: Registration? = null

    @Volatile
    private var reportedArea: Area? = null

    @Volatile
    private var registration: Registration? = null

    /** The field system text input is on for. */
    @Volatile
    private var owner: CompositionHolder? = null

    private val element by lazy { GUIMeshElement(Popup()) }

    private class Registration(val holder: CompositionHolder, val x: Int, val y: Int, val screen: GUIElement)

    private class Area(val holder: CompositionHolder, val screen: GUIElement, val x: Float, val y: Float)

    /** Statement 9: stores the event, then passes it down the open screen's focus path unless an overlay is shown. */
    fun route(composition: Composition?) {
        stored = composition
        if (guiRenderer.overlay != null) return
        val top = guiRenderer.gui.elementOrder.firstOrNull() as? GUIMeshElement<*> ?: return
        top.element.onComposition(composition)
    }

    /** A box drawing its composition this frame anchors the popup at its cursor; the last registration of the frame wins, so the box redraws every frame. */
    fun register(holder: CompositionHolder, x: Float, y: Float) {
        val screen = guiRenderer.gui.elementOrder.firstOrNull() ?: return
        GuiAnimation.mark()
        dropArea(holder)
        pending = Registration(holder, x.toInt(), y.toInt(), screen)
    }

    /** Keeps a plain text-input area even on frames that reuse the box's cached mesh. */
    fun report(holder: CompositionHolder, x: Float, y: Float) {
        val screen = guiRenderer.gui.elementOrder.firstOrNull() ?: return
        reportedArea = Area(holder, screen, x, y)
    }

    private fun dropArea(holder: CompositionHolder) {
        if (reportedArea?.holder === holder) reportedArea = null
    }

    /** A field that lost text input and has it back before the next frame starts it anew. */
    override fun textInputChanged(holder: CompositionHolder, gains: Boolean) {
        dropArea(holder)
        if (!gains && owner === holder) owner = null
    }

    private fun setArea(holder: CompositionHolder, x: Float, y: Float, width: Float, height: Float) {
        val window = guiRenderer.context.window
        if (owner !== holder) window.stopTextInput()
        owner = holder
        val windowSize = window.windowSize
        val framebufferSize = window.framebufferSize
        val scaleX = windowUnitsPerGuiPixel(windowSize.x, framebufferSize.x)
        val scaleY = windowUnitsPerGuiPixel(windowSize.y, framebufferSize.y)
        val left = (x * scaleX).roundToInt()
        val top = (y * scaleY).roundToInt()
        val w = maxOf(1, (width * scaleX).roundToInt())
        val h = maxOf(1, (height * scaleY).roundToInt())
        window.setTextInputArea(left, top, w, h)
    }

    private fun windowUnitsPerGuiPixel(window: Int, framebuffer: Int): Float {
        val guiScale = guiRenderer.guiScale.toFloat()
        if (window <= 0 || framebuffer <= 0) return guiScale
        return guiScale * window / framebuffer
    }

    /** Stops system text input for a screen transition, keeping the stored composition. */
    fun stopTextInput() {
        pending = null
        reportedArea = null
        registration = null
        stop()
    }

    private fun stop() {
        owner = null
        guiRenderer.context.window.stopTextInput()
    }

    private fun current(): Pair<Registration, Composition>? {
        if (guiRenderer.overlay != null) return null
        val registration = registration ?: return null
        val top = guiRenderer.gui.elementOrder.firstOrNull() ?: return null
        if (registration.screen !== top) return null
        return Pair(registration, registration.holder.composition ?: return null)
    }

    /** Takes the frame's registration, after the screen and HUD drew. */
    fun drawAsync() {
        registration = pending
        pending = null
        val current = current()
        if (current != null) {
            val (registration, composition) = current
            val width = HudCanvas.width(guiRenderer, styled(composition))
            val rect = CompositionPopup.place(registration.x, registration.y, width, guiRenderer.scaledSize.x.toInt(), guiRenderer.scaledSize.y.toInt())
            setArea(registration.holder, rect[0].toFloat(), rect[1].toFloat(), (rect[2] - rect[0]).toFloat(), (rect[3] - rect[1]).toFloat())
            element.element.cacheUpToDate = false
            element.prepareAsync()
            return
        }
        val area = reportedArea
        val top = guiRenderer.gui.elementOrder.firstOrNull()
        when {
            area != null && area.screen === top -> setArea(area.holder, area.x, area.y, 1.0f, 10.0f)
            registration?.screen === top && registration?.holder?.composition != null -> Unit // an overlay hides the popup only
            else -> stop()
        }
    }

    fun draw() {
        if (current() == null) return
        element.postPrepare()
        guiRenderer.setup()
        element.mesh?.draw()
    }

    private inner class Popup : Element(guiRenderer) {

        override fun forceSilentApply() = Unit

        override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
            val (registration, composition) = current() ?: return
            val canvas = ScreenCanvas(guiRenderer, offset, consumer, options)
            val text = styled(composition)
            val width = HudCanvas.width(guiRenderer, text)
            val rect = CompositionPopup.place(registration.x, registration.y, width, guiRenderer.scaledSize.x.toInt(), guiRenderer.scaledSize.y.toInt())
            val background = CompositionPopup.background(rect)
            canvas.sprite(SPRITE, background.x, background.y, background.width, background.height)
            canvas.text(text, rect[0], rect[1], Composition.COLOR, false)
            if (!registration.holder.caretShown()) return
            val before = HudCanvas.width(guiRenderer, TextComponent(composition.text.substring(0, composition.caret)))
            val caret = CompositionPopup.caret(rect, before)
            canvas.fill(caret.x, caret.y, caret.x + caret.width, caret.y + caret.height, Composition.COLOR)
        }
    }

    companion object {
        const val SPRITE = "widget/preedit"

        /** Statement 8: the blocks in order, the underlined ones underlined. */
        fun styled(composition: Composition): BaseComponent {
            val underlined = composition.underlined
            val text = BaseComponent()
            for (block in composition.blocks) {
                val part = TextComponent(composition.text.substring(block.begin, block.end))
                text += if (block in underlined) part.underline() else part
            }
            return text
        }
    }
}
