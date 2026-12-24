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

package org.libreblock.gui.rendering.gui.gui.screen.title.mods

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.client.mod.ModService
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.layout.ScrollListElement
import org.libreblock.gui.rendering.gui.elements.layout.TextRowElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.PackSelectionScreen
import org.libreblock.modding.loader.mod.LibreBlockMod

/** The installed mods; the packs tab opens the pack selection screen (spec ui/pack-selection). */
class ModsPacksScreen(guiRenderer: GUIRenderer) : Menu(guiRenderer, PREFERRED_WIDTH) {
    enum class Section { MODS, PACKS }

    private val modsTab = ButtonElement(guiRenderer, "» " + translated(libreblock("mods_packs.tab.mods")) + " «") {}
    private val packsTab = ButtonElement(guiRenderer, translated(libreblock("mods_packs.tab.packs"))) { open(guiRenderer, Section.PACKS) }

    private val modsList = ScrollListElement(guiRenderer, TextRowElement.ROW_HEIGHT)
    val modInfo = TextElement(guiRenderer, "", background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))

    private val doneButton = ButtonElement(guiRenderer, "gui.done".i18n()) { done() }

    var mods: List<LibreBlockMod> = emptyList()
        private set
    var modEntries: List<TextRowElement> = emptyList()
        private set

    private var selectedMod: LibreBlockMod? = null
    override val narrationTitle get() = translated(libreblock("menu.mods_packs"))

    init {
        modInfo.prefMaxSize = Vec2f(PREFERRED_WIDTH, -1.0f)
        add(modsTab, packsTab)
        this += modsList
        this += modInfo
        this += doneButton
    }

    override fun onOpen() {
        rebuildMods() // before the first focus
        super.onOpen()
    }

    private fun rebuildMods() {
        mods = ModService.installed()
        selectedMod = null
        val entries = mods.map { mod ->
            TextRowElement(guiRenderer, modEntryText(mod), mod, ::selectMod)
        }
        modEntries = entries
        modsList.items = entries
        entries.firstOrNull()?.let(::selectMod) ?: updateModInfo()
    }

    private fun modEntryText(mod: LibreBlockMod): String {
        val manifest = mod.manifest ?: return mod.source.toString()
        return "${manifest.name} (${manifest.version})"
    }

    private fun selectMod(entry: TextRowElement) {
        for (current in modsList.items) {
            (current as? TextRowElement)?.selected = current === entry
        }
        selectedMod = entry.value as? LibreBlockMod
        updateModInfo()
    }

    private fun updateModInfo() {
        val mod = selectedMod
        if (mod == null) {
            modInfo.text = "mods_packs.no_mods".i18n()
            return
        }
        modInfo.text = ModService.info(mod).mapNotNull { (key, value) ->
            if (value == null || value.toString().isBlank()) return@mapNotNull null
            "${translated(key)}: ${format(value)}"
        }.joinToString("\n")
    }

    private fun done() {
        guiRenderer.gui.pop()
    }

    companion object {
        private const val PREFERRED_WIDTH = 420.0f

        fun open(guiRenderer: GUIRenderer, section: Section = Section.MODS) {
            if (section == Section.PACKS) guiRenderer.gui.push(PackSelectionScreen(guiRenderer)) else guiRenderer.gui.push(ModsPacksScreen(guiRenderer))
        }
    }
}

private fun translated(key: ResourceLocation): String = IntegratedLanguage.LANGUAGE.forceTranslate(key).message

private fun format(value: Any): String = when (value) {
    is Iterable<*> -> value.joinToString()
    else -> value.toString()
}
