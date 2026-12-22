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

package org.libreblock.data.text.events.click

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.json.JsonObject
import org.libreblock.gui.eros.util.JavaFXUtil.hyperlink
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.URLConfirmationDialog
import org.libreblock.gui.rendering.gui.hud.elements.chat.ChatLayout
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.util.system.SystemUtil
import javafx.scene.text.Text

class OpenURLClickEvent(
    val url: String,
) : ClickEvent {

    override fun applyJavaFX(text: Text) {
        text.hyperlink(url)
    }

    override fun onClick(guiRenderer: GUIRenderer, position: Vec2f, button: MouseButtons, action: MouseActions) {
        if (button != MouseButtons.LEFT || action != MouseActions.PRESS) {
            return
        }
        val chat = guiRenderer.environment.profiles.gui.chat
        when (ChatLayout.link(chat.webLinks, chat.promptLinks)) {
            ChatLayout.LinkActions.NOTHING -> Unit
            ChatLayout.LinkActions.CONFIRM -> URLConfirmationDialog(guiRenderer, url).show()
            ChatLayout.LinkActions.OPEN -> SystemUtil.api?.openURL(url)
        }
    }

    override fun serialize(json: Boolean) = mapOf("action" to name, "url" to url)

    override fun hashCode(): Int {
        return url.hashCode()
    }

    override fun equals(other: Any?): Boolean {
        if (other !is OpenURLClickEvent) return false
        return other.url == url
    }

    companion object : ClickEventFactory<OpenURLClickEvent> {
        private val WEB_SCHEMES = setOf("http", "https")
        override val name: String = "open_url"

        override fun build(json: JsonObject, restricted: Boolean): OpenURLClickEvent {
            val url = (json["url"] ?: json.data).toString()
            if (restricted) {
                require(url.substringBefore(':', "").lowercase() in WEB_SCHEMES) { "URL is not a web address: $url" }
            }
            return OpenURLClickEvent(url)
        }
    }
}
