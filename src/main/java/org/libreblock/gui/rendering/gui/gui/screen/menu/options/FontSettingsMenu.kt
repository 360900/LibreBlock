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

package org.libreblock.gui.rendering.gui.gui.screen.menu.options

import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsListScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText

/** Font Settings, opened from the language screen (spec ui/screens statement 49). */
class FontSettingsMenu(guiRenderer: GUIRenderer) : OptionsListScreen(guiRenderer, ScreenText.tr(guiRenderer.context, "options.font.title")) {
    private val gui = guiRenderer.context.environment.profiles.gui

    init {
        small(
            toggle(tr("options.forceUnicodeFont").message, { gui.forceUnicodeFont }) { gui.forceUnicodeFont = it },
            toggle(tr("options.japaneseGlyphVariants").message, { gui.japaneseGlyphVariants }) { gui.japaneseGlyphVariants = it },
        )
    }
}
