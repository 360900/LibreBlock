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

import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.layout.ScrollListElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.singleplayer.SingleplayerWorld
import org.libreblock.singleplayer.WorldStore

class SelectWorldScreen(
    guiRenderer: GUIRenderer,
    private val store: WorldStore = WorldStore(),
) : Menu(guiRenderer, PREFERRED_WIDTH) {
    private val list = ScrollListElement(guiRenderer, WorldEntryElement.ROW_HEIGHT)

    var entries: List<WorldEntryElement> = emptyList()
        private set
    var selected: WorldEntryElement? = null
        private set

    private val playButton = ButtonElement(guiRenderer, "selectWorld.play".i18n()) { selected?.let(::play) }
    private val createButton = ButtonElement(guiRenderer, "selectWorld.create".i18n()) { CreateWorldScreen.open(guiRenderer) }
    private val editButton = ButtonElement(guiRenderer, "selectWorld.edit".i18n()) { selected?.let(::edit) }
    private val deleteButton = ButtonElement(guiRenderer, "selectWorld.delete".i18n()) { selected?.let(::delete) }
    private val recreateButton = ButtonElement(guiRenderer, "selectWorld.recreate".i18n()) { selected?.let(::recreate) }
    private val cancelButton = ButtonElement(guiRenderer, "gui.cancel".i18n()) { guiRenderer.gui.pop() }

    init {
        this += TextElement(guiRenderer, "selectWorld.title".i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 2.0f))
        this += list
        add(playButton, createButton)
        add(editButton, deleteButton)
        add(recreateButton, cancelButton)
        updateButtons()
    }

    override fun onOpen() {
        super.onOpen()
        rebuild()
    }

    override fun tick() {
        super.tick()
        updateButtons()
    }

    private fun rebuild() {
        val previous = selected?.world
        val worlds = store.worlds.sortedWith(compareByDescending<SingleplayerWorld> { it.lastPlayed ?: it.created }.thenBy { it.name })
        entries = worlds.map { WorldEntryElement(guiRenderer, it, ::select, ::play) }
        list.items = entries
        setSelected(entries.firstOrNull { it.world === previous } ?: entries.firstOrNull())
        guiRenderer.gui.narration.changed(this)
    }

    private fun select(entry: WorldEntryElement) = setSelected(entry)

    private fun setSelected(entry: WorldEntryElement?) {
        if (selected === entry) return
        selected?.selected = false
        selected = entry
        entry?.selected = true
        updateButtons()
    }

    private fun play(entry: WorldEntryElement) {
        setSelected(entry)
        ServerDownloadScreen.open(guiRenderer) { StartingWorldScreen.open(guiRenderer, entry.world, store) }
    }

    private fun edit(entry: WorldEntryElement) {
        EditWorldScreen.open(guiRenderer, entry.world, store)
    }

    private fun delete(entry: WorldEntryElement) {
        DeleteWorldScreen.open(guiRenderer, entry.world, store) {
            selected = null
            rebuild()
        }
    }

    private fun recreate(entry: WorldEntryElement) {
        RecreateWorldScreen.open(guiRenderer, entry.world, store) {
            selected = null
            rebuild()
        }
    }

    private fun updateButtons() {
        val hasSelection = selected != null
        playButton.disabled = !hasSelection
        editButton.disabled = !hasSelection
        deleteButton.disabled = !hasSelection
        recreateButton.disabled = !hasSelection
    }

    companion object : GUIBuilder<LayoutedGUIElement<SelectWorldScreen>> {
        private const val PREFERRED_WIDTH = 420.0f

        fun open(guiRenderer: GUIRenderer) = guiRenderer.gui.push(this)

        override fun build(guiRenderer: GUIRenderer) = LayoutedGUIElement(SelectWorldScreen(guiRenderer))
    }
}
