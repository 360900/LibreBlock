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

package org.libreblock.gui.rendering.gui.gui.screen.menu.buttons

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.language.translate.Translatable
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import kotlin.reflect.KMutableProperty0

class BooleanDelegateButton(guiRenderer: GUIRenderer, key: Translatable, delegate: KMutableProperty0<Boolean>) : DelegateButton<Boolean>(guiRenderer, key, delegate) {

    override fun formatValue(value: Boolean) = format(context, value)

    override fun submit() {
        super.submit()
        delegate.set(!value)
    }

    override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
        if (!disabled && scrollOffset.y != 0.0f) delegate.set(!value)
        return true
    }

    companion object {

        fun format(context: RenderContext?, value: Boolean) = TextComponent(ScreenText.tr(context, if (value) "options.on" else "options.off").message).color(if (value) ChatColors.GREEN else ChatColors.RED)
    }
}
