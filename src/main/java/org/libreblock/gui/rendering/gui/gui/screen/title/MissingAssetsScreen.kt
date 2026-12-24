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

package org.libreblock.gui.rendering.gui.gui.screen.title

import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.spec.ConfirmScreen

/** LibreBlock's notice at startup when assets of the game could not be downloaded; the client runs without them, but shows little. */
class MissingAssetsScreen(guiRenderer: GUIRenderer, error: Throwable, retry: () -> Unit, proceed: () -> Unit) : ConfirmScreen(
    guiRenderer,
    text("assets.missing.title"),
    message(error),
    text("assets.missing.retry"),
    text("assets.missing.continue"),
    onAnswer = { if (it) retry() else proceed() },
) {
    companion object {
        private const val MAX_DETAILS = 200

        private fun text(key: String, vararg data: Any?) = IntegratedLanguage.LANGUAGE.forceTranslate(libreblock(key), data = data)

        private fun message(error: Throwable): ChatComponent {
            val details = "${error.javaClass.simpleName}: ${error.message?.lineSequence()?.first() ?: ""}".removeSuffix(": ").take(MAX_DETAILS)
            return BaseComponent(text("assets.missing.message"), "\n\n", text("assets.missing.details", details))
        }
    }
}
