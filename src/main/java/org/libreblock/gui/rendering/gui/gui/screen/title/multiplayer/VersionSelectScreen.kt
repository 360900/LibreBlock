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
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.checkbox.SwitchElement
import org.libreblock.gui.rendering.gui.elements.layout.ScrollListElement
import org.libreblock.gui.rendering.gui.elements.spacer.SpacerElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.protocol.versions.Version
import org.libreblock.protocol.versions.VersionTypes
import org.libreblock.protocol.versions.Versions

class VersionSelectScreen(
    guiRenderer: GUIRenderer,
    private val current: Version?,
    private val onSelect: (Version?) -> Unit,
) : Menu(guiRenderer, PREFERRED_WIDTH) {
    private val config = guiRenderer.environment.profiles.eros.server.modify
    private val list = ScrollListElement(guiRenderer, ROW_HEIGHT)
    private val releases = SwitchElement(guiRenderer, "modify_server.forced_version.releases".i18n(), config.showReleases, parent = null) {
        config.showReleases = it
        rebuild()
    }
    private val snapshots = SwitchElement(guiRenderer, "modify_server.forced_version.snapshots".i18n(), config.showSnapshots, parent = null) {
        config.showSnapshots = it
        rebuild()
    }

    init {
        this += TextElement(guiRenderer, "modify_server.forced_version.label".i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 2.0f))
        this += list
        add(releases, snapshots)
        this += SpacerElement(guiRenderer, Vec2f(0.0f, 10.0f))
        this += ButtonElement(guiRenderer, "gui.cancel".i18n()) { guiRenderer.gui.pop() }
        rebuild()
    }

    private fun rebuild() {
        val versions = Versions.filter {
            when (it.type) {
                VersionTypes.RELEASE -> config.showReleases
                VersionTypes.SNAPSHOT, VersionTypes.APRIL_FOOL -> config.showSnapshots
            }
        }.sortedByDescending { it.sortingId }
        list.items = listOf(VersionButton(null, current)) + versions.map { VersionButton(it, current) }
    }

    private fun choose(version: Version?) {
        onSelect(version)
        guiRenderer.gui.pop()
    }

    private inner class VersionButton(private val version: Version?, current: Version?) : ButtonElement(guiRenderer, versionLabel(version, current), false, {}) {
        override fun submit() = choose(version)
    }

    companion object {
        private const val PREFERRED_WIDTH = 220.0f
        private const val ROW_HEIGHT = 22.0f

        fun open(guiRenderer: GUIRenderer, current: Version?, onSelect: (Version?) -> Unit) {
            guiRenderer.gui.push(VersionSelectScreen(guiRenderer, current, onSelect))
        }
    }
}

private fun versionLabel(version: Version?, current: Version?): String {
    val name = version?.name ?: IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("modify_server.forced_version.automatic")).message
    return if (version?.name == current?.name) "» $name «" else name
}
