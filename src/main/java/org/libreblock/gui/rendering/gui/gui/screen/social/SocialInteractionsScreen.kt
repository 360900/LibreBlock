/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui.screen.social

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.social.SocialList
import org.libreblock.data.social.SocialList.Tabs
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.narrator.NarratorChannels
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.textbox.TextBoxElement
import org.libreblock.gui.rendering.gui.elements.layout.ScrollListElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.hud.elements.other.ToastsElement
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.modding.event.events.TabListEntryChangeEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.singleplayer.SingleplayerSessions

/** The All, Muted and Blocked player lists (ui/social-accessibility 1.1 to 1.7). */
class SocialInteractionsScreen(guiRenderer: GUIRenderer) : Menu(guiRenderer, WIDTH) {
    private val session = context.requireSession()
    private val social = session.social
    private val manager = social.manager
    private var tab = Tabs.ALL
    private var sort = SocialList.Sorts.PRESENCE
    private var query = ""
    private var source: List<SocialList.Entry> = emptyList()
    private var shown: MutableList<SocialList.Entry> = mutableListOf()
    private val tabs = Tabs.entries.associateWith { tab -> ButtonElement(guiRenderer, "") { select(tab) } }
    private val sortButton = ButtonElement(guiRenderer, "") { sort = sort.next(); rebuild() }
    private val search = TextBoxElement(guiRenderer, "", text("gui.player_interactions.search").message, onChangeCallback = { onSearch() })
    private val list = ScrollListElement(guiRenderer, SocialEntryElement.HEIGHT)
    private val notice = TextElement(guiRenderer, "", background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
    private val listener = session.events.listen<TabListEntryChangeEvent> { event -> context.queue += { update(event) } }

    init {
        this += TextElement(guiRenderer, title(session), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER))
        add(*tabs.values.toTypedArray())
        add(sortButton, search)
        this += notice
        this += list
        rebuild()
        narrateEmpty()
    }

    private fun text(key: String, vararg data: Any?): ChatComponent = session.language.forceTranslate(minecraft(key), *data)

    private fun sources() = SocialList.Sources(session.tabList.uuid.mapValues { it.value.name }, social.seen.toMap(), social.messageSenders(), session.player.uuid)

    private fun select(tab: Tabs) {
        this.tab = tab
        rebuild()
        narrateEmpty()
    }

    private fun onSearch() {
        val query = SocialList.query(search.value)
        if (query == this.query) return
        this.query = query
        rebuild()
    }

    fun rebuild() {
        source = SocialList.entries(tab, sources(), manager.muted.toSet(), social::isAccountBlocked)
        shown = SocialList.filter(SocialList.sorted(source, sort), query).toMutableList()
        refresh()
    }

    private fun refresh() {
        val all = SocialList.entries(Tabs.ALL, sources(), emptySet()) { false }.size
        for ((tab, button) in tabs) {
            val label = if (tab == Tabs.ALL) text(tab.key, all) else text(tab.key)
            button.textElement.text = if (tab == this.tab) label.underline() else label
        }
        sortButton.textElement.text = "${text("gui.friends.sort").message}: ${text("gui.friends.sort.${sort.key}").message}"
        list.items = shown.map { entry -> SocialEntryElement(guiRenderer, entry, { status(entry) }, ::focusEntry, ::openOptions) }
        val empty = SocialList.emptyState(tab, source.isEmpty(), shown.isEmpty())
        notice.text = when {
            empty == "gui.player_interactions.empty_blocked" -> text(empty, link())
            empty != null -> text(empty)
            tab == Tabs.BLOCKED && query.isEmpty() -> text("gui.player_interactions.manage_account_footer", link())
            else -> ChatComponent.EMPTY
        }
    }

    private fun link() = text("gui.player_interactions.empty_blocked.link").underline().apply { setFallbackColor(ChatColors.GRAY) }

