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

package org.libreblock.gui.rendering.gui.gui.screen.title.multiplayer

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.client.server.ServerListModel
import org.libreblock.config.profile.profiles.eros.server.entries.ErosServer
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.checkbox.SwitchElement
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.elements.spacer.SpacerElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.protocol.protocol.ProtocolDefinition
import org.libreblock.protocol.versions.Version
import org.libreblock.protocol.versions.Versions
import org.libreblock.util.DNSUtil

class ServerEditScreen(
    guiRenderer: GUIRenderer,
    private val server: ErosServer? = null,
    private val onSaved: () -> Unit = {},
) : Menu(guiRenderer, PREFERRED_WIDTH) {
    private val model = ServerListModel(guiRenderer.environment.profiles.eros)
    private var forcedVersion: Version? = server?.forcedVersion?.takeIf { it != Versions.AUTOMATIC }
    private var profiles: MutableMap<ResourceLocation, String> = server?.profiles?.toMutableMap() ?: mutableMapOf()

    private val nameBox = TextBoxElement(guiRenderer, server?.name?.legacy?.removeSuffix("§r") ?: "", translated("addServer.enterName"))
    private val addressBox = TextBoxElement(guiRenderer, server?.address ?: "", translated("addServer.enterIp"))
    private val queryVersion = SwitchElement(guiRenderer, "modify_server.profiles.option_query_version".i18n(), server?.queryVersion ?: true, parent = null) {}
    private val versionButton = ButtonElement(guiRenderer, versionText()) { openVersionSelect() }
    private val profilesButton = ButtonElement(guiRenderer, profilesText()) { ServerProfilesScreen.open(guiRenderer, profiles) }
    private val doneButton = ButtonElement(guiRenderer, "addServer.add".i18n(), disabled = true) { save() }
    private val cancelButton = ButtonElement(guiRenderer, "gui.cancel".i18n()) { guiRenderer.gui.pop() }

    init {
        this += TextElement(guiRenderer, "addServer.title".i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 2.0f))
        this += nameBox
        this += addressBox
        add(versionButton, queryVersion)
        this += profilesButton
        this += SpacerElement(guiRenderer, Vec2f(0.0f, 10.0f))
        add(doneButton, cancelButton)
    }

    override fun onOpen() {
        super.onOpen()
        versionButton.textElement.text = versionText()
        profilesButton.textElement.text = profilesText()
        updateDone()
    }

    override fun tick() {
        super.tick()
        updateDone()
    }

    private fun updateDone() {
        doneButton.disabled = addressBox.value.isBlank()
    }

    private fun openVersionSelect() {
        VersionSelectScreen.open(guiRenderer, forcedVersion) {
            forcedVersion = it
            if (it == null) queryVersion.state = true
            versionButton.textElement.text = versionText()
        }
    }

    private fun save() {
        val address = DNSUtil.fixAddress(addressBox.value.trim().replace(ProtocolDefinition.TEXT_COMPONENT_FORMATTING_PREFIX.toString(), ""))
        if (address.isBlank()) return
        val name = nameBox.value.trim().ifBlank { address }
        val query = queryVersion.state || forcedVersion == null

        if (server == null) {
            model.add(name, address, forcedVersion, profiles, query)
        } else {
            model.edit(server, name, address, forcedVersion, profiles, query)
        }
        onSaved()
        guiRenderer.gui.pop()
    }

    private fun versionText(): String {
        val version = forcedVersion?.name ?: translated(libreblock("modify_server.forced_version.automatic"))
        return translated(libreblock("server_edit.version"), version)
    }

    private fun profilesText(): String = "${translated(libreblock("modify_server.profiles.label"))}... (${profiles.size})"

    companion object {
        private const val PREFERRED_WIDTH = 310.0f

        fun open(guiRenderer: GUIRenderer, server: ErosServer? = null, onSaved: () -> Unit = {}) {
            guiRenderer.gui.push(ServerEditScreen(guiRenderer, server, onSaved))
        }
    }
}

private fun translated(key: String, vararg data: Any?) = translated(libreblock(key), *data)

private fun translated(key: ResourceLocation, vararg data: Any?) = IntegratedLanguage.LANGUAGE.forceTranslate(key, *data).message
