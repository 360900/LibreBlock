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

package org.libreblock.gui.rendering.gui.gui.screen.menu.debug

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.world.weather.WorldWeather
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.spacer.SpacerElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText

class DebugMenu(guiRenderer: GUIRenderer) : Menu(guiRenderer) {
    private val session = guiRenderer.context.requireSession()
    private fun tr(key: String) = ScreenText.tr(guiRenderer.context, key)

    init {
        this += TextElement(guiRenderer, tr("menu.pause.options.debug"), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
        this += SpacerElement(guiRenderer, Vec2f(0, 10))

        this += ButtonElement(guiRenderer, tr("debug.menu.next_gamemode")) { session.util.typeChat("/gamemode ${session.player.gamemode.next().name.lowercase()}") }
        this += ButtonElement(guiRenderer, tr("debug.menu.fake_gamemode")) { session.player.additional.apply { gamemode = gamemode.next() } }
        this += ButtonElement(guiRenderer, tr("debug.menu.fake_height")) {
            val entity = session.player
            val position = entity.physics.position

            entity.forceTeleport(Vec3d(position.x, 100.0, position.z))
        }
        this += ButtonElement(guiRenderer, tr("debug.menu.toggle_flight")) { session.player.apply { abilities = abilities.copy(allowFly = !abilities.allowFly) } }
        this += ButtonElement(guiRenderer, TextComponent("☀").color(ChatColors.YELLOW)) { session.world.weather = WorldWeather.SUNNY }

        this += ButtonElement(guiRenderer, tr("gui.back")) { guiRenderer.gui.pop() }
    }

    companion object : GUIBuilder<LayoutedGUIElement<DebugMenu>> {
        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<DebugMenu> {
            return LayoutedGUIElement(DebugMenu(guiRenderer))
        }
    }
}
