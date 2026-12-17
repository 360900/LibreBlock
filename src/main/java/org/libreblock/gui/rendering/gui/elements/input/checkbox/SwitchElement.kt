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

package org.libreblock.gui.rendering.gui.elements.input.checkbox

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.narrator.NarratableWidget
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.primitive.AtlasImageElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.popper.Popper
import org.libreblock.gui.rendering.gui.gui.popper.text.TextPopper
import org.libreblock.gui.rendering.gui.gui.screen.menu.dialog.DialogSprites
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.CheckboxLayout
import org.libreblock.gui.rendering.gui.widgets.GlyphWidths
import org.libreblock.gui.rendering.gui.widgets.WidgetSound
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes

/** A checkbox: the 17 × 17 box sprite followed by its label (ui/widgets statement 38) */
open class SwitchElement(
    guiRenderer: GUIRenderer,
    text: Any,
    state: Boolean = false,
    disabled: Boolean = false,
    parent: Element?,
    private val tooltip: ChatComponent? = null,
    var onChange: (state: Boolean) -> Unit,
) : AbstractCheckboxElement(guiRenderer), NarratableWidget {
    protected val textElement = TextElement(guiRenderer, text, background = null).apply { this.parent = this@SwitchElement }
    private val lines get() = maxOf(1, textElement.info.lines.size)
    private var popper: TextPopper? = null

    var state: Boolean = state
        set(value) {
            if (field == value) {
                return
            }
            field = value
            onChange(state)
            forceApply()
        }
    var disabled: Boolean = disabled
        set(value) {
            if (field == value) {
                return
            }
            field = value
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

    override fun narrate(output: NarrationOutput, focused: Boolean) = WidgetNarration.checkbox(output, textElement.chatComponent.plain, state, !disabled, focused, WidgetNarration.checkboxTooltip(tooltip?.plain, lines))

    override val canFocus: Boolean
        get() = !disabled


    init {
        size = Vec2f(CheckboxLayout.BOX + CheckboxLayout.GAP + textElement.size.x, maxOf(CheckboxLayout.BOX, GlyphWidths.LINE_HEIGHT * lines).toFloat())
        this.parent = parent
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        DialogSprites[guiRenderer, CheckboxLayout.sprite(state, hovered).path]?.let { AtlasImageElement(guiRenderer, it, Vec2f(CheckboxLayout.BOX, CheckboxLayout.BOX)).render(offset, consumer, options) }
        val top = 8 - GlyphWidths.LINE_HEIGHT * lines / 2 - textElement.properties.charSpacing.top * textElement.properties.scale
        textElement.render(offset + Vec2f((CheckboxLayout.BOX + CheckboxLayout.GAP).toFloat(), top), consumer, options)
    }

    override fun forceSilentApply() {
        textElement.silentApply()
        cacheUpToDate = false
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (disabled) {
            return true
        }
        if (button != MouseButtons.LEFT) {
            return true
        }
        if (action != MouseActions.PRESS) {
            return true
        }

        switchState()
        return true
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (disabled || type == KeyChangeTypes.RELEASE) return false
        if (key != KeyCodes.KEY_ENTER && key != KeyCodes.KEY_SPACE && key != KeyCodes.KEY_KP_ENTER) return false
        switchState()
        return true
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        hovered = true
        if (lines > 2 && tooltip != null && popper == null) popper = TextPopper(guiRenderer, absolute, tooltip, widget = Popper.widget(this, position, absolute)).apply { show() }
        guiRenderer.requestCursor(if (disabled) CursorShapes.NOT_ALLOWED else CursorShapes.HAND)
        return true
    }

    override fun onMouseLeave(): Boolean {
        hovered = false
        popper?.let { guiRenderer.popper -= it }
        popper = null
        guiRenderer.requestCursor(CursorShapes.ARROW)
        return true
    }

    override fun onClose() {
        popper?.let { guiRenderer.popper -= it }
        popper = null
    }

    open fun switchState() {
        WidgetSound.playClick(guiRenderer)
        state = !state
    }

    companion object {
        val ATLAS = libreblock("elements/switch")
    }
}
