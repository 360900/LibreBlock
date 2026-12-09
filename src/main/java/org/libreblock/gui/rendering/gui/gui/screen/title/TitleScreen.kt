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

package org.libreblock.gui.rendering.gui.gui.screen.title

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.shutdown.ShutdownManager
import org.libreblock.assets.properties.version.AssetsVersionProperties
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.spacer.SpacerElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.OptionsMenu
import org.libreblock.gui.rendering.gui.gui.screen.title.account.AccountsScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.mods.ModsPacksScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.multiplayer.MultiplayerScreen
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.protocol.versions.Versions

class TitleScreen(
    guiRenderer: GUIRenderer,
    account: Any,
    version: String,
) : Menu(guiRenderer, TitleButtonElement.WIDTH) {
    val buttons = listOf(
        TitleButtonElement(guiRenderer, "menu.singleplayer".i18n()) {},
        TitleButtonElement(guiRenderer, "menu.multiplayer".i18n()) { MultiplayerScreen.open(guiRenderer) },
        TitleButtonElement(guiRenderer, "menu.mods_packs".i18n()) { ModsPacksScreen.open(guiRenderer) },
        TitleButtonElement(guiRenderer, "menu.options".i18n()) { guiRenderer.gui.push(OptionsMenu) },
        TitleButtonElement(guiRenderer, "menu.quit".i18n()) { ShutdownManager.shutdown() },
    )
    val accountLabel = TextElement(guiRenderer, account, background = null)
    val versionLabel = TextElement(guiRenderer, IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("menu.version"), version), background = null)
    private var accountHovered = false

    init {
        background.tint = RGBAColor(0, 0, 0, 0)
        this += SpacerElement(guiRenderer, Vec2f(0.0f, 90.0f))
        for (button in buttons) {
            this += button
        }
    }

    override fun tick() {
        super.tick()
        val name = guiRenderer.environment.profiles.account.selected?.username ?: "menu.no_account".i18n()
        if (accountLabel.text != name) {
            accountLabel.text = name
            cacheUpToDate = false
        }
    }

    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        val hovered = overAccountLabel(position)
        if (hovered != accountHovered) {
            accountHovered = hovered
            if (hovered) context.window.cursorShape = CursorShapes.HAND else context.window.resetCursor()
        }
        return super.onMouseMove(position, absolute)
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (button == MouseButtons.LEFT && action == MouseActions.PRESS && overAccountLabel(position)) {
            AccountsScreen.open(guiRenderer)
            return true
        }
        return super.onMouseAction(position, button, action, count)
    }

    private fun overAccountLabel(position: Vec2f): Boolean {
        val offset = Vec2f(2.0f, size.y - accountLabel.size.y - 2.0f)
        return position.x >= offset.x && position.y >= offset.y && position.x <= offset.x + accountLabel.size.x && position.y <= offset.y + accountLabel.size.y
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        super.forceRender(offset, consumer, options)
        val size = size
        accountLabel.render(offset + Vec2f(2.0f, size.y - accountLabel.size.y - 2.0f), consumer, options)
        versionLabel.render(offset + Vec2f(size.x - versionLabel.size.x - 2.0f, size.y - versionLabel.size.y - 2.0f), consumer, options)
    }

    companion object : GUIBuilder<LayoutedGUIElement<TitleScreen>> {
        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<TitleScreen> {
            val environment = guiRenderer.environment
            return LayoutedGUIElement(
                TitleScreen(
                    guiRenderer,
                    account = environment.profiles.account.selected?.username ?: "menu.no_account".i18n(),
                    version = AssetsVersionProperties.latest?.name ?: Versions.AUTOMATIC.name,
                )
            )
        }
    }
}
