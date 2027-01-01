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

package org.libreblock.gui.rendering.gui.gui.screen.title.account

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.concurrent.pool.io.DefaultIOPool
import de.bixilon.kutil.concurrent.pool.runnable.ThreadPoolRunnable
import de.bixilon.kutil.observer.map.MapObserver.Companion.observeMap
import org.libreblock.client.account.AccountService
import org.libreblock.data.accounts.Account
import org.libreblock.data.accounts.AccountStates
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.atlas.AtlasElement
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.AbstractButtonElement
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.layout.ScrollListElement
import org.libreblock.gui.rendering.gui.elements.layout.WidgetRow
import org.libreblock.gui.rendering.gui.elements.primitive.AtlasImageElement
import org.libreblock.gui.rendering.gui.elements.primitive.SkinHeadElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.AbstractConfirmationMenu
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions.Companion.copy
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.concurrent.atomic.AtomicBoolean

class AccountsScreen(guiRenderer: GUIRenderer) : Menu(guiRenderer, PREFERRED_WIDTH) {
    private val profile = guiRenderer.context.environment.profiles.account
    private val changed = AtomicBoolean(true)
    private val list = ScrollListElement(guiRenderer, ROW_HEIGHT)
    private val addOffline = ButtonElement(guiRenderer, "main.account.button.add_offline".i18n()) { OfflineAccountScreen.open(guiRenderer) }
    private val addMicrosoft = ButtonElement(guiRenderer, "main.account.button.add_microsoft".i18n()) { MicrosoftAccountScreen.open(guiRenderer) }
    private val check = ButtonElement(guiRenderer, "main.account.list.info.button.check".i18n()) { check() }
    private val remove = ButtonElement(guiRenderer, ScreenText.tr(context, "gui.remove")) { remove() }
    private var entries: List<AccountEntry> = emptyList()

    init {
        this += TextElement(guiRenderer, "main.account.title".i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 2.0f))
        this += list
        add(addOffline, addMicrosoft)
        add(check, remove)
        this += ButtonElement(guiRenderer, ScreenText.tr(context, "gui.done")) { guiRenderer.gui.pop() }
        profile::entries.observeMap(this) { changed.set(true) }
    }

    override fun onOpen() {
        refreshIfChanged() // before the first focus
        super.onOpen()
    }

    override fun tick() {
        super.tick()
        refreshIfChanged()
        updateButtons()
    }

    private fun refreshIfChanged() {
        if (changed.getAndSet(false)) refresh()
    }

    private fun updateButtons() {
        val selected = profile.selected
        check.disabled = selected == null || selected.state == AccountStates.CHECKING || selected.state == AccountStates.REFRESHING
        remove.disabled = selected == null
    }

    private fun refresh() {
        entries = AccountService.accounts(profile).map { AccountEntry(it) }
        list.items = entries
        val selected = profile.selected?.let { account -> entries.firstOrNull { it.account == account } }
        selected?.let { list.scrollTo(it) }
        updateButtons()
    }

    private fun check() {
        val account = profile.selected ?: return
        if (account.state == AccountStates.CHECKING || account.state == AccountStates.REFRESHING) return
        DefaultIOPool += ThreadPoolRunnable(forcePool = true) {
            try {
                AccountService.check(account, profile, select = false)
            } catch (exception: Throwable) {
                Log.log(LogMessageType.AUTHENTICATION, LogLevels.INFO) { "Error while checking account $account: $exception" }
            }
        }
    }

    private fun remove() {
        val account = profile.selected ?: return
        AccountRemoveMenu(guiRenderer, account).show()
    }

    private inner class AccountEntry(
        val account: Account,
    ) : AbstractButtonElement(guiRenderer, account.username, false), WidgetRow {
        // looked up on every use: packs and joins replace the atlas while the screen is open
        private val atlas get() = guiRenderer.atlas.getOrNull(ButtonElement.ATLAS)
        override val disabledAtlas: AtlasElement? get() = atlas?.get("disabled")
        override val normalAtlas: AtlasElement? get() = atlas?.get("normal")
        override val hoveredAtlas: AtlasElement? get() = atlas?.get("hovered")
        override val widgets: List<Element> get() = listOf(this)
        override val rowKey: Any get() = account
        private var head: SkinHeadElement? = null
        private var text: String? = null

        init {
            head = SkinHeadElement(guiRenderer, account, Vec2f(ROW_HEIGHT - PADDING * 2))
            dynamicSized = false
            size = Vec2f(0.0f, ROW_HEIGHT)
            updateText()
        }

        private fun updateText() {
            val selected = profile.selected == account
            val state = IntegratedLanguage.LANGUAGE.forceTranslate(account.state.translationKey).message
            val text = if (selected) "» ${account.username} ($state) «" else "${account.username} ($state)"
            if (text == this.text) return
            this.text = text
            textElement.text = TextComponent(text)
        }

        override fun tick() {
            super.tick()
            updateText()
        }

        override fun widgetAt(position: Vec2f) = this

        override fun submit() {
            AccountService.select(profile, account)
            for (entry in entries) entry.updateText()
            updateButtons()
        }

        override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
            val texture = when {
                disabled -> disabledAtlas
                guiRenderer.widgetInput.isHighlighted(hovered, focused) -> hoveredAtlas
                else -> normalAtlas
            } ?: guiRenderer.context.textures.whiteTexture
            val size = size
            val renderOptions = if (disabled) options.copy(alpha = 0.4f) else options
            val background = AtlasImageElement(guiRenderer, texture)
            background.size = size
            background.render(offset, consumer, renderOptions)

            val headSize = size.y - PADDING * 2
            head?.let {
                it.size = Vec2f(headSize)
                it.render(offset + Vec2f(PADDING, PADDING), consumer, renderOptions)
            }

            textElement.renderLabel(offset, (headSize + PADDING * 2).toInt(), (size.x - PADDING).toInt(), 0, size.y.toInt(), consumer, renderOptions)
        }

        override fun forceSilentApply() {
            super.forceSilentApply()
            head?.size = Vec2f(size.y - PADDING * 2)
            cacheUpToDate = false
        }
    }

    private inner class AccountRemoveMenu(
        guiRenderer: GUIRenderer,
        private val account: Account,
    ) : AbstractConfirmationMenu(guiRenderer, "main.account.remove.title".i18n(), TextComponent(account.username)) {
        override fun createButtons() = arrayOf(
            ButtonElement(guiRenderer, "general.delete".i18n()) {
                AccountService.remove(profile, account)
                close()
            },
        )

        init {
            initButtons()
        }
    }

    companion object : GUIBuilder<LayoutedGUIElement<AccountsScreen>> {
        private const val PREFERRED_WIDTH = 320.0f
        private const val ROW_HEIGHT = 28.0f
        private const val PADDING = 3.0f

        fun open(guiRenderer: GUIRenderer) {
            guiRenderer.gui.push(this)
        }

        override fun build(guiRenderer: GUIRenderer) = LayoutedGUIElement(AccountsScreen(guiRenderer))
    }
}
