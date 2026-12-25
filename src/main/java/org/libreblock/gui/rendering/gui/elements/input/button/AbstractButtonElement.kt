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

package org.libreblock.gui.rendering.gui.elements.input.button

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyCodes
import org.libreblock.gui.narrator.CycleNarration
import org.libreblock.gui.narrator.NarratableWidget
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.atlas.AtlasElement
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.input.slider.SliderElement
import org.libreblock.gui.rendering.gui.elements.primitive.AtlasImageElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.title.TitleButtonElement
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.ButtonWidgets
import org.libreblock.gui.rendering.gui.widgets.CursorRequestTracker
import org.libreblock.gui.rendering.gui.widgets.ScrollingLabel
import org.libreblock.gui.rendering.gui.widgets.WidgetSound
import org.libreblock.gui.rendering.system.window.KeyChangeTypes

abstract class AbstractButtonElement(
    guiRenderer: GUIRenderer,
    text: Any,
    disabled: Boolean = false,
) : Element(guiRenderer), NarratableWidget {
    val textElement = TextElement(guiRenderer, text, background = null, parent = this)
    protected abstract val disabledAtlas: AtlasElement?
    protected abstract val normalAtlas: AtlasElement?
    protected abstract val hoveredAtlas: AtlasElement?

    private var _dynamicSized = true
    var dynamicSized: Boolean
        get() = _dynamicSized
        set(value) {
            if (_dynamicSized == value) {
                return
            }

            textElement.prefMaxSize = if (value) {
                Vec2f(-1, -1)
            } else {
                size - Vec2f(TEXT_PADDING * 2, TEXT_PADDING * 2)
            }
            _dynamicSized = value
            forceApply()
        }


    override var size: Vec2f
        get() = super.size
        set(value) {
            _dynamicSized = false
            super.size = value // will call forceApply
        }

    var _disabled: Boolean = disabled
        set(value) {
            if (field == value) {
                return
            }
            field = value
        }
    var disabled: Boolean
        get() = _disabled
        set(value) {
            if (_disabled == value) {
                return
            }
            _disabled = value
            labelColor()
            forceApply()
        }

    var hovered: Boolean = false
        private set(value) {
            if (field == value) {
                return
            }
            field = value
            forceApply()
        }

    protected var focused: Boolean = false
        private set

    override fun onFocusChange(focused: Boolean) {
        if (this.focused == focused) return
        this.focused = focused
        forceApply()
    }

    override val canFocus: Boolean
        get() = !disabled

    /** Replaces the narrated title; null narrates "<label> button". */
    var narrationTitle: ((NarrationOutput) -> String)? = null

    /** The narration of the button's tooltip, its hint. */
    var tooltipNarration: (() -> String?)? = null

    /** Set on cycle buttons. */
    var cycle: (() -> CycleNarration)? = null
    /**
     * A cycle button's step to its previous value, taken by a press with Shift held and by a positive wheel amount.
     * Null means the previous value is the next one, which holds only for two-value cycles; set it on every longer cycle.
     */
    var previousStep: (() -> Unit)? = null
    var iconCycle = false

    override fun narrate(output: NarrationOutput, focused: Boolean) {
        val tooltip = tooltipNarration?.invoke()
        cycle?.let { return WidgetNarration.cycle(output, it(), !disabled, focused, tooltip, iconCycle, narrationTitle?.invoke(output)) }
        WidgetNarration.button(output, narrationTitle?.invoke(output) ?: WidgetNarration.buttonTitle(output, textElement.chatComponent.plain), !disabled, focused, tooltip)
    }


    /** The text's width with padding, and the default button height (taller only for a multi-line label) */
    private val defaultSize get() = Vec2f(textElement.size.x + TEXT_PADDING * 2, maxOf(ButtonWidgets.HEIGHT.toFloat(), textElement.size.y + TEXT_PADDING * 2))

    init {
        keepsSize = true
        textElement.keepsSize = true // one line, however wide: the label scrolls
        textElement.forceSilentApply()
        size = defaultSize
        labelColor()
    }

    /** An inactive label is grey wherever its text sets no colour of its own. */
    private fun labelColor() {
        textElement.properties = textElement.properties.copy(fallbackColor = if (disabled) SliderElement.INACTIVE_LABEL else TextRenderProperties.DEFAULT.fallbackColor)
    }

    /** The right edge of the label box. */
    open val labelRight: Int get() = size.x.toInt() - ScrollingLabel.MARGIN

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val highlighted = guiRenderer.widgetInput.isHighlighted(hovered, focused)
        val texture = when {
            disabled -> disabledAtlas
            highlighted -> hoveredAtlas
            else -> normalAtlas
        } ?: guiRenderer.atlas.getOrNull(TitleButtonElement.ATLAS)?.get(if (disabled) "disabled" else if (highlighted) "hovered" else "normal") // LibreBlock's own while the game's are missing
        ?: guiRenderer.context.textures.whiteTexture

        val size = size
        val background = AtlasImageElement(guiRenderer, texture)
        background.keepsSize = true
        background.size = size

        background.render(offset, consumer, options)
        textElement.renderLabel(offset, ScrollingLabel.MARGIN, labelRight, 0, size.y.toInt(), consumer, options, size.x.toInt() / 2)
    }

    override fun forceSilentApply() {
        textElement.forceSilentApply()
        cacheUpToDate = false
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (disabled || button != MouseButtons.LEFT) {
            return false
        }
        if (action != MouseActions.PRESS) {
            return true
        }

        _submit()
        return true
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (disabled || type == KeyChangeTypes.RELEASE) return false
        if (key != KeyCodes.KEY_ENTER && key != KeyCodes.KEY_SPACE && key != KeyCodes.KEY_KP_ENTER) return false
        _submit()
        return true
    }

    /** A cycle button moves back on a positive vertical wheel amount and forward on a negative one, without the click sound; it takes the wheel even while inactive. */
    override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
        if (cycle == null) return false
        if (disabled) return true
        if (scrollOffset.y > 0.0f) previous() else if (scrollOffset.y < 0.0f) submit()
        return true
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        hovered = true
        guiRenderer.requestCursor(this) { CursorRequestTracker.buttonCursor(hovered, !disabled) }

        return true
    }

    override fun onMouseLeave(): Boolean {
        hovered = false
        guiRenderer.releaseCursor(this)

        return true
    }

    abstract fun submit()

    /** Moves a cycle button to its previous value: [previousStep], or the forward step when none is set. */
    fun previous() = (previousStep ?: ::submit)()

    private fun _submit() {
        WidgetSound.playClick(guiRenderer)
        if (previousStep != null && guiRenderer.isKeyDown(ModifierKeys.SHIFT)) previous() else submit()
    }

    override fun onChildChange(child: Element) {
        if (child == textElement) {
            if (dynamicSized) {
                size = defaultSize
            }
            cacheUpToDate = false
        }
        parent?.onChildChange(this)
    }

    private companion object {
        const val TEXT_PADDING = 4
    }
}
