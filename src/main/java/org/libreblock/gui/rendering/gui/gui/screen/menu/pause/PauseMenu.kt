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

package org.libreblock.gui.rendering.gui.gui.screen.menu.pause

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.shutdown.ShutdownManager
import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.button.NeutralizedButtonElement
import org.libreblock.gui.rendering.gui.elements.spacer.SpacerElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.DebugMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.OptionsMenu
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.terminal.RunConfiguration

class PauseMenu(guiRenderer: GUIRenderer) : Menu(guiRenderer) {

    init {
        this += TextElement(guiRenderer, RunConfiguration.APPLICATION_NAME, background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 3.0f))
        this += SpacerElement(guiRenderer, Vec2f(0, 20))

        this += ButtonElement(guiRenderer, "menu.pause.back_to_game".i18n()) { guiRenderer.gui.popOrPause() }
        this += ButtonElement(guiRenderer, "menu.pause.options".i18n()) { guiRenderer.gui.push(OptionsMenu) }
        this += ButtonElement(guiRenderer, "menu.pause.options.debug".i18n()) { guiRenderer.gui.push(DebugMenu) }
        val session = guiRenderer.context.requireSession()
        if ((session.connection as? NetworkConnection)?.native == true) {
            this += NeutralizedButtonElement(guiRenderer, "menu.pause.save_quit".i18n(), "menu.pause.save_quit.confirm".i18n()) {
                val manager = SingleplayerSessions.manager(session)
                val client = guiRenderer.context.rendering.client
                guiRenderer.context.queue += {
                    client?.leavePlay()
                    manager?.let {
                        Thread({ it.stop() }, "singleplayer-save-quit").apply {
                            isDaemon = true
                            start()
                        }
                    }
                }
            }
        } else {
            this += NeutralizedButtonElement(guiRenderer, "menu.pause.disconnect".i18n(), "menu.pause.disconnect.confirm".i18n()) { session.terminate() }
        }
        this += NeutralizedButtonElement(guiRenderer, "menu.pause.exit".i18n(), "menu.pause.exit.confirm".i18n()) { session.terminate(); ShutdownManager.shutdown() }
    }

    companion object : GUIBuilder<LayoutedGUIElement<PauseMenu>> {
        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<PauseMenu> {
            return LayoutedGUIElement(PauseMenu(guiRenderer))
        }
    }
}
