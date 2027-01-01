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

package org.libreblock.gui.rendering.gui.gui.screen.title.profile

import org.libreblock.client.profile.ProfileService
import org.libreblock.config.profile.manager.ProfileManagers
import org.libreblock.config.profile.profiles.Profile
import org.libreblock.config.profile.profiles.account.AccountProfileManager
import org.libreblock.config.profile.profiles.controls.ControlsProfileManager
import org.libreblock.config.profile.profiles.eros.ErosProfileManager
import org.libreblock.config.profile.profiles.gui.GUIProfileManager
import org.libreblock.config.profile.profiles.rendering.RenderingProfileManager
import org.libreblock.config.profile.profiles.resources.ResourcesProfileManager
import org.libreblock.config.profile.storage.StorageProfileManager
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.layout.ScrollListElement
import org.libreblock.gui.rendering.gui.elements.layout.TextRowElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.AbstractConfirmationMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.ControlsSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.GUISettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.LanguageSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.VideoSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.gui.screen.title.account.AccountsScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.mods.ModsPacksScreen

class ProfilesScreen(
    guiRenderer: GUIRenderer,
    private val managers: List<StorageProfileManager<*>> = ProfileManagers.toList(),
) : Menu(guiRenderer, PREFERRED_WIDTH) {
    private val managerList = ScrollListElement(guiRenderer, TextRowElement.ROW_HEIGHT)
    private val profileList = ScrollListElement(guiRenderer, TextRowElement.ROW_HEIGHT)

    private val createButton = ButtonElement(guiRenderer, "profiles.profile.list.button.create".i18n()) { create() }
    private val deleteButton = ButtonElement(guiRenderer, "general.delete".i18n()) { delete() }
    private val selectButton = ButtonElement(guiRenderer, "profiles.profile.list.button.set_primary".i18n()) { select() }
    private val settingsButton = ButtonElement(guiRenderer, "profiles.profile.list.button.settings".i18n()) { settings() }
    private val doneButton = ButtonElement(guiRenderer, ScreenText.tr(context, "gui.done")) { guiRenderer.gui.pop() }

    var manager: StorageProfileManager<*>? = null
        private set
    var managerEntries: List<TextRowElement> = emptyList()
        private set
    var profileEntries: List<TextRowElement> = emptyList()
        private set

    private var managerSelection: TextRowElement? = null
    private var profileSelection: TextRowElement? = null

    init {
        this += TextElement(guiRenderer, "profiles.title".i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 2.0f))
        add(managerList, profileList)
        add(createButton, deleteButton)
        add(selectButton, settingsButton)
        this += doneButton
    }

    override fun onOpen() {
        // before the first focus
        refreshManagers()
        refreshProfiles()
        super.onOpen()
    }

    private fun refreshManagers() {
        val active = manager ?: managers.firstOrNull()
        managerEntries = managers.map { manager ->
            TextRowElement(guiRenderer, profileManagerName(manager), manager, ::pickManager)
        }
        managerList.items = managerEntries
        val entry = managerEntries.firstOrNull { it.value === active } ?: managerEntries.firstOrNull()
        manager = entry?.value as? StorageProfileManager<*>
        selectManager(entry)
        updateManagerLabels()
    }

    private fun refreshProfiles(preferred: Any? = profileSelection?.value) {
        val manager = manager
        if (manager == null) {
            profileEntries = emptyList()
            profileList.items = emptyList()
            selectProfile(null)
            updateButtons()
            return
        }
        val primary = manager.selected
        profileEntries = ProfileService.profiles(manager).map { profile ->
            TextRowElement(guiRenderer, profileLabel(profile), profile, ::pickProfile)
        }
        profileList.items = profileEntries
        val entry = profileEntries.firstOrNull { it.value === preferred } ?: profileEntries.firstOrNull { it.value === primary }
        selectProfile(entry)
        entry?.let { profileList.scrollTo(it) }
        updateProfileLabels()
        updateButtons()
    }

    private fun pickManager(entry: TextRowElement) {
        val manager = entry.value as? StorageProfileManager<*> ?: return
        this.manager = manager
        selectManager(entry)
        updateManagerLabels()
        profileSelection = null
        refreshProfiles()
    }

    private fun pickProfile(entry: TextRowElement) {
        selectProfile(entry)
        updateProfileLabels()
        updateButtons()
    }

    private fun selectManager(entry: TextRowElement?) {
        managerSelection?.selected = false
        managerSelection = entry
        entry?.selected = true
    }

    private fun selectProfile(entry: TextRowElement?) {
        profileSelection?.selected = false
        profileSelection = entry
        entry?.selected = true
    }

    private fun updateButtons() {
        val manager = manager
        val profile = profileSelection?.value as? Profile
        createButton.disabled = manager == null
        selectButton.disabled = profile == null || profile === manager?.selected
        deleteButton.disabled = profile == null || profile === manager?.selected
        settingsButton.disabled = profile == null || settingsScreen(manager) == null
        forceApply()
    }

    private fun select() {
        val manager = manager ?: return
        val profile = profileSelection?.value as? Profile ?: return
        refreshProfiles(ProfileService.select(manager, profile, context.input.bindings))
    }

    private fun settings() {
        val manager = manager ?: return
        val profile = profileSelection?.value as? Profile ?: return
        val open = settingsScreen(manager) ?: return
        if (manager.selected !== profile) select()
        open()
    }

    private fun create() {
        val manager = manager ?: return
        guiRenderer.gui.push(ProfileCreateScreen(guiRenderer, manager) { refreshProfiles(it) })
    }

    private fun delete() {
        val manager = manager ?: return
        val profile = profileSelection?.value as? Profile ?: return
        if (profile === manager.selected) return
        DeleteProfileMenu(manager, profile).show()
    }

    private fun settingsScreen(manager: StorageProfileManager<*>?): (() -> Unit)? = when (manager) {
        AccountProfileManager -> ({ AccountsScreen.open(guiRenderer) })
        ControlsProfileManager -> ({ guiRenderer.gui.push(ControlsSettingsMenu(guiRenderer)) })
        ErosProfileManager -> ({ guiRenderer.gui.push(LanguageSettingsMenu(guiRenderer)) })
        GUIProfileManager -> ({ guiRenderer.gui.push(GUISettingsMenu(guiRenderer)) })
        RenderingProfileManager -> ({ guiRenderer.gui.push(VideoSettingsMenu(guiRenderer)) })
        ResourcesProfileManager -> ({ ModsPacksScreen.open(guiRenderer, ModsPacksScreen.Section.PACKS) })
        else -> null
    }

    private fun profileLabel(profile: Profile): String {
        val name = profileName(profile)
        return when {
            profile === manager?.selected -> "» $name «"
            profile === profileSelection?.value -> "> $name <"
            else -> name
        }
    }

    private fun updateProfileLabels() {
        for (entry in profileEntries) {
            val profile = entry.value as? Profile ?: continue
            entry.textElement.text = profileLabel(profile)
        }
    }

    private fun updateManagerLabels() {
        for (entry in managerEntries) {
            val manager = entry.value as? StorageProfileManager<*> ?: continue
            entry.textElement.text = if (manager === this.manager) "» ${profileManagerName(manager)} «" else profileManagerName(manager)
        }
    }

    private inner class DeleteProfileMenu(
        private val manager: StorageProfileManager<*>,
        private val profile: Profile,
    ) : AbstractConfirmationMenu(guiRenderer, "profiles.profile.delete.title".i18n(), TextComponent(profileName(profile))) {
        override fun createButtons() = arrayOf(
            ButtonElement(guiRenderer, "general.delete".i18n()) {
                ProfileService.delete(manager, profile)
                close()
                refreshProfiles()
            },
        )

        init {
            initButtons()
        }
    }

    companion object : GUIBuilder<LayoutedGUIElement<ProfilesScreen>> {
        private const val PREFERRED_WIDTH = 420.0f

        fun open(guiRenderer: GUIRenderer) {
            guiRenderer.gui.push(this)
        }

        override fun build(guiRenderer: GUIRenderer) = LayoutedGUIElement(ProfilesScreen(guiRenderer))
    }
}

internal fun profileManagerName(manager: StorageProfileManager<*>): String {
    val key = libreblock("profiles.manager.${manager.identifier.path}")
    val translated = IntegratedLanguage.LANGUAGE.forceTranslate(key).message
    return if (translated == key.toString()) manager.identifier.path.replaceFirstChar { it.uppercase() } else translated
}

internal fun profileName(profile: Profile): String = profile.storage?.name ?: profile.toString()
