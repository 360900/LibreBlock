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
import org.libreblock.assets.AssetsProgress
import org.libreblock.assets.properties.version.AssetsVersionProperties
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.primitive.ColorElement
import org.libreblock.gui.rendering.gui.elements.spacer.SpacerElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.OptionsMenu
import org.libreblock.gui.rendering.gui.gui.screen.title.account.AccountsScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.mods.ModsPacksScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.multiplayer.MultiplayerScreen
import org.libreblock.gui.rendering.gui.gui.screen.title.singleplayer.SelectWorldScreen
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.protocol.versions.Versions

class TitleScreen(
    guiRenderer: GUIRenderer,
    account: Any,
    versionName: String,
    private val progress: AssetsProgress? = null,
) : Menu(guiRenderer, TitleButtonElement.WIDTH, columnMargin = 4.0f, buttonYMargin = 4.0f) {
    val singleplayer = TitleButtonElement(guiRenderer, "menu.singleplayer".i18n()) { SelectWorldScreen.open(guiRenderer) }
    val multiplayer = TitleButtonElement(guiRenderer, "menu.multiplayer".i18n()) { MultiplayerScreen.open(guiRenderer) }
    val modsPacks = TitleButtonElement(guiRenderer, "menu.mods_packs".i18n()) { ModsPacksScreen.open(guiRenderer) }
    val options = TitleButtonElement(guiRenderer, "menu.options".i18n()) { guiRenderer.gui.push(OptionsMenu) }
    val quit = TitleButtonElement(guiRenderer, "menu.quit".i18n()) { ShutdownManager.shutdown() }
    val buttons = listOf(singleplayer, multiplayer, modsPacks, options, quit)

    val accountLabel = TextElement(guiRenderer, account, background = null)
    val versionLabel = TextElement(guiRenderer, IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("menu.version"), versionName), background = null)
    val progressLabel = TextElement(guiRenderer, "", background = null)
    private val progressBar = ColorElement(guiRenderer, Vec2f(TitleButtonElement.WIDTH, 2.0f), ChatColors.WHITE)
    private val progressBarBackground = ColorElement(guiRenderer, Vec2f(TitleButtonElement.WIDTH, 2.0f), RGBAColor(0.0f, 0.0f, 0.0f, 0.5f))
    private var accountHovered = false

    init {
        canPop = false
        background.tint = RGBAColor(0, 0, 0, 0)
        this += SpacerElement(guiRenderer, Vec2f(0.0f, 90.0f))
        this += singleplayer
        this += multiplayer
        this += modsPacks
        add(options, quit)
        progressLabel.parent = this
    }

    private val booting get() = (context.bootProgress?.count ?: 0) > 0
    private val loading get() = (progress?.finished == false) || booting

    private val fraction get(): Float {
        val progress = progress
        return when {
            progress != null && !progress.finished -> progress.fraction
            booting -> context.bootProgress?.let { if (it.total == 0) 0.0f else (it.total - it.count).toFloat() / it.total } ?: 0.0f
            else -> 0.0f
        }
    }

    private var progressMessage: String? = null

    private val accountOffset get() = Vec2f(2.0f, size.y - accountLabel.size.y - 2.0f)

    override fun getAt(position: Vec2f): Pair<Element, Vec2f>? {
        val offset = accountOffset
        val labelSize = accountLabel.size
        if (position.x >= offset.x && position.y >= offset.y && position.x < offset.x + labelSize.x && position.y < offset.y + labelSize.y) {
            return Pair(accountLabel, position - offset)
        }
        return super.getAt(position)
    }

    override fun tick() {
        super.tick()
        val name = context.environmentOrNull?.profiles?.account?.selected?.username ?: "menu.no_account".i18n()
        if (accountLabel.text != name) {
            accountLabel.text = name
            cacheUpToDate = false
        }

        val progress = progress
        val message = when {
            progress != null && !progress.finished && progress.total == 0 -> IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("menu.loading_assets"))
            progress != null && !progress.finished -> IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("menu.loading_assets_count"), progress.done, progress.total)
            booting -> IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("menu.loading"))
            else -> ChatComponent.EMPTY
        }
        if (message.message == progressMessage) return
        progressMessage = message.message
        progressLabel.text = message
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
        val offset = accountOffset
        return position.x >= offset.x && position.y >= offset.y && position.x <= offset.x + accountLabel.size.x && position.y <= offset.y + accountLabel.size.y
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        super.forceRender(offset, consumer, options)
        val size = size
        accountLabel.render(offset + accountOffset, consumer, options)
        versionLabel.render(offset + Vec2f(size.x - versionLabel.size.x - 2.0f, size.y - versionLabel.size.y - 2.0f), consumer, options)
        if (!loading) return

        progressLabel.render(offset + Vec2f((size.x - progressLabel.size.x) / 2.0f, size.y * 0.36f), consumer, options)
        val left = (size.x - TitleButtonElement.WIDTH) / 2.0f
        val top = size.y * 0.36f + progressLabel.size.y + 4.0f
        progressBar.size = Vec2f(TitleButtonElement.WIDTH * fraction, 2.0f)
        progressBarBackground.render(offset + Vec2f(left, top), consumer, options)
        progressBar.render(offset + Vec2f(left, top), consumer, options)
    }

    companion object : GUIBuilder<LayoutedGUIElement<TitleScreen>> {
        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<TitleScreen> {
            val environment = guiRenderer.environment
            return LayoutedGUIElement(
                TitleScreen(
                    guiRenderer,
                    account = environment.profiles.account.selected?.username ?: "menu.no_account".i18n(),
                    versionName = AssetsVersionProperties.latest?.name ?: Versions.AUTOMATIC.name,
                    progress = guiRenderer.context.assetsProgress,
                )
            )
        }
    }
}
