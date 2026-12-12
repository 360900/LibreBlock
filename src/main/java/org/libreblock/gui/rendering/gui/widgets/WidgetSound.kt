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

package org.libreblock.gui.rendering.gui.widgets

import org.libreblock.data.SoundCategories
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.gui.GUIRenderer

object WidgetSound {
    val CLICK_SOUND = minecraft("ui.button.click")
    val CATEGORY = SoundCategories.UI
    const val VOLUME = 0.25f
    const val PITCH = 1.0f

    fun playClick(guiRenderer: GUIRenderer) {
        if (!guiRenderer.environment.profiles.audio.gui.button) return
        (guiRenderer.context.rendering.audioPlayer ?: guiRenderer.context.session?.world?.audio)?.play2D(CLICK_SOUND, VOLUME, PITCH)
    }
}
