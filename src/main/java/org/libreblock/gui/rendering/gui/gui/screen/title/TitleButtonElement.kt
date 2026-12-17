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

package org.libreblock.gui.rendering.gui.gui.screen.title

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.atlas.Atlas
import org.libreblock.gui.rendering.gui.atlas.AtlasElement
import org.libreblock.gui.rendering.gui.elements.input.button.AbstractButtonElement
import org.libreblock.gui.rendering.gui.gui.popper.Popper
import org.libreblock.gui.rendering.gui.gui.popper.text.TextPopper

class TitleButtonElement(
    guiRenderer: GUIRenderer,
    text: Any,
    disabled: Boolean = false,
    private val submitAction: () -> Unit,
) : AbstractButtonElement(guiRenderer, text, disabled) {
    /** Shown while the pointer is over the button, as the disabled Multiplayer button's reason (ui/title-loading 10). */
    var tooltip: ChatComponent? = null
    private var popper: TextPopper? = null

    init {
        size = Vec2f(WIDTH, HEIGHT)
        tooltipNarration = { tooltip?.plain }
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        val tooltip = tooltip
        if (tooltip != null && popper == null) popper = TextPopper(guiRenderer, absolute, tooltip, widget = Popper.widget(this, position, absolute)).apply { show() }
        return super.onMouseEnter(position, absolute)
    }

    override fun onMouseLeave(): Boolean {
        popper?.let { guiRenderer.popper -= it }
        popper = null
        return super.onMouseLeave()
    }

    private val atlas: Atlas?
        get() {
            for (name in ATLASES) {
                val atlas = this.guiRenderer.atlas.getOrNull(name) ?: continue
                if (atlas.get("normal") != null) return atlas
            }
            return null
        }

    override val disabledAtlas: AtlasElement? get() = atlas?.get("disabled")
    override val normalAtlas: AtlasElement? get() = atlas?.get("normal")
    override val hoveredAtlas: AtlasElement? get() = atlas?.get("hovered")

    override fun submit() {
        submitAction()
    }

    companion object {
        val ATLAS = libreblock("title/elements/button")
        private val ATLASES = listOf(minecraft("elements/button"), ATLAS)
        const val WIDTH = 200.0f
        const val HEIGHT = 20.0f
    }
}
