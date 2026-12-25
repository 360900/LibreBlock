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

package org.libreblock.gui.rendering.gui.elements.input.slider

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.gui.narrator.NarratableWidget
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.primitive.AtlasImageElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.input.MouseCapturing
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.gui.widgets.ScrollingLabel
import org.libreblock.gui.rendering.gui.widgets.SliderModel
import org.libreblock.gui.rendering.gui.widgets.WidgetKeys
import org.libreblock.gui.rendering.gui.widgets.WidgetSound
import org.libreblock.gui.rendering.gui.widgets.CursorRequestTracker
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import kotlin.math.roundToInt

class SliderElement(
    guiRenderer: GUIRenderer,
    private val label: String,
    min: Double,
    max: Double,
    initialValue: Double,
    private val format: ((Double) -> Any)? = null,
    private val onChange: (Double) -> Unit
) : Element(guiRenderer), MouseCapturing, NarratableWidget {
    private val atlas get() = guiRenderer.atlas.getOrNull(ATLAS)
    var min: Double = min
        private set
    var max: Double = max
        private set

    lateinit var textElement: TextElement
    private var isHovered = false
    /** Runs after a mouse release, after the click sound; option sliders that apply at once re-sync to their option here. */
    var onRelease: (() -> Unit)? = null
    /** A value set's previous or next value in raw units, or null for the default 1/(w-8) step. */
    var discreteStep: ((value: Double, forward: Boolean) -> Double?)? = null
    private val model = object : SliderModel(0, 0, normalize(initialValue), { WidgetSound.playClick(guiRenderer) }) {
        override fun applyValue() = onChange(this@SliderElement.value)
        override fun updateMessage() = updateText()
        override fun release() {
            super.release()
            onRelease?.invoke()
        }

        override fun step(forward: Boolean) {
            val next = discreteStep?.invoke(this@SliderElement.value, forward)
            if (next != null) setValue(this@SliderElement.normalize(next.coerceIn(min, max))) else super.step(forward)
        }
    }

    var disabled: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            model.enabled = !value
            textElement.properties = textElement.properties.copy(fallbackColor = if (value) INACTIVE_LABEL else TextRenderProperties.DEFAULT.fallbackColor)
            cacheUpToDate = false
        }

    override val isCapturingMouse: Boolean get() = model.dragging

    var value: Double
        get() = min + model.value * (max - min)
        set(value) {
            model.width = size.x.toInt()
            model.setValue(normalize(value))
        }

    /** Moves the slider's range to `[min, max]` and places the handle on [value], keeping focus, hover and drag state. */
    fun range(min: Double, max: Double, value: Double) {
        this.min = min
        this.max = max
        this.value = value
    }

    init {
        keepsSize = true
        textElement = TextElement(guiRenderer, getDisplayText(), background = null, parent = this)
        textElement.keepsSize = true
        textElement.forceSilentApply()
        updateText()
        size = Vec2f(textElement.size.x + TEXT_PADDING * 2, SLIDER_HEIGHT)
    }

    override val canFocus: Boolean get() = !disabled

    override fun narrate(output: NarrationOutput, focused: Boolean) = WidgetNarration.slider(output, textElement.chatComponent.plain, !disabled, focused, model.adjustMode)

    private fun normalize(value: Double) = if (max == min) 0.0 else (value - min) / (max - min)

    private fun getDisplayText(): Any {
        return format?.invoke(value) ?: "$label: ${value.roundToInt()}"
    }

    /** Builds the label again for the same value, after the language or resource packs changed. */
    fun refreshText() = updateText()

    private fun updateText() {
        if (!this::textElement.isInitialized) return
        textElement.text = getDisplayText()
        textElement.silentApply()
        if (size.x == 0.0f) {
            size = Vec2f(textElement.size.x + TEXT_PADDING * 2, SLIDER_HEIGHT)
        }
        cacheUpToDate = false
    }

    override fun forceSilentApply() {
        textElement.forceSilentApply()
        cacheUpToDate = false
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val size = size
        model.width = size.x.toInt()
        val input = guiRenderer.widgetInput.inputType
        val active = !disabled
        val atlas = atlas

        val track = AtlasImageElement(guiRenderer, atlas?.get(if (model.trackSprite(active, input) == SliderModel.TRACK) "track" else "track_highlighted") ?: guiRenderer.context.textures.whiteTexture)
        track.keepsSize = true
        track.size = size
        track.render(offset, consumer, options)

        val hovered = isHovered && input == InputType.MOUSE
        val handle = AtlasImageElement(guiRenderer, atlas?.get(if (model.handleSprite(active, hovered, input) == SliderModel.HANDLE_SPRITE) "handle" else "handle_highlighted") ?: guiRenderer.context.textures.whiteTexture)
        handle.size = Vec2f(SliderModel.HANDLE.toFloat(), size.y)
        handle.render(offset + Vec2f(model.handleX, 0), consumer, options)

        textElement.renderLabel(offset, ScrollingLabel.MARGIN, size.x.toInt() - ScrollingLabel.MARGIN, 0, size.y.toInt(), consumer, options)
    }

    private fun updateCursor() {
        if (!isHovered) return guiRenderer.releaseCursor(this)
        // asked every frame: the input can switch between keyboard and mouse while the pointer stays inside
        guiRenderer.requestCursor(this) { CursorRequestTracker.sliderCursor(guiRenderer.widgetInput.inputType == InputType.MOUSE, !disabled, model.dragging) }
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (disabled || button != MouseButtons.LEFT) return false
        model.width = size.x.toInt()
        when (action) {
            MouseActions.PRESS -> model.press(position.x.toDouble())
            MouseActions.RELEASE -> if (model.dragging) model.release()
        }
        updateCursor()
        cacheUpToDate = false
        return true
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (disabled || type == KeyChangeTypes.RELEASE) return false
        model.width = size.x.toInt()
        val handled = model.onKey(WidgetKeys.fromKeyCode(key).physical)
        if (handled) cacheUpToDate = false
        return handled
    }

    override fun onFocusChange(focused: Boolean) {
        model.setFocused(focused, guiRenderer.widgetInput.inputType)
        cacheUpToDate = false
    }

    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        if (model.dragging) drag(position)
        return true
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        isHovered = true
        updateCursor()
        cacheUpToDate = false
        return true
    }

    override fun onMouseLeave(): Boolean {
        isHovered = false
        updateCursor()
        cacheUpToDate = false
        return super.onMouseLeave()
    }

    override fun onMouseActionOutside(position: Vec2f, button: MouseButtons, action: MouseActions): Boolean {
        if (!model.dragging) return false
        if (button == MouseButtons.LEFT && action == MouseActions.RELEASE) {
            model.release()
            updateCursor()
            cacheUpToDate = false
            return true
        }
        return false
    }

    override fun onMouseMoveOutside(position: Vec2f): Boolean {
        if (!model.dragging) return false
        drag(position)
        return true
    }

    private fun drag(position: Vec2f) {
        if (guiRenderer.pointerDrags) model.drag(position.x.toDouble()) else if (guiRenderer.widgetInput.releaseMissed) model.drop()
    }

    companion object {
        val ATLAS = minecraft("elements/slider")
        val INACTIVE_LABEL = RGBColor(ScrollingLabel.INACTIVE_COLOR).rgba()
        private const val TEXT_PADDING = 4.0f
        private const val SLIDER_HEIGHT = 20.0f
    }
}
