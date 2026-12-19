/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui.screen.spec

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.gui.popper.Popper
import org.libreblock.gui.rendering.gui.gui.popper.text.TextPopper
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions.Companion.copy
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer

/** A button showing a centred sprite instead of a label, as the title and pause screen icon rows (statements 15 and 22). */
class IconButtonElement(
    guiRenderer: GUIRenderer,
    sprite: String,
    private val iconWidth: Int,
    private val iconHeight: Int,
    disabled: Boolean = false,
    width: Int = ScreenSpec.Title.ICON_SIZE,
    height: Int = ScreenSpec.Title.ICON_SIZE,
    val tooltip: ChatComponent? = null,
    onSubmit: () -> Unit,
) : ButtonElement(guiRenderer, "", disabled, onSubmit) {
    private var popper: TextPopper? = null
    var sprite = sprite
        set(value) {
            field = value
            cacheUpToDate = false
        }

    init {
        size = Vec2f(width, height)
        if (tooltip != null) tooltipNarration = { tooltip.plain }
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        if (tooltip != null && popper == null) popper = TextPopper(guiRenderer, absolute, tooltip, widget = Popper.widget(this, position, absolute)).apply { show() }
        return super.onMouseEnter(position, absolute)
    }

    override fun onMouseLeave(): Boolean {
        popper?.let { guiRenderer.popper -= it }
        popper = null
        return super.onMouseLeave()
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        super.forceRender(offset, consumer, options)
        val canvas = HudCanvas(guiRenderer, offset, consumer, if (disabled) options.copy(alpha = 0.4f) else options)
        val size = size
        canvas.sprite(ScreenSprites[guiRenderer, sprite], ScreenSpec.alignX(size.x.toInt(), iconWidth).toFloat(), ScreenSpec.alignX(size.y.toInt(), iconHeight).toFloat(), iconWidth.toFloat(), iconHeight.toFloat())
    }

    companion object {

        /** Friends, the same on the title and pause screens; LibreBlock has no friends overlay, so it stays inactive. */
        fun friends(guiRenderer: GUIRenderer) = IconButtonElement(guiRenderer, "friends/friends", ScreenSpec.Title.FRIENDS_ICON, ScreenSpec.Title.FRIENDS_ICON, disabled = true, tooltip = ScreenText.tr(guiRenderer.context, "gui.friends.open.tooltip")) {}
            .apply { narrationTitle = { it.tr("gui.friends.open.narration") } }
    }
}
