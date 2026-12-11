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
import org.libreblock.assets.pack.Pack
import org.libreblock.assets.pack.PackSelectionModel
import org.libreblock.assets.pack.PackSource
import org.libreblock.assets.pack.PackSources
import org.libreblock.client.mod.ModService
import org.libreblock.client.resourcepack.PackService
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.layout.ScrollListElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.modding.loader.mod.LibreBlockMod

class ModsPacksScreen(
    guiRenderer: GUIRenderer,
    private val section: Section = Section.MODS,
) : Menu(guiRenderer, PREFERRED_WIDTH) {
    enum class Section { MODS, PACKS }

    private val profile = guiRenderer.environment.profiles.resources
    private val modsTab = ButtonElement(guiRenderer, tabText("mods_packs.tab.mods", Section.MODS)) { switch(Section.MODS) }
    private val packsTab = ButtonElement(guiRenderer, tabText("mods_packs.tab.packs", Section.PACKS)) { switch(Section.PACKS) }

    private val availableList = ScrollListElement(guiRenderer, ModsPacksEntryElement.ROW_HEIGHT)
    private val selectedList = ScrollListElement(guiRenderer, ModsPacksEntryElement.ROW_HEIGHT)
    private val modsList = ScrollListElement(guiRenderer, ModsPacksEntryElement.ROW_HEIGHT)
    val modInfo = TextElement(guiRenderer, "", background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))

    private val selectButton = ButtonElement(guiRenderer, "mods_packs.select".i18n(), true) { select() }
    private val unselectButton = ButtonElement(guiRenderer, "mods_packs.unselect".i18n(), true) { unselect() }
    private val upButton = ButtonElement(guiRenderer, "gui.up".i18n(), true) { move(up = true) }
    private val downButton = ButtonElement(guiRenderer, "gui.down".i18n(), true) { move(up = false) }
    private val folderButton = ButtonElement(guiRenderer, "pack.openFolder".i18n()) { PackService.openFolder() }
    private val doneButton = ButtonElement(guiRenderer, "gui.done".i18n()) { done() }

    var available: List<ModsPacksEntryElement> = emptyList()
        private set
    var selected: List<ModsPacksEntryElement> = emptyList()
        private set
    var mods: List<LibreBlockMod> = emptyList()
        private set
    var modEntries: List<ModsPacksEntryElement> = emptyList()
        private set

    private var availableSelection: ModsPacksEntryElement? = null
    private var selectedSelection: ModsPacksEntryElement? = null
    private var selectedMod: LibreBlockMod? = null
    private var model: PackSelectionModel? = null
    private val watcher by lazy { PackFolderWatcher(PackService.folder) }
    val packInfo = TextElement(guiRenderer, "", background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))

    init {
        modInfo.prefMaxSize = Vec2f(PREFERRED_WIDTH, -1.0f)
        packInfo.prefMaxSize = Vec2f(PREFERRED_WIDTH, -1.0f)
        add(modsTab, packsTab)
        when (section) {
            Section.MODS -> buildMods()
            Section.PACKS -> buildPacks()
        }
    }

    override fun onOpen() {
        super.onOpen()
        when (section) {
            Section.MODS -> rebuildMods()
            Section.PACKS -> rebuildPacks()
        }
    }

    private fun buildMods() {
        this += modsList
        this += modInfo
        this += doneButton
    }

    private fun buildPacks() {
        add(header("pack.available.title"), header("pack.selected.title"))
        add(availableList, selectedList)
        add(selectButton, unselectButton, upButton, downButton)
        this += packInfo
        add(folderButton)
        this += doneButton
    }

    private fun switch(section: Section) {
        if (section == this.section) return
        guiRenderer.gui.pop()
        ModsPacksScreen.open(guiRenderer, section)
    }

    private fun tabText(key: String, tab: Section): String {
        val text = translated(libreblock(key))
        return if (tab == section) "» $text «" else text
    }

    private fun header(key: String): ModsPacksHeaderElement = ModsPacksHeaderElement(guiRenderer, key.i18n())

    private fun rebuildMods() {
        mods = ModService.installed()
        selectedMod = null
        val entries = mods.map { mod ->
            ModsPacksEntryElement(guiRenderer, modEntryText(mod), ::selectMod).also { it.value = mod }
        }
        modEntries = entries
        modsList.items = entries
        entries.firstOrNull()?.let(::selectMod) ?: updateModInfo()
    }

    private fun modEntryText(mod: LibreBlockMod): String {
        val manifest = mod.manifest ?: return mod.source.toString()
        return "${manifest.name} (${manifest.version})"
    }

    private fun selectMod(entry: ModsPacksEntryElement) {
        for (current in modsList.items) {
            (current as? ModsPacksEntryElement)?.selected = current === entry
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

    private fun rebuildPacks() {
        val model = PackSelectionModel(PackService.repository)
        this.model = model
        available = model.available.map { pack -> ModsPacksEntryElement(guiRenderer, packText(pack), ::selectAvailable).also { it.value = pack } }
        selected = model.selected.map { pack -> ModsPacksEntryElement(guiRenderer, packText(pack), ::selectSelected).also { it.value = pack } }
        availableList.items = available
        selectedList.items = selected
        availableSelection = null
        selectedSelection = null
        updateButtons()
    }

    private fun packText(pack: Pack): Any {
        val title = PackTexts.of(pack.title)
        if (pack.source == PackSource.SERVER || pack.source == PackSource.WORLD || pack.compatibility.compatible) return title
        return title.message + " (" + PackTexts.text("pack.incompatible").message + ")"
    }

    private fun describe(pack: Pack?) {
        if (pack == null) {
            packInfo.text = ""
            return
        }
        val key = pack.compatibility.key
        if (key != null && model?.interactive(pack) != false) {
            packInfo.text = BaseComponent(PackTexts.text("pack.incompatible"), "\n", TextComponent(PackTexts.text("pack.incompatible.$key").message, color = ChatColors.GRAY))
            return
        }
        val description = PackTexts.of(pack.description)
        val source = pack.source.key
        packInfo.text = if (source == null) description else TextComponent(PackTexts.text("pack.nameAndSource", description, PackTexts.text(source)).message, color = ChatColors.GRAY)
    }

    private fun selectAvailable(entry: ModsPacksEntryElement) {
        availableSelection?.selected = false
        availableSelection = entry
        entry.selected = true
        selectedSelection?.selected = false
        selectedSelection = null
        describe(entry.value as? Pack)
        updateButtons()
    }

    private fun selectSelected(entry: ModsPacksEntryElement) {
        selectedSelection?.selected = false
        selectedSelection = entry
        entry.selected = true
        availableSelection?.selected = false
        availableSelection = null
        describe(entry.value as? Pack)
        updateButtons()
    }

    private fun select() {
        val pack = availableSelection?.value as? Pack ?: return
        val key = pack.compatibility.key
        if (key == null) return selectPack(pack)
        PackConfirmScreen(guiRenderer, PackTexts.text("pack.incompatible.confirm.title"), PackTexts.text("pack.incompatible.confirm.$key")) { selectPack(pack) }.show()
    }

    private fun selectPack(pack: Pack) {
        val model = model ?: return
        model.select(pack)
        if (pack.id == PackSources.HIGH_CONTRAST) PackService.highContrast = true
        rebuildPacks()
    }

    private fun unselect() {
        val model = model ?: return
        val pack = selectedSelection?.value as? Pack ?: return
        if (!model.canUnselect(pack)) return
        model.unselect(pack)
        if (pack.id == PackSources.HIGH_CONTRAST) PackService.highContrast = false
        rebuildPacks()
    }

    private fun move(up: Boolean) {
        val model = model ?: return
        val pack = selectedSelection?.value as? Pack ?: return
        model.move(pack, up)
        rebuildPacks()
        selected.find { it.value === pack }?.let(::selectSelected)
    }

    private fun updateButtons() {
        val model = model ?: return
        val selected = (selectedSelection?.value as? Pack)?.takeIf { model.interactive(it) }
        selectButton.disabled = availableSelection == null
        unselectButton.disabled = selected == null || !model.canUnselect(selected)
        upButton.disabled = selected == null || !model.canMoveUp(selected)
        downButton.disabled = selected == null || !model.canMoveDown(selected)
        doneButton.disabled = section == Section.PACKS && !model.canFinish
    }

    override fun tick() {
        super.tick()
        if (section != Section.PACKS || !watcher.changed()) return
        PackService.refresh()
        rebuildPacks()
    }

    override fun onClose() {
        super.onClose()
        if (section != Section.PACKS) return
        watcher.close()
        PackService.commit()
    }

    private fun done() {
        guiRenderer.gui.pop()
    }

    companion object {
        private const val PREFERRED_WIDTH = 420.0f

        fun open(guiRenderer: GUIRenderer, section: Section = Section.MODS) {
            guiRenderer.gui.push(ModsPacksScreen(guiRenderer, section))
        }
    }
}

private class ModsPacksHeaderElement(
    guiRenderer: GUIRenderer,
    text: Any,
) : Element(guiRenderer) {
    private val textElement = TextElement(guiRenderer, text, background = null, parent = this)

    override fun forceSilentApply() {
        _size = Vec2f(_size.x, textElement.size.y)
        cacheUpToDate = false
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val textSize = textElement.size
        textElement.render(offset + Vec2f((size.x - textSize.x) / 2.0f, 0.0f), consumer, options)
    }
}

private fun translated(key: ResourceLocation): String = IntegratedLanguage.LANGUAGE.forceTranslate(key).message

private fun format(value: Any): String = when (value) {
    is Iterable<*> -> value.joinToString()
    else -> value.toString()
}
