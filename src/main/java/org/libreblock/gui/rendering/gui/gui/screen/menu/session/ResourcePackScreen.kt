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

package org.libreblock.gui.rendering.gui.gui.screen.menu.session

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.assets.pack.server.PackPrompt
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.spacer.SpacerElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.title.mods.PackTexts

/** The server pack prompt */
class ResourcePackScreen(
    guiRenderer: GUIRenderer,
    val prompt: PackPrompt,
    accept: () -> Unit,
    decline: () -> Unit,
) : Menu(guiRenderer) {
    init {
        this += TextElement(guiRenderer, title(prompt), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 1.5f))
        this += TextElement(guiRenderer, message(prompt), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
        this += SpacerElement(guiRenderer, Vec2f(0.0f, 10.0f))
        this += ButtonElement(guiRenderer, PackTexts.text(if (prompt.required) "gui.proceed" else "gui.yes")) { accept() }
        this += ButtonElement(guiRenderer, PackTexts.text(if (prompt.required) "menu.disconnect" else "gui.no")) { decline() }
    }

    companion object {

        fun title(prompt: PackPrompt) = PackTexts.text(if (prompt.required) "multiplayer.requiredTexturePrompt.line1" else "multiplayer.texturePrompt.line1")

        fun message(prompt: PackPrompt): ChatComponent {
            val line = if (prompt.required) {
                TextComponent(PackTexts.text("multiplayer.requiredTexturePrompt.line2").message, color = ChatColors.YELLOW).bold()
            } else {
                PackTexts.text("multiplayer.texturePrompt.line2")
            }
            val text = prompt.text ?: return line
            return PackTexts.text("multiplayer.texturePrompt.serverPrompt", line, ChatComponent.of(text))
        }
    }
}
