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
import de.bixilon.kutil.cast.CastUtil.cast
import de.bixilon.kutil.observer.ObserveUtil.observer
import org.libreblock.config.profile.delegate.types.EnumDelegate
import org.libreblock.data.language.translate.Translatable
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.util.KUtil.format
import kotlin.reflect.KMutableProperty0

class EnumDelegateButton<T : Enum<T>>(guiRenderer: GUIRenderer, key: Translatable, delegate: KMutableProperty0<T>) : DelegateButton<T>(guiRenderer, key, delegate) {
    private val observer = delegate.observer.cast<EnumDelegate<T>>()

    override fun formatValue(value: T) = value.format()

    override fun submit() {
        super.submit()
        delegate.set(cycle(if (guiRenderer.isKeyDown(ModifierKeys.SHIFT)) -1 else 1))
    }

    override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
        if (disabled) return true
        if (scrollOffset.y > 0) delegate.set(cycle(-1)) else if (scrollOffset.y < 0) delegate.set(cycle(1))
        return true
    }

    private fun cycle(delta: Int): T {
        val values = observer.values.VALUES
        return values[Math.floorMod(value.ordinal + delta, values.size)]
    }
}
