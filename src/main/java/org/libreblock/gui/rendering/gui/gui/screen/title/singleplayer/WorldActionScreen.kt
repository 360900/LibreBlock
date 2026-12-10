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

package org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer

import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.singleplayer.SingleplayerWorld
import org.libreblock.singleplayer.WorldStore

private enum class WorldAction(val question: String, val warning: String, val button: String) {
    DELETE("selectWorld.deleteQuestion", "selectWorld.deleteWarning", "selectWorld.deleteButton"),
    RECREATE("selectWorld.recreateQuestion", "selectWorld.recreateWarning", "selectWorld.recreateButton"),
}

private class WorldActionScreen(
    guiRenderer: GUIRenderer,
    private val action: WorldAction,
    private val world: SingleplayerWorld,
    private val store: WorldStore,
    private val onDone: () -> Unit,
) : Menu(guiRenderer) {
    init {
        add(TextElement(guiRenderer, action.question.i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 1.5f)))
        add(TextElement(guiRenderer, IntegratedLanguage.LANGUAGE.forceTranslate(libreblock(action.warning), world.name), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER)))
        add(ButtonElement(guiRenderer, action.button.i18n()) {
            when (action) {
                WorldAction.DELETE -> store.delete(world)
                WorldAction.RECREATE -> store.recreate(world)
            }
            onDone()
            guiRenderer.gui.pop()
        })
        add(ButtonElement(guiRenderer, "gui.cancel".i18n()) { guiRenderer.gui.pop() })
    }
}

object DeleteWorldScreen {
    fun open(guiRenderer: GUIRenderer, world: SingleplayerWorld, store: WorldStore, onDone: () -> Unit) {
        guiRenderer.gui.push(WorldActionScreen(guiRenderer, WorldAction.DELETE, world, store, onDone))
    }
}

object RecreateWorldScreen {
    fun open(guiRenderer: GUIRenderer, world: SingleplayerWorld, store: WorldStore, onDone: () -> Unit) {
        guiRenderer.gui.push(WorldActionScreen(guiRenderer, WorldAction.RECREATE, world, store, onDone))
    }
}