    private fun status(entry: SocialList.Entry): ChatComponent {
        val (presence, wrapper) = SocialList.status(entry, manager.isMuted(entry.uuid), social.isAccountBlocked(entry.uuid))
        return if (wrapper == null) text(presence) else text(wrapper, text(presence))
    }

    private fun narrateEmpty() {
        val blockedEmpty = session.tabList.uuid.keys.none { social.isAccountBlocked(it) }
        val key = SocialList.emptyNarration(tab, search.value, shown.isEmpty(), focusedElement === search, manager.muted.isEmpty(), blockedEmpty) ?: return
        val text = if (key == "gui.player_interactions.empty_blocked") text(key, link()) else text(key)
        context.narrator.say(NarratorChannels.SYSTEM_NOW, text.plain)
    }

    private fun update(event: TabListEntryChangeEvent) {
        var changed = false
        for ((uuid, update) in event.entries) {
            if (update == null) {
                changed = SocialList.leave(shown, uuid) or changed
                continue
            }
            val name = update.name ?: continue
            if (uuid == session.player.uuid) continue
            changed = SocialList.join(shown, uuid, name, tab, manager.isMuted(uuid) || social.isAccountBlocked(uuid), query) or changed
        }
        if (changed) refresh()
    }

    private fun focusEntry(entry: SocialEntryElement) {
        for (element in list.items) if (element is SocialEntryElement) element.focused = element === entry
    }

    private fun openOptions(entry: SocialList.Entry) {
        guiRenderer.gui.push(PlayerOptionsScreen(guiRenderer, entry) { rebuild() })
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (type == KeyChangeTypes.PRESS && !typing && context.environment.profiles.controls.bindings[BINDING]?.action?.get(KeyActions.PRESS)?.contains(key) == true) {
            guiRenderer.gui.pop()
            return true
        }
        return super.onKey(key, type)
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (button == MouseButtons.LEFT && action == MouseActions.PRESS) {
            val content = contentSize
            val x = (size.x - content.x) / 2
            val y = (size.y - content.y) / 2
            if (position.x < x - MARGIN || position.x >= x + content.x + MARGIN || position.y < y - MARGIN || position.y >= y + content.y + MARGIN) {
                guiRenderer.gui.pop()
                return true
            }
        }
        return super.onMouseAction(position, button, action, count)
    }

    override fun onClose() {
        super.onClose()
        session.events.unregister(listener)
    }

    companion object {
        const val WIDTH = 220.0f
        private const val MARGIN = 8.0f
        val BINDING = libreblock("social_interactions")

        fun title(session: PlaySession): ChatComponent {
            val name = session.account.sessions.entries.firstOrNull { it.value === session }?.key?.name
            val language = session.language
            return if (name != null) language.forceTranslate(minecraft("gui.player_interactions.title.full"), name) else language.forceTranslate(minecraft("gui.player_interactions.title"), "")
        }

        /** On a multiplayer server: remote, or a published hosted world (spec ui/lan-host statement 3a). */
        fun available(session: PlaySession) = SingleplayerSessions.multiplayer(session)

        fun open(guiRenderer: GUIRenderer, keybind: Boolean) {
            val context = guiRenderer.context
            val session = context.session ?: return
            if (!available(session)) {
                val text = session.language.forceTranslate(minecraft("multiplayer.other_players.not_available"))
                session.chat.overlay(text, false)
                context.narrator.say(NarratorChannels.SYSTEM_NOW, text.plain)
                return
            }
            if (keybind) guiRenderer.hud?.get(ToastsElement)?.layout?.dismiss(ToastsElement.Kinds.OTHER_PLAYERS)
            guiRenderer.gui.push(SocialInteractionsScreen(guiRenderer))
        }

        fun register(guiRenderer: GUIRenderer) {
            guiRenderer.context.input.bindings.register(BINDING, KeyBinding(KeyActions.PRESS to setOf(KeyCodes.KEY_P))) {
                if (guiRenderer.context.session != null && guiRenderer.gui.elementOrder.isEmpty()) guiRenderer.context.queue += { open(guiRenderer, true) }
            }
        }
    }
}
