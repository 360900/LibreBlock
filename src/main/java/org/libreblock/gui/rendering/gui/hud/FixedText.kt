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

package org.libreblock.gui.rendering.gui.hud

import org.libreblock.data.language.translate.Translator
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextVisit

/** The letters of the shown text as they were when it was first drawn, kept until another text is shown or the language is loaded anew. */
class FixedText {
    private var text: ChatComponent? = null
    private var language: Any? = null
    private var letters: ChatComponent? = null

    fun letters(text: ChatComponent, translator: Translator?): ChatComponent {
        val language = translator?.identity(null)
        letters?.takeIf { this.text === text && this.language === language }?.let { return it }
        this.text = text
        this.language = language
        return BaseComponent(TextVisit.styledPieces(text)).also { letters = it }
    }
}
